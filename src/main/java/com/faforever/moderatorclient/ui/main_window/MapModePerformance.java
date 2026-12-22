package com.faforever.moderatorclient.ui.main_window;

import com.faforever.moderatorclient.ui.main_window.GameHistoryPatterns.Participant;
import com.faforever.moderatorclient.ui.main_window.GameHistoryPatterns.Rating;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.DoubleUnaryOperator;
import java.util.function.Predicate;

/**
 * Toolkit-free skill estimates per map or mode for the game analysis dialog. The estimate is the skill that explains
 * the player's results given everyone else's ratings; the player's own rating, which may be manipulated, is not used.
 */
final class MapModePerformance {
    /** Fewer games than this give no usable estimate. */
    static final int MIN_GAMES = 10;
    /** Games on a map or mode before the period from which the player counts as familiar with it. */
    static final int FAMILIAR_GAMES = 20;
    static final String UNKNOWN_MAP = "Generated or unknown map";
    static final String OTHER_MODE = "FFA / AI / other";

    private static final double MIN_SKILL = -5000;
    private static final double MAX_SKILL = 10_000;
    /** Two-sided 95% interval. */
    private static final double INTERVAL = 1.96;

    private MapModePerformance() {
    }

    /**
     * One decided game seen from the player: a skill s wins it with probability Phi((s + offset) / spread).
     *
     * @param expected        win chance with the player's rating before the game
     * @param othersDeviation average rating deviation of the other players before the game
     * @param allies          other players on the same team, id to login
     * @param opponents       players on the other team, id to login
     */
    record SkillGame(boolean won, double offset, double spread, double expected, double othersDeviation,
                     Map<String, String> allies, Map<String, String> opponents) {
        double winChance(double skill) {
            return GameHistoryPatterns.normalCdf((skill + offset) / spread);
        }
    }

    /**
     * A game of the player on one leaderboard.
     *
     * @param context the map or mode it is grouped under
     * @param skill   null when the game has no usable team odds or no win/loss result
     */
    record ContextGame<T>(T item, String context, int ratingChange, SkillGame skill) {
    }

    /**
     * Two sides with every player rated on the leaderboard, or empty. A 1v1 in which both players have "no team"
     * counts as two sides.
     */
    static Optional<SkillGame> skillGame(Boolean won, Collection<Participant> players, String playerId, String leaderboard) {
        Participant self = find(players, playerId);
        if (won == null || self == null || !hasTwoSides(players)) return Optional.empty();
        double offset = 0;
        double variance = 0;
        double deviations = 0;
        Map<String, String> allies = new LinkedHashMap<>();
        Map<String, String> opponents = new LinkedHashMap<>();
        for (Participant p : players) {
            Rating rating = p.ratings().get(leaderboard);
            if (rating == null) return Optional.empty();
            if (p == self) continue;
            boolean ally = isAlly(self, p);
            offset += ally ? rating.mean() : -rating.mean();
            variance += rating.deviation() * rating.deviation();
            deviations += rating.deviation();
            if (p.playerId() != null) (ally ? allies : opponents).put(p.playerId(), p.login());
        }
        double beta = GameHistoryPatterns.TRUESKILL_BETA;
        double performanceVariance = players.size() * beta * beta;
        Rating own = self.ratings().get(leaderboard);
        double ownVariance = own.deviation() * own.deviation();
        double expected = GameHistoryPatterns.normalCdf(
                (own.mean() + offset) / Math.sqrt(performanceVariance + variance + ownVariance));
        return Optional.of(new SkillGame(won, offset, Math.sqrt(performanceVariance + variance), expected,
                deviations / (players.size() - 1), allies, opponents));
    }

    /** Team sizes, the player's first, such as "4v4"; {@link #OTHER_MODE} when the game has not exactly two sides. */
    static String teamSizes(Collection<Participant> players, String playerId) {
        Participant self = find(players, playerId);
        if (self == null || !hasTwoSides(players) || players.stream().anyMatch(p -> p.playerId() == null)) {
            return OTHER_MODE;
        }
        long own = players.stream().filter(p -> p == self || isAlly(self, p)).count();
        return own + "v" + (players.size() - own);
    }

    /** Generated maps have a new name every time, so they are one group. */
    static String mapGroup(String displayName) {
        return displayName == null || displayName.isBlank()
                || displayName.toLowerCase(Locale.ROOT).startsWith("neroxis_map_generator") ? UNKNOWN_MAP : displayName.trim();
    }

    private static Participant find(Collection<Participant> players, String playerId) {
        return players.stream().filter(p -> p.playerId() != null && p.playerId().equals(playerId)).findFirst().orElse(null);
    }

    private static boolean isAlly(Participant self, Participant other) {
        return self.team() != GameHistoryPatterns.NO_TEAM && self.team().equals(other.team());
    }

    private static boolean hasTwoSides(Collection<Participant> players) {
        if (players.stream().anyMatch(p -> p.team() == null)) return false;
        long withoutTeam = players.stream().filter(p -> p.team() == GameHistoryPatterns.NO_TEAM).count();
        if (withoutTeam > 0) return withoutTeam == 2 && players.size() == 2;
        return players.stream().map(Participant::team).distinct().count() == 2;
    }

    /** {@code UNAVAILABLE}: the skill lies outside the searched range, for example after only hopelessly one-sided games. */
    enum Bound { ESTIMATE, AT_LEAST, AT_MOST, UNAVAILABLE }

    /**
     * Skill (TrueSkill mean) that explains the results. With only wins or only losses there is just a 95% bound.
     *
     * @param error half width of the 95% interval, 0 for a bound
     */
    record Performance(int games, int wins, double expectedWins, double skill, double error, Bound bound) {
        boolean usable() {
            return games >= MIN_GAMES;
        }

        boolean comparable() {
            return usable() && bound == Bound.ESTIMATE;
        }
    }

    static Performance performance(Collection<SkillGame> games) {
        int wins = (int) games.stream().filter(SkillGame::won).count();
        double expected = games.stream().mapToDouble(SkillGame::expected).sum();
        if (games.size() < MIN_GAMES) return new Performance(games.size(), wins, expected, Double.NaN, Double.NaN, Bound.ESTIMATE);
        if (wins == games.size()) {
            double skill = solve(s -> games.stream().mapToDouble(g -> Math.log(g.winChance(s))).sum(), Math.log(0.05));
            return new Performance(games.size(), wins, expected, skill, 0, Double.isNaN(skill) ? Bound.UNAVAILABLE : Bound.AT_LEAST);
        }
        if (wins == 0) {
            double skill = solve(s -> -games.stream().mapToDouble(g -> Math.log(1 - g.winChance(s))).sum(), -Math.log(0.05));
            return new Performance(games.size(), wins, expected, skill, 0, Double.isNaN(skill) ? Bound.UNAVAILABLE : Bound.AT_MOST);
        }
        double skill = solve(s -> games.stream().mapToDouble(g -> g.winChance(s)).sum(), wins);
        if (Double.isNaN(skill)) return new Performance(games.size(), wins, expected, skill, 0, Bound.UNAVAILABLE);
        double variance = 0;
        double slope = 0;
        for (SkillGame g : games) {
            double p = g.winChance(skill);
            double z = (skill + g.offset()) / g.spread();
            variance += p * (1 - p);
            slope += Math.exp(-z * z / 2) / Math.sqrt(2 * Math.PI) / g.spread();
        }
        return new Performance(games.size(), wins, expected, skill, INTERVAL * Math.sqrt(variance) / slope, Bound.ESTIMATE);
    }

    /** Skill at which the rising function reaches the target, NaN when that is outside the searched range. */
    private static double solve(DoubleUnaryOperator rising, double target) {
        if (rising.applyAsDouble(MIN_SKILL) > target || rising.applyAsDouble(MAX_SKILL) < target) return Double.NaN;
        double low = MIN_SKILL;
        double high = MAX_SKILL;
        for (int i = 0; i < 40; i++) {
            double middle = (low + high) / 2;
            if (rising.applyAsDouble(middle) < target) low = middle;
            else high = middle;
        }
        return (low + high) / 2;
    }

    /**
     * One map or mode, over all games and split at the period.
     *
     * @param before              performance in the games before the period
     * @param gamesBefore         all games before the period, with or without usable odds
     * @param during              performance in the games of the period
     * @param periodRatingChange  rating won or lost in the period's games
     */
    record ContextRow<T>(String context, List<ContextGame<T>> games, Performance overall, Performance before, int gamesBefore,
                         Performance during, int gamesDuring, int periodRatingChange) {
        boolean familiar() {
            return gamesBefore >= FAMILIAR_GAMES;
        }
    }

    /**
     * Groups the games by context and splits them at the period; games that are neither in nor before it only count
     * in the totals. Biggest rating change in the period first, then most games.
     *
     * @param beforePeriod whether a game was played before the period's first game, on any leaderboard
     */
    static <T> List<ContextRow<T>> contextRows(List<ContextGame<T>> games, Predicate<T> inPeriod, Predicate<T> beforePeriod) {
        Map<String, List<ContextGame<T>>> all = new LinkedHashMap<>();
        Map<String, List<ContextGame<T>>> before = new HashMap<>();
        Map<String, List<ContextGame<T>>> during = new HashMap<>();
        for (ContextGame<T> game : games) {
            all.computeIfAbsent(game.context(), k -> new ArrayList<>()).add(game);
            if (inPeriod.test(game.item())) {
                during.computeIfAbsent(game.context(), k -> new ArrayList<>()).add(game);
            } else if (beforePeriod.test(game.item())) {
                before.computeIfAbsent(game.context(), k -> new ArrayList<>()).add(game);
            }
        }
        List<ContextRow<T>> rows = new ArrayList<>();
        all.forEach((context, played) -> {
            List<ContextGame<T>> earlier = before.getOrDefault(context, List.of());
            List<ContextGame<T>> period = during.getOrDefault(context, List.of());
            rows.add(new ContextRow<>(context, played, performanceOf(played), performanceOf(earlier), earlier.size(),
                    performanceOf(period), period.size(), period.stream().mapToInt(ContextGame::ratingChange).sum()));
        });
        rows.sort(Comparator.comparingInt((ContextRow<T> r) -> Math.abs(r.periodRatingChange())).reversed()
                .thenComparing(Comparator.comparingInt((ContextRow<T> r) -> r.games().size()).reversed()));
        return rows;
    }

    static <T> Performance performanceOf(Collection<ContextGame<T>> games) {
        return performance(skillGames(games));
    }

    static <T> List<SkillGame> skillGames(Collection<ContextGame<T>> games) {
        return games.stream().map(ContextGame::skill).filter(java.util.Objects::nonNull).toList();
    }

    /** Skill in the period minus skill before it, compared inside each context only, with its 95% half width. */
    record Change(double value, double error, int contexts) {
        boolean clear() {
            return Math.abs(value) > error;
        }
    }

    /** Averages the per-context changes, the more certain ones weighing more. Empty without a comparable context. */
    static <T> Optional<Change> changeOnSameContexts(Collection<ContextRow<T>> rows) {
        double weights = 0;
        double sum = 0;
        int contexts = 0;
        for (ContextRow<T> row : rows) {
            if (!row.before().comparable() || !row.during().comparable()) continue;
            double weight = 1 / (row.before().error() * row.before().error() + row.during().error() * row.during().error());
            weights += weight;
            sum += weight * (row.during().skill() - row.before().skill());
            contexts++;
        }
        return contexts == 0 ? Optional.empty() : Optional.of(new Change(sum / weights, 1 / Math.sqrt(weights), contexts));
    }

    /** The player's performance with this co-player as ally, as opponent, and in games without them. */
    record CoPlayerSplit(String playerId, String login, Performance asAlly, Performance asOpponent, Performance without) {
    }

    /** Players in at least {@code minGames} of the games, most shared games first. */
    static List<CoPlayerSplit> coPlayerSplits(List<SkillGame> games, int minGames, int limit) {
        Map<String, String> logins = new HashMap<>();
        Map<String, Integer> shared = new HashMap<>();
        for (SkillGame game : games) {
            for (Map<String, String> side : List.of(game.allies(), game.opponents())) {
                side.forEach((id, login) -> {
                    logins.put(id, login);
                    shared.merge(id, 1, Integer::sum);
                });
            }
        }
        return shared.entrySet().stream()
                .filter(e -> e.getValue() >= minGames)
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(limit)
                .map(e -> {
                    String id = e.getKey();
                    return new CoPlayerSplit(id, logins.get(id),
                            performance(games.stream().filter(g -> g.allies().containsKey(id)).toList()),
                            performance(games.stream().filter(g -> g.opponents().containsKey(id)).toList()),
                            performance(games.stream().filter(g -> !g.allies().containsKey(id)
                                    && !g.opponents().containsKey(id)).toList()));
                })
                .toList();
    }
}
