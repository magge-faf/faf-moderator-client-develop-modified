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

/**
 * Downloads a replay into the replay folder and opens it with the system's .fafreplay handler.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ReplayLauncher {
    private final ReplayStorageService replayStorageService;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.ALWAYS)
            .build();

    @Value("${faforever.vault.replay-download-url-format}")
    private String replayDownLoadFormat;

    /**
     * Blocking: call off the FX thread where possible.
     *
     * @return true when the replay was downloaded and handed to the OS
     */
    public boolean downloadAndOpen(String replayId) {
        if (replayId == null || !replayId.matches("\\d+")) {
            log.warn("Cannot start replay: invalid replay id '{}'", replayId);
            return false;
        }
        String replayUrl = String.format(replayDownLoadFormat, replayId);
        Path stagingFilePath = null;
        try {
            Path resolvedReplayPath = replayStorageService.resolveReplayFile(Integer.parseInt(replayId));
            stagingFilePath = replayStorageService.createTemporaryReplayFile("download_" + replayId + "_");

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(replayUrl))
                    .build();
            HttpResponse<Path> response = httpClient.send(request, HttpResponse.BodyHandlers.ofFile(stagingFilePath));

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.error("Failed to download replay {}: HTTP {}", replayId, response.statusCode());
                Files.deleteIfExists(stagingFilePath);
                return false;
            }
            Files.move(stagingFilePath, resolvedReplayPath, StandardCopyOption.REPLACE_EXISTING);
            if (!GraphicsEnvironment.isHeadless() && Desktop.isDesktopSupported()
                    && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(resolvedReplayPath.toFile());
            } else {
                new ProcessBuilder("cmd", "/c", "start", "", resolvedReplayPath.toAbsolutePath().toString()).start();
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
}
