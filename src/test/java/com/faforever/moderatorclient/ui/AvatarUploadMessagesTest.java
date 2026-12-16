package com.faforever.moderatorclient.ui;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

class AvatarUploadMessagesTest {

    @Test
    void acceptsFileAtTheLimit() throws Exception {
        assertThat(AvatarUploadMessages.describeOversizedFile(png(0, 4096 - 8 - 3 * 12 - 13)).isEmpty(), is(true));
    }

    @Test
    void oversizedFileNamesSizeLimitAndMetadataShare() throws Exception {
        String message = AvatarUploadMessages.describeOversizedFile(png(2639, 2342)).orElseThrow();

        assertThat(message, allOf(
                containsString("5,050 bytes"),
                containsString("4,096 bytes"),
                containsString("2,651 bytes of it are metadata"),
                containsString("would be 2,399 bytes"),
                not(containsString("fewer colors"))));
    }

    @Test
    void oversizedFileWithoutMetadataDoesNotBlameMetadata() throws Exception {
        String message = AvatarUploadMessages.describeOversizedFile(png(0, 5000)).orElseThrow();

        assertThat(message, containsString("no metadata to remove"));
    }

    @Test
    void truncatedChunkIsNotCounted() {
        byte[] broken = new byte[5000];
        broken[8] = 0x7F;

        assertThat(AvatarUploadMessages.countMetadataBytes(broken), is(0));
    }

    @Test
    void nameConflictExplainsHowToProceed() {
        String message = AvatarUploadMessages.describeRejectedUpload("Avatar file name 'icon1.png' already exists.");

        assertThat(message, allOf(containsString("'icon1.png' already exists"), containsString("Rename the file")));
    }

    private static byte[] png(int profileLength, int imageLength) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeLong(0x89504E470D0A1A0AL);
        chunk(out, "IHDR", 13);
        if (profileLength > 0) {
            chunk(out, "iCCP", profileLength);
        }
        chunk(out, "IDAT", imageLength);
        chunk(out, "IEND", 0);
        return bytes.toByteArray();
    }

    private static void chunk(DataOutputStream out, String type, int length) throws IOException {
        out.writeInt(length);
        out.write(type.getBytes(StandardCharsets.US_ASCII));
        out.write(new byte[length]);
        out.writeInt(0);
    }
}
