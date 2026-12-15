package com.faforever.moderatorclient.ui.main_window;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReleaseNotesParserTest {

    private static List<String> areaNames(ReleaseNotesParser.ReleaseNotes notes) {
        return notes.areas().stream().map(ReleaseNotesParser.Area::name).toList();
    }

    @Test
    void taggedBulletsCarryTheirKindAndKeepTheirArea() {
        String body = """
                ### Replays
                - New: Start Replay pauses at the incident time
                - [Improved] faster fast-forward
                - **Fixed:** "17 26" is read as a time
                - Removed: the old pause panel
                - **Reports**: New: renamed players show their old name
                - New "Gain as opponent" column.
                """;

        ReleaseNotesParser.ReleaseNotes notes = ReleaseNotesParser.parse(body);

        assertEquals(List.of("Replays", "Reports"), areaNames(notes));
        List<ReleaseNotesParser.Item> replays = notes.areas().get(0).items();
        assertEquals(ReleaseNotesParser.Kind.NEW, replays.get(0).kind());
        assertEquals("Start Replay pauses at the incident time", replays.get(0).text());
        assertEquals(ReleaseNotesParser.Kind.IMPROVED, replays.get(1).kind());
        assertEquals("Faster fast-forward", replays.get(1).text());
        assertEquals(ReleaseNotesParser.Kind.FIXED, replays.get(2).kind());
        assertEquals(ReleaseNotesParser.Kind.REMOVED, replays.get(3).kind());
        // a sentence that merely starts with "New" is not a tag
        assertEquals(null, replays.get(4).kind());
        assertEquals(ReleaseNotesParser.Kind.NEW, notes.areas().get(1).items().get(0).kind());
        assertEquals("Renamed players show their old name", notes.areas().get(1).items().get(0).text());
        assertEquals(2, notes.count(ReleaseNotesParser.Kind.NEW));
        assertTrue(notes.hasKinds());
    }

    @Test
    void kindHeadingsTagTheirItemsAndSubHeadingsKeepTheKind() {
        String body = """
                ### Added
                #### Replays
                - Pause at the incident time
                ### Fixed
                - Timecode parsing
                ### Notes
                - untagged again
                """;

        ReleaseNotesParser.ReleaseNotes notes = ReleaseNotesParser.parse(body);

        assertEquals(List.of("Replays", "Changes", "Notes"), areaNames(notes));
        assertEquals(ReleaseNotesParser.Kind.NEW, notes.areas().get(0).items().get(0).kind());
        assertEquals(ReleaseNotesParser.Kind.FIXED, notes.areas().get(1).items().get(0).kind());
        assertEquals(null, notes.areas().get(2).items().get(0).kind());
    }

    @Test
    void olderNotesWithoutTagsHaveNoKinds() {
        ReleaseNotesParser.ReleaseNotes notes = ReleaseNotesParser.parse("""
                ## Summary
                - **Bans**: restore the ban row when a save fails
                """);

        assertEquals(false, notes.hasKinds());
    }

    @Test
    void pullRequestSummaryUsesBoldBulletsAsAreasAndDropsTestPlanAndCodeRabbit() {
        String body = """
                ## Summary
                - **Game analysis – Reported Games**
                  - Summary of all pasted games.
                  - 30 days before and after.
                - **Co-Players:** new "Gain as opponent" column.
                - **Rating chart:** the mouse wheel zooms the time axis.

                ## Test plan
                - [x] `compileJava` passes
                - [ ] Wheel zoom on the rating chart

                🤖 Generated with [Claude Code](https://claude.com/claude-code)

                <!-- This is an auto-generated comment: release notes by coderabbit.ai -->
                ## Summary by CodeRabbit
                * **New Features**
                  * Something CodeRabbit wrote.
                <!-- end of auto-generated comment: release notes by coderabbit.ai -->

                Released from https://github.com/owner/repo/pull/222
                """;

        ReleaseNotesParser.ReleaseNotes notes = ReleaseNotesParser.parse(body);

        assertEquals(List.of("Game analysis – Reported Games", "Co-Players", "Rating chart"), areaNames(notes));
        assertEquals(4, notes.changeCount());
        assertEquals("New \"Gain as opponent\" column.", notes.areas().get(1).items().get(0).text());
        assertEquals("https://github.com/owner/repo/pull/222", notes.sourceUrl());
    }

    @Test
    void codeRabbitSummaryIsUsedWhenNothingElseWasWritten() {
        String body = """
                <!-- This is an auto-generated comment: release notes by coderabbit.ai -->
                ## Summary by CodeRabbit
                * **New Features**
                  * Added zoom.
                * **Bug Fixes**
                  * Fixed retry.
                <!-- end of auto-generated comment: release notes by coderabbit.ai -->
                """;

        ReleaseNotesParser.ReleaseNotes notes = ReleaseNotesParser.parse(body);

        assertEquals(List.of("New Features", "Bug Fixes"), areaNames(notes));
        assertEquals(2, notes.changeCount());
    }

    @Test
    void plainHeadingsBecomeAreasAndWrappedLinesJoinTheirBullet() {
        String body = """
                Changelog

                  New Features

                  - UID Comparison — Select 2 or more accounts and
                   compare them.
                  - Scroll-Load Indicator — Shows a loading indicator.

                  Fixes

                  - Deprecated API replacements. (closes
                  #76)
                """;

        ReleaseNotesParser.ReleaseNotes notes = ReleaseNotesParser.parse(body);

        assertEquals(List.of("New Features", "Fixes"), areaNames(notes));
        assertEquals("UID Comparison — Select 2 or more accounts and compare them.",
                notes.areas().get(0).items().get(0).text());
        assertEquals("Deprecated API replacements. (closes #76)", notes.areas().get(1).items().get(0).text());
    }

    @Test
    void boldChangesLineAndSingleLineBodiesFallIntoTheDefaultArea() {
        ReleaseNotesParser.ReleaseNotes bulleted = ReleaseNotesParser.parse("""
                **Changes**

                  * Added clickable links
                  * Fixed Event History
                """);
        ReleaseNotesParser.ReleaseNotes single = ReleaseNotesParser.parse("fix: Create required folder and files on init");

        assertEquals(List.of(ReleaseNotesParser.DEFAULT_AREA), areaNames(bulleted));
        assertEquals(2, bulleted.changeCount());
        assertEquals(List.of(ReleaseNotesParser.DEFAULT_AREA), areaNames(single));
        assertEquals(1, single.changeCount());
    }

    @Test
    void nestedBulletsUnderAPlainItemBecomeDetailsAndRepeatedAreasMerge() {
        ReleaseNotesParser.ReleaseNotes notes = ReleaseNotesParser.parse("""
                - **Bans:** first
                - Plain item
                  - its detail
                - **bans:** second
                """);

        assertEquals(List.of("Bans", ReleaseNotesParser.DEFAULT_AREA), areaNames(notes));
        assertEquals(2, notes.areas().get(0).items().size());
        assertEquals(List.of("its detail"), notes.areas().get(1).items().get(0).details());
        assertTrue(ReleaseNotesParser.parse(null).areas().isEmpty());
    }
}
