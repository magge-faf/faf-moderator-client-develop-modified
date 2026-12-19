package com.faforever.moderatorclient.ui.main_window;

import com.faforever.moderatorclient.api.domain.UserService;
import com.faforever.moderatorclient.ui.domain.PlayerFX;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.ResourceAccessException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static com.faforever.moderatorclient.ui.main_window.SmurfVillageMatchingTest.player;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SmurfVillageLookupTest {

    private static final String HASH = "smurf-village-test-hash";
    private static final String IP = "203.0.113.77";

    private final UserService userService = mock(UserService.class);
    private final RecordingView view = new RecordingView();
    private SmurfVillageLookup lookup;

    @BeforeEach
    void setUp(@TempDir Path configurationDirectory) {
        // An empty configuration folder: no exclusions and no auto-continue values from the installed client.
        lookup = new SmurfVillageLookup(userService, view, configurationDirectory);
    }

    private static SmurfLookupSettings hashAndIp(int threshold, boolean prompt) {
        return hashAndIp(threshold, prompt, false);
    }

    private static SmurfLookupSettings hashAndIp(int threshold, boolean prompt, boolean suppressNoMatches) {
        return new SmurfLookupSettings(
                false, true, true, false, false, false, false, false, false,
                threshold, prompt, false, false, false, suppressNoMatches, false);
    }

    @Test
    void valuesWithoutOtherAccountsAreListedUnlessSuppressed() {
        PlayerFX current = player("1", IP, HASH);
        when(userService.findUsersForSmurfLookupAnyOf(anyMap(), anyInt())).thenReturn(List.of(current));
        lookup.configure(hashAndIp(10, false), 1);

        lookup.lookup("1", current);

        assertThat(view.log(), containsString("(no matches)"));
    }

    @Test
    void suppressNoMatchesHidesValuesWithoutOtherAccounts() {
        PlayerFX current = player("1", IP, HASH);
        when(userService.findUsersForSmurfLookupAnyOf(anyMap(), anyInt())).thenReturn(List.of(current));
        lookup.configure(hashAndIp(10, false, true), 1);

        lookup.lookup("1", current);

        String log = view.log();
        assertThat(log.contains("(no matches)"), is(false));
        assertThat(log.contains(HASH), is(false));
        assertThat(log, containsString("== Checking PlayerID: 1 =="));
    }

    @Test
    void relatedAccountsFoundInOneRequestAreFollowedWithoutFetchingThemAgain() {
        PlayerFX current = player("1", IP, HASH);
        PlayerFX related = player("2", null, HASH);
        when(userService.findUsersForSmurfLookupAnyOf(anyMap(), anyInt())).thenReturn(List.of(current, related));
        lookup.configure(hashAndIp(10, false), 1);

        lookup.lookup("1", current);

        verify(userService, times(1)).findUsersForSmurfLookupAnyOf(anyMap(), anyInt());
        verify(userService, never()).findUsersForSmurfLookup(eq("id"), anyCollection(), anyInt());
        assertThat(view.accounts, is(List.of(current, related)));
        String log = view.log();
        assertThat(log, containsString("== Checking PlayerID: 1 =="));
        assertThat(log, containsString("+  login-2  id: 2   ACTIVE"));
        assertThat(log, containsString("1 → related: [2]"));
        assertThat(log, containsString("== Checking PlayerID: 2 =="));
    }

    @Test
    void anAccountIsCheckedOncePerRunUntilReset() {
        PlayerFX current = player("1", null, HASH);
        when(userService.findUsersForSmurfLookup(anyString(), anyCollection(), anyInt())).thenReturn(List.of(current));
        lookup.configure(hashAndIp(10, false), 1);

        lookup.lookup("1", current);
        lookup.lookup("1", current);
        assertThat(view.log(), containsString("[skip] already checked account: 1"));
        verify(userService, times(1)).findUsersForSmurfLookup(anyString(), anyCollection(), anyInt());

        lookup.reset();
        lookup.lookup("1", current);
        verify(userService, times(2)).findUsersForSmurfLookup(anyString(), anyCollection(), anyInt());
    }

    @Test
    void excludingAValueOverTheThresholdSavesItAndSkipsTheFullLoad() {
        PlayerFX current = player("1", null, HASH);
        List<PlayerFX> crowd = List.of(current, player("2", null, HASH), player("3", null, HASH), player("4", null, HASH));
        when(userService.findUsersForSmurfLookup(anyString(), anyCollection(), anyInt())).thenReturn(crowd);
        view.thresholdChoice = SmurfVillageLookup.ThresholdChoice.EXCLUDE;
        lookup.configure(hashAndIp(1, true), 1);

        lookup.lookup("1", current);

        assertThat(view.excludedItems, hasSize(1));
        assertThat(view.excludedItems.getFirst().get("uniqueIdAssignments.uniqueId.hash"), is(HASH));
        assertThat(view.log(), containsString("[excluded] [hash] = [" + HASH + "] (added to exclusion list)"));
        verify(userService, never()).findUsersForSmurfLookup(anyString(), anyString(), anyInt(), anyInt(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void cancellingAtTheThresholdStopsTheRun() {
        PlayerFX current = player("1", null, HASH);
        List<PlayerFX> crowd = List.of(current, player("2", null, HASH), player("3", null, HASH));
        when(userService.findUsersForSmurfLookup(anyString(), anyCollection(), anyInt())).thenReturn(crowd);
        view.thresholdChoice = SmurfVillageLookup.ThresholdChoice.CANCEL;
        lookup.configure(hashAndIp(1, true), 1);

        lookup.lookup("1", current);

        assertThat(lookup.isCancelRequested(), is(true));
        assertThat(view.accounts, is(List.of()));
        assertThat(lookup.tryBeginRun(), is(true));
        assertThat(lookup.isCancelRequested(), is(false));
    }

    @Test
    void aSecondRunCannotStartOrClearTheStopOfTheFirst() {
        assertThat(lookup.tryBeginRun(), is(true));
        lookup.stop();

        assertThat(lookup.tryBeginRun(), is(false));
        assertThat(lookup.isCancelRequested(), is(true));

        lookup.endRun();
        assertThat(lookup.tryBeginRun(), is(true));
        assertThat(lookup.isCancelRequested(), is(false));
    }

    @Test
    void suppressNoMatchesListsOnlyTheValuesThatLeadToAnotherAccount() {
        PlayerFX current = player("1", null, "h1", "h2");
        PlayerFX related = player("2", null, "h1");
        when(userService.findUsersForSmurfLookup(anyString(), anyCollection(), anyInt()))
                .thenReturn(List.of(current, related));
        lookup.configure(hashAndIp(10, false, true), 1);

        lookup.lookup("1", current);

        String log = view.log();
        assertThat(log, containsString("[hash]  h1"));
        assertThat(log.contains("h2"), is(false));
    }

    @Test
    void aValueAnotherWorkerFailedToQueryIsQueriedByTheAccountThatWaitedForIt() throws InterruptedException {
        java.util.Map<String, PlayerFX> accounts = new java.util.LinkedHashMap<>();
        accounts.put("1", player("1", null, HASH));
        accounts.put("2", player("2", null, HASH));
        java.util.concurrent.CountDownLatch bothStarted = new java.util.concurrent.CountDownLatch(2);
        view.onProcessingPlayer = playerId -> bothStarted.countDown();
        AtomicInteger calls = new AtomicInteger();
        when(userService.findUsersForSmurfLookup(anyString(), anyCollection(), anyInt())).thenAnswer(invocation -> {
            if (calls.incrementAndGet() == 1) {
                // Fail only once the other account has found this value claimed and is waiting for it.
                bothStarted.await();
                Thread.sleep(200);
                throw new ResourceAccessException("connection reset");
            }
            return List.of();
        });
        lookup.configure(hashAndIp(10, false), 2);
        lookup.tryBeginRun();

        lookup.runBulk(accounts, false, new AtomicInteger(), progress -> {}, () -> false, checked -> {});

        verify(userService, times(2)).findUsersForSmurfLookup(anyString(), anyCollection(), anyInt());
    }

    @Test
    void valuesOfALookupThatFailedStayAvailableForTheNextAccount() {
        when(userService.findUsersForSmurfLookupAnyOf(anyMap(), anyInt()))
                .thenThrow(new ResourceAccessException("connection reset"))
                .thenReturn(List.of());
        lookup.configure(hashAndIp(10, false), 1);

        lookup.lookup("1", player("1", IP, HASH));
        lookup.lookup("2", player("2", IP, HASH));

        // The second account shares both values; they were never queried, so it queries them again.
        verify(userService, times(2)).findUsersForSmurfLookupAnyOf(anyMap(), anyInt());
    }

    @Test
    void cancelAtTheThresholdLiftsAPauseSoWaitingWorkersEnd() {
        PlayerFX current = player("1", null, HASH);
        List<PlayerFX> crowd = List.of(current, player("2", null, HASH), player("3", null, HASH));
        when(userService.findUsersForSmurfLookup(anyString(), anyCollection(), anyInt())).thenReturn(crowd);
        view.thresholdChoice = SmurfVillageLookup.ThresholdChoice.CANCEL;
        view.pauseWhileAsking = lookup;
        lookup.configure(hashAndIp(1, true), 1);

        lookup.lookup("1", current);

        assertThat(view.pauseClearedCalls, is(1));
        // Not paused anymore: toggling pauses again.
        assertThat(lookup.togglePause(), is(true));
    }

    @Test
    void aFailedExclusionSaveIsNotReportedAsAdded() {
        PlayerFX current = player("1", null, HASH);
        List<PlayerFX> crowd = List.of(current, player("2", null, HASH), player("3", null, HASH));
        when(userService.findUsersForSmurfLookup(anyString(), anyCollection(), anyInt())).thenReturn(crowd);
        view.thresholdChoice = SmurfVillageLookup.ThresholdChoice.EXCLUDE;
        view.exclusionSaves = false;
        lookup.configure(hashAndIp(1, true), 1);

        lookup.lookup("1", current);

        assertThat(view.log(), containsString("saving it to the exclusion list failed"));
        assertThat(view.log().contains("(added to exclusion list)"), is(false));
    }

    @Test
    void stopDuringABulkRunSendsNothingMoreAndSaysSoOnce() throws InterruptedException {
        java.util.Map<String, PlayerFX> accounts = new java.util.LinkedHashMap<>();
        for (int i = 1; i <= 5; i++) {
            accounts.put(String.valueOf(i), player(String.valueOf(i), "198.51.100." + i, HASH + i));
        }
        when(userService.findUsersForSmurfLookupAnyOf(anyMap(), anyInt())).thenAnswer(invocation -> {
            lookup.stop();
            return List.of();
        });
        lookup.configure(hashAndIp(10, false), 1);
        lookup.tryBeginRun();

        SmurfVillageLookup.BulkResult result = lookup.runBulk(accounts, false, new AtomicInteger(),
                progress -> {}, () -> false, checked -> {});

        assertThat(result.cancelled(), is(true));
        verify(userService, times(1)).findUsersForSmurfLookupAnyOf(anyMap(), anyInt());
        String log = view.log();
        assertThat(log.indexOf("[cancelled]"), is(log.lastIndexOf("[cancelled]")));
        assertThat(log, containsString("[cancelled]"));
    }

    @Test
    void pauseAndResumeAreLoggedOnceRightAway() {
        lookup.togglePause();
        lookup.togglePause();

        assertThat(view.log(), containsString("[paused]"));
        assertThat(view.log(), containsString("[resumed]"));
    }

    private static final class RecordingView implements SmurfVillageLookup.View {
        final List<String> logEntries = Collections.synchronizedList(new ArrayList<>());
        final List<PlayerFX> accounts = Collections.synchronizedList(new ArrayList<>());
        final List<Map<String, Object>> excludedItems = new ArrayList<>();
        SmurfVillageLookup.ThresholdChoice thresholdChoice = SmurfVillageLookup.ThresholdChoice.CONTINUE;
        boolean exclusionSaves = true;
        int pauseClearedCalls;
        /** Pauses this lookup while the prompt is open, as a moderator can. */
        SmurfVillageLookup pauseWhileAsking;

        String log() {
            return String.join("", logEntries);
        }

        @Override
        public void appendLog(String text) {
            logEntries.add(text);
        }

        java.util.function.Consumer<String> onProcessingPlayer = playerId -> {};

        @Override
        public void showProcessingPlayer(String playerId) {
            onProcessingPlayer.accept(playerId);
        }

        @Override
        public void showProcessingItem(String text) {
        }

        @Override
        public void addAccount(PlayerFX player) {
            if (!accounts.contains(player)) {
                accounts.add(player);
            }
        }

        @Override
        public SmurfVillageLookup.ThresholdChoice askThreshold(String displayName, String value, int threshold) {
            if (pauseWhileAsking != null) {
                pauseWhileAsking.togglePause();
            }
            return thresholdChoice;
        }

        @Override
        public void showRelatedAccounts(Supplier<List<PlayerFX>> loader, String displayName, String value,
                                        AtomicInteger loadedCount) {
        }

        @Override
        public boolean saveExcludedItem(Map<String, Object> excludedItem) {
            if (exclusionSaves) {
                excludedItems.add(excludedItem);
            }
            return exclusionSaves;
        }

        @Override
        public void pauseCleared() {
            pauseClearedCalls++;
        }
    }
}
