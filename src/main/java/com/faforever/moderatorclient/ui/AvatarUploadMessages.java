package com.faforever.moderatorclient.ui;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Explains to moderators why an avatar file can't be uploaded.
 */
final class AvatarUploadMessages {
    /** Default limit of the FAF API ({@code faf-api.avatar.max-size-bytes}). */
    static final int MAX_SIZE_BYTES = 4096;

    private static final int PNG_SIGNATURE_LENGTH = 8;
    /** Length, type and checksum surrounding the data of every PNG chunk. */
    private static final int CHUNK_OVERHEAD = 12;
    /** Everything else (color profile, EXIF, text, ...) is metadata. */
    private static final Set<String> IMAGE_CHUNKS = Set.of("IHDR", "PLTE", "tRNS", "IDAT", "IEND");

    private AvatarUploadMessages() {
    }

    static Optional<String> describeOversizedFile(byte[] png) {
        if (png.length <= MAX_SIZE_BYTES) {
            return Optional.empty();
        }

        StringBuilder message = new StringBuilder(String.format(Locale.US,
                "The file is too large: %,d bytes. An avatar must not exceed %,d bytes.", png.length, MAX_SIZE_BYTES));

        int metadataBytes = countMetadataBytes(png);
        if (metadataBytes > 0) {
            message.append(String.format(Locale.US,
                    "\n\n%,d bytes of it are metadata (e.g. an embedded color profile), which avatars don't need. "
                            + "Without metadata the file would be %,d bytes.",
                    metadataBytes, png.length - metadataBytes));
            message.append("\n\nExport the image again without metadata and without an embedded color profile.");
            if (png.length - metadataBytes > MAX_SIZE_BYTES) {
                message.append(" It also needs fewer colors to fit the limit.");
            }
        } else {
            message.append("\n\nThe file contains no metadata to remove. Export the image again with fewer colors.");
        }
        return Optional.of(message.toString());
    }

    static String describeRejectedUpload(String serverMessage) {
        if (serverMessage == null || serverMessage.isBlank()) {
            return "The server rejected the avatar without giving a reason.";
        }
        if (serverMessage.contains("already exists")) {
            return serverMessage + "\n\nRename the file and try again. To replace the image of the existing avatar, "
                    + "select it in the list and use \"edit selected avatar\".";
        }
        if (serverMessage.contains("file size")) {
            return serverMessage + "\n\nMetadata such as an embedded color profile is not needed and takes up a lot of space. "
                    + "Export the image again without it.";
        }
        return serverMessage;
    }

    static int countMetadataBytes(byte[] png) {
        ByteBuffer buffer = ByteBuffer.wrap(png);
        int metadataBytes = 0;
        int position = PNG_SIGNATURE_LENGTH;
        while (position + CHUNK_OVERHEAD <= png.length) {
            int dataLength = buffer.getInt(position);
            if (dataLength < 0 || dataLength > png.length - position - CHUNK_OVERHEAD) {
                break;
            }
            String type = new String(png, position + 4, 4, StandardCharsets.US_ASCII);
            int chunkLength = dataLength + CHUNK_OVERHEAD;
            if (!IMAGE_CHUNKS.contains(type)) {
                metadataBytes += chunkLength;
            }
            position += chunkLength;
        }
        return metadataBytes;
    }
}
