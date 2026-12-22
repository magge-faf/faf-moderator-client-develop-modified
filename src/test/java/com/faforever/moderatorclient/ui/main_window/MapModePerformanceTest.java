package com.faforever.moderatorclient.ui.main_window;

import com.faforever.moderatorclient.ui.main_window.GameHistoryPatterns.Participant;
import com.faforever.moderatorclient.ui.main_window.GameHistoryPatterns.Rating;
import com.faforever.moderatorclient.ui.main_window.MapModePerformance.Bound;
import com.faforever.moderatorclient.ui.main_window.MapModePerformance.ContextGame;
import com.faforever.moderatorclient.ui.main_window.MapModePerformance.SkillGame;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapModePerformanceTest {
    private static final String BOARD = "global";

    private static Participant player(String id, int team, double mean) {
        return new Participant("1", id, id, team, null, null, null, Map.of(BOARD, new Rating(mean, 80)));
    }

    private static SkillGame duel(boolean won, double enemyMean, double ownMean) {
        return MapModePerformance.skillGame(won, List.of(player("me", 2, ownMean), player("foe", 3, enemyMean)), "me", BOARD)
                .orElseThrow();
    }

    /** {@code wins} of {@code count} games against 1500-rated opponents, wins and losses mixed. */
    private static List<ContextGame<String>> games(String prefix, String context, int wins, int count, int change) {
        List<ContextGame<String>> games = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            games.add(new ContextGame<>(prefix + i, context, change, duel(i < wins, 1500, 1500)));
        }
        return games;
    }

    @Test
    void evenResultsMeanTheOpponentsSkillWhateverTheOwnRating() {
        for (double ownMean : new double[]{500, 1500, 3000}) {
            List<SkillGame> games = new ArrayList<>();
            for (int i = 0; i < 40; i++) games.add(duel(i % 2 == 0, 1500, ownMean));

            var performance = MapModePerformance.performance(games);

            assertEquals(1500, performance.skill(), 1);
            assertTrue(performance.comparable());
        }
    }

    @Test
    void recoversTheTrueSkillInSimulatedTeamGames() {
        Random random = new Random(7);
        double trueSkill = 1900;
        List<SkillGame> games = new ArrayList<>();
        for (int i = 0; i < 2000; i++) {
            List<Participant> players = new ArrayList<>(List.of(player("me", 2, 3000)));
            for (int p = 0; p < 3; p++) players.add(player("a" + p, 2, 1600 + random.nextInt(600)));
            for (int p = 0; p < 4; p++) players.add(player("e" + p, 3, 1600 + random.nextInt(600)));
            SkillGame odds = MapModePerformance.skillGame(true, players, "me", BOARD).orElseThrow();
            games.add(MapModePerformance.skillGame(random.nextDouble() < odds.winChance(trueSkill), players, "me", BOARD)
                    .orElseThrow());
        }

        var performance = MapModePerformance.performance(games);

        assertEquals(trueSkill, performance.skill(), performance.error());
        assertTrue(performance.error() < 50, "error " + performance.error());
    }

    @Test
    void onlyWinsOrOnlyLossesGiveABound() {
        List<SkillGame> wins = new ArrayList<>();
        List<SkillGame> losses = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            wins.add(duel(true, 1500, 1500));
            losses.add(duel(false, 1500, 1500));
        }

        var best = MapModePerformance.performance(wins);
        var worst = MapModePerformance.performance(losses);

        assertEquals(Bound.AT_LEAST, best.bound());
        assertEquals(Bound.AT_MOST, worst.bound());
        assertTrue(best.skill() > 1500);
        assertEquals(best.skill() - 1500, 1500 - worst.skill(), 1);
        assertFalse(MapModePerformance.performance(wins.subList(0, 9)).usable());
    }

    @Test
    void usesOnlyTheRatingsOfTheChosenLeaderboard() {
        Participant foe = new Participant("1", "foe", "foe", 3, 2500.0, 80.0, null,
                Map.of("ladder_1v1", new Rating(2500, 80), BOARD, new Rating(1500, 80)));
        var players = List.of(player("me", 2, 1500), foe);

        assertEquals(0.5, MapModePerformance.skillGame(true, players, "me", BOARD).orElseThrow().expected(), 1e-6);
        assertTrue(MapModePerformance.skillGame(true, players, "me", "ladder_1v1").isEmpty());
    }

    @Test
    void acceptsTwoSidesOnly() {
        assertTrue(MapModePerformance.skillGame(true, List.of(player("me", 1, 1500), player("b", 1, 1500)), "me", BOARD).isPresent());
        var ffa = List.of(player("me", 1, 1500), player("b", 1, 1500), player("c", 1, 1500));
        assertTrue(MapModePerformance.skillGame(true, ffa, "me", BOARD).isEmpty());
        assertEquals(MapModePerformance.OTHER_MODE, MapModePerformance.teamSizes(ffa, "me"));
        assertEquals("1v2", MapModePerformance.teamSizes(
                List.of(player("me", 2, 1500), player("b", 3, 1500), player("c", 3, 1500)), "me"));
        assertTrue(MapModePerformance.skillGame(null, List.of(player("me", 2, 1500), player("b", 3, 1500)), "me", BOARD).isEmpty());
    }

    @Test
    void splitsTheRatingChangeByFamiliarity() {
        List<ContextGame<String>> history = new ArrayList<>(games("old", "Setons", 40, 60, 0));
        history.addAll(games("p-known", "Setons", 5, 20, -10));
        history.addAll(games("p-new", "Dual Gap", 6, 20, -30));
        history.addAll(games("later", "Dual Gap", 10, 20, 5));

        var rows = MapModePerformance.contextRows(history, item -> item.startsWith("p-"), item -> item.startsWith("old"));

        assertEquals(List.of("Dual Gap", "Setons"), rows.stream().map(r -> r.context()).toList());
        var fresh = rows.get(0);
        assertEquals(-600, fresh.periodRatingChange());
        assertEquals(0, fresh.gamesBefore());
        assertFalse(fresh.familiar());
        assertEquals(40, fresh.games().size());
        assertTrue(rows.get(1).familiar());
        // Only Setons was played before and during the period
        var change = MapModePerformance.changeOnSameContexts(rows).orElseThrow();
        assertEquals(1, change.contexts());
        assertTrue(change.value() < 0);
        assertTrue(change.clear());
    }

    @Test
    void anEmptyPeriodHasNoBeforeSplit() {
        var rows = MapModePerformance.contextRows(games("g", "Setons", 10, 30, 0), item -> false, item -> false);

        assertEquals(0, rows.getFirst().gamesBefore());
        assertTrue(MapModePerformance.changeOnSameContexts(rows).isEmpty());
    }

    @Test
    void gamesInsideThePeriodSpanButNotPartOfItAreNotBefore() {
        List<ContextGame<String>> history = new ArrayList<>(games("old", "Setons", 10, 20, 0));
        history.addAll(games("between", "Setons", 5, 10, 0));
        history.addAll(games("p-", "Setons", 5, 10, -10));

        var row = MapModePerformance.contextRows(history, item -> item.startsWith("p-"), item -> item.startsWith("old"))
                .getFirst();

        assertEquals(20, row.gamesBefore());
        assertEquals(10, row.gamesDuring());
        assertEquals(40, row.games().size());
    }

    @Test
    void aSkillOutsideTheSearchedRangeIsNotReported() {
        List<SkillGame> wins = new ArrayList<>();
        List<SkillGame> mixed = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            wins.add(duel(true, -9000, 1500));
            mixed.add(duel(i % 2 == 0, -9000, 1500));
        }

        for (var games : List.of(wins, mixed)) {
            var performance = MapModePerformance.performance(games);
            assertEquals(Bound.UNAVAILABLE, performance.bound());
            assertFalse(performance.comparable());
        }
    }

    @Test
    void theDisplayScaleIgnoresTheOwnDeviation() {
        Participant uncertain = new Participant("1", "me", "me", 2, null, null, null, Map.of(BOARD, new Rating(1500, 300)));

        var game = MapModePerformance.skillGame(true, List.of(uncertain, player("foe", 3, 1500)), "me", BOARD).orElseThrow();

        assertEquals(80, game.othersDeviation(), 1e-9);
        assertEquals(duel(true, 1500, 1500).spread(), game.spread(), 1e-9);
    }

    @Test
    void comparesResultsWithAndWithoutAFrequentCoPlayer() {
        List<SkillGame> games = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            boolean withFriend = i < 20;
            boolean won = withFriend ? i % 10 != 0 : i % 4 == 0;
            games.add(MapModePerformance.skillGame(won, List.of(player("me", 2, 1500),
                    player(withFriend ? "friend" : "random" + i, 2, 1500), player("x" + i, 3, 1500), player("y" + i, 3, 1500)),
                    "me", BOARD).orElseThrow());
        }

        var splits = MapModePerformance.coPlayerSplits(games, 4, 10);

        assertEquals(List.of("friend"), splits.stream().map(s -> s.playerId()).toList());
        var split = splits.getFirst();
        assertEquals(20, split.asAlly().games());
        assertEquals(0, split.asOpponent().games());
        assertEquals(20, split.without().games());
        assertTrue(split.asAlly().skill() > split.without().skill() + 500);
    }

    @Test
    void generatedAndMissingMapsShareOneGroup() {
        assertEquals(MapModePerformance.UNKNOWN_MAP, MapModePerformance.mapGroup(null));
        assertEquals(MapModePerformance.UNKNOWN_MAP, MapModePerformance.mapGroup("neroxis_map_generator_1.8.5_abc"));
        assertEquals("Setons Clutch", MapModePerformance.mapGroup("Setons Clutch "));
    }
}
