package com.faforever.moderatorclient.replay;

import com.faforever.moderatorclient.config.local.LocalPreferences;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReplayPausePointServiceTest {

    private final LocalPreferences localPreferences = new LocalPreferences();
    private final ReplayPausePointService service = new ReplayPausePointService(localPreferences);

    @Test
    void cueNamesTheReplayAndThePausePoint() {
        String cue = ReplayPausePointService.renderCue("28248297", 1080, "18:00");
        assertTrue(cue.startsWith("ReplayPausePoints = {"));
        assertTrue(cue.contains("replayId = \"28248297\","));
        assertTrue(cue.contains("{ at = 1080, label = \"18:00\" },"));
    }

    @Test
    void cueCarriesEventsSettingsAndRoleColours() {
        String cue = ReplayPausePointService.renderCue("1", null, true, 7, java.util.List.of(
                new ReplayPausePointService.TimelineEvent(65, "Offender", "Self-destructed 12 units",
                        ReplayPausePointService.Role.OFFENDER),
                new ReplayPausePointService.TimelineEvent(-3, null, "x".repeat(200), null)), "OldName_[TAG]", "Reporter_1", null);

        assertTrue(cue.contains("focusPlayer = \"OldName_[TAG]\","));
        assertFalse(ReplayPausePointService.renderCue("1", 10, "x").contains("focusPlayer"));
        assertTrue(cue.contains("reporter = \"Reporter_1\","));
        assertFalse(cue.contains("offender ="), "no offender line without a name");
        assertTrue(cue.contains("fastForward = true,"));
        assertTrue(cue.contains("eventLeadIn = 7,"));
        assertTrue(cue.contains("    points = {\n    },"), "no pause point without a timecode");
        assertTrue(cue.contains("{ at = 65, source = \"Offender\", text = \"Self-destructed 12 units\", color = \"ffff6b6b\", role = \"offender\", kind = \"selfdestruct\" },"));
        assertTrue(cue.contains("{ at = 0, source = \"\", text = \"" + "x".repeat(90) + "\", color = \"ffffffff\", role = \"other\", kind = \"other\" },"));
    }

    @Test
    void classifiesModeratorEventsByTheParsersWording() {
        assertEquals(ReplayPausePointService.Kind.PING, ReplayPausePointService.classify("Created a ping of type 'Attack' at (1, 2)"));
        assertEquals(ReplayPausePointService.Kind.MARKER, ReplayPausePointService.classify("Created a marker with the text 'gg'"));
        assertEquals(ReplayPausePointService.Kind.SELFDESTRUCT, ReplayPausePointService.classify("Self-destructed 12 units"));
        assertEquals(ReplayPausePointService.Kind.FOCUS, ReplayPausePointService.classify("focus army from 1 (a) to 2 (b)"));
        assertEquals(ReplayPausePointService.Kind.SYSTEM, ReplayPausePointService.classify("Callback with command 'GameEnded' and data {}"));
        assertEquals(ReplayPausePointService.Kind.OTHER, ReplayPausePointService.classify("something else"));
        assertEquals(ReplayPausePointService.Kind.OTHER, ReplayPausePointService.classify(null));
    }

    @Test
    void labelCannotBreakOutOfTheLuaString() {
        assertEquals("\"a\\\" .. os.exit() .. \\\"\"", ReplayPausePointService.luaString("a\" .. os.exit() .. \""));
        assertEquals("\"back\\\\slash new line\"", ReplayPausePointService.luaString("back\\slash\nnew line"));
        assertEquals(42, ReplayPausePointService.luaString("x".repeat(100)).length());
    }

    @Test
    void leadInIsClampedAndIgnoresGarbage() {
        localPreferences.getTabSettings().setReplayPauseLeadInSecondsTextField("15");
        assertEquals(15, service.leadInSeconds());
        localPreferences.getTabSettings().setReplayPauseLeadInSecondsTextField("-5");
        assertEquals(0, service.leadInSeconds());
        localPreferences.getTabSettings().setReplayPauseLeadInSecondsTextField("99999");
        assertEquals(ReplayPausePointService.MAX_LEAD_IN_SECONDS, service.leadInSeconds());
        localPreferences.getTabSettings().setReplayPauseLeadInSecondsTextField("abc");
        assertEquals(0, service.leadInSeconds());
    }

    @Test
    void installsUpdatesAndReportsTheBundledMod(@TempDir Path mods) throws IOException {
        assertEquals(ReplayPausePointService.ModState.NOT_INSTALLED, service.describeMod(mods, mods.resolve("Game.prefs")).state());

        ReplayPausePointService.ModStatus installed = service.installMod(mods, mods.resolve("Game.prefs"));
        assertEquals(ReplayPausePointService.ModState.CURRENT, installed.state());
        for (String file : ReplayPausePointService.MOD_FILES) {
            assertTrue(Files.isRegularFile(installed.modFolder().resolve(file)), file);
        }

        Path modInfo = installed.modFolder().resolve("mod_info.lua");
        Files.writeString(modInfo, Files.readString(modInfo).replaceFirst("version = \\d+", "version = 0"));
        Files.writeString(installed.modFolder().resolve("leftover.txt"), "old");
        assertEquals(ReplayPausePointService.ModState.OUTDATED, service.describeMod(mods, mods.resolve("Game.prefs")).state());

        assertEquals(ReplayPausePointService.ModState.CURRENT, service.installMod(mods, mods.resolve("Game.prefs")).state());
        assertFalse(Files.exists(installed.modFolder().resolve("leftover.txt")));
        try (var entries = Files.list(mods)) {
            assertEquals(1, entries.count(), "no staging folder may be left behind");
        }
    }

    @Test
    void leavesAForeignModOfTheSameFolderNameAlone(@TempDir Path mods) throws IOException {
        Path folder = mods.resolve(ReplayPausePointService.MOD_FOLDER_NAME);
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("mod_info.lua"), "uid = \"someone-else\"\nversion = 9\n", StandardCharsets.UTF_8);

        assertEquals(ReplayPausePointService.ModState.FOREIGN_FOLDER, service.describeMod(mods, mods.resolve("Game.prefs")).state());
        assertThrows(IOException.class, () -> service.installMod(mods, mods.resolve("Game.prefs")));
        assertEquals("uid = \"someone-else\"\nversion = 9\n", Files.readString(folder.resolve("mod_info.lua")));
    }

    private static final String UID = "09204b67-38c1-4731-b5b5-5af0d60c4b35";

    @Test
    void enablesTheModInsideTheExistingActiveModsBlock() {
        String prefs = "profile = {\r\n}\r\nactive_mods = {\r\n    ['other'] = true,\r\n    ['last'] = true\r\n}\r\nUIModsOptions = {\r\n    x = true\r\n}\r\n";
        String updated = ReplayPausePointService.withModActive(prefs, UID);

        assertEquals("profile = {\r\n}\r\nactive_mods = {\r\n    ['" + UID + "'] = true,\r\n    ['other'] = true,\r\n    ['last'] = true\r\n}\r\nUIModsOptions = {\r\n    x = true\r\n}\r\n", updated);
        assertTrue(ReplayPausePointService.isModActive(updated, UID));
        assertEquals(updated, ReplayPausePointService.withModActive(updated, UID), "enabling twice must not add a second entry");
    }

    @Test
    void flipsADisabledEntryAndCreatesAMissingBlock() {
        String disabled = "active_mods = {\n    ['" + UID + "'] = false\n}\n";
        assertEquals("active_mods = {\n    ['" + UID + "'] = true\n}\n", ReplayPausePointService.withModActive(disabled, UID));

        String empty = "active_mods = {}\n";
        assertTrue(ReplayPausePointService.isModActive(ReplayPausePointService.withModActive(empty, UID), UID));

        String none = "profile = {\n}";
        assertEquals("profile = {\n}\nactive_mods = {\n    ['" + UID + "'] = true,\n}\n", ReplayPausePointService.withModActive(none, UID));
    }

    @Test
    void ignoresTheUidOutsideActiveMods() {
        String prefs = "UIModsOptions = {\n    ['" + UID + "'] = true\n}\nactive_mods = {\n    ['other'] = true\n}\n";
        assertFalse(ReplayPausePointService.isModActive(prefs, UID));
    }

    @Test
    void readsTheVaultFolderFromTheFafClientPrefs(@TempDir Path dir) throws IOException {
        Path prefs = dir.resolve("client.prefs");
        Files.writeString(prefs, "{ \"forgedAlliance\" : { \"vaultBaseDirectory\" : \"D:\\\\Vault\" } }");
        assertEquals(Path.of("D:\\Vault"), service.readVaultBaseDirectory(prefs).orElseThrow());

        Files.writeString(prefs, "not json");
        assertTrue(service.readVaultBaseDirectory(prefs).isEmpty());
        assertTrue(service.readVaultBaseDirectory(dir.resolve("missing.prefs")).isEmpty());
    }
}
