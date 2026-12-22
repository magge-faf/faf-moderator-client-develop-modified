package com.faforever.moderatorclient.ui.moderation_reports;

import com.faforever.moderatorclient.ui.domain.PlayerFX;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

class ReporterNameInfoTest {

    private static final String MISSING = "[!] Reporter 'NewName' does not exist in any of the team names. ";
    private static final Supplier<Optional<List<String>>> NOT_ASKED = () -> fail("must not load previous names");

    @Test
    void accountIdDecidesWithoutLoadingNames() {
        assertEquals(Optional.of("[i] Renamed since this game: Reporter 'NewName' played as 'OldName' (same account id)."),
                info(Map.of("1", "OldName"), Set.of("OldName"), Set.of(), NOT_ASKED));
        assertEquals(Optional.empty(), info(Map.of("1", "NewName"), Set.of("NewName"), Set.of(), NOT_ASKED));
        assertEquals(Optional.empty(), info(Map.of(), Set.of("NewName"), Set.of(), NOT_ASKED));
    }

    @Test
    void namesAnObserverByCurrentOrPreviousName() {
        assertEquals(Optional.of(MISSING + "The name wrote in chat, probably as an observer."),
                info(Map.of("2", "Bob"), Set.of("Bob"), Set.of("Bob", "NewName"), NOT_ASKED));
        assertEquals(Optional.of(MISSING + "Their previous name 'OldName' is in this game's chat, probably as an observer."),
                info(Map.of("2", "Bob"), Set.of("Bob"), Set.of("OldName"), names("OldName")));
    }

    @Test
    void matchesAPreviousNameInTheTeamsOnlyWhenNoOtherAccountHasIt() {
        assertEquals(Optional.of(MISSING + "Their previous name 'OldName' is in this game."),
                info(Map.of(), Set.of("oldname"), Set.of(), names("Older", "OldName")));
        assertEquals(Optional.of(MISSING + "Previous names: OldName - none used by this account in this game."),
                info(Map.of("2", "OldName"), Set.of("OldName"), Set.of("OldName"), names("OldName")));
    }

    @Test
    void saysWhenThereIsNothingToCompare() {
        assertEquals(Optional.of(MISSING + "No previous names on record."),
                info(Map.of("2", "Bob"), Set.of("Bob"), Set.of(), names()));
        assertEquals(Optional.of(MISSING + "Previous names could not be checked."),
                info(Map.of("2", "Bob"), Set.of("Bob"), Set.of(), Optional::empty));
    }

    private static Supplier<Optional<List<String>>> names(String... names) {
        return () -> Optional.of(List.of(names));
    }

    private static Optional<String> info(Map<String, String> replayNamesByUserId, Set<String> teams, Set<String> chat,
                                         Supplier<Optional<List<String>>> previousNames) {
        PlayerFX reporter = new PlayerFX();
        reporter.setId("1");
        reporter.setLogin("NewName");
        return ModerationReportController.reporterNameInfo(reporter, replayNamesByUserId, teams, chat, previousNames);
    }
}
