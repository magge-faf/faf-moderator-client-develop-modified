package com.faforever.moderatorclient.ui;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

class BrowserLauncherTest {

    @Test
    void readsTheInstallPathFromTheRegistryQuery() {
        String output = "\r\nHKEY_LOCAL_MACHINE\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\App Paths\\msedge.exe\r\n"
                + "    (Standard)    REG_SZ    C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe\r\n\r\n";

        assertThat(BrowserLauncher.parseRegistryValue(output),
                is(Optional.of("C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe")));
    }

    @Test
    void removesQuotesAroundTheInstallPath() {
        assertThat(BrowserLauncher.parseRegistryValue("    (Default)    REG_SZ    \"C:\\Opera\\opera.exe\"\r\n"),
                is(Optional.of("C:\\Opera\\opera.exe")));
    }

    @Test
    void findsNothingWhenTheBrowserIsNotRegistered() {
        assertThat(BrowserLauncher.parseRegistryValue("ERROR: The system was unable to find the specified registry key"),
                is(Optional.empty()));
        assertThat(BrowserLauncher.findExecutable("unknown browser"), is(Optional.empty()));
        assertThat(BrowserLauncher.findExecutable(null), is(Optional.empty()));
    }

    @Test
    void forumSearchLinkKeepsAllSearchOptions() {
        assertThat(ViewHelper.forumSearchUrl("391648"), is("https://forum.faforever.com/search?term=391648"
                + "&in=titlesposts&matchWords=all&sortBy=relevance&sortDirection=desc&showAs=posts"));
    }
}
