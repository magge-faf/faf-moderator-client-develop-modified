package com.faforever.moderatorclient.api.domain;

import com.faforever.commons.api.dto.GamePlayerStats;
import com.faforever.moderatorclient.api.FafApiCommunicationService;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

class UserServiceTest {
    private final FafApiCommunicationService api = mock(FafApiCommunicationService.class);
    private final UserService service = new UserService(api, null, null, null, null, null);

    @Test
    void paginatesWithFixedPageSizeWhenOnlyPartOfTheLastPageIsNeeded() {
        GamePlayerStats firstPageGame = new GamePlayerStats();
        GamePlayerStats secondPageGame = new GamePlayerStats();
        stubPage(1, Collections.nCopies(1000, firstPageGame));
        stubPage(2, Collections.nCopies(1000, secondPageGame));

        List<Integer> loadedCounts = new ArrayList<>();
        List<GamePlayerStats> games = service.getRecentPlayedGames("42", null, 1500, loadedCounts::add);

        assertEquals(1500, games.size());
        assertEquals(List.of(1000, 1500), loadedCounts);
        assertSame(firstPageGame, games.get(999));
        assertSame(secondPageGame, games.get(1000));
        verifyPages(2);
    }

    @Test
    void stopsAtTheEndOfTheAvailableHistory() {
        GamePlayerStats game = new GamePlayerStats();
        stubPage(1, Collections.nCopies(1000, game));
        stubPage(2, List.of(game));

        List<Integer> loadedCounts = new ArrayList<>();
        assertEquals(1001, service.getRecentPlayedGames("42", null, 10_000, loadedCounts::add).size());
        assertEquals(List.of(1000, 1001), loadedCounts);
        verifyPages(2);
    }

    @Test
    @SuppressWarnings("unchecked")
    void filtersGameHistoryByScoreTimeWhenADateIsGiven() {
        when(api.getPage(eq(GamePlayerStats.class), any(), eq(1000), eq(1), eq(Collections.emptyMap())))
                .thenReturn(List.of());
        java.time.Instant since = java.time.Instant.parse("2025-12-11T00:00:00Z");

        service.getRecentPlayedGames("42", null, Integer.MAX_VALUE, since, loaded -> { });

        var route = org.mockito.ArgumentCaptor.forClass(com.faforever.commons.api.elide.ElideNavigatorOnCollection.class);
        verify(api).getPage(eq(GamePlayerStats.class), route.capture(), eq(1000), eq(1), eq(Collections.emptyMap()));
        String url = java.net.URLDecoder.decode(route.getValue().build(), java.nio.charset.StandardCharsets.UTF_8);
        org.junit.jupiter.api.Assertions.assertTrue(url.contains("player.id==\"42\""), url);
        org.junit.jupiter.api.Assertions.assertTrue(url.contains("scoreTime=ge=\"2025-12-11T00:00:00Z\""), url);
    }

    @Test
    void loadsGameParticipantsInBatchesWithoutDuplicates() {
        GamePlayerStats participant = new GamePlayerStats();
        when(api.getAll(eq(GamePlayerStats.class), any())).thenReturn(List.of(participant));
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 120; i++) ids.add(String.valueOf(i));
        ids.add("0");

        List<Integer> processed = new ArrayList<>();
        List<GamePlayerStats> participants = service.getGameParticipants(ids, processed::add);

        assertEquals(3, participants.size());
        assertEquals(List.of(50, 100, 120), processed);
        var routes = org.mockito.ArgumentCaptor.forClass(com.faforever.commons.api.elide.ElideNavigatorOnCollection.class);
        verify(api, org.mockito.Mockito.times(3)).getAll(eq(GamePlayerStats.class), routes.capture());
        int[][] expectedBatches = {{0, 49}, {50, 99}, {100, 119}};
        for (int batch = 0; batch < 3; batch++) {
            String url = java.net.URLDecoder.decode(routes.getAllValues().get(batch).build(),
                    java.nio.charset.StandardCharsets.UTF_8);
            java.util.Set<String> queried = new java.util.HashSet<>();
            java.util.regex.Matcher id = java.util.regex.Pattern.compile("\\d+").matcher(
                    url.substring(url.indexOf("game.id=in=(") + "game.id=in=(".length(), url.indexOf(')', url.indexOf("game.id=in=("))));
            while (id.find()) queried.add(id.group());
            java.util.Set<String> expected = new java.util.HashSet<>();
            for (int i = expectedBatches[batch][0]; i <= expectedBatches[batch][1]; i++) expected.add(String.valueOf(i));
            assertEquals(expected, queried, url);
        }
    }

    @Test
    void skipsAGameThatAPageShiftRepeats() {
        // A newly scored game pushes the last row of page 1 onto page 2 between the two requests
        List<GamePlayerStats> firstPage = new ArrayList<>();
        for (int i = 0; i < 1000; i++) firstPage.add(game(String.valueOf(5000 - i)));
        stubPage(1, firstPage);
        stubPage(2, List.of(game("4001"), game("4000")));

        List<GamePlayerStats> games = service.getRecentPlayedGames("42", null, Integer.MAX_VALUE, loaded -> { });

        assertEquals(1001, games.size());
        assertEquals(1001, games.stream().map(GamePlayerStats::getId).distinct().count());
        assertEquals("4000", games.getLast().getId());
    }

    @Test
    @SuppressWarnings("unchecked")
    void smurfLookupQueriesAllAttributesInOneRequestWithLeanIncludes() {
        UserService lookupService = new UserService(api, mock(com.faforever.moderatorclient.mapstruct.PlayerMapper.class),
                null, null, null, null);
        java.util.Map<String, java.util.Collection<String>> valuesByAttribute = new java.util.LinkedHashMap<>();
        valuesByAttribute.put("uniqueIdAssignments.uniqueId.hash", List.of("h1", "h2"));
        valuesByAttribute.put("recentIpAddress", List.of("1.2.3.4"));

        lookupService.findUsersForSmurfLookupAnyOf(valuesByAttribute, 12);

        var route = org.mockito.ArgumentCaptor.forClass(com.faforever.commons.api.elide.ElideNavigatorOnCollection.class);
        verify(api).getMany(eq(com.faforever.commons.api.dto.Player.class), route.capture(), eq(12), eq(Collections.emptyMap()));
        verifyNoMoreInteractions(api);
        String url = java.net.URLDecoder.decode(route.getValue().build(), java.nio.charset.StandardCharsets.UTF_8);
        org.junit.jupiter.api.Assertions.assertTrue(
                url.contains("uniqueIdAssignments.uniqueId.hash=in=(\"h1\",\"h2\"),recentIpAddress==\"1.2.3.4\""), url);
        org.junit.jupiter.api.Assertions.assertTrue(
                url.contains("include=uniqueIdAssignments,uniqueIdAssignments.uniqueId,accountLinks,bans"), url);
        org.junit.jupiter.api.Assertions.assertFalse(url.contains("names"), url);
        org.junit.jupiter.api.Assertions.assertFalse(url.contains("bans.author"), url);
    }

    @Test
    void smurfLookupWithoutValuesSendsNoRequest() {
        assertEquals(List.of(), service.findUsersForSmurfLookupAnyOf(java.util.Map.of("recentIpAddress", List.of()), 10));
        verifyNoMoreInteractions(api);
    }

    private static GamePlayerStats game(String id) {
        GamePlayerStats stats = new GamePlayerStats();
        stats.setId(id);
        return stats;
    }

    private void stubPage(int page, List<GamePlayerStats> games) {
        when(api.getPage(eq(GamePlayerStats.class), any(), eq(1000), eq(page), eq(Collections.emptyMap())))
                .thenReturn(games);
    }

    private void verifyPages(int pageCount) {
        for (int page = 1; page <= pageCount; page++) {
            verify(api).getPage(eq(GamePlayerStats.class), any(), eq(1000), eq(page), eq(Collections.emptyMap()));
        }
        verifyNoMoreInteractions(api);
    }
}
