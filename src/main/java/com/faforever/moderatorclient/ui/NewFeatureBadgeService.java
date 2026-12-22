package com.faforever.moderatorclient.ui;

import com.faforever.moderatorclient.config.ApplicationVersion;
import com.faforever.moderatorclient.config.local.LocalPreferences;
import com.faforever.moderatorclient.update.ApplicationUpdateService;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TabPane;
import javafx.scene.control.TitledPane;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.Labeled;
import javafx.scene.control.MenuItem;
import javafx.stage.WindowEvent;
import javafx.scene.control.Tab;
import javafx.scene.control.Tooltip;
import javafx.scene.input.MouseEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * "New" badges for recently added features: on the feature's main tab and next to the control it lives in.
 * A badge goes away when it is clicked, or once this install has run {@link #RELEASES_SHOWN} release versions
 * since the badge was first shown. Runs from a dev checkout are not releases, so there only clicking clears it.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NewFeatureBadgeService {

    static final int RELEASES_SHOWN = 3;
    public static final String GAME_ANALYSIS_FEATURE = "game-analysis-reported-games";
    private static final String BADGE_STYLE = "-fx-background-color: #2e9d4f; -fx-text-fill: white; -fx-font-size: 11px;"
            + " -fx-font-weight: bold; -fx-padding: 0 4 0 4; -fx-background-radius: 6; -fx-cursor: hand;";

    /**
     * A feature to announce. Add new features at the top; remove entries once they have expired for everyone.
     *
     * @param tabIds  main tabs that get a badge
     * @param nodeIds fx:ids of labelled controls inside those tabs that get a badge next to their text
     */
    public record Feature(String id, String description, List<String> tabIds, List<String> nodeIds) {
    }

    static final List<Feature> FEATURES = List.of(
            new Feature("game-analysis-map-mode",
                    "Game Analysis has a Map / Mode tab: it estimates the player's skill per map and mode, shows whether"
                            + " a rating swing happened on new or familiar maps, and compares results with and without"
                            + " frequent co-players.",
                    List.of("userManagementTab"),
                    List.of("openGameAnalysisButton")),
            new Feature("smurf-check-recent-workers",
                    "Check For Smurf Accounts checks several accounts at once with the bulk lookup workers"
                            + " (default 10, set in the user tab's Settings) and loads only recently active"
                            + " accounts, so it starts and finishes sooner. Stop ends it right away.",
                    List.of("userManagementTab"),
                    List.of("checkRecentAccountsForSmurfsButton", "userSettingsTab")),
            new Feature("smurf-suppress-no-matches",
                    "Expert setting: Suppress \"(no matches)\" lines hides values that lead to no other account,"
                            + " so the Smurf Village log only shows what matched.",
                    List.of("userManagementTab"),
                    List.of("suppressNoMatchesCheckBox")),
            new Feature("replay-from-log-line",
                    "Double-click a line, or right-click it, to start the replay shortly before that moment,"
                            + " watching from that player's view. 'Pause earlier by (s)' in Settings sets how early.",
                    List.of("reportTab"),
                    List.of("reportChatLogTab", "reportModeratorEventsTab")),
            new Feature("copy-all-for-ai",
                    "Copy All for AI copies the full chat log, every moderator event and your AI prompt in one go.\n\n"
                            + "Each copy button now shows \"Copied\" when pressed, and Reports > Settings can hide"
                            + " the copy buttons you do not use",
                    List.of("reportTab"),
                    List.of("copyAllForAiButton", "reportSettingsTab", "showCopyButtonsTitleLabel")),
            new Feature("replay-pause-points",
                    "Start Replay pauses at the report's incident time, watches from the reported player"
                            + " and lists their events and chat in-game (needs the mod from Settings)",
                    List.of("reportTab", "settingsTab"),
                    List.of("startReplayButton", "replayPausePointsTitleLabel")),
            new Feature(GAME_ANALYSIS_FEATURE,
                    "Game Analysis shows win odds, before/after context and opponent gains for reported games,"
                            + " and the rating chart zooms with the mouse wheel.\n\n"
                            + "To open it: search a user, right-click them in the results and choose"
                            + " \"Open Game Analysis\" (or use the button in Last Games)",
                    List.of("userManagementTab"),
                    List.of("openGameAnalysisButton"))
    );

    private final LocalPreferences localPreferences;
    private final ApplicationUpdateService applicationUpdateService;
    private final Map<Tab, Label> tabBadges = new HashMap<>();
    private List<Tab> decoratedTabs = List.of();
    private final Map<Labeled, Label> nodeBadges = new HashMap<>();

    /** Records the running version once per release, which is what expires badges. Call once at startup. */
    public void recordRunningVersion() {
        boolean release = applicationUpdateService.isPackagedReleaseInstall();
        if (recordVersion(localPreferences.getUi(), ApplicationVersion.CURRENT_VERSION, release)) {
            log.debug("Recorded release {} for new-feature badges", ApplicationVersion.CURRENT_VERSION);
        }
    }

    static boolean recordVersion(LocalPreferences.UI ui, String version, boolean release) {
        if (!release || version == null || ui.getReleaseVersionsRun().contains(version)) {
            return false;
        }
        ui.getReleaseVersionsRun().add(version);
        return true;
    }

    /** Whether the feature still gets a badge; the first call for a feature starts its countdown. */
    static boolean isNew(LocalPreferences.UI ui, String featureId) {
        if (ui.getDismissedNewFeatures().contains(featureId)) {
            return false;
        }
        int releasesRun = ui.getReleaseVersionsRun().size();
        Map<String, Integer> firstSeen = ui.getNewFeatureFirstSeen();
        int seenAt = firstSeen.computeIfAbsent(featureId, id -> releasesRun);
        return releasesRun - seenAt < RELEASES_SHOWN;
    }

    /**
     * Whether the feature's badge at one place (a tab, sub-tab or control, by its fx:id) still shows. Clicking a
     * badge hides only that badge; the feature's badges elsewhere stay until clicked or the feature expires.
     */
    static boolean isShown(LocalPreferences.UI ui, String featureId, String locationId) {
        return isNew(ui, featureId) && !ui.getDismissedNewFeatures().contains(locationKey(featureId, locationId));
    }

    static void dismissAt(LocalPreferences.UI ui, String featureId, String locationId) {
        dismiss(ui, locationKey(featureId, locationId));
    }

    private static String locationKey(String featureId, String locationId) {
        return featureId + "#" + locationId;
    }

    static void dismiss(LocalPreferences.UI ui, String featureId) {
        if (!ui.getDismissedNewFeatures().contains(featureId)) {
            ui.getDismissedNewFeatures().add(featureId);
        }
    }

    static final String CHANGELOG_TAB_ID = "changelogTab";

    /** The release notes of the running version count as new until the Changelog tab is opened. */
    static Feature changelogFeature() {
        return new Feature("changelog-" + ApplicationVersion.CURRENT_VERSION,
                "Release notes for " + ApplicationVersion.CURRENT_VERSION + ". Opening the tab hides this badge.",
                List.of(CHANGELOG_TAB_ID), List.of());
    }

    private static List<Feature> allFeatures() {
        List<Feature> features = new java.util.ArrayList<>(FEATURES);
        features.add(changelogFeature());
        return features;
    }

    /** Debug aid: forgets clicked-away badges and countdowns, then shows every badge again. Returns how many. */
    public int resetBadges() {
        LocalPreferences.UI ui = localPreferences.getUi();
        ui.getDismissedNewFeatures().clear();
        ui.getNewFeatureFirstSeen().clear();
        decorate(decoratedTabs);
        int shown = tabBadges.size() + nodeBadges.size();
        log.info("New-feature badges reset, {} badge(s) shown", shown);
        return shown;
    }

    /** Marks the running version's release notes as read; call when the Changelog tab is opened. */
    public void changelogOpened() {
        dismissAndRefresh(changelogFeature().id());
    }

    /**
     * Puts a badge on a context-menu entry while the feature is new. Using the entry counts as having seen the
     * feature, so it also hides the feature's other badges.
     */
    public void decorate(MenuItem item, String featureId) {
        item.parentPopupProperty().addListener((obs, oldPopup, popup) -> {
            if (popup != null) {
                popup.addEventHandler(WindowEvent.WINDOW_SHOWING, event -> item.setGraphic(
                        isNew(localPreferences.getUi(), featureId) ? createMenuBadge(featureId) : null));
            }
        });
        item.addEventHandler(javafx.event.ActionEvent.ACTION, event -> dismissAndRefresh(featureId));
    }

    private Label createMenuBadge(String featureId) {
        Label badge = new Label("NEW");
        badge.setStyle(BADGE_STYLE);
        FEATURES.stream().filter(feature -> feature.id().equals(featureId)).findFirst()
                .ifPresent(feature -> badge.setTooltip(instantTooltip(feature.description())));
        return badge;
    }

    /** Shows on hover without the usual delay and stays while the mouse is on the badge. */
    private static Tooltip instantTooltip(String text) {
        Tooltip tooltip = new Tooltip(text);
        tooltip.setShowDelay(javafx.util.Duration.ZERO);
        tooltip.setHideDelay(javafx.util.Duration.ZERO);
        tooltip.setShowDuration(javafx.util.Duration.INDEFINITE);
        tooltip.setWrapText(true);
        tooltip.setMaxWidth(480);
        tooltip.setStyle("-fx-font-size: 14px;");
        return tooltip;
    }

    private void dismissAndRefresh(String featureId) {
        if (localPreferences.getUi().getDismissedNewFeatures().contains(featureId)) {
            return;
        }
        dismiss(localPreferences.getUi(), featureId);
        decorate(decoratedTabs);
    }

    /** Puts badges on the given main tabs and their content; safe to call again after tabs are rebuilt. */
    public void decorate(List<Tab> tabs) {
        removeBadges();
        decoratedTabs = List.copyOf(tabs);
        LocalPreferences.UI ui = localPreferences.getUi();
        for (Tab tab : tabs) {
            List<Feature> tabFeatures = allFeatures().stream()
                    .filter(feature -> feature.tabIds().contains(tab.getId()))
                    .filter(feature -> isNew(ui, feature.id()))
                    .toList();
            if (tabFeatures.isEmpty()) {
                continue;
            }
            List<Feature> tabBadgeFeatures = tabFeatures.stream()
                    .filter(feature -> isShown(ui, feature.id(), tab.getId()))
                    .toList();
            if (!tabBadgeFeatures.isEmpty() && tab.getGraphic() == null) {
                Label badge = createBadge(tabBadgeFeatures, tab.getId(), tabs);
                tab.setGraphic(badge);
                tabBadges.put(tab, badge);
            }
            for (Feature feature : tabFeatures) {
                for (String nodeId : feature.nodeIds()) {
                    if (!isShown(ui, feature.id(), nodeId)) {
                        continue;
                    }
                    Object node = findById(tab.getContent(), nodeId);
                    if (node instanceof Tab subTab && subTab.getGraphic() == null) {
                        Label badge = createBadge(List.of(feature), nodeId, tabs);
                        subTab.setGraphic(badge);
                        tabBadges.put(subTab, badge);
                    } else if (node instanceof Labeled labeled && labeled.getGraphic() == null) {
                        Label badge = createBadge(List.of(feature), nodeId, tabs);
                        labeled.setGraphic(badge);
                        labeled.setContentDisplay(ContentDisplay.RIGHT);
                        nodeBadges.put(labeled, badge);
                    }
                }
            }
        }
    }

    /**
     * Finds the node, or a sub-tab, with this fx:id. Badges are placed at startup, before controls have skins, so
     * {@link Node#lookup} cannot see inside split panes, scroll panes, titled panes or tab panes; their items,
     * content and tabs are walked directly instead.
     */
    static Object findById(Node node, String id) {
        if (node == null) {
            return null;
        }
        if (id.equals(node.getId())) {
            return node;
        }
        List<Node> children = new java.util.ArrayList<>();
        if (node instanceof SplitPane splitPane) {
            children.addAll(splitPane.getItems());
        } else if (node instanceof ScrollPane scrollPane) {
            children.add(scrollPane.getContent());
        } else if (node instanceof TitledPane titledPane) {
            children.add(titledPane.getContent());
        } else if (node instanceof TabPane tabPane) {
            for (Tab tab : tabPane.getTabs()) {
                if (id.equals(tab.getId())) {
                    return tab;
                }
                children.add(tab.getContent());
            }
        }
        if (node instanceof Parent parent) {
            children.addAll(parent.getChildrenUnmodifiable());
        }
        for (Node child : children) {
            Object found = findById(child, id);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private Label createBadge(List<Feature> features, String locationId, List<Tab> tabs) {
        Label badge = new Label("NEW");
        badge.setStyle(BADGE_STYLE);
        String description = String.join("\n\n", features.stream().map(Feature::description).toList());
        badge.setTooltip(instantTooltip(description + "\n\nClick to hide this badge."));
        // a tab shows its graphic left of the text; the badge belongs after it
        badge.parentProperty().addListener((obs, oldParent, newParent) -> {
            if (newParent instanceof Labeled labeled) {
                labeled.setContentDisplay(ContentDisplay.RIGHT);
            }
        });
        // a button arms on press and fires on release: keep both from reaching the control the badge sits on,
        // so clicking the badge only hides it (the scene still generates MOUSE_CLICKED below)
        badge.addEventFilter(MouseEvent.MOUSE_PRESSED, MouseEvent::consume);
        badge.addEventFilter(MouseEvent.MOUSE_RELEASED, MouseEvent::consume);
        badge.addEventFilter(MouseEvent.MOUSE_CLICKED, event -> {
            features.forEach(feature -> dismissAt(localPreferences.getUi(), feature.id(), locationId));
            decorate(tabs);
            event.consume();
        });
        return badge;
    }

    private void removeBadges() {
        // a tab's graphic is bound into its skin, so it is cleared on the tab itself
        tabBadges.forEach((tab, badge) -> {
            if (tab.getGraphic() == badge) {
                tab.setGraphic(null);
            }
        });
        tabBadges.clear();
        nodeBadges.forEach((labeled, badge) -> {
            if (labeled.getGraphic() == badge) {
                labeled.setGraphic(null);
            }
        });
        nodeBadges.clear();
    }
}
