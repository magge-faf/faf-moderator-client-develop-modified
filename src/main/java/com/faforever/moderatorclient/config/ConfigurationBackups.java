package com.faforever.moderatorclient.config;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Backups of the config folder: the archives in the backup folder, locking, and restoring.
 * A restore is applied at the next start, before anything reads the config, because the running client
 * writes its settings and lists back on exit.
 */
@Slf4j
public final class ConfigurationBackups {
    /** Caches the client downloads or renders again; they made every backup about 70 MB. */
    public static final Set<String> EXCLUDED_DIRECTORIES = Set.of("map-generator", "generated-map-previews");
    static final String PENDING_RESTORE_FILE_NAME = "config-restore-pending.properties";
    private static final Pattern AUTO_SLOT = Pattern.compile("config-backup-(\\d+)\\.zip");
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    public enum Kind { AUTO, MANUAL, BEFORE_RESTORE }

    public record Entry(Path archive, Kind kind, Integer slot, Instant savedAt, long sizeBytes, int fileCount,
                        boolean locked) {
    }

    private ConfigurationBackups() {
    }

    public static boolean isExcluded(Path relativePath) {
        return relativePath.getNameCount() > 1 && EXCLUDED_DIRECTORIES.contains(relativePath.getName(0).toString());
    }

    /** Zips the config folder without the caches. */
    public static void zipConfiguration(Path configurationDirectory, Path zipPath) throws IOException {
        Path normalizedZip = zipPath.toAbsolutePath().normalize();
        List<Path> files;
        try (Stream<Path> paths = Files.walk(configurationDirectory)) {
            files = paths.filter(Files::isRegularFile)
                    .filter(path -> !path.toAbsolutePath().normalize().equals(normalizedZip))
                    .filter(path -> !isExcluded(configurationDirectory.relativize(path)))
                    .toList();
        } catch (java.io.UncheckedIOException e) {
            // an unreadable subfolder fails lazily inside the stream; callers handle IOException
            throw e.getCause();
        }
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(zipPath))) {
            for (Path file : files) {
                ZipEntry entry = new ZipEntry(configurationDirectory.relativize(file).toString().replace('\\', '/'));
                entry.setLastModifiedTime(Files.getLastModifiedTime(file));
                zip.putNextEntry(entry);
                Files.copy(file, zip);
                zip.closeEntry();
            }
        }
    }

    public static Optional<Kind> kindOf(String fileName) {
        if (AUTO_SLOT.matcher(fileName).matches()) {
            return Optional.of(Kind.AUTO);
        }
        if (fileName.startsWith("config-manual-backup-") && fileName.endsWith(".zip")) {
            return Optional.of(Kind.MANUAL);
        }
        if (fileName.startsWith("config-before-restore-") && fileName.endsWith(".zip")) {
            return Optional.of(Kind.BEFORE_RESTORE);
        }
        return Optional.empty();
    }

    /** Config backups in the folder, newest first. */
    public static List<Entry> list(Path backupDirectory) throws IOException {
        if (!Files.isDirectory(backupDirectory)) {
            return List.of();
        }
        List<Entry> entries = new ArrayList<>();
        try (Stream<Path> paths = Files.list(backupDirectory)) {
            for (Path archive : paths.filter(Files::isRegularFile).toList()) {
                String fileName = archive.getFileName().toString();
                Optional<Kind> kind = kindOf(fileName);
                if (kind.isEmpty()) {
                    continue;
                }
                Matcher slot = AUTO_SLOT.matcher(fileName);
                entries.add(new Entry(archive, kind.get(), slot.matches() ? Integer.valueOf(slot.group(1)) : null,
                        Files.getLastModifiedTime(archive).toInstant(), Files.size(archive), countFiles(archive),
                        isLocked(archive)));
            }
        }
        entries.sort(Comparator.comparing(Entry::savedAt).reversed());
        return entries;
    }

    private static int countFiles(Path archive) {
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            return (int) zip.stream().filter(entry -> !entry.isDirectory()).count();
        } catch (IOException e) {
            log.debug("Could not read backup archive {}", archive, e);
            return -1;
        }
    }

    /** A locked archive is read-only: rotation skips it and it cannot be deleted from the list. */
    public static boolean isLocked(Path archive) {
        if (!Files.exists(archive)) {
            return false;
        }
        // The file's own flag, not Files.isWritable: an administrator or root can write a read-only file
        try {
            if (Files.getFileStore(archive).supportsFileAttributeView(java.nio.file.attribute.PosixFileAttributeView.class)) {
                return !Files.getPosixFilePermissions(archive)
                        .contains(java.nio.file.attribute.PosixFilePermission.OWNER_WRITE);
            }
            return Files.readAttributes(archive, java.nio.file.attribute.DosFileAttributes.class).isReadOnly();
        } catch (IOException | UnsupportedOperationException e) {
            log.debug("Could not read the lock state of {}", archive, e);
            return !Files.isWritable(archive);
        }
    }

    public static void setLocked(Path archive, boolean locked) throws IOException {
        if (!archive.toFile().setWritable(!locked)) {
            throw new IOException("Could not " + (locked ? "lock " : "unlock ") + archive);
        }
    }

    /** Staging files left by a backup that was interrupted; a running backup's file is younger than minAge. */
    public static void deleteStaleStagingFiles(Path backupDirectory, Duration minAge) {
        if (!Files.isDirectory(backupDirectory)) {
            return;
        }
        Instant cutoff = Instant.now().minus(minAge);
        try (Stream<Path> paths = Files.list(backupDirectory)) {
            for (Path file : paths.toList()) {
                String fileName = file.getFileName().toString();
                if (fileName.startsWith("config-") && fileName.contains(".zip.tmp-")
                        && Files.getLastModifiedTime(file).toInstant().isBefore(cutoff)) {
                    Files.deleteIfExists(file);
                    log.info("Removed leftover backup staging file {}", file);
                }
            }
        } catch (IOException e) {
            log.warn("Could not clean leftover backup staging files in {}", backupDirectory, e);
        }
    }

    public static void scheduleRestore(Path workingDirectory, Path archive, Path backupDirectory) throws IOException {
        Properties properties = new Properties();
        properties.setProperty("archive", archive.toAbsolutePath().normalize().toString());
        properties.setProperty("backupDirectory", backupDirectory.toAbsolutePath().normalize().toString());
        try (OutputStream out = Files.newOutputStream(workingDirectory.resolve(PENDING_RESTORE_FILE_NAME))) {
            properties.store(out, "Config backup to restore at the next start");
        }
    }

    public static Optional<Path> pendingRestore(Path workingDirectory) {
        Path pointer = workingDirectory.resolve(PENDING_RESTORE_FILE_NAME);
        if (!Files.isRegularFile(pointer)) {
            return Optional.empty();
        }
        try (InputStream in = Files.newInputStream(pointer)) {
            Properties properties = new Properties();
            properties.load(in);
            String archive = properties.getProperty("archive");
            return archive == null ? Optional.empty() : Optional.of(Path.of(archive));
        } catch (IOException e) {
            log.warn("Could not read pending config restore {}", pointer, e);
            return Optional.empty();
        }
    }

    public static void cancelPendingRestore(Path workingDirectory) throws IOException {
        Files.deleteIfExists(workingDirectory.resolve(PENDING_RESTORE_FILE_NAME));
    }

    /**
     * Applies a scheduled restore: backs up the current config first, then writes the archive's files over it.
     * Files the archive does not contain are kept. All or nothing: when a file cannot be replaced, the ones already
     * replaced are put back and an IOException says the current config was kept. Returns the safety backup, empty
     * when nothing was scheduled.
     */
    public static Optional<Path> applyPendingRestore(Path workingDirectory) throws IOException {
        Path pointer = workingDirectory.resolve(PENDING_RESTORE_FILE_NAME);
        if (!Files.isRegularFile(pointer)) {
            return Optional.empty();
        }
        Properties properties = new Properties();
        try (InputStream in = Files.newInputStream(pointer)) {
            properties.load(in);
        }
        // Removed first: a restore that fails must not be tried again at every start
        Files.delete(pointer);

        Path archive = Path.of(properties.getProperty("archive", ""));
        Path backupDirectory = Path.of(properties.getProperty("backupDirectory", archive.getParent().toString()));
        if (!Files.isRegularFile(archive)) {
            throw new IOException("The backup to restore no longer exists: " + archive);
        }

        Path configurationDirectory = workingDirectory.resolve(ApplicationPaths.CONFIGURATION_DIRECTORY_NAME);
        Files.createDirectories(configurationDirectory);
        Files.createDirectories(backupDirectory);
        Path safetyBackup = backupDirectory.resolve(
                "config-before-restore-" + TIMESTAMP.format(LocalDateTime.now()) + ".zip");
        Path staging = backupDirectory.resolve(safetyBackup.getFileName() + ".tmp-" + UUID.randomUUID());
        try {
            zipConfiguration(configurationDirectory, staging);
            Files.move(staging, safetyBackup, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(staging);
        }

        Path restoreStaging = workingDirectory.resolve("config-restore-staging-" + UUID.randomUUID());
        try {
            // nothing in the config changes until the whole archive has been read
            List<Path> stagedFiles = extract(archive, restoreStaging);
            replaceFiles(restoreStaging, stagedFiles, configurationDirectory, workingDirectory, safetyBackup);
        } finally {
            deleteRecursively(restoreStaging);
        }
        log.info("Restored config backup {}; the previous config is in {}", archive, safetyBackup);
        return Optional.of(safetyBackup);
    }

    /** Moves the staged files into the config; on failure puts back what was replaced so far. */
    private static void replaceFiles(Path staging, List<Path> stagedFiles, Path configurationDirectory,
                                     Path workingDirectory, Path safetyBackup) throws IOException {
        for (Path relative : stagedFiles) {
            Path destination = configurationDirectory.resolve(relative);
            if (Files.isDirectory(destination)) {
                throw new IOException("Restore stopped before changing anything: " + relative
                        + " is a folder in the current config. The current config is kept.");
            }
        }
        Path rollback = workingDirectory.resolve("config-restore-rollback-" + UUID.randomUUID());
        record Replaced(Path relative, boolean hadOriginal) {
        }
        List<Replaced> replaced = new ArrayList<>();
        try {
            for (Path relative : stagedFiles) {
                Path destination = configurationDirectory.resolve(relative);
                boolean hadOriginal = Files.exists(destination);
                if (hadOriginal) {
                    Files.createDirectories(rollback.resolve(relative).getParent());
                    Files.move(destination, rollback.resolve(relative));
                }
                replaced.add(new Replaced(relative, hadOriginal));
                Files.createDirectories(destination.getParent());
                Files.move(staging.resolve(relative), destination);
            }
        } catch (IOException | RuntimeException e) {
            try {
                for (int index = replaced.size() - 1; index >= 0; index--) {
                    Replaced done = replaced.get(index);
                    Path destination = configurationDirectory.resolve(done.relative());
                    Files.deleteIfExists(destination);
                    if (done.hadOriginal()) {
                        Files.move(rollback.resolve(done.relative()), destination);
                    }
                }
            } catch (IOException | RuntimeException rollbackFailure) {
                e.addSuppressed(rollbackFailure);
                throw new IOException("Restore failed and the config could not be put back completely. "
                        + "Restore " + safetyBackup + " to return to the config from before the restore.", e);
            }
            throw new IOException("Restore failed at a file; the files already replaced were put back, "
                    + "so the current config is kept.", e);
        } finally {
            deleteRecursively(rollback);
        }
    }

    private static void deleteRecursively(Path directory) {
        if (!Files.exists(directory)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException | java.io.UncheckedIOException e) {
            log.warn("Could not remove the restore work folder {}", directory, e);
        }
    }

    /** Extracts the archive's files (without the caches) into the folder; returns their relative paths. */
    private static List<Path> extract(Path archive, Path configurationDirectory) throws IOException {
        Path target = configurationDirectory.toAbsolutePath().normalize();
        List<Path> extracted = new ArrayList<>();
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                Path relative = Path.of(entry.getName());
                if (entry.isDirectory() || isExcluded(relative)) {
                    continue;
                }
                Path destination = target.resolve(relative).normalize();
                if (!destination.startsWith(target)) {
                    throw new IOException("Refusing to restore a file outside the config folder: " + entry.getName());
                }
                Files.createDirectories(destination.getParent());
                try (InputStream in = zip.getInputStream(entry)) {
                    Files.copy(in, destination, StandardCopyOption.REPLACE_EXISTING);
                }
                if (entry.getLastModifiedTime() != null) {
                    Files.setLastModifiedTime(destination, FileTime.from(entry.getLastModifiedTime().toInstant()));
                }
                extracted.add(target.relativize(destination));
            }
        }
        return extracted;
    }
}
