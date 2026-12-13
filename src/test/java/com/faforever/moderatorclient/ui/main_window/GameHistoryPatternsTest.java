package com.faforever.moderatorclient.ui.main_window;

import com.faforever.moderatorclient.ui.main_window.GameHistoryPatterns.Participant;
import com.faforever.moderatorclient.ui.main_window.GameHistoryPatterns.RatingPoint;
import com.faforever.moderatorclient.ui.main_window.GameHistoryPatterns.TargetGame;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameHistoryPatternsTest {
    private static final OffsetDateTime T0 = OffsetDateTime.of(2026, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);

    /** Ratings after each game; game i starts at the previous game's end (or 1500). */
    private static List<RatingPoint<String>> series(int dayStep, int... afterRatings) {
        List<RatingPoint<String>> points = new ArrayList<>();
        int before = 1500;
        for (int i = 0; i < afterRatings.length; i++) {
            points.add(new RatingPoint<>("g" + i, before, afterRatings[i], T0.plusDays((long) i * dayStep)));
            before = afterRatings[i];
        }
        return points;
    }

    @Test
    void findsBiggestDropWithinGameWindow() {
        // peak 1800 after g2, down to 1550 after g5
        var points = series(1, 1600, 1700, 1800, 1700, 1600, 1550, 1650);

        var swing = GameHistoryPatterns.biggestSwing(points, true, 3, null).orElseThrow();

        assertEquals(-250, swing.change());
        assertEquals(List.of("g3", "g4", "g5"), swing.points().stream().map(RatingPoint::item).toList());
        assertEquals(1800, swing.startRating());
        assertEquals(1550, swing.endRating());
    }

    @Test
    void windowInDaysLimitsTheSwing() {
        var points = series(10, 1600, 1500, 1400, 1300);

        var swing = GameHistoryPatterns.biggestSwing(points, true, Integer.MAX_VALUE, Duration.ofDays(10)).orElseThrow();

        assertEquals(2, swing.points().size());
        assertEquals(-200, swing.change());
    }

    @Test
    void findsBiggestRise() {
        var points = series(1, 1400, 1450, 1700, 1650);

        var swing = GameHistoryPatterns.biggestSwing(points, false, 10, null).orElseThrow();

        // starts at the 1400 low after g0, ends at the 1700 peak after g2
        assertEquals(List.of("g1", "g2"), swing.points().stream().map(RatingPoint::item).toList());
        assertEquals(300, swing.change());
    }

    @Test
    void noDropWhenRatingOnlyRises() {
        assertTrue(GameHistoryPatterns.biggestSwing(series(1, 1510, 1520), true, 10, null).isEmpty());
    }

    @Test
    void findsSeparateDropEpisodesWithRebound() {
        // drop 1: 1700 -> 1450 (g2..g4), climb back to 1650; small dip; drop 2: 1650 -> 1400 (g8..g9), nothing after
        var points = series(1, 1600, 1700, 1600, 1500, 1450, 1550, 1650, 1620, 1500, 1400);

        var episodes = GameHistoryPatterns.dropEpisodes(points, 150, 5, null);

        assertEquals(2, episodes.size());
        var first = episodes.get(0);
        assertEquals(List.of("g2", "g3", "g4"), first.swing().points().stream().map(RatingPoint::item).toList());
        assertEquals(-250, first.swing().change());
        assertEquals(200, first.rebound());
        var second = episodes.get(1);
        assertEquals(List.of("g7", "g8", "g9"), second.swing().points().stream().map(RatingPoint::item).toList());
        assertEquals(-250, second.swing().change());
        assertEquals(null, second.rebound());
    }

    @Test
    void sortsFormattedNumbersByValue() {
        List<String> ratingChanges = new ArrayList<>(List.of("+12", "-250", "", "+3", "-9", "+120"));
        ratingChanges.sort(GameHistoryPatterns.NUMERIC_TEXT_ORDER);
        assertEquals(List.of("-250", "-9", "+3", "+12", "+120", ""), ratingChanges);

        List<String> durations = new ArrayList<>(List.of("12:00", "9:05", "0:45"));
        durations.sort(GameHistoryPatterns.NUMERIC_TEXT_ORDER);
        assertEquals(List.of("0:45", "9:05", "12:00"), durations);

        List<String> mixed = new ArrayList<>(List.of("40%", "5%", "3-15", "1812 → 1527"));
        mixed.sort(GameHistoryPatterns.NUMERIC_TEXT_ORDER);
        assertEquals(List.of("3-15", "5%", "40%", "1812 → 1527"), mixed);
    }

    @Test
    void parsesGameIdsFromReportText() {
        assertEquals(List.of("27741211", "27775170", "27775261"),
                GameHistoryPatterns.parseGameIds("#27741211 #27775170, 27775261 and #27741211 again, 1v1 4v4"));
        assertTrue(GameHistoryPatterns.parseGameIds(null).isEmpty());
    }

    @Test
    void ignoresDropsBelowThreshold() {
        assertTrue(GameHistoryPatterns.dropEpisodes(series(1, 1450, 1420, 1400), 150, 10, null).isEmpty());
    }

    @Test
    void countsCoPlayersAsAllyAndOpponentWithResults() {
        List<TargetGame<String>> games = List.of(
                new TargetGame<>("a", "1", 2, false),
                new TargetGame<>("b", "2", 2, false),
                new TargetGame<>("c", "3", 3, true),
                new TargetGame<>("d", "4", 1, true));
        List<Participant> participants = List.of(
                new Participant("1", "me", "Me", 2),
                new Participant("1", "friend", "Friend", 3),
                new Participant("2", "friend", "Friend", 3),
                new Participant("3", "friend", "Friend", 3),
                new Participant("4", "friend", "Friend", 1),
                new Participant("4", "friend", "Friend", 1),
                new Participant("2", "other", "Other", 2),
                new Participant("99", "stranger", "Stranger", 2));

        var coPlayers = GameHistoryPatterns.coPlayers(games, participants, "me");

        assertEquals(List.of("friend", "other"), coPlayers.stream().map(c -> c.playerId).toList());
        var friend = coPlayers.getFirst();
        assertEquals(List.of("a", "b", "c", "d"), friend.games);
        assertEquals(1, friend.asAlly);
        assertEquals(1, friend.winsWithAlly);
        // team 1 is FFA / no team, so game 4 counts as opponent
        assertEquals(3, friend.asOpponent);
        assertEquals(1, friend.winsAgainst);
        assertEquals(2, friend.lossesAgainst);
        assertEquals(1, coPlayers.get(1).asAlly);
        assertEquals(1, coPlayers.get(1).lossesWithAlly);
    }

    @Test
    void sumsTheRatingGainOfOpponentsOnly() {
        List<TargetGame<String>> games = List.of(new TargetGame<>("a", "1", 2, false), new TargetGame<>("b", "2", 2, false));
        List<Participant> participants = List.of(
                new Participant("1", "rival", "Rival", 3, 1500.0, 100.0, 12),
                new Participant("2", "rival", "Rival", 3, 1510.0, 100.0, 9),
                new Participant("1", "mate", "Mate", 2, 1500.0, 100.0, -11),
                new Participant("2", null, null, 3, null, null, null));

        var coPlayers = GameHistoryPatterns.coPlayers(games, participants, "me");

        assertEquals(List.of("rival", "mate"), coPlayers.stream().map(c -> c.playerId).toList());
        assertEquals(21, coPlayers.getFirst().gainAsOpponent);
        assertEquals(0, coPlayers.get(1).gainAsOpponent);
    }

    @Test
    void binomialTailMatchesClosedForms() {
        assertEquals(Math.pow(0.5, 32), GameHistoryPatterns.binomialAtMost(32, 0, 0.5), 1e-20);
        assertEquals(1.0, GameHistoryPatterns.binomialAtMost(10, 10, 0.3), 1e-12);
        // P(X <= 1), n = 3, p = 0.5: (1 + 3) / 8
        assertEquals(0.5, GameHistoryPatterns.binomialAtMost(3, 1, 0.5), 1e-12);
        assertEquals(0.0, GameHistoryPatterns.binomialAtMost(5, -1, 0.5));
    }

    @Test
    void poissonBinomialTailEqualsBinomialForEqualChances() {
        List<Double> chances = java.util.Collections.nCopies(20, 0.55);
        for (int k = 0; k <= 20; k++) {
            assertEquals(GameHistoryPatterns.binomialAtMost(20, k, 0.55), GameHistoryPatterns.atMostWins(chances, k), 1e-12);
        }
        // Two games at 0.9 and 0.2: no win = 0.1 * 0.8
        assertEquals(0.08, GameHistoryPatterns.atMostWins(List.of(0.9, 0.2), 0), 1e-12);
    }

    @Test
    void teamOddsFavourTheStrongerTeamAndSkipOtherGames() {
        List<Participant> game = List.of(
                new Participant("1", "a", "A", 2, 1800.0, 80.0, null),
                new Participant("1", "b", "B", 2, 1700.0, 80.0, null),
                new Participant("1", "c", "C", 3, 1500.0, 80.0, null),
                new Participant("1", "d", "D", 3, 1400.0, 80.0, null));

        var odds = GameHistoryPatterns.teamOdds(game, 2).orElseThrow();
        // 600 mean difference over sqrt(4 * 250^2 + 4 * 80^2) = 525 spread
        assertEquals(GameHistoryPatterns.normalCdf(600 / Math.sqrt(4 * 250.0 * 250 + 4 * 80.0 * 80)), odds.winProbability(), 1e-12);
        assertTrue(odds.winProbability() > 0.85);
        assertEquals(1510, odds.ownAverage(), 1e-9);
        assertEquals(1210, odds.enemyAverage(), 1e-9);
        assertEquals(1 - odds.winProbability(), GameHistoryPatterns.teamOdds(game, 3).orElseThrow().winProbability(), 1e-6);

        List<Participant> threeTeams = new ArrayList<>(game);
        threeTeams.add(new Participant("1", "e", "E", 4, 1500.0, 80.0, null));
        assertTrue(GameHistoryPatterns.teamOdds(threeTeams, 2).isEmpty());
        List<Participant> unratedAi = new ArrayList<>(game);
        unratedAi.add(new Participant("1", null, null, 3, null, null, null));
        assertTrue(GameHistoryPatterns.teamOdds(unratedAi, 2).isEmpty());
        assertTrue(GameHistoryPatterns.teamOdds(game, GameHistoryPatterns.NO_TEAM).isEmpty());
    }

    @Test
    void linearSwingSearchMatchesThePairwiseScan() {
        java.util.Random random = new java.util.Random(221);
        for (int run = 0; run < 2_000; run++) {
            int size = random.nextInt(40);
            List<RatingPoint<String>> points = new ArrayList<>();
            OffsetDateTime time = T0;
            for (int i = 0; i < size; i++) {
                // Coarse ratings and repeated timestamps exercise the tie and inclusive-boundary rules
                time = time.plusHours(random.nextInt(3) * 12L);
                points.add(new RatingPoint<>("g" + i, 1500 + 50 * random.nextInt(5), 1500 + 50 * random.nextInt(5), time));
            }
            int maxGames = random.nextBoolean() ? Integer.MAX_VALUE : 1 + random.nextInt(8);
            Duration maxSpan = random.nextBoolean() ? null : Duration.ofHours(12L * random.nextInt(5));
            for (boolean drop : new boolean[]{true, false}) {
                assertEquals(pairwiseSwing(points, drop, maxGames, maxSpan),
                        GameHistoryPatterns.biggestSwing(points, drop, maxGames, maxSpan).map(s -> s.points()),
                        "run " + run + " drop=" + drop);
            }
        }
    }

    /** The original all-pairs scan, as the reference for start/end choice and tie order. */
    private static java.util.Optional<List<RatingPoint<String>>> pairwiseSwing(List<RatingPoint<String>> points,
                                                                               boolean drop, int maxGames, Duration maxSpan) {
        int bestStart = -1, bestEnd = -1, bestChange = 0;
        for (int i = 0; i < points.size(); i++) {
            for (int j = i; j < points.size() && j - i < maxGames; j++) {
                if (maxSpan != null && Duration.between(points.get(i).time(), points.get(j).time()).compareTo(maxSpan) > 0) {
                    break;
                }
                int change = points.get(j).after() - points.get(i).before();
                if (drop ? change < bestChange : change > bestChange) {
                    bestChange = change;
                    bestStart = i;
                    bestEnd = j;
                }
            }
        }
        return bestStart < 0 ? java.util.Optional.empty()
                : java.util.Optional.of(List.copyOf(points.subList(bestStart, bestEnd + 1)));
    }
}
