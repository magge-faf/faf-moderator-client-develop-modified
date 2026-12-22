package com.faforever.moderatorclient.ui.main_window;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Toolkit-free pattern checks for the game analysis dialog: rating swings inside a bounded window and
 * players that keep showing up in the same games.
 */
final class GameHistoryPatterns {
    /** FAF uses team 1 for "no team" (FFA); players on it are never allies. */
    static final int NO_TEAM = 1;

    private GameHistoryPatterns() {
    }

    private static final java.util.regex.Pattern LEADING_NUMBER =
            java.util.regex.Pattern.compile("^\\s*([+-]?\\d+(?:\\.\\d+)?)");
    private static final java.util.regex.Pattern MINUTES_SECONDS = java.util.regex.Pattern.compile("^\\s*(\\d+):(\\d{2})\\s*$");

    /**
     * Orders table text by its numeric value: "+12" after "-250", "9:05" before "12:00", "3-15" by its first number.
     * Blank or non-numeric cells sort after numeric ones.
     */
    static final Comparator<String> NUMERIC_TEXT_ORDER = Comparator.nullsLast(
            Comparator.comparing(GameHistoryPatterns::numericValue, Comparator.nullsLast(Comparator.naturalOrder())));

    private static final java.util.regex.Pattern GAME_ID = java.util.regex.Pattern.compile("\\d{5,}");

    /** Game ids from free text such as "#27741211 #27775170, 27775261", in order, without duplicates. */
    static List<String> parseGameIds(String text) {
        if (text == null) return List.of();
        java.util.LinkedHashSet<String> ids = new java.util.LinkedHashSet<>();
        java.util.regex.Matcher matcher = GAME_ID.matcher(text);
        while (matcher.find()) ids.add(matcher.group());
        return List.copyOf(ids);
    }

    static Double numericValue(String text) {
        if (text == null) return null;
        java.util.regex.Matcher time = MINUTES_SECONDS.matcher(text);
        if (time.matches()) {
            return Double.parseDouble(time.group(1)) * 60 + Double.parseDouble(time.group(2));
        }
        java.util.regex.Matcher number = LEADING_NUMBER.matcher(text);
        return number.find() ? Double.parseDouble(number.group(1)) : null;
    }

    record RatingPoint<T>(T item, int before, int after, OffsetDateTime time) {
    }

    record RatingSwing<T>(List<RatingPoint<T>> points) {
        int startRating() {
            return points.getFirst().before();
        }

        int endRating() {
            return points.getLast().after();
        }

        int change() {
            return endRating() - startRating();
        }
    }

    /**
     * Finds the largest drop (or rise) from the rating before game i to the rating after a later game j,
     * where games i..j stay within {@code maxGames} games and, if given, {@code maxSpan} of time.
     *
     * @param chronological oldest game first
     */
    static <T> Optional<RatingSwing<T>> biggestSwing(List<RatingPoint<T>> chronological, boolean drop,
                                                     int maxGames, Duration maxSpan) {
        // One pass over the end game j. The window's start candidates i sit in a deque ordered by index whose
        // "before" ratings never rise (drop) or never fall (rise), so its head is the earliest best start.
        if (maxGames < 1) {
            return Optional.empty();
        }
        int bestStart = -1;
        int bestEnd = -1;
        int bestChange = 0;
        int[] window = new int[chronological.size()];
        int head = 0;
        int tail = 0;
        int lo = 0;
        for (int j = 0; j < chronological.size(); j++) {
            int before = chronological.get(j).before();
            while (tail > head && (drop ? chronological.get(window[tail - 1]).before() < before
                    : chronological.get(window[tail - 1]).before() > before)) {
                tail--;
            }
            window[tail++] = j;
            RatingPoint<T> end = chronological.get(j);
            while (lo < j && (j - lo >= maxGames || exceedsSpan(chronological.get(lo), end, maxSpan))) {
                lo++;
            }
            while (window[head] < lo) {
                head++;
            }
            int i = window[head];
            int change = end.after() - chronological.get(i).before();
            // Ties keep the earliest start, as a scan over start games first would
            if (drop ? change < bestChange || (change == bestChange && change < 0 && i < bestStart)
                    : change > bestChange || (change == bestChange && change > 0 && i < bestStart)) {
                bestChange = change;
                bestStart = i;
                bestEnd = j;
            }
        }
        if (bestStart < 0) {
            return Optional.empty();
        }
        return Optional.of(new RatingSwing<>(List.copyOf(chronological.subList(bestStart, bestEnd + 1))));
    }

    private static boolean exceedsSpan(RatingPoint<?> start, RatingPoint<?> end, Duration maxSpan) {
        return maxSpan != null && start.time() != null && end.time() != null
                && Duration.between(start.time(), end.time()).compareTo(maxSpan) > 0;
    }

    /**
     * A large drop: the swing itself and how far the rating climbed back within the same window afterwards
     * ({@code rebound} is null when no later games exist). A fast rebound after a deep drop is typical for deranking.
     */
    record DropEpisode<T>(RatingSwing<T> swing, Integer rebound) {
    }

    /**
     * Finds every non-overlapping drop of at least {@code minDrop} points inside the window, biggest first
     * within each remaining stretch, returned oldest first.
     *
     * @param chronological oldest game first
     */
    static <T> List<DropEpisode<T>> dropEpisodes(List<RatingPoint<T>> chronological, int minDrop,
                                                 int maxGames, Duration maxSpan) {
        List<int[]> ranges = new ArrayList<>();
        collectDrops(chronological, 0, chronological.size(), minDrop, maxGames, maxSpan, ranges);
        ranges.sort(Comparator.comparingInt(r -> r[0]));
        List<DropEpisode<T>> episodes = new ArrayList<>();
        for (int[] range : ranges) {
            RatingSwing<T> swing = new RatingSwing<>(List.copyOf(chronological.subList(range[0], range[1] + 1)));
            Integer rebound = null;
            RatingPoint<T> trough = chronological.get(range[1]);
            for (int j = range[1] + 1; j < chronological.size() && j - range[1] <= maxGames; j++) {
                RatingPoint<T> later = chronological.get(j);
                if (maxSpan != null && trough.time() != null && later.time() != null
                        && Duration.between(trough.time(), later.time()).compareTo(maxSpan) > 0) {
                    break;
                }
                int climb = later.after() - trough.after();
                rebound = rebound == null ? climb : Math.max(rebound, climb);
            }
            episodes.add(new DropEpisode<>(swing, rebound));
        }
        return episodes;
    }

    private static <T> void collectDrops(List<RatingPoint<T>> points, int from, int to, int minDrop, int maxGames,
                                         Duration maxSpan, List<int[]> out) {
        java.util.ArrayDeque<int[]> pending = new java.util.ArrayDeque<>();
        pending.push(new int[]{from, to});
        while (!pending.isEmpty()) {
            int[] range = pending.pop();
            if (range[1] - range[0] < 1) continue;
            List<RatingPoint<T>> stretch = points.subList(range[0], range[1]);
            Optional<RatingSwing<T>> best = biggestSwing(stretch, true, maxGames, maxSpan);
            if (best.isEmpty() || -best.get().change() < minDrop) continue;
            int start = range[0] + indexOf(stretch, best.get().points().getFirst());
            int end = start + best.get().points().size() - 1;
            out.add(new int[]{start, end});
            pending.push(new int[]{end + 1, range[1]});
            pending.push(new int[]{range[0], start});
        }
    }

    private static <T> int indexOf(List<RatingPoint<T>> points, RatingPoint<T> point) {
        for (int i = 0; i < points.size(); i++) {
            if (points.get(i) == point) return i;
        }
        throw new IllegalStateException("swing point not in list");
    }

    /** One game of the analyzed player: their team and whether they won (null when unknown). */
    record TargetGame<T>(T item, String gameId, Integer team, Boolean won) {
    }

    /**
     * One player of a game. {@code playerId} is null for AI players. The rating fields are null when the game was
     * unrated or the rating was not loaded; {@code ratingChange} is in displayed rating (mean - 3 * deviation).
     * {@code ratings} holds the rating before the game per leaderboard, as a game can count for several.
     */
    record Participant(String gameId, String playerId, String login, Integer team,
                       Double meanBefore, Double deviationBefore, Integer ratingChange, Map<String, Rating> ratings) {
        Participant(String gameId, String playerId, String login, Integer team,
                    Double meanBefore, Double deviationBefore, Integer ratingChange) {
            this(gameId, playerId, login, team, meanBefore, deviationBefore, ratingChange, Map.of());
        }

        Participant(String gameId, String playerId, String login, Integer team) {
            this(gameId, playerId, login, team, null, null, null);
        }
    }

    record Rating(double mean, double deviation) {
    }

    /** FAF's TrueSkill performance spread (beta), half the starting deviation of 500. */
    static final double TRUESKILL_BETA = 250;

    /**
     * Win chance of {@code ownTeam} before the game, and both teams' average displayed rating.
     */
    record TeamOdds(double winProbability, double ownAverage, double enemyAverage) {
    }

    /**
     * TrueSkill win chance of {@code ownTeam} against the other team, from every player's rating before the game.
     * Empty unless the game has exactly two real teams (no FFA team), {@code ownTeam} is one of them and every
     * player, AI included, has a rating.
     */
    static Optional<TeamOdds> teamOdds(Collection<Participant> players, Integer ownTeam) {
        if (ownTeam == null || ownTeam == NO_TEAM || players.isEmpty()) return Optional.empty();
        double ownMean = 0, enemyMean = 0, varianceSum = 0, ownDisplayed = 0, enemyDisplayed = 0;
        int own = 0, enemy = 0;
        Integer enemyTeam = null;
        for (Participant p : players) {
            if (p.team() == null || p.team() == NO_TEAM || p.meanBefore() == null || p.deviationBefore() == null) {
                return Optional.empty();
            }
            double displayed = p.meanBefore() - 3 * p.deviationBefore();
            if (p.team().equals(ownTeam)) {
                ownMean += p.meanBefore();
                ownDisplayed += displayed;
                own++;
            } else {
                if (enemyTeam != null && !enemyTeam.equals(p.team())) return Optional.empty();
                enemyTeam = p.team();
                enemyMean += p.meanBefore();
                enemyDisplayed += displayed;
                enemy++;
            }
            varianceSum += p.deviationBefore() * p.deviationBefore();
        }
        if (own == 0 || enemy == 0) return Optional.empty();
        double spread = Math.sqrt((own + enemy) * TRUESKILL_BETA * TRUESKILL_BETA + varianceSum);
        return Optional.of(new TeamOdds(normalCdf((ownMean - enemyMean) / spread), ownDisplayed / own, enemyDisplayed / enemy));
    }

    /** Standard normal CDF (Abramowitz-Stegun 7.1.26, error below 1.5e-7). */
    static double normalCdf(double z) {
        double x = Math.abs(z) / Math.sqrt(2);
        double t = 1 / (1 + 0.3275911 * x);
        double erf = 1 - t * (0.254829592 + t * (-0.284496736 + t * (1.421413741 + t * (-1.453152027 + t * 1.061405429))))
                * Math.exp(-x * x);
        return z >= 0 ? (1 + erf) / 2 : (1 - erf) / 2;
    }

    /** Chance of at most {@code k} wins in {@code n} games when each is won with probability {@code p}. */
    static double binomialAtMost(int n, int k, double p) {
        if (k < 0) return 0;
        if (k >= n) return 1;
        if (p <= 0) return 1;
        if (p >= 1) return 0;
        double logP = Math.log(p);
        double logQ = Math.log1p(-p);
        double logChoose = 0;
        double sum = 0;
        for (int i = 0; i <= k; i++) {
            if (i > 0) logChoose += Math.log(n - i + 1) - Math.log(i);
            sum += Math.exp(logChoose + i * logP + (n - i) * logQ);
        }
        return Math.min(1, sum);
    }

    /** Chance of at most {@code k} wins when game i is won with probability {@code probabilities.get(i)}. */
    static double atMostWins(List<Double> probabilities, int k) {
        if (k < 0) return 0;
        if (k >= probabilities.size()) return 1;
        double[] wins = new double[k + 1];
        wins[0] = 1;
        for (double p : probabilities) {
            for (int j = k; j >= 0; j--) {
                wins[j] = wins[j] * (1 - p) + (j > 0 ? wins[j - 1] * p : 0);
            }
        }
        double sum = 0;
        for (double w : wins) sum += w;
        return Math.min(1, sum);
    }

    static final class CoPlayer<T> {
        final String playerId;
        final String login;
        final List<T> games = new ArrayList<>();
        int asAlly;
        int asOpponent;
        int winsWithAlly;
        int lossesWithAlly;
        int winsAgainst;
        int lossesAgainst;
        /** Sum of this player's rating change in the games they played against the analyzed player. */
        int gainAsOpponent;

        CoPlayer(String playerId, String login) {
            this.playerId = playerId;
            this.login = login;
        }

        int gamesTogether() {
            return games.size();
        }
    }

    /**
     * Counts how often each other player shared a game with the analyzed player, split into ally and
     * opponent, with the analyzed player's result in those games. Sorted by games together, descending.
     */
    static <T> List<CoPlayer<T>> coPlayers(Collection<TargetGame<T>> targetGames, Collection<Participant> participants,
                                           String targetPlayerId) {
        Map<String, TargetGame<T>> byGameId = new LinkedHashMap<>();
        for (TargetGame<T> game : targetGames) {
            byGameId.put(game.gameId(), game);
        }
        Map<String, CoPlayer<T>> result = new LinkedHashMap<>();
        for (Participant participant : participants) {
            TargetGame<T> game = byGameId.get(participant.gameId());
            if (game == null || participant.playerId() == null || participant.playerId().equals(targetPlayerId)) {
                continue;
            }
            CoPlayer<T> coPlayer = result.computeIfAbsent(participant.playerId(),
                    id -> new CoPlayer<>(id, participant.login()));
            if (coPlayer.games.contains(game.item())) {
                continue;
            }
            coPlayer.games.add(game.item());
            boolean ally = game.team() != null && game.team() != NO_TEAM && Objects.equals(game.team(), participant.team());
            if (ally) {
                coPlayer.asAlly++;
                if (Boolean.TRUE.equals(game.won())) coPlayer.winsWithAlly++;
                if (Boolean.FALSE.equals(game.won())) coPlayer.lossesWithAlly++;
            } else {
                coPlayer.asOpponent++;
                if (participant.ratingChange() != null) coPlayer.gainAsOpponent += participant.ratingChange();
                if (Boolean.TRUE.equals(game.won())) coPlayer.winsAgainst++;
                if (Boolean.FALSE.equals(game.won())) coPlayer.lossesAgainst++;
            }
        }
        List<CoPlayer<T>> sorted = new ArrayList<>(result.values());
        sorted.sort(Comparator.<CoPlayer<T>>comparingInt(CoPlayer::gamesTogether).reversed()
                .thenComparing(c -> c.login == null ? "" : c.login, String.CASE_INSENSITIVE_ORDER));
        return sorted;
    }
}
