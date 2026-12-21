package com.faforever.moderatorclient.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigurationBackupsTest {

    @TempDir
    Path workingDirectory;

    private Path config() throws IOException {
        Path config = Files.createDirectories(workingDirectory.resolve("config"));
        Files.writeString(config.resolve("client-prefs.json"), "{\"v\":1}");
        Files.writeString(config.resolve("smurf_management.json"), "[]");
        Files.createDirectories(config.resolve("map-generator"));
        Files.writeString(config.resolve("map-generator").resolve("NeroxisGen.jar"), "big");
        Files.createDirectories(config.resolve("generated-map-previews"));
        Files.writeString(config.resolve("generated-map-previews").resolve("map.png"), "png");
        return config;
    }

    private static List<String> entryNames(Path archive) throws IOException {
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            return zip.stream().map(entry -> entry.getName()).sorted().toList();
        }
    }

    @Test
    void leavesTheMapCachesOutOfTheBackup() throws IOException {
        Path config = config();
        Path archive = workingDirectory.resolve("config-backup-01.zip");

        ConfigurationBackups.zipConfiguration(config, archive);

        assertEquals(List.of("client-prefs.json", "smurf_management.json"), entryNames(archive));
    }

    @Test
    void listsBackupsNewestFirstWithKindSizeAndLock() throws IOException {
        Path config = config();
        Path backups = Files.createDirectories(workingDirectory.resolve("backup"));
        Path older = backups.resolve("config-backup-03.zip");
        Path newer = backups.resolve("config-manual-backup-20261221-101010.zip");
        ConfigurationBackups.zipConfiguration(config, older);
        ConfigurationBackups.zipConfiguration(config, newer);
        Files.setLastModifiedTime(older, FileTime.from(Instant.now().minus(Duration.ofHours(2))));
        Files.writeString(backups.resolve("unrelated.zip"), "x");
        ConfigurationBackups.setLocked(older, true);
        try {
            List<ConfigurationBackups.Entry> entries = ConfigurationBackups.list(backups);

            assertEquals(2, entries.size());
            assertEquals(ConfigurationBackups.Kind.MANUAL, entries.get(0).kind());
            assertEquals(ConfigurationBackups.Kind.AUTO, entries.get(1).kind());
            assertEquals(3, entries.get(1).slot());
            assertEquals(2, entries.get(1).fileCount());
            assertTrue(entries.get(1).locked());
            assertFalse(entries.get(0).locked());
            assertTrue(entries.get(1).sizeBytes() > 0);
        } finally {
            ConfigurationBackups.setLocked(older, false);
        }
    }

    @Test
    void restoresAtTheNextStartAfterBackingUpTheCurrentConfig() throws IOException {
        Path config = config();
        Path backups = Files.createDirectories(workingDirectory.resolve("backup"));
        Path archive = backups.resolve("config-backup-01.zip");
        ConfigurationBackups.zipConfiguration(config, archive);
        Files.writeString(config.resolve("client-prefs.json"), "{\"v\":2}");
        Files.writeString(config.resolve("notes-added-later.txt"), "kept");

        ConfigurationBackups.scheduleRestore(workingDirectory, archive, backups);
        assertEquals(archive.toAbsolutePath().normalize(), ConfigurationBackups.pendingRestore(workingDirectory).orElseThrow());

        Path safetyBackup = ConfigurationBackups.applyPendingRestore(workingDirectory).orElseThrow();

        assertEquals("{\"v\":1}", Files.readString(config.resolve("client-prefs.json")));
        assertEquals("kept", Files.readString(config.resolve("notes-added-later.txt")));
        assertTrue(Files.exists(config.resolve("map-generator").resolve("NeroxisGen.jar")));
        assertEquals(ConfigurationBackups.Kind.BEFORE_RESTORE,
                ConfigurationBackups.kindOf(safetyBackup.getFileName().toString()).orElseThrow());
        assertTrue(entryNames(safetyBackup).contains("notes-added-later.txt"));
        assertTrue(ConfigurationBackups.pendingRestore(workingDirectory).isEmpty());
        assertTrue(ConfigurationBackups.applyPendingRestore(workingDirectory).isEmpty());
    }

    @Test
    void failedRestoreKeepsTheCurrentConfig() throws IOException {
        Path config = config();
        Path backups = Files.createDirectories(workingDirectory.resolve("backup"));
        Path archive = backups.resolve("config-backup-01.zip");
        ConfigurationBackups.zipConfiguration(config, archive);
        Files.writeString(config.resolve("client-prefs.json"), "{\"v\":2}");
        // a folder where the backup has a file: the restore cannot replace it
        Files.delete(config.resolve("smurf_management.json"));
        Files.createDirectories(config.resolve("smurf_management.json"));

        ConfigurationBackups.scheduleRestore(workingDirectory, archive, backups);
        assertThrows(IOException.class, () -> ConfigurationBackups.applyPendingRestore(workingDirectory));

        assertEquals("{\"v\":2}", Files.readString(config.resolve("client-prefs.json")));
        assertTrue(Files.isDirectory(config.resolve("smurf_management.json")));
        try (var leftovers = Files.list(workingDirectory)) {
            assertTrue(leftovers.noneMatch(path -> path.getFileName().toString().startsWith("config-restore-")));
        }
    }

    @Test
    void removesOnlyOldStagingFiles() throws IOException {
        Path backups = Files.createDirectories(workingDirectory.resolve("backup"));
        Path stale = Files.writeString(backups.resolve("config-backup-02.zip.tmp-abc"), "x");
        Files.setLastModifiedTime(stale, FileTime.from(Instant.now().minus(Duration.ofDays(3))));
        Path running = Files.writeString(backups.resolve("config-backup-03.zip.tmp-def"), "x");

        ConfigurationBackups.deleteStaleStagingFiles(backups, Duration.ofMinutes(10));

        assertFalse(Files.exists(stale));
        assertTrue(Files.exists(running));
    }
}
