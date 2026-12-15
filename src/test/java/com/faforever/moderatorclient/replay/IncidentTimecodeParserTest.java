package com.faforever.moderatorclient.replay;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IncidentTimecodeParserTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "18:00|1080",
            "at 18:30 he crashed|1110",
            "1:05:30|3930",
            "75:10|4510",
            "18.30|1110",
            "18 min|1080",
            "18min|1080",
            "around 18m30s|1110",
            "1h 5m 30s|3930",
            "12 minutes and 30 seconds|750",
            "45 sec|45",
            "18|1080",
            "around minute 18|1080",
            "~25|1500",
            "at 5:00 and again at 12:00|300",
            "0:00 then 18:00|1080",
            "00:00 - 0 min - 7.30|450",
            "first at 3 min, later 9:00|180",
            "10 min then 20 min|600",
            "17 26|1046",
            " 17-26 |1046",
            "1 17 26|4646",
            // as typed in real reports
            "min 8|480",
            "min 30|1800",
            "25:00 onward|1500",
            "00:10:00|600",
            "somewhere mid-end (30+)|1800",
            "5+|300",
            "1|60",
    })
    void readsTheEarliestGameTime(String text, int expectedSeconds) {
        assertEquals(expectedSeconds, IncidentTimecodeParser.parse(text).orElseThrow().seconds(), text);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "   ",
            "whole game",
            "game 28248297 and 2 players",
            "18:75",
            "1:61:00",
            "999 hours",
            "2v2",
            "17 75",
            "he lost 17 of 26 units",
            "Whole game",
            "Start and end of game.",
            "in chat",
            "0:00",
            "00:00",
    })
    void returnsEmptyWithoutAReadableGameTime(String text) {
        assertTrue(IncidentTimecodeParser.parse(text).isEmpty(), String.valueOf(text));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "see 18:30 in replay|18:30",
            "around 18m30s|18m30s",
            "~25|25",
    })
    void keepsTheMatchedTextForTheLabel(String text, String matched) {
        assertEquals(matched, IncidentTimecodeParser.parse(text).orElseThrow().matchedText());
    }
}
