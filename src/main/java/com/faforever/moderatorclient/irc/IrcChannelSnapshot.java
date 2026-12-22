package com.faforever.moderatorclient.irc;

import java.util.List;

/**
 * @param users         every member, including accounts the server keeps in the channel while they are not connected
 * @param onlineUsers   the members who are connected
 * @param presenceKnown whether the server has said who is connected
 */
public record IrcChannelSnapshot(
        String name,
        String topic,
        boolean joined,
        int unreadCount,
        List<String> users,
        List<String> onlineUsers,
        boolean presenceKnown,
        List<IrcMessageEntry> history
) {
}
