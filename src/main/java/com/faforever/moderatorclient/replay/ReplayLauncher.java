package com.faforever.moderatorclient.replay;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.awt.Desktop;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Downloads a replay into the replay folder and opens it with the system's .fafreplay handler.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ReplayLauncher {
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    /** Covers the whole download, body included. */
    private static final Duration DOWNLOAD_DEADLINE = Duration.ofMinutes(2);
    private static final long HANDOFF_TIMEOUT_SECONDS = 10;

    private final ReplayStorageService replayStorageService;
    private final ReplayPausePointService replayPausePointService;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.ALWAYS)
            .connectTimeout(CONNECT_TIMEOUT)
            .build();

    @Value("${faforever.vault.replay-download-url-format}")
    private String replayDownLoadFormat;

    /**
     * Blocking: call off the FX thread where possible.
     *
     * @return true when the replay was downloaded and handed to the OS
     */
    public boolean downloadAndOpen(String replayId) {
        return downloadAndOpen(replayId, null);
    }

    /**
     * Like {@link #downloadAndOpen(String)}, and pauses the replay at the incident timecode when the
     * Replay Pause Points mod is active. Without a usable timecode any earlier pause point is cleared.
     */
    public boolean downloadAndOpen(String replayId, String incidentTimecode) {
        return downloadAndOpen(replayId, incidentTimecode, List.of(), null, null, null);
    }

    /**
     * Also hands the report's moderator events to the replay, where they are listed and clickable, and the
     * player to focus, and the reporter and reported player shown in-game, by the names they had in that game.
     */
    public boolean downloadAndOpen(String replayId, String incidentTimecode,
                                   List<ReplayPausePointService.TimelineEvent> events, String focusPlayer,
                                   String reporterName, String offenderName) {
        return downloadAndOpen(replayId, incidentTimecode, events, focusPlayer, reporterName, offenderName, false);
    }

    /**
     * @param chosenByUser the moderator picked the moment and player themselves, so the pause and focus apply
     *                     even when the automatic settings for them are off
     */
    public boolean downloadAndOpen(String replayId, String incidentTimecode,
                                   List<ReplayPausePointService.TimelineEvent> events, String focusPlayer,
                                   String reporterName, String offenderName, boolean chosenByUser) {
        int numericReplayId = parseReplayId(replayId);
        if (numericReplayId <= 0) {
            log.warn("Cannot start replay: invalid replay id '{}'", replayId);
            return false;
        }
        replayPausePointService.prepareCue(replayId, incidentTimecode, events, focusPlayer, reporterName, offenderName,
                chosenByUser);
        String replayUrl = String.format(replayDownLoadFormat, replayId);
        Path stagingFilePath = null;
        try {
            Path resolvedReplayPath = replayStorageService.resolveReplayFile(numericReplayId);
            stagingFilePath = replayStorageService.createTemporaryReplayFile("download_" + replayId + "_");

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(replayUrl))
                    .timeout(DOWNLOAD_DEADLINE)
                    .build();
            CompletableFuture<HttpResponse<Path>> download =
                    httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofFile(stagingFilePath));
            HttpResponse<Path> response;
            try {
                response = download.get(DOWNLOAD_DEADLINE.toMillis(), TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                download.cancel(true);
                throw new IOException("Replay download did not finish within " + DOWNLOAD_DEADLINE.toSeconds() + " s", e);
            } catch (ExecutionException e) {
                throw e.getCause() instanceof IOException io ? io : new IOException(e.getCause());
            } catch (InterruptedException e) {
                download.cancel(true);
                throw e;
            }

            // A 204 or a truncated body must not replace a replay already saved under this id
            long size = Files.size(stagingFilePath);
            OptionalLong expectedSize = response.headers().firstValueAsLong("Content-Length");
            if (response.statusCode() != 200 || size == 0
                    || (expectedSize.isPresent() && expectedSize.getAsLong() != size)) {
                log.error("Failed to download replay {}: HTTP {}, {} bytes{}", replayId, response.statusCode(), size,
                        expectedSize.isPresent() ? " of " + expectedSize.getAsLong() : "");
                Files.deleteIfExists(stagingFilePath);
                return false;
            }
            Files.move(stagingFilePath, resolvedReplayPath, StandardCopyOption.REPLACE_EXISTING);
            if (!GraphicsEnvironment.isHeadless() && Desktop.isDesktopSupported()
                    && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(resolvedReplayPath.toFile());
                return true;
            }
            Process start = new ProcessBuilder("cmd", "/c", "start", "", resolvedReplayPath.toAbsolutePath().toString()).start();
            if (!start.waitFor(HANDOFF_TIMEOUT_SECONDS, TimeUnit.SECONDS) || start.exitValue() != 0) {
                log.error("Could not hand replay {} to the system: start {}", replayId,
                        start.isAlive() ? "did not return" : "exited with " + start.exitValue());
                start.destroy();
                return false;
            }
            return true;
        } catch (IOException | InterruptedException e) {
            log.error("Failed to start replay {} from {}", replayId, replayUrl, e);
            if (stagingFilePath != null) {
                try {
                    Files.deleteIfExists(stagingFilePath);
                } catch (IOException cleanupException) {
                    log.warn("Failed to delete temp file {}", stagingFilePath, cleanupException);
                }
            }
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return false;
        }
    }

    /** The replay id as a positive int, or -1 when it is not one. */
    private static int parseReplayId(String replayId) {
        if (replayId == null || !replayId.matches("\\d{1,10}")) {
            return -1;
        }
        long id = Long.parseLong(replayId);
        return id > 0 && id <= Integer.MAX_VALUE ? (int) id : -1;
    }
}
