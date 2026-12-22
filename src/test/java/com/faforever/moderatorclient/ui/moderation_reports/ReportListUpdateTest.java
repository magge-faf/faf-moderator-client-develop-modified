package com.faforever.moderatorclient.ui.moderation_reports;

import com.faforever.moderatorclient.ui.domain.BanInfoFX;
import com.faforever.moderatorclient.ui.domain.ModerationReportFX;
import com.faforever.moderatorclient.ui.domain.PlayerFX;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class ReportListUpdateTest {

    @Test
    void replacesChangedReportsAndAddsNewOnesNewestFirst() {
        ModerationReportFX changed = report("9");

        List<ModerationReportFX> merged = ReportListUpdate.merge(
                List.of(report("10"), report("9"), report("8")), List.of(changed, report("11")));

        assertEquals(List.of("11", "10", "9", "8"), merged.stream().map(ModerationReportFX::getId).toList());
        assertSame(changed, merged.get(2));
    }

    @Test
    void asksForChangesFromADayBeforeTheNewestKnownOne() {
        ModerationReportFX older = report("2");
        older.setUpdateTime(OffsetDateTime.parse("2026-12-01T10:00:00Z"));
        ModerationReportFX newest = report("1");
        newest.setUpdateTime(OffsetDateTime.parse("2026-12-22T01:00:00+01:00"));

        assertEquals(Optional.of(Instant.parse("2026-12-21T00:00:00Z")),
                ReportListUpdate.changesNeededSince(List.of(older, newest, report("3"))));
        assertEquals(Optional.empty(), ReportListUpdate.changesNeededSince(List.of(report("3"))));
    }

    @Test
    void newBanBecomesTheLatestOnEveryReportOfThePlayer() {
        ModerationReportFX asOffender = report("1");
        asOffender.getReportedUsers().add(player("42", ban("5", null)));
        ModerationReportFX asReporter = report("2");
        asReporter.setReporter(player("42", ban("5", null)));
        ModerationReportFX other = report("3");
        other.setReporter(player("43"));
        BanInfoFX revoked = ban("5", player("42"));
        BanInfoFX added = ban("10", player("42"));

        ReportListUpdate.applyBans(List.of(asOffender, asReporter, other), List.of(added, revoked));

        for (PlayerFX player : List.of(asOffender.getReportedUsers().iterator().next(), asReporter.getReporter())) {
            assertEquals(2, player.getBans().size());
            assertSame(revoked, player.getBans().getFirst());
            assertSame(added, player.getBans().getLast());
        }
        assertEquals(0, other.getReporter().getBans().size());
    }

    private static ModerationReportFX report(String id) {
        ModerationReportFX report = new ModerationReportFX();
        report.setId(id);
        return report;
    }

    private static PlayerFX player(String id, BanInfoFX... bans) {
        PlayerFX player = new PlayerFX();
        player.setId(id);
        player.getBans().addAll(bans);
        return player;
    }

    private static BanInfoFX ban(String id, PlayerFX player) {
        BanInfoFX ban = new BanInfoFX();
        ban.setId(id);
        ban.setPlayer(player);
        return ban;
    }
}
