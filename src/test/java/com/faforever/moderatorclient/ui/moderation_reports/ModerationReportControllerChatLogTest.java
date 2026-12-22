package com.faforever.moderatorclient.ui.moderation_reports;

import com.faforever.moderatorclient.ui.domain.ModerationReportFX;
import com.faforever.moderatorclient.ui.domain.PlayerFX;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ModerationReportControllerChatLogTest {

    @Test
    void extractNameHandlesRolePrefixedButtonText() {
        assertEquals("ReporterName", ModerationReportController.extractName("Reporter:\nReporterName [123]"));
        assertEquals("OffenderName", ModerationReportController.extractName("Offender:\nOffenderName [456]"));
    }

    @Test
    void extractNameHandlesUnprefixedButtonText() {
        assertEquals("PlayerName", ModerationReportController.extractName("PlayerName [789]"));
    }

    @Test
    void extractNameHandlesMissingButtonText() {
        assertEquals("", ModerationReportController.extractName(null));
    }

    @Test
    void formatGameAgeUsesCompactRelativeUnits() {
        OffsetDateTime now = OffsetDateTime.parse("2026-09-07T12:00:00+02:00");

        assertEquals("just now", ModerationReportController.formatGameAge(now.minusSeconds(30), now));
        assertEquals("50m ago", ModerationReportController.formatGameAge(now.minusMinutes(50), now));
        assertEquals("2h ago", ModerationReportController.formatGameAge(now.minusHours(2), now));
        assertEquals("3d ago", ModerationReportController.formatGameAge(now.minusDays(3), now));
    }

    @Test
    void allForAiPutsChatThenEventsThenPromptLast() {
        assertEquals("CHAT\n\nMODERATOR EVENTS\n\nEVENTS\n\nPROMPT\n",
                ModerationReportController.buildAllForAiText("CHAT\n\n", "EVENTS\n", "\nPROMPT"));
    }

    @Test
    void allForAiOfOneReportStartsWithTheReportDescription() {
        ModerationReportFX report = new ModerationReportFX();
        report.setId("1");
        report.setReportDescription("ctrl-k'd his base");

        assertEquals("Report 1: ? -> ?: ctrl-k'd his base\n\nCHAT\n\nMODERATOR EVENTS\n\nEVENTS\n\nPROMPT\n",
                ModerationReportController.buildAllForAiText(report, "CHAT", "EVENTS", "PROMPT"));
    }

    @Test
    void reportSummaryLineNamesReporterOffenderTimeAndDescription() {
        PlayerFX reporter = new PlayerFX();
        reporter.setId("62855");
        reporter.setLogin("Rogerstalker");
        PlayerFX offender = new PlayerFX();
        offender.setId("453015");
        offender.setLogin("boss1100");
        ModerationReportFX report = new ModerationReportFX();
        report.setId("58927");
        report.setReporter(reporter);
        report.getReportedUsers().add(offender);
        report.setGameIncidentTimecode(" 00:00 ");
        report.setReportDescription("import toxicity in faf\nfree trashtalking");

        assertEquals("Report 58927: Rogerstalker [id 62855] -> boss1100 [id 453015] at 00:00: "
                        + "import toxicity in faf / free trashtalking",
                ModerationReportController.reportSummaryLine(report));
    }

    @Test
    void reportSummaryLineSkipsMissingParts() {
        ModerationReportFX report = new ModerationReportFX();
        report.setId("1");

        assertEquals("Report 1: ? -> ?", ModerationReportController.reportSummaryLine(report));
    }

    @Test
    void allForAiMarksMissingEventsAndSkipsEmptyPrompt() {
        assertEquals("CHAT\n\nMODERATOR EVENTS\n\n(none)\n",
                ModerationReportController.buildAllForAiText("CHAT", "", " "));
    }
}
