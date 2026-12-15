package com.faforever.moderatorclient.replay;

import com.faforever.moderatorclient.config.local.LocalPreferences;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Hands pause points to the bundled "Replay Pause Points" game mod and installs that mod.
 * <p>
 * The game mounts {@code %LOCALAPPDATA%\Gas Powered Games\Supreme Commander Forged Alliance} as
 * {@code /preferences}, so the cue file there is readable by the mod whatever its folder is called and
 * survives mod updates. The mod applies the cue only to the replay id written in it.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ReplayPausePointService {
    static final String CUE_FILE_NAME = "replay_pause_points.lua";
    static final String MOD_FOLDER_NAME = "ReplayPausePoints";
    static final String MOD_RESOURCE_ROOT = "/fa-mod/" + MOD_FOLDER_NAME + "/";
    /** Every file of the bundled mod; a jar cannot list a resource folder reliably. */
    static final List<String> MOD_FILES = List.of(
            "mod_info.lua",
            "hook/lua/ui/game/gamemain.lua",
            "modules/pausepoints.lua"
    );
    static final int MAX_LEAD_IN_SECONDS = 600;
    /** Clicking an event pauses at least this long before it, so the lead-up is visible. */
    static final int MIN_EVENT_LEAD_IN_SECONDS = 5;
    static final int MAX_EVENTS = 1500;
    private static final int MAX_LABEL_LENGTH = 40;
    private static final int MAX_SOURCE_LENGTH = 30;
    private static final int MAX_EVENT_TEXT_LENGTH = 90;
    private static final Pattern MOD_VERSION = Pattern.compile("(?m)^\\s*version\\s*=\\s*(\\d+)");
    private static final Pattern MOD_UID = Pattern.compile("(?m)^\\s*uid\\s*=\\s*\"([^\"]+)\"");
    private static final String FA_DATA_SUBPATH = "Gas Powered Games/Supreme Commander Forged Alliance";
    private static final String VAULT_SUBPATH = "My Games/Gas Powered Games/Supreme Commander Forged Alliance";

    private final LocalPreferences localPreferences;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private static final Pattern ACTIVE_MODS_BLOCK = Pattern.compile("(?m)^active_mods\\s*=\\s*\\{");

    public enum ModState {NOT_INSTALLED, OUTDATED, CURRENT, FOREIGN_FOLDER}

    public record ModStatus(ModState state, Path modFolder, Integer installedVersion, int bundledVersion,
                            boolean active) {
        public boolean installed() {
            return state == ModState.CURRENT || state == ModState.OUTDATED;
        }
    }

    public enum Role {REPORTER, OFFENDER, SYSTEM, OTHER}

    /** Event types the in-game list can filter by; the lower-case name is what the mod sees. */
    public enum Kind {CHAT, PING, MARKER, SELFDESTRUCT, FOCUS, SYSTEM, OTHER}

    /** One line of the in-game event list: game time, who caused it, what happened and what kind of event. */
    public record TimelineEvent(int seconds, String source, String text, Role role, Kind kind) {
        public TimelineEvent(int seconds, String source, String text, Role role) {
            this(seconds, source, text, role, classify(text));
        }
    }

    /** Sorts a moderator event message into a {@link Kind}, by the wording the replay parser uses. */
    public static Kind classify(String message) {
        if (message == null) {
            return Kind.OTHER;
        }
        if (message.contains("Created a ping of type")) {
            return Kind.PING;
        }
        if (message.contains("Created a marker with the text")) {
            return Kind.MARKER;
        }
        if (message.contains("Self-destructed")) {
            return Kind.SELFDESTRUCT;
        }
        if (message.contains("focus army from")) {
            return Kind.FOCUS;
        }
        if (message.contains("command '") && message.contains("' and data")) {
            return Kind.SYSTEM;
        }
        return Kind.OTHER;
    }

    record PausePoint(int seconds, String label) {
    }

    /**
     * Writes the cue for {@code replayId}: a pause point from the incident timecode and the moderator
     * events to list in-game. Removes the cue when there is neither. Never throws: a failed cue must not
     * stop the replay from starting.
     */
    public void prepareCue(String replayId, String incidentTimecode) {
        prepareCue(replayId, incidentTimecode, List.of(), null, null, null);
    }

    /**
     * @param reporterName the reporter as the replay names them, shown in-game; null when unknown
     * @param offenderName the reported player as the replay names them, shown in-game; null when unknown
     */
    public void prepareCue(String replayId, String incidentTimecode, List<TimelineEvent> events, String focusPlayer,
                           String reporterName, String offenderName) {
        prepareCue(replayId, incidentTimecode, events, focusPlayer, reporterName, offenderName, false);
    }

    /**
     * @param chosenByUser the moderator picked this moment and player themselves (an event or chat line), so it
     *                     pauses and focuses even when the automatic pause or focus settings are off
     */
    public void prepareCue(String replayId, String incidentTimecode, List<TimelineEvent> events, String focusPlayer,
                           String reporterName, String offenderName, boolean chosenByUser) {
        Path cueFile = resolveCueFile();
        LocalPreferences.TabSettings settings = localPreferences.getTabSettings();
        try {
            int leadIn = leadInSeconds();
            PausePoint pausePoint = null;
            boolean pauseAllowed = chosenByUser || settings.isAutoPauseReplayAtIncidentCheckBox();
            if (pauseAllowed && incidentTimecode != null && !incidentTimecode.isBlank()) {
                Optional<IncidentTimecodeParser.Timecode> timecode = IncidentTimecodeParser.parse(incidentTimecode);
                if (timecode.isPresent()) {
                    pausePoint = new PausePoint(Math.max(0, timecode.get().seconds() - leadIn), timecode.get().matchedText());
                } else {
                    log.info("Replay {}: no pause point, incident timecode '{}' has no readable game time",
                            replayId, incidentTimecode);
                }
            }
            List<TimelineEvent> listed = settings.isShowReplayEventsInGameCheckBox() && events != null
                    ? events.stream()
                    .sorted(Comparator.comparingInt(TimelineEvent::seconds))
                    .limit(MAX_EVENTS)
                    .toList()
                    : List.of();
            boolean focusAllowed = chosenByUser || settings.isFocusReportedPlayerInReplayCheckBox();
            String focus = focusAllowed && focusPlayer != null && !focusPlayer.isBlank()
                    ? focusPlayer
                    : null;
            String reporter = blankToNull(reporterName);
            String offender = blankToNull(offenderName);
            if (pausePoint == null && listed.isEmpty() && focus == null && reporter == null && offender == null) {
                Files.deleteIfExists(cueFile);
                return;
            }
            boolean fastForward = settings.isFastForwardToPausePointCheckBox();
            int eventLeadIn = Math.max(leadIn, MIN_EVENT_LEAD_IN_SECONDS);
            writeAtomically(cueFile, renderCue(replayId, pausePoint, fastForward, eventLeadIn, listed, focus, reporter, offender));
            log.info("Replay {}: cue written, pause point {}, {} event(s), fast-forward {}, focus {}", replayId,
                    pausePoint == null ? "none" : pausePoint.seconds() + " s (timecode '" + pausePoint.label() + "', lead-in " + leadIn + " s)",
                    listed.size(), fastForward ? "on" : "off",
                    focus == null ? "none" : chosenByUser ? "chosen player" : "reported player");
            ensureModActiveBeforeLaunch(replayId);
        } catch (IOException | RuntimeException e) {
            log.warn("Replay {}: could not write pause point file {}", replayId, cueFile, e);
        }
    }

    /** The game reads active_mods once at start, so the mod must be enabled before the replay is handed off. */
    private void ensureModActiveBeforeLaunch(String replayId) {
        ModStatus status = describeMod();
        if (!status.installed()) {
            log.info("Replay {}: Replay Pause Points mod is not installed ({}), the replay will not pause",
                    replayId, status.state());
            return;
        }
        if (status.active()) {
            return;
        }
        try {
            enableMod(resolveGamePrefs());
            log.info("Replay {}: enabled the Replay Pause Points mod in {}", replayId, resolveGamePrefs());
        } catch (IOException e) {
            log.warn("Replay {}: could not enable the Replay Pause Points mod, the replay will not pause: {}",
                    replayId, e.getMessage());
        }
    }

    public Path resolveGamePrefs() {
        return resolveLocalAppData().resolve(FA_DATA_SUBPATH).resolve("Game.prefs");
    }

    /**
     * Adds the mod to {@code active_mods} in Game.prefs, which is what the FAF client's mod manager does.
     * Refused while the game runs: it rewrites Game.prefs from memory on exit and would drop the entry.
     */
    public void enableMod(Path gamePrefs) throws IOException {
        if (isGameRunning()) {
            throw new IOException("Forged Alliance is running; close it first, it rewrites Game.prefs on exit");
        }
        if (!Files.isRegularFile(gamePrefs)) {
            throw new IOException("Game.prefs not found at " + gamePrefs + "; start Forged Alliance once first");
        }
        // ISO-8859-1 round-trips every byte, whatever encoding the game used
        String prefs = Files.readString(gamePrefs, StandardCharsets.ISO_8859_1);
        String updated = withModActive(prefs, bundledUid());
        if (updated.equals(prefs)) {
            return;
        }
        Files.copy(gamePrefs, gamePrefs.resolveSibling("Game.prefs.mordor-backup"), StandardCopyOption.REPLACE_EXISTING);
        writeAtomically(gamePrefs, updated, StandardCharsets.ISO_8859_1);
    }

    static boolean isModActive(String prefs, String uid) {
        return Pattern.compile("\\[\\s*'" + Pattern.quote(uid) + "'\\s*]\\s*=\\s*true").matcher(activeModsBlock(prefs)).find();
    }

    static String withModActive(String prefs, String uid) {
        if (isModActive(prefs, uid)) {
            return prefs;
        }
        String newline = prefs.contains("\r\n") ? "\r\n" : "\n";
        String entry = "    ['" + uid + "'] = true,";
        Matcher block = ACTIVE_MODS_BLOCK.matcher(prefs);
        if (!block.find()) {
            String separator = prefs.isEmpty() || prefs.endsWith("\n") ? "" : newline;
            return prefs + separator + "active_mods = {" + newline + entry + newline + "}" + newline;
        }
        Matcher disabled = Pattern.compile("\\[\\s*'" + Pattern.quote(uid) + "'\\s*]\\s*=\\s*false").matcher(prefs);
        if (disabled.find(block.end()) && disabled.start() < blockEnd(prefs, block.end())) {
            return prefs.substring(0, disabled.start()) + "['" + uid + "'] = true" + prefs.substring(disabled.end());
        }
        return prefs.substring(0, block.end()) + newline + entry + prefs.substring(block.end());
    }

    private static String activeModsBlock(String prefs) {
        Matcher block = ACTIVE_MODS_BLOCK.matcher(prefs);
        return block.find() ? prefs.substring(block.end(), blockEnd(prefs, block.end())) : "";
    }

    /** active_mods holds only flat ['uid'] = bool entries, so the first closing brace ends it. */
    private static int blockEnd(String prefs, int from) {
        int end = prefs.indexOf('}', from);
        return end < 0 ? prefs.length() : end;
    }

    private static boolean isGameRunning() {
        return ProcessHandle.allProcesses()
                .map(process -> process.info().command().orElse(""))
                .anyMatch(command -> command.toLowerCase(java.util.Locale.ROOT).endsWith("forgedalliance.exe"));
    }

    private static String bundledUid() {
        return parseUid(readBundledFile("mod_info.lua"));
    }

    public Path resolveCueFile() {
        return resolveLocalAppData().resolve(FA_DATA_SUBPATH).resolve(CUE_FILE_NAME);
    }

    /** The override from Settings, else the FAF client's vault folder, else the Documents default. */
    public Path resolveModsDirectory() {
        String override = localPreferences.getTabSettings().getFaModsFolderTextField();
        if (override != null && !override.isBlank()) {
            return Path.of(override.trim());
        }
        return detectModsDirectory();
    }

    public Path detectModsDirectory() {
        Path clientPrefs = Path.of(System.getenv().getOrDefault("APPDATA", System.getProperty("user.home")))
                .resolve("Forged Alliance Forever").resolve("client.prefs");
        return readVaultBaseDirectory(clientPrefs)
                .orElseGet(() -> Path.of(System.getProperty("user.home"), "Documents").resolve(VAULT_SUBPATH))
                .resolve("mods");
    }

    Optional<Path> readVaultBaseDirectory(Path clientPrefs) {
        if (!Files.isRegularFile(clientPrefs)) {
            return Optional.empty();
        }
        try {
            JsonNode vaultBase = objectMapper.readTree(clientPrefs.toFile()).findValue("vaultBaseDirectory");
            if (vaultBase != null && vaultBase.isTextual() && !vaultBase.asText().isBlank()) {
                return Optional.of(Path.of(vaultBase.asText()));
            }
        } catch (IOException | RuntimeException e) {
            log.warn("Could not read the vault folder from {}", clientPrefs, e);
        }
        return Optional.empty();
    }

    public ModStatus describeMod() {
        return describeMod(resolveModsDirectory(), resolveGamePrefs());
    }

    ModStatus describeMod(Path modsDirectory, Path gamePrefs) {
        String bundledInfo = readBundledFile("mod_info.lua");
        int bundledVersion = parseVersion(bundledInfo).orElseThrow();
        boolean active = readActive(gamePrefs, parseUid(bundledInfo));
        Path modFolder = modsDirectory.resolve(MOD_FOLDER_NAME);
        Path modInfo = modFolder.resolve("mod_info.lua");
        if (!Files.isDirectory(modFolder)) {
            return new ModStatus(ModState.NOT_INSTALLED, modFolder, null, bundledVersion, active);
        }
        String installedInfo;
        try {
            installedInfo = Files.isRegularFile(modInfo) ? Files.readString(modInfo, StandardCharsets.UTF_8) : "";
        } catch (IOException e) {
            log.warn("Could not read {}", modInfo, e);
            installedInfo = "";
        }
        if (!parseUid(installedInfo).equals(parseUid(bundledInfo))) {
            return new ModStatus(ModState.FOREIGN_FOLDER, modFolder, null, bundledVersion, active);
        }
        OptionalInt installedVersion = parseVersion(installedInfo);
        Integer version = installedVersion.isPresent() ? installedVersion.getAsInt() : null;
        ModState state = version != null && version >= bundledVersion ? ModState.CURRENT : ModState.OUTDATED;
        return new ModStatus(state, modFolder, version, bundledVersion, active);
    }

    private boolean readActive(Path gamePrefs, String uid) {
        try {
            return Files.isRegularFile(gamePrefs)
                    && isModActive(Files.readString(gamePrefs, StandardCharsets.ISO_8859_1), uid);
        } catch (IOException e) {
            log.warn("Could not read {}", gamePrefs, e);
            return false;
        }
    }

    /**
     * Startup check, when the setting allows it: replaces an installed copy that is older than the bundled mod.
     * A mod that is not installed stays uninstalled, and whether it is enabled is left as the user set it.
     * Never throws.
     */
    public void updateModIfOutdated() {
        if (!localPreferences.getTabSettings().isAutoUpdateReplayPauseModCheckBox()) {
            return;
        }
        try {
            ModStatus status = describeMod();
            if (status.state() != ModState.OUTDATED) {
                return;
            }
            if (isGameRunning()) {
                log.info("Replay Pause Points mod v{} is outdated (bundled v{}), not updated: Forged Alliance is running",
                        status.installedVersion(), status.bundledVersion());
                return;
            }
            installMod(resolveModsDirectory(), resolveGamePrefs());
        } catch (IOException | RuntimeException e) {
            log.warn("Could not update the Replay Pause Points mod", e);
        }
    }

    /** Installs the files, then enables the mod; a failed enable is thrown after the files are in place. */
    public ModStatus installMod() throws IOException {
        Path gamePrefs = resolveGamePrefs();
        installMod(resolveModsDirectory(), gamePrefs);
        enableMod(gamePrefs);
        return describeMod();
    }

    /**
     * Copies the bundled mod into {@code modsDirectory}, replacing an older copy of the same mod. A folder
     * of the same name that holds a different mod is left alone.
     */
    ModStatus installMod(Path modsDirectory, Path gamePrefs) throws IOException {
        ModStatus before = describeMod(modsDirectory, gamePrefs);
        if (before.state() == ModState.FOREIGN_FOLDER) {
            throw new IOException(before.modFolder() + " holds a different mod; not overwriting it");
        }
        Files.createDirectories(modsDirectory);
        Path staging = Files.createTempDirectory(modsDirectory, "." + MOD_FOLDER_NAME + "-install-");
        try {
            for (String file : MOD_FILES) {
                Path target = staging.resolve(file);
                Files.createDirectories(target.getParent());
                try (InputStream in = openBundledFile(file)) {
                    Files.copy(in, target);
                }
            }
            Path modFolder = before.modFolder();
            if (Files.exists(modFolder)) {
                deleteRecursively(modFolder);
            }
            Files.move(staging, modFolder);
        } finally {
            if (Files.exists(staging)) {
                deleteRecursively(staging);
            }
        }
        ModStatus after = describeMod(modsDirectory, gamePrefs);
        log.info("Installed Replay Pause Points mod v{} into {}{}", after.installedVersion(), after.modFolder(),
                before.installedVersion() == null ? "" : " (was v" + before.installedVersion() + ")");
        return after;
    }

    static String renderCue(String replayId, int pauseAtSeconds, String label) {
        return renderCue(replayId, new PausePoint(pauseAtSeconds, label), false, MIN_EVENT_LEAD_IN_SECONDS, List.of(), null, null, null);
    }

    static String renderCue(String replayId, PausePoint pausePoint, boolean fastForward, int eventLeadIn,
                            List<TimelineEvent> events, String focusPlayer, String reporterName, String offenderName) {
        StringBuilder cue = new StringBuilder("ReplayPausePoints = {\n")
                .append("    replayId = ").append(luaString(replayId)).append(",\n");
        if (focusPlayer != null) {
            // player names are at most a few dozen characters; never cut one short, or it would not match
            cue.append("    focusPlayer = ").append(luaString(focusPlayer, 100)).append(",\n");
        }
        if (reporterName != null) {
            cue.append("    reporter = ").append(luaString(reporterName, 100)).append(",\n");
        }
        if (offenderName != null) {
            cue.append("    offender = ").append(luaString(offenderName, 100)).append(",\n");
        }
        cue
                .append("    fastForward = ").append(fastForward).append(",\n")
                .append("    eventLeadIn = ").append(eventLeadIn).append(",\n")
                .append("    points = {\n");
        if (pausePoint != null) {
            cue.append("        { at = ").append(pausePoint.seconds())
                    .append(", label = ").append(luaString(pausePoint.label())).append(" },\n");
        }
        cue.append("    },\n").append("    events = {\n");
        for (TimelineEvent event : events) {
            cue.append("        { at = ").append(Math.max(0, event.seconds()))
                    .append(", source = ").append(luaString(event.source(), MAX_SOURCE_LENGTH))
                    .append(", text = ").append(luaString(event.text(), MAX_EVENT_TEXT_LENGTH))
                    .append(", color = ").append(luaString(colorOf(event.role())))
                    .append(", role = ").append(luaString(nameOf(event.role(), Role.OTHER)))
                    .append(", kind = ").append(luaString(nameOf(event.kind(), Kind.OTHER)))
                    .append(" },\n");
        }
        return cue.append("    },\n").append("}\n").toString();
    }

    private static String nameOf(Enum<?> value, Enum<?> fallback) {
        return (value == null ? fallback : value).name().toLowerCase(java.util.Locale.ROOT);
    }

    /** ARGB text colours as the game expects them; past events are greyed out by the mod. */
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    static String colorOf(Role role) {
        if (role == null) {
            return "ffffffff";
        }
        return switch (role) {
            case OFFENDER -> "ffff6b6b";
            case REPORTER -> "ff6bb8ff";
            case SYSTEM -> "ffb4b4b4";
            case OTHER -> "ffffffff";
        };
    }

    static String luaString(String value) {
        return luaString(value, MAX_LABEL_LENGTH);
    }

    static String luaString(String value, int maxLength) {
        String clean = value == null ? "" : value.replaceAll("\\p{Cntrl}", " ").strip();
        if (clean.length() > maxLength) {
            clean = clean.substring(0, maxLength);
        }
        return "\"" + clean.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    int leadInSeconds() {
        String raw = localPreferences.getTabSettings().getReplayPauseLeadInSecondsTextField();
        try {
            int value = Integer.parseInt(raw == null ? "0" : raw.trim());
            return Math.clamp(value, 0, MAX_LEAD_IN_SECONDS);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static Path resolveLocalAppData() {
        String localAppData = System.getenv("LOCALAPPDATA");
        return localAppData != null && !localAppData.isBlank()
                ? Path.of(localAppData)
                : Path.of(System.getProperty("user.home"), "AppData", "Local");
    }

    private static void writeAtomically(Path target, String content) throws IOException {
        writeAtomically(target, content, StandardCharsets.UTF_8);
    }

    private static void writeAtomically(Path target, String content, java.nio.charset.Charset charset) throws IOException {
        Files.createDirectories(target.getParent());
        Path temp = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".tmp");
        try {
            Files.writeString(temp, content, charset);
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static InputStream openBundledFile(String file) throws IOException {
        InputStream in = ReplayPausePointService.class.getResourceAsStream(MOD_RESOURCE_ROOT + file);
        if (in == null) {
            throw new IOException("Bundled mod file missing: " + file);
        }
        return in;
    }

    private static String readBundledFile(String file) {
        try (InputStream in = openBundledFile(file)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static OptionalInt parseVersion(String modInfo) {
        Matcher matcher = MOD_VERSION.matcher(modInfo);
        return matcher.find() ? OptionalInt.of(Integer.parseInt(matcher.group(1))) : OptionalInt.empty();
    }

    private static String parseUid(String modInfo) {
        Matcher matcher = MOD_UID.matcher(modInfo);
        return matcher.find() ? matcher.group(1) : "";
    }

    private static void deleteRecursively(Path root) throws IOException {
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }
}
