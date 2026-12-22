package com.faforever.moderatorclient.ui.moderation_reports;

import com.faforever.commons.replay.ChatMessage;
import com.faforever.commons.replay.ModeratorEvent;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextMarkerChatFilterTest {

    private static final Duration TIME = Duration.ofSeconds(90);
    private static final String MARKER = "Created a marker with the text: 'attack here'";

    @Test
    void hidesChatOfTheSamePlayerAndTimeAsATextMarker() {
        assertTrue(isDuplicate(chat(TIME, "Alice"), event(TIME, MARKER, "alice")));
        assertTrue(isDuplicate(chat(TIME, "Alice"),
                event(TIME, MARKER, "Bob"), event(TIME, MARKER, "Alice")));
    }

    @Test
    void hidesChatWhenEitherNameIsUnknown() {
        assertTrue(isDuplicate(chat(TIME, null), event(TIME, MARKER, "Alice")));
        assertTrue(isDuplicate(chat(TIME, "Alice"), event(TIME, MARKER, null)));
    }

    @Test
    void keepsOtherChat() {
        assertFalse(isDuplicate(chat(TIME, "Alice")));
        assertFalse(isDuplicate(chat(TIME, "Alice"), event(TIME, MARKER, "Bob")));
        assertFalse(isDuplicate(chat(TIME, "Alice"), event(TIME.plusMillis(100), MARKER, "Alice")));
        assertFalse(isDuplicate(chat(TIME, "Alice"), event(TIME, "Created a ping of type 'Move'", "Alice")));
        assertFalse(isDuplicate(chat(TIME, "Alice"), event(TIME, null, "Alice")));
        assertFalse(isDuplicate(chat(null, "Alice"), event(TIME, MARKER, "Alice")));
    }

    private static boolean isDuplicate(ChatMessage message, ModeratorEvent... events) {
        return ModerationReportController.isDuplicateTextMarkerChatMessage(message,
                ModerationReportController.textMarkerEventsByTime(List.of(events)));
    }

    private static ChatMessage chat(Duration time, String sender) {
        return new ChatMessage(time, sender, "allies", "attack here");
    }

    private static ModeratorEvent event(Duration time, String message, String player) {
        return new ModeratorEvent(time, 0, 0, message, player, player);
    }
}
