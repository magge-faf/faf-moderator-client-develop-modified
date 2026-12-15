package com.faforever.moderatorclient.ui.moderation_reports;

import com.faforever.moderatorclient.ui.domain.PlayerFX;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReplayPlayerNameTest {

    private static Map<String, Object> army(Object ownerId, String name) {
        Map<String, Object> army = new HashMap<>();
        if (ownerId != null) {
            army.put("OwnerID", ownerId);
        }
        army.put("PlayerName", name);
        return army;
    }

    private static PlayerFX player(String id, String login) {
        PlayerFX player = new PlayerFX();
        player.setId(id);
        player.setLogin(login);
        return player;
    }

    @Test
    void mapsUserIdsToTheNameUsedInTheGame() {
        Map<String, String> names = ModerationReportController.replayNamesByOwnerId(Map.of(
                0, army("388437", "OldName"),
                1, army(357673.0, "Noblebang"),
                2, army(null, "civilian")));

        assertEquals(Map.of("388437", "OldName", "357673", "Noblebang"), names);
    }

    @Test
    void usesTheReplayNameForARenamedPlayerAndTheCurrentNameOtherwise() {
        Map<String, String> names = Map.of("388437", "OldName");

        assertEquals("OldName", ModerationReportController.replayNameOf(player("388437", "NewName"), names, "NewName"));
        assertEquals("Someone", ModerationReportController.replayNameOf(player("1", "Someone"), names, "Someone"));
        assertEquals("", ModerationReportController.replayNameOf(null, names, ""));
    }
}
