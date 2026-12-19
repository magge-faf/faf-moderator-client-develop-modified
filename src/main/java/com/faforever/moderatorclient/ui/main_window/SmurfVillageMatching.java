package com.faforever.moderatorclient.ui.main_window;

import com.faforever.commons.api.dto.BanStatus;
import com.faforever.moderatorclient.ui.domain.BanInfoFX;
import com.faforever.moderatorclient.ui.domain.PlayerFX;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Pure helpers of the Smurf Village lookup: matching accounts to queried values and formatting the log. */
final class SmurfVillageMatching {
    private static final DateTimeFormatter BAN_EXPIRY_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private SmurfVillageMatching() {
    }

    /**
     * The queried values {@code player} has for {@code attribute}. Compared like the API's string filter, which
     * ignores case, so a combined lookup groups accounts the same way as one request per attribute would.
     */
    static List<String> matchingValues(PlayerFX player, SmurfLookupAttribute attribute, Collection<String> queriedValues) {
        Set<String> playerValues = attribute.values(player);
        if (playerValues.isEmpty()) {
            return List.of();
        }
        return queriedValues.stream()
                .filter(value -> playerValues.stream().anyMatch(value::equalsIgnoreCase))
                .distinct()
                .toList();
    }

    /**
     * Splits a combined lookup result into the accounts matched per attribute, or {@code null} if an account
     * other than the checked one matches none of the queried values (the server matched it in a way this
     * comparison does not know), in which case the groups cannot be trusted.
     */
    static Map<SmurfLookupAttribute, List<PlayerFX>> groupByMatchedAttribute(
            List<PlayerFX> users, Map<SmurfLookupAttribute, Set<String>> valuesByAttribute, String currentPlayerId) {
        Map<SmurfLookupAttribute, List<PlayerFX>> matchesByAttribute = new EnumMap<>(SmurfLookupAttribute.class);
        valuesByAttribute.keySet().forEach(attribute -> matchesByAttribute.put(attribute, new ArrayList<>()));
        for (PlayerFX user : users) {
            boolean matched = false;
            for (Map.Entry<SmurfLookupAttribute, Set<String>> entry : valuesByAttribute.entrySet()) {
                if (!matchingValues(user, entry.getKey(), entry.getValue()).isEmpty()) {
                    matchesByAttribute.get(entry.getKey()).add(user);
                    matched = true;
                }
            }
            if (!matched && !Objects.equals(user.getId(), currentPlayerId)) {
                return null;
            }
        }
        return matchesByAttribute;
    }

    /** The accounts in {@code users} other than {@code currentPlayerId}, each once, in result order. */
    static List<PlayerFX> otherAccounts(List<PlayerFX> users, String currentPlayerId) {
        Map<String, PlayerFX> deduplicated = new LinkedHashMap<>();
        for (PlayerFX player : users) {
            if (player.getId() != null) {
                deduplicated.putIfAbsent(player.getId(), player);
            }
        }
        return deduplicated.values().stream()
                .filter(player -> !player.getId().equals(currentPlayerId))
                .toList();
    }

    /**
     * How many accounts to fetch to tell whether a value exceeds {@code threshold}. The checked account is
     * stripped from the result before comparing, so when it can be part of the result it needs its own slot,
     * otherwise it could hide a truncated other account and with it a real threshold breach.
     */
    static int thresholdProbeLimit(int threshold, boolean probeIncludesCurrentPlayer) {
        if (threshold >= Integer.MAX_VALUE - 1) {
            return Integer.MAX_VALUE;
        }
        int limit = threshold + 1;
        return Math.max(1, probeIncludesCurrentPlayer ? limit + 1 : limit);
    }

    /** Header for the values of one attribute: the values themselves, or their count if there are many. */
    static String lookupHeader(String displayName, Collection<String> values) {
        List<String> orderedValues = new ArrayList<>(values);
        if (orderedValues.size() <= 3) {
            return String.format("\n[%s]  %s", displayName, String.join("|", orderedValues));
        }
        return String.format("\n[%s]  %d values queried", displayName, orderedValues.size());
    }

    static boolean isBanned(PlayerFX player) {
        return activeBan(player) != null;
    }

    /** One log line for a related account: {@code +} active, {@code -} permanently or {@code ~} temporarily banned. */
    static String accountLine(PlayerFX player) {
        BanInfoFX ban = activeBan(player);
        String prefix;
        String status;
        if (ban == null) {
            prefix = "+";
            status = "ACTIVE";
        } else if (ban.getExpiresAt() == null) {
            prefix = "-";
            status = "PERM-BANNED";
        } else {
            prefix = "~";
            status = "TEMP-BANNED until " + ban.getExpiresAt().format(BAN_EXPIRY_FORMAT);
        }
        return String.format("\n    %s  %s  id: %s   %s", prefix, player.getLogin(), player.getId(), status);
    }

    private static BanInfoFX activeBan(PlayerFX player) {
        return player.getBans().stream()
                .filter(ban -> ban.getBanStatus() == BanStatus.BANNED)
                .findFirst()
                .orElse(null);
    }
}
