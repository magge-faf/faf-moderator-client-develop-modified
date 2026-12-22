package com.faforever.moderatorclient.irc;

import com.faforever.moderatorclient.api.FafUserCommunicationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.kitteh.irc.client.library.Client;
import org.mockito.Mockito;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Feeds server lines through the real IRC library, without a connection. */
class IrcLargeChannelTest {
    private static final int MEMBERS = 16_000;

    private final List<Exception> exceptions = new CopyOnWriteArrayList<>();
    private IrcClientService service;
    private Client.WithManagement client;

    @BeforeEach
    void joinLargeChannel() {
        service = new IrcClientService(Mockito.mock(FafUserCommunicationService.class));
        service.joinChannel("#aeolus");
        client = ConnectionManager.createClient(new IrcConfiguration("localhost", 443, "me", false, Set.of("#aeolus")),
                "me", service, line -> { }, line -> { }, exceptions::add);

        client.processLine(":me!me@host JOIN #aeolus");
        for (int start = 0; start < MEMBERS; start += 10) {
            client.processLine(":server 353 me = #aeolus :" + IntStream.range(start, start + 10)
                    .mapToObj(index -> "player" + index + "!user@host").collect(Collectors.joining(" ")));
        }
        client.processLine(":server 366 me #aeolus :End of NAMES list");
    }

    @AfterEach
    void shutdown() {
        client.shutdown();
        service.destroy();
    }

    @Test
    void messagesAreNotHeldBackByAHugeMemberList() {
        for (int index = 0; index < 500; index++) {
            client.processLine(":player" + index + "!user@host PRIVMSG #aeolus :hello " + index);
        }

        await(() -> chatMessages() == 500);
        assertEquals(MEMBERS + 1, channel().users().size());
        assertEquals(List.of(), exceptions);
    }

    @Test
    void membersStayCurrentAfterNickChangeQuitPartAndKick() {
        client.processLine(":player1!user@host NICK renamed");
        client.processLine(":player2!user@host QUIT :bye");
        client.processLine(":player3!user@host PART #aeolus");
        client.processLine(":op!user@host KICK #aeolus player4 :reason");
        client.processLine(":player5!user@host CHGHOST user other.host");
        client.processLine(":player5!user@host PRIVMSG #aeolus :last");

        await(() -> chatMessages() == 1);
        List<String> users = channel().users();
        assertTrue(users.contains("renamed"));
        assertEquals(List.of(), users.stream().filter(Set.of("player1", "player2", "player3")::contains).toList());
        assertEquals(List.of(), exceptions);
    }

    @Test
    void onlyConnectedMembersAreOnline() {
        assertFalse(channel().presenceKnown());
        for (int index = 0; index < MEMBERS; index++) {
            client.processLine(":server 352 me #aeolus user host server player" + index + (index < 400 ? " H" : " G") + " :0 name");
        }
        client.processLine(":server 315 me #aeolus :End of WHO list");
        client.processLine(":player0!user@host AWAY :disconnected");
        client.processLine(":player500!user@host AWAY");
        client.processLine(":player501!user@host JOIN #aeolus");
        client.processLine(":player1!user@host NICK renamed");
        client.processLine(":player2!user@host QUIT :bye");
        client.processLine(":server 354 me 71 player502 H");
        client.processLine(":player5!user@host PRIVMSG #aeolus :last");

        await(() -> chatMessages() == 1);
        List<String> online = channel().onlineUsers();
        assertTrue(channel().presenceKnown());
        assertEquals(MEMBERS, channel().users().size()); // "me" joined, player2 quit
        assertTrue(online.containsAll(List.of("me", "player500", "player501", "player502", "renamed")));
        assertEquals(List.of(), online.stream().filter(Set.of("player0", "player1", "player2", "player600")::contains).toList());
        assertEquals(400 - 2 + 4, online.size());
        assertEquals(List.of(), exceptions);
    }

    private IrcChannelSnapshot channel() {
        return service.getChannelSnapshot("#aeolus").orElseThrow();
    }

    private long chatMessages() {
        return channel().history().stream().filter(entry -> entry.kind() == IrcMessageKind.CHAT).count();
    }

    private static void await(BooleanSupplier condition) {
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            while (!condition.getAsBoolean()) {
                Thread.sleep(20);
            }
        });
    }
}
