package com.faforever.moderatorclient.ui;

import com.faforever.moderatorclient.ui.main_window.UserManagementController;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PairCompareLinkTest {

    @Test
    void addsBothIdsToTheConfiguredPage() {
        assertEquals("https://xenostation.tailef4dd6.ts.net/pair?a=521469&b=494607",
                PairCompareLink.build("", "521469", "494607"));
        assertEquals("https://example.test/pair?a=1&b=2",
                PairCompareLink.build(" https://example.test/pair?a=9&b=8 ", "1", "2"));
        assertEquals("https://example.test/pair?a=1&b=2#compare",
                PairCompareLink.build("https://example.test/pair?x=1#compare", "1", "2"));
    }

    @Test
    void readsSeveralUserIdsFromOneSearch() {
        assertEquals(List.of("521469", "494607"), UserManagementController.parseUserIdList("521469, 494607"));
        assertEquals(List.of("1", "2", "3"), UserManagementController.parseUserIdList(" 1 2;3,2 "));
        assertEquals(List.of("521469"), UserManagementController.parseUserIdList("521469"));
        assertEquals(List.of(), UserManagementController.parseUserIdList("Robinator, 45939"));
        assertEquals(List.of(), UserManagementController.parseUserIdList("192.168.0.1"));
    }
}
