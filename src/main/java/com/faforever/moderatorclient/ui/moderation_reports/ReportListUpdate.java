package com.faforever.moderatorclient.ui.moderation_reports;

import com.faforever.moderatorclient.ui.domain.AbstractEntityFX;
import com.faforever.moderatorclient.ui.domain.BanInfoFX;
import com.faforever.moderatorclient.ui.domain.ModerationReportFX;
import com.faforever.moderatorclient.ui.domain.PlayerFX;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Brings already loaded reports up to date with what changed on the server since they were loaded. */
final class ReportListUpdate {

    /**
     * Changes are requested from this long before the newest known one. A day costs few extra reports, and covers
     * changes made while the previous load was running and time zone differences.
     */
    private static final Duration OVERLAP = Duration.ofDays(1);

    private ReportListUpdate() {
    }

    /**
     * From when on changes have to be requested after these reports were loaded. Only for reports as the server sent
     * them: one edited here has a time of the PC clock, and a clock that is ahead would hide the changes in between.
     */
    static Optional<Instant> changesNeededSince(Collection<ModerationReportFX> loadedReports) {
        return loadedReports.stream()
                .map(AbstractEntityFX::getUpdateTime)
                .filter(Objects::nonNull)
                .map(OffsetDateTime::toInstant)
                .max(Comparator.naturalOrder())
                .map(newest -> newest.minus(OVERLAP));
    }

    /** The loaded reports with changed ones replaced and new ones added, newest first. */
    static List<ModerationReportFX> merge(Collection<ModerationReportFX> loaded, Collection<ModerationReportFX> changed) {
        Map<String, ModerationReportFX> byId = new HashMap<>();
        loaded.forEach(report -> byId.put(report.getId(), report));
        changed.forEach(report -> byId.put(report.getId(), report));
        List<ModerationReportFX> merged = new ArrayList<>(byId.values());
        merged.sort(Comparator.comparingLong((ModerationReportFX report) -> Long.parseLong(report.getId())).reversed());
        return merged;
    }

    /**
     * Puts changed bans on the reporters and offenders they belong to, because banning a player does not change the
     * player's reports. A known ban is replaced in its place, a new one becomes the player's latest.
     */
    static void applyBans(Collection<ModerationReportFX> reports, Collection<BanInfoFX> changedBans) {
        Map<String, List<BanInfoFX>> bansByPlayerId = new HashMap<>();
        changedBans.stream()
                .filter(ban -> ban.getPlayer() != null)
                .sorted(Comparator.comparingLong(ban -> Long.parseLong(ban.getId())))
                .forEach(ban -> bansByPlayerId.computeIfAbsent(ban.getPlayer().getId(), id -> new ArrayList<>()).add(ban));
        if (bansByPlayerId.isEmpty()) {
            return;
        }
        for (ModerationReportFX report : reports) {
            applyBans(report.getReporter(), bansByPlayerId);
            report.getReportedUsers().forEach(offender -> applyBans(offender, bansByPlayerId));
        }
    }

    private static void applyBans(PlayerFX player, Map<String, List<BanInfoFX>> bansByPlayerId) {
        if (player == null) {
            return;
        }
        for (BanInfoFX ban : bansByPlayerId.getOrDefault(player.getId(), List.of())) {
            int known = player.getBans().indexOf(ban); // entities are equal by id
            if (known >= 0) {
                player.getBans().set(known, ban);
            } else {
                player.getBans().add(ban);
            }
        }
    }
}
