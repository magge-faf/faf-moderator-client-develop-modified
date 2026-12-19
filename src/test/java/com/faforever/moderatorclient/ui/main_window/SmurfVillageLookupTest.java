package com.faforever.moderatorclient.ui.main_window;

import com.faforever.moderatorclient.api.domain.UserService;
import com.faforever.moderatorclient.ui.domain.PlayerFX;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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

    // Values unlikely to be on a developer's real exclusion list, which the lookup reads from disk.
    private static final String HASH = "smurf-village-test-hash";
    private static final String IP = "203.0.113.77";

    private final UserService userService = mock(UserService.class);
    private final RecordingView view = new RecordingView();
    private final SmurfVillageLookup lookup = new SmurfVillageLookup(userService, view);

    private static SmurfLookupSettings hashAndIp(int threshold, boolean prompt) {
        return new SmurfLookupSettings(
                false, true, true, false, false, false, false, false, false,
                threshold, prompt, false, false, false, false);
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
        lookup.clearStopRequest();
        assertThat(lookup.isCancelRequested(), is(false));
    }

    @Test
    void stopEndsTheAccountLoopOnce() {
        assertThat(lookup.mayContinueWithNextAccount(), is(true));
        lookup.stop();
        assertThat(lookup.mayContinueWithNextAccount(), is(false));
        assertThat(lookup.mayContinueWithNextAccount(), is(true));
    }

    private static final class RecordingView implements SmurfVillageLookup.View {
        final List<String> logEntries = Collections.synchronizedList(new ArrayList<>());
        final List<PlayerFX> accounts = Collections.synchronizedList(new ArrayList<>());
        final List<Map<String, Object>> excludedItems = new ArrayList<>();
        SmurfVillageLookup.ThresholdChoice thresholdChoice = SmurfVillageLookup.ThresholdChoice.CONTINUE;

        String log() {
            return String.join("", logEntries);
        }

        @Override
        public void appendLog(String text) {
            logEntries.add(text);
        }

        @Override
        public void showProcessingPlayer(String playerId) {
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
            return thresholdChoice;
        }

        @Override
        public void showRelatedAccounts(Supplier<List<PlayerFX>> loader, String displayName, String value,
                                        AtomicInteger loadedCount) {
        }

        @Override
        public void saveExcludedItem(Map<String, Object> excludedItem) {
            excludedItems.add(excludedItem);
        }
    }
}
