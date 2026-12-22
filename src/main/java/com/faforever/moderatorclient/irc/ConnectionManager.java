package com.faforever.moderatorclient.irc;

import com.faforever.moderatorclient.irc.network.WebsocketNetworkHandler;
import lombok.extern.slf4j.Slf4j;
import org.kitteh.irc.client.library.Client;
import org.kitteh.irc.client.library.defaults.listener.DefaultListeners;
import org.kitteh.irc.client.library.feature.EventListenerSupplier;
import org.kitteh.irc.client.library.feature.auth.SaslPlain;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

@Slf4j
final class ConnectionManager {
    /** Marks the replies to our own presence requests. */
    static final String WHO_TOKEN = "71";

    /**
     * The library copies every member of a channel for each line it receives there. #aeolus has thousands of members,
     * so processing its member list took many minutes and held back all messages. Without these listeners the
     * library does not collect the members; {@link UserManager} does. CHGHOST and SETNAME fail for unknown users.
     */
    private static final List<EventListenerSupplier> LIBRARY_LISTENERS = Arrays.stream(DefaultListeners.values())
            .filter(listener -> !EnumSet.of(DefaultListeners.NAMES, DefaultListeners.WHO,
                    DefaultListeners.CHGHOST, DefaultListeners.SETNAME).contains(listener))
            .map(EventListenerSupplier.class::cast)
            .toList();

    private final AtomicReference<Client> clientRef = new AtomicReference<>();

    void connect(IrcConfiguration configuration, String username, String ircToken, Object eventListener,
                 Consumer<String> inputListener,
                 Consumer<String> outputListener, Consumer<Exception> exceptionListener) {
        if (ircToken == null || ircToken.isBlank()) {
            throw new IllegalArgumentException("IRC token is required and cannot be null or blank");
        }

        Client.WithManagement client = createClient(configuration, username, eventListener, inputListener, outputListener, exceptionListener);
        client.getAuthManager().addProtocol(new SaslPlain(client, "%s@FAF".formatted(username), "token:%s".formatted(ircToken)));

        Client previous = clientRef.getAndSet(client);
        if (previous != null) {
            safeShutdown(previous, "Replacing IRC connection");
        }

        client.connect();
    }

    /** Creates the client without connecting it. */
    static Client.WithManagement createClient(IrcConfiguration configuration, String username, Object eventListener,
                                              Consumer<String> inputListener, Consumer<String> outputListener,
                                              Consumer<Exception> exceptionListener) {
        Client.WithManagement client = (Client.WithManagement) Client.builder()
                .name("faf-moderator-client")
                .nick(configuration.nickname())
                .user(username)
                .realName(username)
                .server()
                .host(configuration.host())
                .port(configuration.port(), Client.Builder.Server.SecurityType.SECURE)
                .then()
                .listeners()
                .input(inputListener)
                .output(outputListener)
                .exception(exceptionListener)
                .then()
                .management()
                .networkHandler(WebsocketNetworkHandler.getInstance())
                .eventListeners(LIBRARY_LISTENERS)
                .then()
                .build();
        client.getActorTracker().setQueryChannelInformation(false);
        client.getEventManager().registerEventListener(eventListener);
        return client;
    }

    Optional<Client> getClient() {
        return Optional.ofNullable(clientRef.get());
    }

    void disconnect(String reason) {
        Client client = clientRef.getAndSet(null);
        if (client != null) {
            safeShutdown(client, reason);
        }
    }

    void addChannel(String channel) {
        getClient().ifPresent(client -> client.addChannel(channel));
    }

    void removeChannel(String channel, String reason) {
        getClient().ifPresent(client -> client.removeChannel(channel, reason));
    }

    void sendMessage(String channel, String message) {
        getClient().ifPresent(client -> client.sendMessage(channel, message));
    }

    void sendRawLine(String rawLine) {
        getClient().ifPresent(client -> client.sendRawLine(rawLine));
    }

    /** Asks who in the channel is connected; one short line per member if the server supports WHOX. */
    void requestPresence(String channel) {
        getClient().ifPresent(client -> client.sendRawLine(client.getServerInfo().hasWhoXSupport()
                ? "WHO " + channel + " %tnf," + WHO_TOKEN
                : "WHO " + channel));
    }

    private void safeShutdown(Client client, String reason) {
        try {
            client.shutdown(reason);
        } catch (RuntimeException ex) {
            log.warn("Failed to shutdown IRC client cleanly", ex);
        }
    }
}
