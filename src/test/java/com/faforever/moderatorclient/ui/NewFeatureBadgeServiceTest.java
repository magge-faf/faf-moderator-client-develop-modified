package com.faforever.moderatorclient.ui;

import com.faforever.moderatorclient.config.local.LocalPreferences;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NewFeatureBadgeServiceTest {

    @Test
    void badgeStaysForThreeReleasesFromFirstSight() {
        LocalPreferences.UI ui = new LocalPreferences.UI();
        NewFeatureBadgeService.recordVersion(ui, "v2026-12-20", true);
        assertTrue(NewFeatureBadgeService.isNew(ui, "f"));

        NewFeatureBadgeService.recordVersion(ui, "v2026-12-20", true); // same release again
        NewFeatureBadgeService.recordVersion(ui, "v2027-01-05", true);
        assertTrue(NewFeatureBadgeService.isNew(ui, "f"));
        NewFeatureBadgeService.recordVersion(ui, "v2027-01-20", true);
        assertTrue(NewFeatureBadgeService.isNew(ui, "f"));
        NewFeatureBadgeService.recordVersion(ui, "v2027-02-01", true);
        assertFalse(NewFeatureBadgeService.isNew(ui, "f"));
    }

    @Test
    void devRunsDoNotCountAndClickingDismisses() {
        LocalPreferences.UI ui = new LocalPreferences.UI();
        assertTrue(NewFeatureBadgeService.isNew(ui, "f"));
        for (int day = 10; day < 20; day++) {
            NewFeatureBadgeService.recordVersion(ui, "v2026-12-" + day, false);
        }
        assertEquals(0, ui.getReleaseVersionsRun().size());
        assertTrue(NewFeatureBadgeService.isNew(ui, "f"));

        NewFeatureBadgeService.dismiss(ui, "f");
        assertFalse(NewFeatureBadgeService.isNew(ui, "f"));
        assertTrue(NewFeatureBadgeService.isNew(ui, "other"));
    }

    @Test
    void clickingOneBadgeHidesOnlyThatBadge() {
        LocalPreferences.UI ui = new LocalPreferences.UI();

        NewFeatureBadgeService.dismissAt(ui, "f", "reportTab");

        assertFalse(NewFeatureBadgeService.isShown(ui, "f", "reportTab"));
        assertTrue(NewFeatureBadgeService.isShown(ui, "f", "reportChatLogTab"));
        assertTrue(NewFeatureBadgeService.isShown(ui, "other", "reportTab"));
        assertTrue(NewFeatureBadgeService.isNew(ui, "f"));
    }
}
