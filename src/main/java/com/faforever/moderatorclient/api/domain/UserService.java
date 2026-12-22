package com.faforever.moderatorclient.api.domain;

import com.faforever.commons.api.dto.FeaturedMod;
import com.faforever.commons.api.dto.GamePlayerStats;
import com.faforever.commons.api.dto.Player;
import com.faforever.commons.api.dto.Teamkill;
import com.faforever.commons.api.dto.UserNote;
import com.faforever.commons.api.elide.ElideEntity;
import com.faforever.commons.api.elide.ElideNavigator;
import com.faforever.commons.api.elide.ElideNavigatorOnCollection;
import com.faforever.commons.api.elide.ElideNavigatorOnId;
import com.faforever.moderatorclient.config.EnvironmentProperties;
import com.faforever.moderatorclient.api.FafApiCommunicationService;
import com.faforever.moderatorclient.mapstruct.FeaturedModMapper;
import com.faforever.moderatorclient.mapstruct.PlayerMapper;
import com.faforever.moderatorclient.mapstruct.TeamkillMapper;
import com.faforever.moderatorclient.mapstruct.UserNoteMapper;
import com.faforever.moderatorclient.ui.domain.*;
import com.github.rutledgepaulv.qbuilders.builders.QBuilder;
import com.github.rutledgepaulv.qbuilders.conditions.Condition;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntConsumer;

@Service
@Slf4j
public class UserService {
    private final FafApiCommunicationService fafApi;
    private final PlayerMapper playerMapper;
    private final FeaturedModMapper featuredModMapper;
    private final UserNoteMapper userNoteMapper;
    private final TeamkillMapper teamkillMapper;
    private final EnvironmentProperties environmentProperties;

    public UserService(FafApiCommunicationService fafApi, PlayerMapper playerMapper, FeaturedModMapper featuredModMapper, UserNoteMapper userNoteMapper, TeamkillMapper teamkillMapper, EnvironmentProperties environmentProperties) {
        this.fafApi = fafApi;
        this.playerMapper = playerMapper;
        this.featuredModMapper = featuredModMapper;
        this.userNoteMapper = userNoteMapper;
        this.teamkillMapper = teamkillMapper;
        this.environmentProperties = environmentProperties;
    }

    private <T extends ElideEntity> ElideNavigatorOnCollection<T> addModeratorIncludes(@NotNull ElideNavigatorOnCollection<T> builder) {
        return addModeratorIncludes(builder, null);
    }

    private <T extends ElideEntity> ElideNavigatorOnCollection<T> addModeratorIncludes(@NotNull ElideNavigatorOnCollection<T> builder, String prefix) {
        String variablePrefix = "";

        if (prefix != null) {
            variablePrefix = prefix + ".";
        }

        return builder
                .addInclude(variablePrefix + "names")
                .addInclude(variablePrefix + "avatarAssignments")
                .addInclude(variablePrefix + "avatarAssignments.avatar")
                .addInclude(variablePrefix + "uniqueIdAssignments")
                .addInclude(variablePrefix + "uniqueIdAssignments.uniqueId")
                .addInclude(variablePrefix + "accountLinks")
                .addInclude(variablePrefix + "bans")
                .addInclude(variablePrefix + "bans.author")
                .addInclude(variablePrefix + "bans.revokeAuthor");
    }

    /**
     * Only what Smurf Village reads and the user table shows: hardware ids, bans (for ban state) and account
     * links. Name history, avatars and ban authors are left out; the user tab loads them when a row is selected.
     */
    private <T extends ElideEntity> ElideNavigatorOnCollection<T> addSmurfLookupIncludes(@NotNull ElideNavigatorOnCollection<T> builder) {
        return builder
                .addInclude("uniqueIdAssignments")
                .addInclude("uniqueIdAssignments.uniqueId")
                .addInclude("accountLinks")
                .addInclude("bans");
    }

    /**
     * Smurf Village lookup: players whose {@code attribute} equals any of {@code values}, with the lean
     * {@link #addSmurfLookupIncludes} set. At most {@code maxResults}; {@link Integer#MAX_VALUE} loads all pages.
     */
    public List<PlayerFX> findUsersForSmurfLookup(@NotNull String attribute, @NotNull Collection<String> values, int maxResults) {
        return findUsersForSmurfLookupAnyOf(Map.of(attribute, values), maxResults);
    }

    /**
     * Smurf Village lookup in one request: players matching any attribute value of any attribute in
     * {@code valuesByAttribute} (OR across attributes). Callers work out which attribute matched from the
     * returned players' own hardware ids.
     */
    public List<PlayerFX> findUsersForSmurfLookupAnyOf(@NotNull Map<String, ? extends Collection<String>> valuesByAttribute, int maxResults) {
        if (maxResults <= 0) return Collections.emptyList();
        Condition<?> filter = anyOf(valuesByAttribute);
        if (filter == null) return Collections.emptyList();
        log.debug("Smurf lookup over {} attribute(s)", valuesByAttribute.size());
        ElideNavigatorOnCollection<Player> navigator = addSmurfLookupIncludes(ElideNavigator.of(Player.class)
                .collection()
                .setFilter(filter));
        List<Player> players = maxResults == Integer.MAX_VALUE
                ? fafApi.getAll(Player.class, navigator)
                : fafApi.getMany(Player.class, navigator, maxResults, Collections.emptyMap());
        return playerMapper.mapToFx(players);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Condition<?> anyOf(Map<String, ? extends Collection<String>> valuesByAttribute) {
        List<Condition> conditions = new ArrayList<>();
        valuesByAttribute.forEach((attribute, values) -> {
            if (values != null && !values.isEmpty()) {
                List<String> distinctValues = new ArrayList<>(new LinkedHashSet<>(values));
                QBuilder builder = ElideNavigator.qBuilder();
                conditions.add(distinctValues.size() == 1
                        ? builder.string(attribute).eq(distinctValues.getFirst())
                        : builder.string(attribute).in(distinctValues));
            }
        });
        if (conditions.isEmpty()) return null;
        if (conditions.size() == 1) return conditions.getFirst();
        QBuilder builder = ElideNavigator.qBuilder();
        return builder.or((List) conditions);
    }

    /** The names the account had before its current one, without loading anything else about the account. */
    public List<String> findPreviousNames(@NotNull String userId) {
        log.debug("Searching for previous names of player id: {}", userId);
        ElideNavigatorOnCollection<Player> navigator = ElideNavigator.of(Player.class)
                .collection()
                .setFilter(ElideNavigator.qBuilder().string("id").eq(userId))
                .addInclude("names");
        return playerMapper.mapToFx(fafApi.getAll(Player.class, navigator)).stream()
                .flatMap(player -> player.getNames().stream())
                .map(NameRecordFX::getName)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    public List<PlayerFX> findLatestRegistrations() {
        ElideNavigatorOnCollection<Player> navigator = ElideNavigator.of(Player.class)
                .collection()
                .addSortingRule("id", false)
                .pageSize(environmentProperties.getMaxPageSize());
        addModeratorIncludes(navigator);

        List<Player> allPlayers = fafApi.getPage(Player.class, navigator, environmentProperties.getMaxPageSize(), 1, Collections.emptyMap());

        return playerMapper.mapToFx(allPlayers);
    }

    /**
     * Of the {@code maxPageSize} newest accounts (by id), those that logged in at or after {@code since}, with
     * the lean Smurf Village data and newest first. The server does the filtering, so only the accounts the
     * Latest Registrations check needs are transferred: one tiny request for the oldest account of that window
     * (counted in accounts, so gaps in the ids do not shrink it), then the matches.
     */
    public List<PlayerFX> findRecentlyActiveLatestRegistrations(@NotNull java.time.Instant since) {
        int window = environmentProperties.getMaxPageSize();
        List<Player> oldestInWindow = fafApi.getPage(Player.class, ElideNavigator.of(Player.class)
                .collection()
                .addSortingRule("id", false), 1, window, Collections.emptyMap());
        // Fewer accounts than the window: all of them are in it.
        var filter = oldestInWindow.isEmpty()
                ? ElideNavigator.qBuilder().instant("lastLogin").after(since, false)
                : ElideNavigator.qBuilder().intNum("id").gte(Integer.parseInt(oldestInWindow.getFirst().getId()))
                        .and().instant("lastLogin").after(since, false);
        ElideNavigatorOnCollection<Player> navigator = addSmurfLookupIncludes(ElideNavigator.of(Player.class)
                .collection()
                .setFilter(filter)
                .addSortingRule("id", false));
        return playerMapper.mapToFx(fafApi.getMany(Player.class, navigator, window, Collections.emptyMap()));
    }

    public List<PlayerFX> findUsersByAttribute(@NotNull String attribute, @NotNull String pattern) {
        return findUsersByAttribute(attribute, pattern, Integer.MAX_VALUE);
    }

    public List<PlayerFX> findUsersByAttribute(@NotNull String attribute, @NotNull String pattern, int maxResults) {
        return findUsersByAttribute(attribute, pattern, maxResults, 1, ignored -> {});
    }

    public List<PlayerFX> findUsersByAttribute(@NotNull String attribute, @NotNull String pattern, int maxResults, int pageParallelism) {
        return findUsersByAttribute(attribute, pattern, maxResults, pageParallelism, ignored -> {});
    }

    public List<PlayerFX> findUsersByAttribute(@NotNull String attribute, @NotNull String pattern, int maxResults,
                                               int pageParallelism, IntConsumer loadedCountConsumer) {
        return findUsersByAttribute(attribute, pattern, maxResults, pageParallelism, loadedCountConsumer, false);
    }

    /** Like {@link #findUsersByAttribute(String, String, int, int, IntConsumer)} with the lean Smurf Village includes. */
    public List<PlayerFX> findUsersForSmurfLookup(@NotNull String attribute, @NotNull String pattern, int maxResults,
                                                  int pageParallelism, IntConsumer loadedCountConsumer) {
        return findUsersByAttribute(attribute, pattern, maxResults, pageParallelism, loadedCountConsumer, true);
    }

    private List<PlayerFX> findUsersByAttribute(String attribute, String pattern, int maxResults, int pageParallelism,
                                                IntConsumer loadedCountConsumer, boolean smurfLookupIncludes) {
        if (maxResults <= 0) return Collections.emptyList();
        log.debug("Searching for player by attribute '{}' with pattern: {}", attribute, pattern);
        ElideNavigatorOnCollection<Player> navigator = createFindUsersByAttributeNavigator(attribute, pattern, smurfLookupIncludes);
        int firstPageSize = Math.min(environmentProperties.getMaxPageSizeSmurfVillageLookup(), maxResults);
        List<Player> firstPage = fafApi.getFirstPageOnlyForFindUsersByAttribute(Player.class, navigator, firstPageSize);
        loadedCountConsumer.accept(firstPage.size());

        if (firstPage.size() < firstPageSize || firstPage.size() >= maxResults) {
            return playerMapper.mapToFx(firstPage);
        }

        List<Player> allPlayers = new ArrayList<>(firstPage);
        fetchRemainingAttributePages(attribute, pattern, firstPageSize, maxResults, pageParallelism, allPlayers,
                loadedCountConsumer, smurfLookupIncludes);
        return playerMapper.mapToFx(allPlayers);
    }

    private ElideNavigatorOnCollection<Player> createFindUsersByAttributeNavigator(String attribute, String pattern,
                                                                                  boolean smurfLookupIncludes) {
        ElideNavigatorOnCollection<Player> navigator = ElideNavigator.of(Player.class)
                .collection()
                .setFilter(ElideNavigator.qBuilder().string(attribute).eq(pattern));
        return smurfLookupIncludes ? addSmurfLookupIncludes(navigator) : addModeratorIncludes(navigator);
    }

    private void fetchRemainingAttributePages(String attribute, String pattern, int pageSize, int maxResults,
                                              int pageParallelism, List<Player> allPlayers,
                                              IntConsumer loadedCountConsumer, boolean smurfLookupIncludes) {
        int normalizedParallelism = Math.max(1, pageParallelism);
        ExecutorService executor = Executors.newFixedThreadPool(normalizedParallelism, runnable -> {
            Thread thread = new Thread(runnable, "user-attribute-page-loader");
            thread.setDaemon(true);
            return thread;
        });

        try {
            int nextPage = 2;
            boolean reachedEnd = false;
            while (!reachedEnd && allPlayers.size() < maxResults) {
                int pagesToFetch = normalizedParallelism;
                if (maxResults != Integer.MAX_VALUE) {
                    int remainingResults = maxResults - allPlayers.size();
                    pagesToFetch = Math.max(1, Math.min(normalizedParallelism, (int) Math.ceil(remainingResults / (double) pageSize)));
                }

                List<Future<List<Player>>> futures = new ArrayList<>();
                for (int i = 0; i < pagesToFetch; i++) {
                    int page = nextPage + i;
                    futures.add(executor.submit(() -> fafApi.getPage(
                            Player.class,
                            createFindUsersByAttributeNavigator(attribute, pattern, smurfLookupIncludes),
                            pageSize,
                            page,
                            Collections.emptyMap())));
                }

                nextPage += pagesToFetch;

                for (Future<List<Player>> future : futures) {
                    List<Player> page;
                    try {
                        page = future.get();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        reachedEnd = true;
                        break;
                    } catch (ExecutionException e) {
                        log.warn("Failed to fetch additional player page for attribute '{}'", attribute, e.getCause());
                        reachedEnd = true;
                        break;
                    }

                    int remainingCapacity = maxResults == Integer.MAX_VALUE
                            ? Integer.MAX_VALUE
                            : maxResults - allPlayers.size();
                    if (remainingCapacity <= 0) {
                        reachedEnd = true;
                        break;
                    }

                    if (page.size() > remainingCapacity) {
                        allPlayers.addAll(page.subList(0, remainingCapacity));
                    } else {
                        allPlayers.addAll(page);
                    }
                    loadedCountConsumer.accept(allPlayers.size());

                    if (page.size() < pageSize) {
                        reachedEnd = true;
                        break;
                    }
                }
            }
        } finally {
            executor.shutdownNow();
        }
    }

    public List<TeamkillFX> findLatestTeamkills() {
        ElideNavigatorOnCollection<Teamkill> navigator = ElideNavigator.of(Teamkill.class)
                .collection()
                .addInclude("teamkiller")
                .addInclude("teamkiller.bans")
                .addInclude("victim")
                .addSortingRule("id", false);

        List<Teamkill> result = fafApi.getPage(Teamkill.class, navigator, 100, 1, Collections.emptyMap());
        log.trace("findLatestTeamkills: found {} teamkills", result.size());
        return teamkillMapper.map(result);
    }

    public List<TeamkillFX> findTeamkillsByUserId(@NotNull String userId) {
        log.debug("Searching for teamkills invoked by player id: {}", userId);
        ElideNavigatorOnCollection<Teamkill> navigator = ElideNavigator.of(Teamkill.class)
                .collection()
                .addInclude("teamkiller")
                .addInclude("victim")
                .setFilter(ElideNavigator.qBuilder().string("teamkiller.id").eq(userId));

        List<Teamkill> result = fafApi.getAll(Teamkill.class, navigator);
        return teamkillMapper.map(result);
    }

    public List<GamePlayerStats> getLastThousandPlayedGamesByFeaturedMod(@NotNull String userId, int page, FeaturedModFX featuredModFX) {
        return fafApi.getPage(GamePlayerStats.class, playedGamesRoute(userId, featuredModFX), 1000, page, Collections.emptyMap());
    }

    public List<GamePlayerStats> getRecentPlayedGames(@NotNull String userId, FeaturedModFX featuredMod, int limit,
                                                    IntConsumer loadedCountConsumer) {
        return getRecentPlayedGames(userId, featuredMod, limit, null, loadedCountConsumer);
    }

    /** Newest games first, at most {@code limit}, only games scored at or after {@code since} when it is set. */
    public List<GamePlayerStats> getRecentPlayedGames(@NotNull String userId, FeaturedModFX featuredMod, int limit,
                                                    java.time.Instant since, IntConsumer loadedCountConsumer) {
        final int pageSize = 1000;
        ElideNavigatorOnCollection<GamePlayerStats> route = playedGamesRoute(userId, featuredMod, since)
                .addSortingRule("id", false);
        List<GamePlayerStats> games = new ArrayList<>();
        // A game scored between page requests shifts later rows onto the next page; skip rows already loaded
        java.util.Set<String> loadedIds = new java.util.HashSet<>();
        for (int page = 1; games.size() < limit; page++) {
            List<GamePlayerStats> results = fafApi.getPage(GamePlayerStats.class, route, pageSize, page, Collections.emptyMap());
            int count = 0;
            for (GamePlayerStats result : results) {
                if (games.size() >= limit) break;
                if (result.getId() != null && !loadedIds.add(result.getId())) continue;
                games.add(result);
                count++;
            }
            if (count > 0) {
                loadedCountConsumer.accept(games.size());
            }
            if (results.size() < pageSize) {
                break;
            }
        }
        return games;
    }

    /**
     * Loads every player of the given games with their rating changes, in batches to keep the filter URL short.
     */
    public List<GamePlayerStats> getGameParticipants(@NotNull Collection<String> gameIds, IntConsumer processedGamesConsumer) {
        final int batchSize = 50;
        List<String> ids = new ArrayList<>(new java.util.LinkedHashSet<>(gameIds));
        List<GamePlayerStats> participants = new ArrayList<>();
        for (int from = 0; from < ids.size(); from += batchSize) {
            List<String> batch = ids.subList(from, Math.min(from + batchSize, ids.size()));
            ElideNavigatorOnCollection<GamePlayerStats> route = ElideNavigator.of(GamePlayerStats.class)
                    .collection()
                    .addInclude("game")
                    .addInclude("player")
                    .addInclude("ratingChanges")
                    .addInclude("ratingChanges.leaderboard")
                    .setFilter(ElideNavigator.qBuilder().string("game.id").in(new ArrayList<>(batch)));
            participants.addAll(fafApi.getAll(GamePlayerStats.class, route));
            processedGamesConsumer.accept(from + batch.size());
        }
        return participants;
    }

    /** Every player of one game, with their bans, so a moderator can act on players nobody reported. */
    public List<GamePlayerStats> getGamePlayersWithBans(@NotNull String gameId) {
        ElideNavigatorOnCollection<GamePlayerStats> route = ElideNavigator.of(GamePlayerStats.class)
                .collection()
                .addInclude("player")
                .addInclude("player.bans")
                .setFilter(ElideNavigator.qBuilder().string("game.id").eq(gameId));
        return fafApi.getAll(GamePlayerStats.class, route);
    }

    /** Number of games the player has played with the filter, or empty when the API does not report it. */
    public java.util.OptionalLong countPlayedGames(@NotNull String userId, FeaturedModFX featuredMod,
                                                   java.time.Instant since) {
        ElideNavigatorOnCollection<GamePlayerStats> route = ElideNavigator.of(GamePlayerStats.class).collection()
                .setFilter(playedGamesFilter(userId, featuredMod, since));
        try {
            return fafApi.count(route);
        } catch (RuntimeException e) {
            log.warn("Could not count games played by player {}", userId, e);
            return java.util.OptionalLong.empty();
        }
    }

    private static com.github.rutledgepaulv.qbuilders.conditions.Condition<?> playedGamesFilter(
            String userId, FeaturedModFX featuredMod, java.time.Instant since) {
        var player = ElideNavigator.qBuilder().string("player.id").eq(userId);
        var withMod = featuredMod == null ? player
                : player.and().string("game.featuredMod.technicalName").eq(featuredMod.getTechnicalName());
        return since == null ? withMod : withMod.and().instant("scoreTime").after(since, false);
    }

    private ElideNavigatorOnCollection<GamePlayerStats> playedGamesRoute(String userId, FeaturedModFX featuredModFX) {
        return playedGamesRoute(userId, featuredModFX, null);
    }

    private ElideNavigatorOnCollection<GamePlayerStats> playedGamesRoute(String userId, FeaturedModFX featuredModFX,
                                                                         java.time.Instant since) {
        log.debug("Searching for games played by player id: {}", userId);
        ElideNavigatorOnCollection<GamePlayerStats> navigator = ElideNavigator.of(GamePlayerStats.class)
                .collection()
                .addInclude("game")
                .addInclude("player")
                .addInclude("game.host")
                .addInclude("game.featuredMod")
                .addInclude("game.mapVersion")
                .addInclude("game.mapVersion.map")
                .addInclude("ratingChanges")
                .addInclude("ratingChanges.leaderboard")
                .addSortingRule("scoreTime", false);
        navigator.setFilter(playedGamesFilter(userId, featuredModFX, since));
        return navigator;
    }

    public List<GamePlayerStats> getLastHundredPlayedGames(@NotNull String userId, int page) {
        return getLastThousandPlayedGamesByFeaturedMod(userId, page, null);
    }

    public List<FeaturedModFX> getFeaturedMods() {
        ElideNavigatorOnCollection<FeaturedMod> navigator = ElideNavigator.of(FeaturedMod.class)
                .collection();
        return featuredModMapper.map(fafApi.getAll(FeaturedMod.class, navigator));
    }

    public UserNoteFX getUserNoteById(@NotNull String userNoteId) {
        log.debug("Search for player note id: {}", userNoteId);
        ElideNavigatorOnId<UserNote> navigator = ElideNavigator.of(UserNote.class)
                .id(userNoteId)
                .addInclude("player")
                .addInclude("author");
        return userNoteMapper.map(fafApi.getOne(navigator));
    }

    public List<UserNoteFX> getUserNotes(@NotNull String userId) {
        log.debug("Search for all note of player id: {}", userId);
        ElideNavigatorOnCollection<UserNote> navigator = ElideNavigator.of(UserNote.class)
                .collection()
                .setFilter(ElideNavigator.qBuilder().string("player.id").eq(userId))
                .addInclude("player")
                .addInclude("author");
        return userNoteMapper.map(fafApi.getAll(UserNote.class, navigator));
    }

    public String createUserNote(UserNote userNote) {
        log.debug("Creating userNote: {}", userNote);
        userNote.setPlayer(shallowPlayer(userNote.getPlayer()));
        userNote.setAuthor(shallowPlayer(userNote.getAuthor()));
        return fafApi.post(ElideNavigator.of(UserNote.class).collection(), userNote).getId();
    }

    public void deleteUserNote(@NotNull String userNoteId) {
        log.debug("Deleting user note with id: {}", userNoteId);
        ElideNavigatorOnId<UserNote> navigator = ElideNavigator.of(UserNote.class).id(userNoteId);
        fafApi.delete(navigator);
    }

    public UserNoteFX patchUserNote(UserNote userNote) {
        log.debug("Patching UserNote of id: {}", userNote.getId());
        userNote.setPlayer(shallowPlayer(userNote.getPlayer()));
        userNote.setAuthor(shallowPlayer(userNote.getAuthor()));
        return userNoteMapper.map(fafApi.patch(ElideNavigator.of(UserNote.class).id(userNote.getId()), userNote));
    }

    private Player shallowPlayer(Player player) {
        if (player == null) return null;
        Player shallow = new Player();
        shallow.setId(player.getId());
        return shallow;
    }

    public void updatePlayer(String id, String newName) {
        log.debug("Update of player id: {}", id);
        fafApi.forceRenameUserName(id, newName);
    }

    public List<UserNoteFX> getAllUserNotesForRecentNotesTab() {
        log.debug("Searching for all user notes");
        ElideNavigatorOnCollection<UserNote> navigator = ElideNavigator.of(UserNote.class)
                .collection()
                .addInclude("player")
                .addInclude("author");
        return userNoteMapper.map(fafApi.getAll(UserNote.class, navigator));
    }
}
