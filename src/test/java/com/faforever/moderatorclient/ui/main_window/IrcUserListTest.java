package com.faforever.moderatorclient.ui.main_window;

import com.faforever.moderatorclient.irc.IrcChannelSnapshot;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class IrcUserListTest {
    private static final List<String> MEMBERS = List.of("@Mod", "Alpha", "Bravo", "Charlie");

    @Test
    void hidesOfflineMembersUnlessTheyAreAskedFor() {
        Set<String> offline = IrcChatController.offlineUsers(snapshot(true));

        assertEquals(List.of("@Mod", "Bravo"), IrcChatController.visibleUsers(MEMBERS, offline, false, ""));
        assertEquals(List.of("@Mod", "Bravo", "Alpha", "Charlie"), IrcChatController.visibleUsers(MEMBERS, offline, true, ""));
        assertEquals(List.of("Alpha"), IrcChatController.visibleUsers(MEMBERS, offline, true, "alp"));
    }

    @Test
    void showsEveryoneWhileItIsUnknownWhoIsOnline() {
        Set<String> offline = IrcChatController.offlineUsers(snapshot(false));

        assertEquals(MEMBERS, IrcChatController.visibleUsers(MEMBERS, offline, false, null));
    }

    @Test
    void headerCountsOnlineAndOfflineMembers() {
        assertEquals("Users (2 online)", IrcChatController.usersHeader(snapshot(true), false));
        assertEquals("Users (2 online, 2 offline)", IrcChatController.usersHeader(snapshot(true), true));
        assertEquals("Users (4, checking who is online)", IrcChatController.usersHeader(snapshot(false), false));
    }

    private static IrcChannelSnapshot snapshot(boolean presenceKnown) {
        return new IrcChannelSnapshot("#aeolus", "", true, 0, MEMBERS, List.of("@Mod", "Bravo"), presenceKnown, List.of());
    }
}
