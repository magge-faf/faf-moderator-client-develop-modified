package com.faforever.moderatorclient.irc;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListSet;

final class UserManager {
    private final Map<String, NavigableSet<String>> usersByChannel = new ConcurrentHashMap<>();
    private final Map<String, NavigableSet<String>> pendingNamesByChannel = new ConcurrentHashMap<>();

    /** Nicks of connected users in lower case. Everyone else in a channel is an account the server keeps there. */
    private final Set<String> onlineNicks = ConcurrentHashMap.newKeySet();
    private final Set<String> channelsWithKnownPresence = ConcurrentHashMap.newKeySet();

    void setOnline(String nick, boolean online) {
        if (online) {
            onlineNicks.add(presenceKey(nick));
        } else {
            onlineNicks.remove(presenceKey(nick));
        }
    }

    void markPresenceKnown(String channel) {
        channelsWithKnownPresence.add(channel);
    }

    boolean isPresenceKnown(String channel) {
        return channelsWithKnownPresence.contains(channel);
    }

    List<String> onlineOf(List<String> users) {
        return users.stream().filter(user -> onlineNicks.contains(presenceKey(user))).toList();
    }

    private static String presenceKey(String nick) {
        return stripPrefix(nick).toLowerCase(Locale.ROOT);
    }

    void ensureChannel(String channel) {
        usersByChannel.computeIfAbsent(channel, ignored -> new ConcurrentSkipListSet<>(String.CASE_INSENSITIVE_ORDER));
    }

    void replaceUsers(String channel, Collection<String> users) {
        NavigableSet<String> normalized = new ConcurrentSkipListSet<>(String.CASE_INSENSITIVE_ORDER);
        if (users != null) {
            users.stream()
                    .map(UserManager::normalizeNick)
                    .filter(nick -> !nick.isBlank())
                    .forEach(normalized::add);
        }
        pendingNamesByChannel.remove(channel);
        usersByChannel.put(channel, normalized);
    }

    void addUser(String channel, String nick) {
        ensureChannel(channel);
        String normalized = normalizeNick(nick);
        if (!normalized.isBlank()) {
            usersByChannel.get(channel).add(normalized);
            pendingNamesByChannel.computeIfPresent(channel, (ignored, users) -> {
                users.add(normalized);
                return users;
            });
        }
    }

    void removeUser(String channel, String nick) {
        String normalized = normalizeNick(nick);
        if (normalized.isBlank()) {
            return;
        }
        NavigableSet<String> users = usersByChannel.get(channel);
        if (users != null) {
            removeMember(users, normalized);
        }
        NavigableSet<String> pendingUsers = pendingNamesByChannel.get(channel);
        if (pendingUsers != null) {
            removeMember(pendingUsers, normalized);
        }
    }

    void renameUser(String oldNick, String newNick) {
        String normalizedOld = normalizeNick(oldNick);
        String normalizedNew = normalizeNick(newNick);
        if (normalizedOld.isBlank() || normalizedNew.isBlank()) {
            return;
        }
        if (onlineNicks.remove(presenceKey(oldNick))) {
            onlineNicks.add(presenceKey(newNick));
        }
        usersByChannel.values().forEach(users -> renameMember(users, normalizedOld, normalizedNew));
        pendingNamesByChannel.values().forEach(users -> renameMember(users, normalizedOld, normalizedNew));
    }

    /** Members are listed with their prefix, for example "@Alice", while the server's events name only "Alice". */
    private static void renameMember(NavigableSet<String> users, String oldNick, String newNick) {
        users.stream().filter(user -> isMember(user, oldNick)).toList().forEach(user -> {
            String prefix = user.substring(0, user.length() - stripPrefix(user).length());
            users.remove(user);
            users.add(prefix + stripPrefix(newNick));
        });
    }

    private static void removeMember(NavigableSet<String> users, String nick) {
        users.removeIf(user -> isMember(user, nick));
    }

    private static boolean isMember(String user, String nick) {
        return stripPrefix(user).equalsIgnoreCase(stripPrefix(nick));
    }

    void promoteUserPrefix(String channel, String nick, String prefix) {
        String normalizedNick = normalizeNick(nick);
        String prefixedNick = normalizeNick(prefix + nick);
        if (normalizedNick.isBlank() || prefixedNick.isBlank()) {
            return;
        }
        NavigableSet<String> users = usersByChannel.get(channel);
        if (users != null) {
            users.removeIf(user -> stripPrefix(user).equalsIgnoreCase(normalizedNick));
            users.add(prefixedNick);
        }
        NavigableSet<String> pendingUsers = pendingNamesByChannel.get(channel);
        if (pendingUsers != null) {
            pendingUsers.removeIf(user -> stripPrefix(user).equalsIgnoreCase(normalizedNick));
            pendingUsers.add(prefixedNick);
        }
    }

    void demoteUserPrefix(String channel, String nick) {
        String normalizedNick = normalizeNick(nick);
        if (normalizedNick.isBlank()) {
            return;
        }
        NavigableSet<String> users = usersByChannel.get(channel);
        if (users != null) {
            users.removeIf(user -> stripPrefix(user).equalsIgnoreCase(normalizedNick));
            users.add(normalizedNick);
        }
        NavigableSet<String> pendingUsers = pendingNamesByChannel.get(channel);
        if (pendingUsers != null) {
            pendingUsers.removeIf(user -> stripPrefix(user).equalsIgnoreCase(normalizedNick));
            pendingUsers.add(normalizedNick);
        }
    }

    void removeUserEverywhere(String nick) {
        String normalized = normalizeNick(nick);
        if (normalized.isBlank()) {
            return;
        }
        onlineNicks.remove(presenceKey(nick));
        usersByChannel.values().forEach(users -> removeMember(users, normalized));
        pendingNamesByChannel.values().forEach(users -> removeMember(users, normalized));
    }

    void startNames(String channel) {
        ensureChannel(channel);
        channelsWithKnownPresence.remove(channel);
        pendingNamesByChannel.put(channel, new ConcurrentSkipListSet<>(String.CASE_INSENSITIVE_ORDER));
    }

    void addName(String channel, String nick) {
        String normalized = normalizeNick(nick);
        if (normalized.isBlank()) {
            return;
        }
        pendingNamesByChannel.computeIfAbsent(channel, ignored -> new ConcurrentSkipListSet<>(String.CASE_INSENSITIVE_ORDER)).add(normalized);
    }

    void completeNames(String channel) {
        NavigableSet<String> pendingUsers = pendingNamesByChannel.remove(channel);
        if (pendingUsers != null) {
            usersByChannel.put(channel, new ConcurrentSkipListSet<>(pendingUsers));
        }
    }

    List<String> channelsContaining(String nick) {
        String normalized = normalizeNick(nick);
        if (normalized.isBlank()) {
            return List.of();
        }

        LinkedHashSet<String> channels = new LinkedHashSet<>();
        usersByChannel.forEach((channel, users) -> {
            if (users.stream().anyMatch(user -> stripPrefix(user).equalsIgnoreCase(normalized))) {
                channels.add(channel);
            }
        });
        return List.copyOf(channels);
    }

    List<String> getUsers(String channel) {
        NavigableSet<String> users = usersByChannel.get(channel);
        if (users == null) {
            return List.of();
        }
        return new ArrayList<>(users);
    }

    void clear() {
        usersByChannel.clear();
        onlineNicks.clear();
        channelsWithKnownPresence.clear();
        pendingNamesByChannel.clear();
    }

    private static String normalizeNick(String nick) {
        return nick == null ? "" : nick.trim();
    }

    public static String stripPrefix(String nick) {
        String normalized = normalizeNick(nick);
        if (!normalized.isBlank() && "@&~%+".indexOf(normalized.charAt(0)) >= 0) {
            return normalized.substring(1);
        }
        return normalized;
    }
}
