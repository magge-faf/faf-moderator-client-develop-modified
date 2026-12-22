package com.faforever.moderatorclient.ui;

import lombok.extern.slf4j.Slf4j;

import java.awt.Desktop;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Opens links in the browser chosen in Settings, or in the system default if that browser is not installed.
 * The browser is started directly and not through cmd, which would cut the link at the first {@code &}.
 */
@Slf4j
final class BrowserLauncher {
    private static final Map<String, String> EXECUTABLES = Map.of(
            "firefox", "firefox.exe",
            "chrome", "chrome.exe",
            "opera", "opera.exe",
            "microsoft edge", "msedge.exe");
    private static final String APP_PATHS = "\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\App Paths\\";
    private static final Pattern REGISTRY_VALUE = Pattern.compile("REG_(?:EXPAND_)?SZ\\s+(\\S.*)");

    private BrowserLauncher() {
    }

    static void open(URI uri, String browser) throws IOException {
        Optional<Path> executable = findExecutable(browser);
        if (executable.isPresent()) {
            new ProcessBuilder(executable.get().toString(), uri.toString())
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            return;
        }
        if (GraphicsEnvironment.isHeadless() || !Desktop.isDesktopSupported()
                || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            throw new IOException("Browser " + browser + " was not found and there is no default browser to use");
        }
        log.info("Browser {} was not found, using the default browser", browser);
        Desktop.getDesktop().browse(uri);
    }

    /** The install path Windows has registered for the browser. */
    static Optional<Path> findExecutable(String browser) {
        String executable = browser == null ? null : EXECUTABLES.get(browser.toLowerCase(Locale.ROOT));
        if (executable == null || !System.getProperty("os.name", "").startsWith("Windows")) {
            return Optional.empty();
        }
        for (String hive : List.of("HKCU", "HKLM")) {
            try {
                Process query = new ProcessBuilder("reg", "query", hive + APP_PATHS + executable, "/ve")
                        .redirectErrorStream(true)
                        .start();
                Optional<Path> path = parseRegistryValue(new String(query.getInputStream().readAllBytes()))
                        .map(Path::of)
                        .filter(Files::isRegularFile);
                if (path.isPresent()) {
                    return path;
                }
            } catch (IOException | IllegalArgumentException e) {
                log.warn("Could not look up the install path of {}", browser, e);
            }
        }
        return Optional.empty();
    }

    static Optional<String> parseRegistryValue(String queryOutput) {
        Matcher matcher = REGISTRY_VALUE.matcher(queryOutput);
        return matcher.find() ? Optional.of(matcher.group(1).strip().replace("\"", "")) : Optional.empty();
    }
}
