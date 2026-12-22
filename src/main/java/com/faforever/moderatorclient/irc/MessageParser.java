package com.faforever.moderatorclient.irc;

import org.kitteh.irc.client.library.element.MessageTag.MsgId;
import org.kitteh.irc.client.library.element.MessageTag.Time;
import org.kitteh.irc.client.library.event.helper.ServerMessageEvent;
import org.kitteh.irc.client.library.event.channel.ChannelJoinEvent;
import org.kitteh.irc.client.library.event.channel.ChannelMessageEvent;
import org.kitteh.irc.client.library.event.channel.ChannelPartEvent;
import org.kitteh.irc.client.library.event.channel.ChannelTopicEvent;
import org.kitteh.irc.client.library.event.client.ClientReceiveNumericEvent;
import org.kitteh.irc.client.library.event.user.UserNickChangeEvent;
import org.kitteh.irc.client.library.event.user.UserQuitEvent;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

final class MessageParser {
    IrcChannelMessageEvent parseMessage(ChannelMessageEvent event, String selfNick) {
        return new IrcChannelMessageEvent(
                event.getChannel().getName(),
                event.getActor().getNick(),
                event.getMessage(),
                event.getTag("msgid", MsgId.class).map(MsgId::getId).orElse(null),
                IrcMessageKind.CHAT,
                event.getActor().getNick().equalsIgnoreCase(selfNick),
                false,
                resolveTimestamp(event)
        );
    }

    IrcChannelNotificationEvent parseJoin(ChannelJoinEvent event) {
        return new IrcChannelNotificationEvent(
                event.getChannel().getName(),
                IrcChannelNotificationType.JOIN,
                event.getUser().getNick(),
                null,
                event.getUser().getNick() + " joined " + event.getChannel().getName(),
                resolveTimestamp(event)
        );
    }

    IrcChannelNotificationEvent parsePart(ChannelPartEvent event) {
        String partMessage = event.getMessage() == null || event.getMessage().isBlank()
                ? event.getUser().getNick() + " left " + event.getChannel().getName()
                : event.getUser().getNick() + " left " + event.getChannel().getName() + " (" + event.getMessage() + ")";
        return new IrcChannelNotificationEvent(
                event.getChannel().getName(),
                IrcChannelNotificationType.PART,
                event.getUser().getNick(),
                null,
                partMessage,
                resolveTimestamp(event)
        );
    }

    IrcChannelNotificationEvent parseQuit(String channel, UserQuitEvent event) {
        String quitMessage = event.getMessage() == null || event.getMessage().isBlank()
                ? event.getUser().getNick() + " quit"
                : event.getUser().getNick() + " quit (" + event.getMessage() + ")";
        return new IrcChannelNotificationEvent(
                channel,
                IrcChannelNotificationType.QUIT,
                event.getUser().getNick(),
                null,
                quitMessage,
                resolveTimestamp(event)
        );
    }

    IrcChannelNotificationEvent parseNickChange(String channel, UserNickChangeEvent event) {
        return new IrcChannelNotificationEvent(
                channel,
                IrcChannelNotificationType.NICK_CHANGE,
                event.getOldUser().getNick(),
                event.getNewUser().getNick(),
                event.getOldUser().getNick() + " is now known as " + event.getNewUser().getNick(),
                resolveTimestamp(event)
        );
    }

    IrcTopicEvent parseTopic(ChannelTopicEvent event) {
        String setter = event.getNewTopic().getSetter()
                .map(actor -> actor.getName())
                .orElse("");
        return new IrcTopicEvent(
                event.getChannel().getName(),
                event.getNewTopic().getValue().orElse(""),
                setter,
                resolveTimestamp(event)
        );
    }

    IrcUserListEvent parseUserList(String channel, List<String> users) {
        return new IrcUserListEvent(channel, List.copyOf(users), Instant.now());
    }

    private Instant resolveTimestamp(ServerMessageEvent event) {
        return event.getTag("time", Time.class).map(Time::getTime).orElse(Instant.now());
    }

    /** One line of the NAMES reply, which the server sends after a join. Prefixes and hosts are left out. */
    Optional<ChannelNames> parseNames(ClientReceiveNumericEvent event) {
        List<String> parameters = event.getParameters();
        if (event.getNumeric() != 353 || parameters.size() < 4) {
            return Optional.empty();
        }

        List<String> nicks = Arrays.stream(parameters.get(3).split(" "))
                .map(MessageParser::nickOfNamesEntry)
                .filter(nick -> !nick.isBlank())
                .toList();
        return Optional.of(new ChannelNames(IrcConfiguration.normalizeChannel(parameters.get(2)), nicks));
    }

    private static String nickOfNamesEntry(String entry) {
        int start = 0;
        while (start < entry.length() && "@&~%+".indexOf(entry.charAt(start)) >= 0) {
            start++;
        }
        int host = entry.indexOf('!', start);
        return host < 0 ? entry.substring(start) : entry.substring(start, host);
    }

    Optional<String> parseNamesComplete(ClientReceiveNumericEvent event) {
        if (event.getNumeric() != 366) {
            return Optional.empty();
        }

        List<String> parameters = event.getParameters();
        if (parameters.size() < 2) {
            return Optional.empty();
        }

        return Optional.of(IrcConfiguration.normalizeChannel(parameters.get(1)));
    }

    /**
     * One user of the reply to {@link ConnectionManager#requestPresence}. The server marks accounts without a
     * connection as away (G) and the others as here (H).
     */
    Optional<Presence> parsePresence(ClientReceiveNumericEvent event) {
        List<String> parameters = event.getParameters();
        if (event.getNumeric() == 354 && parameters.size() >= 4 && ConnectionManager.WHO_TOKEN.equals(parameters.get(1))) {
            return Optional.of(new Presence(parameters.get(2), !parameters.get(3).startsWith("G")));
        }
        if (event.getNumeric() == 352 && parameters.size() >= 7) {
            return Optional.of(new Presence(parameters.get(5), !parameters.get(6).startsWith("G")));
        }
        return Optional.empty();
    }

    Optional<String> parsePresenceComplete(ClientReceiveNumericEvent event) {
        if (event.getNumeric() != 315 || event.getParameters().size() < 2) {
            return Optional.empty();
        }
        return Optional.of(IrcConfiguration.normalizeChannel(event.getParameters().get(1)));
    }

    Optional<JoinFailure> parseJoinFailure(ClientReceiveNumericEvent event) {
        if (event.getNumeric() != 404 && event.getNumeric() != 471 && event.getNumeric() != 473
                && event.getNumeric() != 474 && event.getNumeric() != 475 && event.getNumeric() != 477) {
            return Optional.empty();
        }

        List<String> parameters = event.getParameters();
        if (parameters.isEmpty()) {
            return Optional.empty();
        }

        String channel = parameters.size() >= 2 ? parameters.get(1) : "";
        String message = parameters.get(parameters.size() - 1);
        return Optional.of(new JoinFailure(channel, message, event.getNumeric()));
    }

    record JoinFailure(String channel, String message, int numeric) {
    }

    record Presence(String nick, boolean online) {
    }

    record ChannelNames(String channel, List<String> nicks) {
    }
}
