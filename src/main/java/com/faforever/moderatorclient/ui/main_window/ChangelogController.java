package com.faforever.moderatorclient.ui.main_window;

import com.faforever.moderatorclient.config.local.LocalPreferences;
import com.faforever.moderatorclient.ui.Controller;
import com.faforever.moderatorclient.ui.PlatformService;
import com.faforever.moderatorclient.update.ApplicationUpdateService;
import com.faforever.moderatorclient.update.GithubRelease;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.scene.web.WebView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
@Slf4j
public class ChangelogController implements Controller<VBox> {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter MONTH_FORMAT = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);
    private static final String REPOSITORY_URL = "https://github.com/magge-faf/faf-moderator-client-develop-modified";
    private static final String PROJECT_ISSUES_URL = REPOSITORY_URL + "/issues";
    private static final String OPEN_LINK_PREFIX = "open:";
    private static final Pattern INLINE_TOKEN = Pattern.compile(
            "`([^`]+)`"
                    + "|\\[([^\\]]+)]\\((https?://[^)\\s]+)\\)"
                    + "|(https?://[^\\s<]+[^\\s<.,;:!?)])"
                    + "|(?<![\\w&/])#(\\d+)\\b"
                    + "|(?<![\\w/@.])@([A-Za-z0-9](?:[A-Za-z0-9-]{0,38}))\\b");
    private static final Pattern BOLD = Pattern.compile("\\*\\*(.+?)\\*\\*");
    private static final Pattern PULL_REQUEST_URL = Pattern.compile("/pull/(\\d+)$");
    private static final int MAX_TITLE_PREFIX_LENGTH = 60;

    private final ApplicationUpdateService applicationUpdateService;
    private final PlatformService platformService;
    private final LocalPreferences localPreferences;

    @FXML
    public VBox root;
    @FXML
    public Label releaseInfoLabel;
    @FXML
    public WebView changelogWebView;

    private boolean loaded;

    @Override
    public VBox getRoot() {
        return root;
    }

    @FXML
    public void initialize() {
        changelogWebView.setStyle("-fx-background-color: " + palette().background() + ";");
        changelogWebView.getEngine().setOnAlert(event -> openLink(event.getData()));
        showChangelogMessage("Select Refresh to load recent GitHub release notes.");
    }

    public void loadIfNeeded() {
        if (!loaded) {
            onRefresh();
        }
    }

    @FXML
    public void onRefresh() {
        releaseInfoLabel.setText("Loading recent builds...");

        Thread thread = new Thread(() -> {
            try {
                List<GithubRelease> releases = applicationUpdateService.fetchRecentReleases();
                Platform.runLater(() -> {
                    loaded = true;
                    if (releases.isEmpty()) {
                        releaseInfoLabel.setText("No GitHub releases found.");
                        showChangelogMessage("");
                    } else {
                        releaseInfoLabel.setText("");
                        changelogWebView.getEngine().loadContent(buildHtml(renderReleases(releases)));
                    }
                });
            } catch (Exception e) {
                log.warn("Failed to load GitHub changelog releases", e);
                Platform.runLater(() -> {
                    releaseInfoLabel.setText("Failed to load recent builds.");
                    showChangelogMessage(e.getMessage() == null ? e.toString() : e.getMessage());
                });
            }
        }, "changelog-loader");
        thread.setDaemon(true);
        thread.start();
    }

    @FXML
    public void onOpenProjectIssues() {
        platformService.showDocument(PROJECT_ISSUES_URL);
    }

    private void openLink(String alertData) {
        if (alertData == null || !alertData.startsWith(OPEN_LINK_PREFIX)) {
            return;
        }
        String url = alertData.substring(OPEN_LINK_PREFIX.length());
        if (url.startsWith("https://") || url.startsWith("http://")) {
            platformService.showDocument(url);
        }
    }

    private void showChangelogMessage(String message) {
        changelogWebView.getEngine().loadContent(buildHtml("<div class=\"message\">" + escapeHtml(message) + "</div>"));
    }

    private String renderReleases(List<GithubRelease> releases) {
        Map<String, List<Integer>> groups = new LinkedHashMap<>();
        for (int index = 0; index < releases.size(); index++) {
            GithubRelease release = releases.get(index);
            String group = release.publishedAt() == null
                    ? "Undated"
                    : MONTH_FORMAT.format(YearMonth.from(release.publishedAt()));
            groups.computeIfAbsent(group, key -> new ArrayList<>()).add(index);
        }

        List<ReleaseNotesParser.ReleaseNotes> notes = releases.stream()
                .map(release -> ReleaseNotesParser.parse(release.changelogText()))
                .toList();

        StringBuilder nav = new StringBuilder("<aside class=\"nav\" id=\"nav\">");
        groups.forEach((group, indexes) -> {
            nav.append("<div class=\"group-head\"><span>").append(escapeHtml(group)).append("</span><span class=\"sep\">&middot;</span><span>")
                    .append(indexes.size()).append(indexes.size() == 1 ? " release" : " releases").append("</span></div>")
                    .append("<div class=\"group\">");
            for (int index : indexes) {
                GithubRelease release = releases.get(index);
                nav.append("<div class=\"rel-item\" data-i=\"").append(index).append("\"><span class=\"dot\"></span>")
                        .append("<span class=\"tag\">").append(escapeHtml(release.displayName())).append("</span>");
                if (index == 0) {
                    nav.append("<span class=\"badge latest\">Latest</span>");
                }
                if (applicationUpdateService.isInstalledVersion(release.tagName())) {
                    nav.append("<span class=\"badge installed\">Installed</span>");
                }
                nav.append("<span class=\"count\">").append(notes.get(index).changeCount()).append("</span></div>");
            }
            nav.append("</div>");
        });
        nav.append("</aside>");

        StringBuilder detail = new StringBuilder("<main class=\"detail\" id=\"detail\">");
        for (int index = 0; index < releases.size(); index++) {
            detail.append(renderRelease(releases.get(index), notes.get(index), index));
        }
        detail.append("</main>");

        return "<div class=\"layout\">" + nav + detail + "</div>";
    }

    private String renderRelease(GithubRelease release, ReleaseNotesParser.ReleaseNotes notes, int index) {
        StringBuilder html = new StringBuilder("<section class=\"release\" id=\"r").append(index).append("\">");
        html.append("<header><div class=\"title-row\"><h1>").append(escapeHtml(release.displayName())).append("</h1>");
        if (index == 0) {
            html.append("<span class=\"badge latest\">Latest</span>");
        }
        if (applicationUpdateService.isInstalledVersion(release.tagName())) {
            html.append("<span class=\"badge installed\">Installed</span>");
        }
        html.append("</div><div class=\"meta\">");

        List<String> meta = new ArrayList<>();
        int changes = notes.changeCount();
        meta.add(changes + (changes == 1 ? " change" : " changes"));
        meta.add(notes.areas().size() + (notes.areas().size() == 1 ? " area" : " areas"));
        if (release.publishedAt() != null) {
            meta.add("Published " + DATE_FORMAT.format(release.publishedAt()));
        }
        if (release.htmlUrl() != null && !release.htmlUrl().isBlank()) {
            meta.add(link(escapeHtml(release.htmlUrl()), "View on GitHub"));
        }
        if (notes.sourceUrl() != null) {
            Matcher pullRequest = PULL_REQUEST_URL.matcher(notes.sourceUrl());
            meta.add(link(escapeHtml(notes.sourceUrl()), pullRequest.find() ? "PR #" + pullRequest.group(1) : "Source"));
        }
        html.append(String.join("<span class=\"sep\">&middot;</span>", meta)).append("</div>");
        if (notes.hasKinds()) {
            // filter chips only for notes in the tagged format; older releases have no kinds to filter by
            html.append("<div class=\"chips\"><span class=\"chip active\" data-k=\"all\">All <b>")
                    .append(changes).append("</b></span>");
            for (ReleaseNotesParser.Kind kind : ReleaseNotesParser.Kind.values()) {
                int count = notes.count(kind);
                if (count > 0) {
                    html.append("<span class=\"chip\" data-k=\"").append(kind.cssClass()).append("\"><i class=\"pip ")
                            .append(kind.cssClass()).append("\"></i>").append(kind.label()).append(" <b>")
                            .append(count).append("</b></span>");
                }
            }
            html.append("</div>");
        }
        html.append("</header>");

        if (notes.areas().isEmpty()) {
            html.append("<div class=\"message\">No changelog text was published for this release.</div>");
        }
        for (ReleaseNotesParser.Area area : notes.areas()) {
            html.append("<div class=\"area\"><div class=\"area-name\">").append(renderInline(area.name()))
                    .append("</div><ul>");
            for (ReleaseNotesParser.Item item : area.items()) {
                ReleaseNotesParser.Kind kind = item.kind();
                if (kind == null) {
                    html.append("<li data-k=\"none\">");
                } else {
                    html.append("<li class=\"tagged\" data-k=\"").append(kind.cssClass()).append("\"><span class=\"kind ")
                            .append(kind.cssClass()).append("\"><i class=\"pip ").append(kind.cssClass()).append("\"></i>")
                            .append(kind.label()).append("</span><span class=\"text\">");
                }
                html.append(renderItemText(item.text()));
                if (kind != null) {
                    html.append("</span>");
                }
                if (!item.details().isEmpty()) {
                    html.append("<ul>");
                    item.details().forEach(detail -> html.append("<li>").append(renderInline(detail)).append("</li>"));
                    html.append("</ul>");
                }
                html.append("</li>");
            }
            html.append("</ul></div>");
        }
        return html.append("</section>").toString();
    }

    /**
     * Older free-form notes use "Feature name — description"; show the feature name in bold like a sub-title.
     */
    private String renderItemText(String text) {
        int dash = text.indexOf(" — ");
        if (dash > 0 && dash <= MAX_TITLE_PREFIX_LENGTH && !text.substring(0, dash).contains("**")) {
            return "<strong>" + renderInline(text.substring(0, dash)) + "</strong> &mdash; " + renderInline(text.substring(dash + 3));
        }
        return renderInline(text);
    }

    private String renderInline(String text) {
        String escaped = escapeHtml(text);
        Matcher matcher = INLINE_TOKEN.matcher(escaped);
        StringBuilder rendered = new StringBuilder();
        int last = 0;
        while (matcher.find()) {
            rendered.append(BOLD.matcher(escaped.substring(last, matcher.start())).replaceAll("<strong>$1</strong>"));
            if (matcher.group(1) != null) {
                rendered.append("<code>").append(matcher.group(1)).append("</code>");
            } else if (matcher.group(2) != null) {
                rendered.append(link(matcher.group(3), matcher.group(2)));
            } else if (matcher.group(4) != null) {
                rendered.append(link(matcher.group(4), matcher.group(4)));
            } else if (matcher.group(5) != null) {
                rendered.append(link(REPOSITORY_URL + "/issues/" + matcher.group(5), "#" + matcher.group(5)));
            } else {
                rendered.append(link("https://github.com/" + matcher.group(6), "@" + matcher.group(6)));
            }
            last = matcher.end();
        }
        rendered.append(BOLD.matcher(escaped.substring(last)).replaceAll("<strong>$1</strong>"));
        return rendered.toString();
    }

    /**
     * Both arguments must already be HTML-escaped.
     */
    private static String link(String escapedUrl, String labelHtml) {
        return "<a href=\"" + escapedUrl + "\">" + labelHtml + "</a>";
    }

    private String buildHtml(String body) {
        Palette colors = palette();
        return """
                <!doctype html>
                <html>
                <head>
                  <meta charset="utf-8">
                  <style>
                    * { box-sizing: border-box; }
                    html, body { height: 100%%; margin: 0; }
                    body {
                      font-family: "Segoe UI", Arial, sans-serif;
                      font-size: 13px;
                      line-height: 1.55;
                      color: %1$s;
                      background: %2$s;
                      overflow: hidden;
                    }
                    a { color: %3$s; text-decoration: none; cursor: pointer; }
                    a:hover { text-decoration: underline; }
                    code {
                      font-family: Consolas, "Cascadia Mono", monospace;
                      font-size: 12px;
                      background: %4$s;
                      border-radius: 4px;
                      padding: 1px 4px;
                    }
                    .message { padding: 16px; color: %5$s; }
                    .layout { display: flex; height: 100%%; padding: 4px 4px 4px 0; gap: 14px; }
                    .sep { margin: 0 6px; color: %5$s; }
                    .badge {
                      font-size: 11px;
                      line-height: 1;
                      padding: 4px 6px;
                      border-radius: 4px;
                      margin-left: 8px;
                      white-space: nowrap;
                    }
                    .badge.latest { color: %3$s; background: %6$s; }
                    .badge.installed { color: %1$s; background: %4$s; }

                    /* overflow-y: scroll, not auto: JavaFX WebKit lays the rows out before an auto scrollbar
                       appears and does not reflow them, so the counts would end up under the scrollbar.
                       300px fits a tag such as v2026-12-04.10 with both the Latest and Installed badges. */
                    .nav { width: 300px; flex: none; overflow-x: hidden; overflow-y: scroll; padding: 2px 6px 12px 4px; outline: none; }
                    ::-webkit-scrollbar { width: 10px; height: 10px; }
                    ::-webkit-scrollbar-track { background: transparent; }
                    ::-webkit-scrollbar-thumb { background: %7$s; border-radius: 5px; border: 2px solid %2$s; }
                    ::-webkit-scrollbar-thumb:hover { background: %5$s; }
                    .group-head {
                      display: flex;
                      align-items: center;
                      font-size: 11px;
                      color: %5$s;
                      margin: 14px 0 4px 18px;
                    }
                    .group-head::after { content: ""; flex: 1; height: 1px; background: %7$s; margin-left: 8px; }
                    .group-head:first-child { margin-top: 2px; }
                    .group { position: relative; margin-left: 6px; border-left: 1px solid %7$s; }
                    .rel-item {
                      position: relative;
                      display: flex;
                      align-items: center;
                      margin-left: 10px;
                      padding: 6px 10px;
                      border-radius: 6px;
                      cursor: pointer;
                      font-weight: 600;
                    }
                    .rel-item:hover { background: %8$s; }
                    .rel-item.active { background: %9$s; }
                    .rel-item .dot {
                      position: absolute;
                      left: -14px;
                      width: 7px;
                      height: 7px;
                      border-radius: 50%%;
                      background: %7$s;
                    }
                    .rel-item.active .dot { background: %3$s; box-shadow: 0 0 0 3px %6$s; }
                    .rel-item .tag { min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
                    .rel-item .count { margin-left: auto; padding-left: 8px; font-size: 11px; font-weight: 400; color: %5$s; }

                    .detail {
                      flex: 1;
                      overflow-y: auto;
                      background: %10$s;
                      border: 1px solid %7$s;
                      border-radius: 8px;
                      padding: 28px 40px 32px 40px;
                    }
                    .release { display: none; max-width: 1000px; }
                    .release.active { display: block; }
                    .title-row { display: flex; align-items: center; }
                    h1 { font-size: 26px; line-height: 1.2; margin: 0; color: %11$s; }
                    .meta { font-size: 12px; color: %5$s; margin: 8px 0 18px 0; }
                    .area {
                      display: flex;
                      gap: 24px;
                      padding: 16px 0;
                      border-top: 1px solid %7$s;
                    }
                    .area-name { width: 170px; flex: none; font-weight: 600; color: %11$s; }
                    .area ul { margin: 0; padding-left: 18px; flex: 1; }
                    .area li { margin: 0 0 8px 0; }
                    .area li:last-child { margin-bottom: 0; }
                    .area li ul { margin-top: 6px; }

                    /* change kinds: New / Improved / Fixed / Removed */
                    .pip { display: inline-block; width: 6px; height: 6px; border-radius: 50%%; margin-right: 6px; vertical-align: middle; }
                    .pip.new { background: #4ea1ff; }
                    .pip.improved { background: #b48cff; }
                    .pip.fixed { background: #3fb968; }
                    .pip.removed { background: #f2605a; }
                    .area li.tagged { list-style: none; margin-left: -18px; display: grid; grid-template-columns: 92px 1fr; }
                    .area li.tagged > ul { grid-column: 2; }
                    .kind { font-size: 12px; font-weight: 600; white-space: nowrap; }
                    .kind.new { color: #4ea1ff; }
                    .kind.improved { color: #b48cff; }
                    .kind.fixed { color: #3fb968; }
                    .kind.removed { color: #f2605a; }
                    .chips { display: flex; flex-wrap: wrap; gap: 8px; margin: 0 0 18px 0; }
                    .chip {
                      font-size: 12px;
                      padding: 4px 12px;
                      border: 1px solid %7$s;
                      border-radius: 14px;
                      cursor: pointer;
                      user-select: none;
                    }
                    .chip b { font-weight: 400; color: %5$s; margin-left: 4px; }
                    .chip:hover { background: %8$s; }
                    .chip.active { border-color: %3$s; background: %6$s; }
                  </style>
                </head>
                <body>%12$s
                <script>
                  (function () {
                    var items = document.querySelectorAll('.rel-item');
                    var detail = document.getElementById('detail');
                    var current = -1;
                    function select(index) {
                      if (index < 0 || index >= items.length || index === current) { return; }
                      if (current >= 0) {
                        items[current].classList.remove('active');
                        document.getElementById('r' + current).classList.remove('active');
                      }
                      current = index;
                      items[index].classList.add('active');
                      document.getElementById('r' + index).classList.add('active');
                      detail.scrollTop = 0;
                      items[index].scrollIntoView({ block: 'nearest' });
                    }
                    document.addEventListener('click', function (event) {
                      var anchor = event.target.closest('a[href]');
                      if (anchor) {
                        event.preventDefault();
                        alert('%13$s' + anchor.getAttribute('href'));
                        return;
                      }
                      var chip = event.target.closest('.chip');
                      if (chip) { filter(chip); return; }
                      var item = event.target.closest('.rel-item');
                      if (item) { select(parseInt(item.getAttribute('data-i'), 10)); }
                    });
                    // shows only one kind of change in a release; areas without such changes are hidden
                    function filter(chip) {
                      var release = chip.closest('.release');
                      var kind = chip.getAttribute('data-k');
                      release.querySelectorAll('.chip').forEach(function (other) {
                        other.classList.toggle('active', other === chip);
                      });
                      release.querySelectorAll('.area').forEach(function (area) {
                        var shown = 0;
                        area.querySelectorAll(':scope > ul > li').forEach(function (li) {
                          var match = kind === 'all' || li.getAttribute('data-k') === kind;
                          li.style.display = match ? '' : 'none';
                          if (match) { shown++; }
                        });
                        area.style.display = shown ? '' : 'none';
                      });
                    }
                    document.addEventListener('keydown', function (event) {
                      if (event.key === 'ArrowDown') { select(current + 1); event.preventDefault(); }
                      if (event.key === 'ArrowUp') { select(current - 1); event.preventDefault(); }
                    });
                    if (items.length) { select(0); }
                  })();
                </script>
                </body>
                </html>
                """.formatted(colors.text(), colors.background(), colors.accent(), colors.codeBackground(), colors.muted(),
                colors.accentSoft(), colors.border(), colors.hover(), colors.selected(), colors.card(), colors.heading(),
                body, OPEN_LINK_PREFIX);
    }

    private Palette palette() {
        return localPreferences.getTabSettings().isDarkModeCheckBox()
                ? new Palette("#1f2329", "#252a31", "#dce1e8", "#f2f5f8", "#8b95a3", "#343b45",
                "#4ea1ff", "rgba(78, 161, 255, 0.16)", "#303640", "#2a3038", "#333a44")
                : new Palette("#f4f5f7", "#ffffff", "#202124", "#111418", "#6a737d", "#e1e4e8",
                "#0969da", "rgba(9, 105, 218, 0.12)", "#eef0f2", "#eceff2", "#e3e6ea");
    }

    private record Palette(String background, String card, String text, String heading, String muted, String border,
                           String accent, String accentSoft, String codeBackground, String hover, String selected) {
    }

    private static String escapeHtml(String text) {
        return text == null ? "" : text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
