package com.faforever.moderatorclient.irc;

import org.junit.jupiter.api.Test;
import org.kitteh.irc.client.library.event.client.ClientReceiveNumericEvent;
import org.mockito.Mockito;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

class MessageParserTest {
    @Test
    void parsesNamesAndCompletionNumerics() {
        MessageParser parser = new MessageParser();
        ClientReceiveNumericEvent namesEvent = Mockito.mock(ClientReceiveNumericEvent.class);
        when(namesEvent.getNumeric()).thenReturn(353);
        when(namesEvent.getParameters()).thenReturn(List.of("me", "=", "#aeolus", "@+Moderator!user@host %half plain "));

        MessageParser.ChannelNames names = parser.parseNames(namesEvent).orElseThrow();
        assertEquals("#aeolus", names.channel());
        assertEquals(List.of("Moderator", "half", "plain"), names.nicks());

        ClientReceiveNumericEvent completeEvent = Mockito.mock(ClientReceiveNumericEvent.class);
        when(completeEvent.getNumeric()).thenReturn(366);
        when(completeEvent.getParameters()).thenReturn(List.of("me", "#aeolus", "End of NAMES list"));

        assertEquals("#aeolus", parser.parseNamesComplete(completeEvent).orElseThrow());
    }

    @Test
    void ignoresTooShortNamesNumeric() {
        MessageParser parser = new MessageParser();
        ClientReceiveNumericEvent namesEvent = Mockito.mock(ClientReceiveNumericEvent.class);
        when(namesEvent.getNumeric()).thenReturn(353);
        when(namesEvent.getParameters()).thenReturn(List.of("me", "#aeolus"));

        assertTrue(parser.parseNames(namesEvent).isEmpty());
    }
}
