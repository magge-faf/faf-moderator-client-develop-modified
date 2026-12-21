package com.faforever.moderatorclient.ui.moderation_reports;

import com.faforever.moderatorclient.ui.domain.GamePlayerStatsFX;
import com.faforever.moderatorclient.ui.domain.PlayerFX;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReportGamePlayersTest {

    private static GamePlayerStatsFX gamePlayer(String id, String login, Integer team, boolean ai) {
        PlayerFX player = new PlayerFX();
        player.setId(id);
        player.setLogin(login);
        GamePlayerStatsFX gamePlayer = new GamePlayerStatsFX();
        gamePlayer.setPlayer(player);
        gamePlayer.setTeam(team == null ? null : team.byteValue());
        gamePlayer.setAi(ai);
        return gamePlayer;
    }

    @Test
    void listsUnreportedPlayersByTeamThenName() {
        List<GamePlayerStatsFX> gamePlayers = List.of(
                gamePlayer("1", "robinator", 3, false),
                gamePlayer("2", "Replycator", 3, false),
                gamePlayer("3", "Kaynaa", 3, false),
                gamePlayer("4", "Neogun", 2, false),
                gamePlayer("5", "figga", 2, false),
                gamePlayer("6", "AI: Sorian", 2, true),
                gamePlayer("7", "NoTeam", null, false),
                gamePlayer("4", "Neogun", 2, false));

        List<String> logins = ModerationReportController.otherPlayersByTeam(gamePlayers, Set.of("1", "3")).stream()
                .map(PlayerFX::getLogin)
                .toList();

        assertEquals(List.of("figga", "Neogun", "Replycator", "NoTeam"), logins);
    }
}
