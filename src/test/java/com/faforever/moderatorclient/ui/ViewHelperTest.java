package com.faforever.moderatorclient.ui;

import com.faforever.moderatorclient.ui.domain.BanInfoFX;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;

class ViewHelperTest {

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Test
    void lastEditShowsAgeOnlyForEditedReports() {
        OffsetDateTime now = OffsetDateTime.parse("2026-12-22T12:00:00Z");
        OffsetDateTime created = now.minusDays(3);

        assertThat(ViewHelper.formatLastEdit(created, created, false, now), is("not edited"));
        assertThat(ViewHelper.formatLastEdit(created, now.minusMinutes(5), true, now), is("5m ago"));
        assertThat(ViewHelper.formatLastEdit(created, now.minusSeconds(5), true, now), is("just now"));
    }

    @Test
    void lastEditIsUnknownWhenTheServerDidNotSaveTheTimeOfAnEdit() {
        OffsetDateTime created = OffsetDateTime.parse("2024-09-27T22:09:26Z");

        assertThat(ViewHelper.formatLastEdit(created, created, true, OffsetDateTime.parse("2026-12-22T12:00:00Z")), is("unknown"));
    }

    @Test
    void banDurationFollowsEveryChangeOfTheExpiry() {
        OffsetDateTime created = OffsetDateTime.parse("2026-12-22T12:00:00Z");
        BanInfoFX ban = new BanInfoFX();
        ban.setCreateTime(created);
        StringProperty shown = new SimpleStringProperty();
        shown.bind(ViewHelper.banDurationText(ban));
        assertThat(shown.get(), is("PERMANENT"));

        ban.setExpiresAt(created.plusHours(5));
        assertThat(shown.get(), is("5h"));

        ban.setExpiresAt(null);
        assertThat(shown.get(), is("PERMANENT"));
    }

    @Test
    void formatBanExpiresAtShowsPermanentForNullExpiry() {
        assertThat(ViewHelper.formatBanExpiresAt(null), is("Permanent"));
    }

    @Test
    void formatBanExpiresAtShowsReadableFutureExpiry() {
        OffsetDateTime expiresAt = OffsetDateTime.now().plusDays(2).plusHours(3);

        String result = ViewHelper.formatBanExpiresAt(expiresAt);

        assertThat(result, containsString(DATE_TIME_FORMATTER.format(expiresAt.atZoneSameInstant(ZoneId.systemDefault()))));
        assertThat(result, containsString("(in "));
    }

    @Test
    void formatBanExpiresAtShowsReadableExpiredExpiry() {
        OffsetDateTime expiresAt = OffsetDateTime.now().minusDays(2).minusHours(3);

        String result = ViewHelper.formatBanExpiresAt(expiresAt);

        assertThat(result, containsString(DATE_TIME_FORMATTER.format(expiresAt.atZoneSameInstant(ZoneId.systemDefault()))));
        assertThat(result, containsString("(expired "));
        assertThat(result, containsString(" ago)"));
    }
}
