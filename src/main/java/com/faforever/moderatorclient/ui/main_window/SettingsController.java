package com.faforever.moderatorclient.ui.main_window;

import com.faforever.moderatorclient.config.local.LocalPreferences;
import com.faforever.moderatorclient.config.local.LocalPreferencesReaderWriter;
import com.faforever.moderatorclient.config.ApplicationPaths;
import com.faforever.moderatorclient.config.ConfigurationBackups;
import javafx.scene.layout.HBox;
import java.util.List;
import com.faforever.moderatorclient.replay.ReplayPausePointService;
import com.faforever.moderatorclient.replay.ReplayStorageService;
import com.faforever.moderatorclient.update.ApplicationUpdateService;
import com.faforever.moderatorclient.ui.Controller;
import com.faforever.moderatorclient.ui.MainController;
import com.faforever.moderatorclient.ui.PairCompareLink;
import com.faforever.moderatorclient.ui.ViewHelper;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.util.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import javafx.scene.Scene;
import javafx.scene.layout.Pane;
import javafx.util.StringConverter;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

@Component
@Slf4j
@RequiredArgsConstructor
public class SettingsController implements Controller<Pane> {
    private final LocalPreferences localPreferences;
    private final MainController mainController;
    private final ApplicationUpdateService applicationUpdateService;
    private final ReplayStorageService replayStorageService;
    private final ReplayPausePointService replayPausePointService;
    private final com.faforever.moderatorclient.ui.NewFeatureBadgeService newFeatureBadgeService;
    @FXML
    public Label debugStatusLabel;

    public VBox root;
    @FXML
    public CheckBox rememberLoginCheckBox;
    @FXML
    public CheckBox darkModeCheckBox;
    @FXML
    public ComboBox<Tab> defaultActiveTabComboBox;
    @FXML
    public ListView<Tab> mainTabsListView;
    @FXML
    public Label mainTabsCountLabel;
    @FXML
    public CheckBox hideTabsWithoutPermissionCheckBox;
    @FXML
    public Button openAiPromptButton;

    @FXML
    public ComboBox<String> browserComboBox;
    @FXML
    public CheckBox fetchBansOnStartupCheckBox;
    @FXML
    public CheckBox ircDebugTrafficCheckBox;
    @FXML
    public CheckBox automaticConfigurationBackupsOnExitCheckBox;
    @FXML
    public CheckBox autoPurgeTempReplaysOlderThanOneDayCheckBox;
    @FXML
    public Label replayFolderInfoLabel;
    @FXML
    public Label replayFolderStatusLabel;
    @FXML
    public TextField updateBackupFolderTextField;
    @FXML
    public Label updateBackupFolderInfoLabel;
    @FXML
    public Label configBackupSummaryLabel;
    @FXML
    public Label updateBackupFolderStatusLabel;
    @FXML
    public Label updateBackupFolderDefaultLabel;
    @FXML
    public Label updaterDataFolderInfoLabel;
    @FXML
    public Label updaterDataFolderStatusLabel;
    @FXML
    public CheckBox autoPauseReplayAtIncidentCheckBox;
    @FXML
    public CheckBox askForPauseTimeWhenUnreadableCheckBox;
    @FXML
    public CheckBox autoUpdateReplayPauseModCheckBox;
    @FXML
    public CheckBox showReplayEventsInGameCheckBox;
    @FXML
    public CheckBox fastForwardToPausePointCheckBox;
    @FXML
    public CheckBox focusReportedPlayerInReplayCheckBox;
    @FXML
    public TextField replayPauseLeadInSecondsTextField;
    @FXML
    public TextField faModsFolderTextField;
    @FXML
    public TextField pairCompareUrlTextField;
    @FXML
    public Button installReplayPauseModButton;
    @FXML
    public Label replayPauseModStatusLabel;

    private String defaultUpdateBackupFolder;
    private PauseTransition updateBackupFolderRefreshDelay;
    private final AtomicLong updateBackupFolderInfoGeneration = new AtomicLong();

    @Override
    public VBox getRoot() {return root;}

    @FXML
    public void onOpenReportSettings() {
        mainController.openReportSettings();
    }

    @FXML
    public void onOpenUserSettings() {
        mainController.openUserSettings();
    }

    @FXML
    public void initialize() throws IOException {
        defaultActiveTabComboBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(Tab tab) {
                if (tab == null) return "";
                else return tab.getText();
            }

            @Override
            public Tab fromString(String s) {
                return null;
            }
        });
        log.debug(defaultActiveTabComboBox.getSelectionModel().toString());

        rememberLoginCheckBox.setSelected(localPreferences.getAutoLogin().isEnabled());
        darkModeCheckBox.setSelected(localPreferences.getTabSettings().isDarkModeCheckBox());

        mainController.getRoot().getTabs().forEach(tab -> {
            defaultActiveTabComboBox.getItems().add(tab);
            if (Objects.equals(tab.getId(), localPreferences.getUi().getStartUpTab())) {
                defaultActiveTabComboBox.getSelectionModel().select(tab);
                log.debug(tab.getText());
            }
        });

        initializeMainTabLayoutSettings();

        fetchBansOnStartupCheckBox.setSelected(localPreferences.getTabSettings().isFetchBansOnStartupCheckBox());
        ircDebugTrafficCheckBox.setSelected(localPreferences.getTabIrcChat().isDebugTraffic());
        ircDebugTrafficCheckBox.selectedProperty().addListener((obs, oldVal, newVal) ->
                localPreferences.getTabIrcChat().setDebugTraffic(newVal));
        autoPurgeTempReplaysOlderThanOneDayCheckBox.setSelected(
                localPreferences.getTabSettings().isAutoPurgeTempReplaysOlderThanOneDayCheckBox()
        );
        automaticConfigurationBackupsOnExitCheckBox.setSelected(
                localPreferences.getTabSettings().isAutomaticConfigurationBackupsOnExitCheckBox()
        );
        defaultUpdateBackupFolder = applicationUpdateService.resolveDefaultBackupDirectory().toString();
        String configuredBackupFolder = localPreferences.getTabSettings().getUpdateBackupFolder();
        updateBackupFolderTextField.setText(
                configuredBackupFolder == null || configuredBackupFolder.isBlank()
                        ? defaultUpdateBackupFolder
                        : configuredBackupFolder
        );
        updateBackupFolderTextField.setPromptText(defaultUpdateBackupFolder);
        updateBackupFolderRefreshDelay = new PauseTransition(Duration.millis(250));
        updateBackupFolderRefreshDelay.setOnFinished(event -> refreshUpdateBackupFolderInfo());
        updateBackupFolderTextField.textProperty().addListener((obs, oldVal, newVal) -> scheduleUpdateBackupFolderInfoRefresh());
        replayFolderInfoLabel.setText(String.format(
                Locale.ROOT,
                "Replay folder: %s. All replay downloads and temp replay files are stored here.",
                replayStorageService.resolveReplayDirectory()
        ));
        updateBackupFolderDefaultLabel.setText(String.format(
                Locale.ROOT,
                "Default folder: %s. Leave the field empty or set it to this path to use the default.",
                defaultUpdateBackupFolder
        ));
        replayFolderStatusLabel.setText("");
        updaterDataFolderStatusLabel.setText("");
        refreshUpdateBackupFolderInfo();
        refreshUpdaterFolderInfo();
        refreshReplayFolderInfo();
        initializeReplayPausePoints();

        if (browserComboBox.getValue() == null) {
            browserComboBox.setValue(localPreferences.getUi().getBrowserComboBox());
            log.debug("BrowserComboBox value: {}", browserComboBox.getValue());
        }

        browserComboBox.valueProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                localPreferences.getUi().setBrowserComboBox(newVal);
            }
        });

        // Initialize templates and bind UI fields
        initTemplatesAndReasons();
        initTemplatesFinishReports();
        createTemplateGamingModeratorTask();
        bindUIElementsToPreferences();
    }

    private void initializeMainTabLayoutSettings() {
        refreshMainTabLayoutSettings();
        mainTabsListView.setCellFactory(list -> new ListCell<>() {
            private final CheckBox visibleCheckBox = new CheckBox();

            @Override
            protected void updateItem(Tab tab, boolean empty) {
                super.updateItem(tab, empty);
                if (empty || tab == null) {
                    visibleCheckBox.setOnAction(null);
                    setGraphic(null);
                    return;
                }
                boolean permissionAvailable = mainController.isMainTabPermissionAvailable(tab);
                visibleCheckBox.setText(tab.getText() + (permissionAvailable ? "" : " (no permission)"));
                visibleCheckBox.setSelected(mainController.isMainTabExplicitlyVisible(tab)
                        && (!hideTabsWithoutPermissionCheckBox.isSelected() || permissionAvailable));
                visibleCheckBox.setDisable(tab == mainController.settingsTab
                        || (hideTabsWithoutPermissionCheckBox.isSelected() && !permissionAvailable));
                visibleCheckBox.setOnAction(event ->
                        mainController.updateMainTabVisibility(tab.getId(), visibleCheckBox.isSelected()));
                setGraphic(visibleCheckBox);
            }
        });
        hideTabsWithoutPermissionCheckBox.setSelected(localPreferences.getUi().isHideTabsWithoutPermission());
        hideTabsWithoutPermissionCheckBox.selectedProperty().addListener((obs, oldValue, hide) -> {
            mainController.updateHideTabsWithoutPermission(hide);
            mainTabsListView.refresh();
        });
    }

    public void refreshMainTabLayoutSettings() {
        mainTabsListView.getItems().setAll(mainController.getConfiguredMainTabs());
        mainTabsCountLabel.setText(mainTabsListView.getItems().size()
                + " main tabs — scroll this list to reach tabs near the bottom.");
        mainTabsListView.refresh();
    }

    @FXML
    public void onMoveMainTabUp() {
        moveSelectedMainTab(-1);
    }

    @FXML
    public void onMoveMainTabDown() {
        moveSelectedMainTab(1);
    }

    private void moveSelectedMainTab(int offset) {
        int currentIndex = mainTabsListView.getSelectionModel().getSelectedIndex();
        int targetIndex = currentIndex + offset;
        if (currentIndex < 0 || targetIndex < 0 || targetIndex >= mainTabsListView.getItems().size()) {
            return;
        }
        Tab selectedTab = mainTabsListView.getItems().get(currentIndex);
        Collections.swap(mainTabsListView.getItems(), currentIndex, targetIndex);
        mainTabsListView.getSelectionModel().select(selectedTab);
        mainController.updateMainTabOrder(mainTabsListView.getItems().stream().map(Tab::getId).toList());
    }
    private void bindUIElementsToPreferences() {
        LocalPreferences.TabReports tabReports = localPreferences.getTabReports();

        for (Field fxField : this.getClass().getDeclaredFields()) {
            fxField.setAccessible(true);
            String fieldName = fxField.getName();

            try {
                // Try to find a matching field in TabReports
                Field prefField = LocalPreferences.TabReports.class.getDeclaredField(fieldName);
                prefField.setAccessible(true);

                Object node = fxField.get(this);
                Object value = prefField.get(tabReports);

                if (node instanceof TextField textField && value instanceof String) {
                    textField.setText((String) value);
                    textField.textProperty().addListener((obs, oldVal, newVal) -> {
                        try {
                            prefField.set(tabReports, newVal);
                        } catch (IllegalAccessException ignored) {
                        }
                    });
                } else if (node instanceof TextArea textArea && value instanceof String) {
                    textArea.setText((String) value);
                    textArea.textProperty().addListener((obs, oldVal, newVal) -> {
                        try {
                            prefField.set(tabReports, newVal);
                        } catch (IllegalAccessException ignored) {
                        }
                    });
                } else if (node instanceof CheckBox checkBox && value instanceof Boolean) {
                    checkBox.setSelected((Boolean) value);
                    checkBox.selectedProperty().addListener((obs, oldVal, newVal) -> {
                        try {
                            prefField.set(tabReports, newVal);
                        } catch (IllegalAccessException ignored) {
                        }
                    });
                } else if (node instanceof TitledPane titledPane && value instanceof Boolean) {
                    titledPane.setExpanded((Boolean) value);
                    titledPane.expandedProperty().addListener((obs, oldVal, newVal) -> {
                        try {
                            prefField.set(tabReports, newVal);
                        } catch (IllegalAccessException ignored) {
                        }
                    });
                }

            } catch (NoSuchFieldException e) {
                // Controller field has no matching preference field, skip it
            } catch (IllegalAccessException e) {
                log.warn("Cannot access field {}", fieldName, e);
            }
        }
    }

    private static final String TEMPLATES_AND_REASONS_FILE_NAME = "templatesAndReasons.json";
    private static final String JSON_CONTENT_templatesAndReasons = """
            {
              "templates": [
                {
                  "name": "Standard Ban",
                  "format": "{reportIds}\\n\\nDAY_NUMBER Day Ban - ReplayID {gameIds} - {reason}"
                },
                {
                  "name": "Another Ban Template",
                  "format": "{reportIds}\\n\\nDAY_NUMBER Day Ban - ReplayID {gameIds} - {reason}"
                },
                {
                  "name": "Warning",
                  "format": "{reportIds}\\n\\nWarning - ReplayID {gameIds} - {reason}"
                }
              ],
              "reasons": [
                "Toxicity",
                "Homophobic Behavior",
                "Reclaiming Friendly Units",
                "Attacking Friendly Units",
                "CTRL+K All Units in Fullshare/Union Game Mode",
                "CTRL+K ACU in Union Game Mode",
                "Harassment via Private Chat",
                "Leaving on Own Terms/Game Ruining",
                "Abuse of Exploits",
                "Bad/Illegal Username",
                "Leaving Before 5-Minute Rule",
                "Offensive Game Titles",
                "Offensive Kick Messages",
                "Racism"
              ]
            }""";

    private void initTemplatesAndReasons(){
        File file = ApplicationPaths.resolveConfigurationFile(TEMPLATES_AND_REASONS_FILE_NAME).toFile();
        if (!file.exists()) {
            try {
                Files.createDirectories(ApplicationPaths.resolveConfigurationDirectory());
                try (FileWriter writer = new FileWriter(file)) {
                    writer.write(JSON_CONTENT_templatesAndReasons);
                    log.info("Created {}", file);
                }
            } catch (IOException e) {
                log.warn("Failed to create {}", file, e);
            }
        }
    }

    private static final String TEMPLATES_FINISH_REPORTS_FILE_NAME = "templatesFinishReports.json";
    private static final String JSON_CONTENT_templatesFinishReports = """
            {
              "templatesEditReports": [
                {
                "setReportStatusTo": "COMPLETED",
                  "buttonName": "Completed - Standard",
                  "descriptionPublicNote": "Thank you for bringing this to our attention. Action was taken."
                },
                {
                "setReportStatusTo": "COMPLETED",
                  "buttonName": "Completed - Replay Desync",
                  "descriptionPublicNote": "Thank you for bringing this to our attention. We were unable to fully assess the replay because it desynchronized. We have noted this for the player in case a pattern emerges."
                },
              {
                "setReportStatusTo": "COMPLETED",
                  "buttonName": "Completed - Smurf",
                  "descriptionPublicNote": "Thank you for bringing this to our attention. We will investigate."
                },
              {
                "setReportStatusTo": "COMPLETED",
                  "buttonName": "Completed - User Note",
                  "descriptionPublicNote": "Thank you for bringing this to our attention. We have noted this for the user in case of a pattern."
                },
              {
                "setReportStatusTo": "DISCARDED",
                  "buttonName": "Discarded - Leave-5-Minute-Rule",
                  "descriptionPublicNote": "Leaving a match is allowed after 5 minutes. I have noted this report for future reference in case a pattern emerges. Repeatedly leaving games may still violate other rules."
                },
                {
                "setReportStatusTo": "DISCARDED",
                  "buttonName": "Discarded - No Evidence",
                  "descriptionPublicNote": "No clear evidence was provided."
                },
              {
                "setReportStatusTo": "DISCARDED",
                  "buttonName": "Discarded - Replay Missing",
                  "descriptionPublicNote": "Please report again with the ReplayID."
                },
              {
                "setReportStatusTo": "DISCARDED",
                  "buttonName": "Discarded - Timecode Missing",
                  "descriptionPublicNote": "Please report again with the specific timecode of the violation."
                },
              {
                "setReportStatusTo": "DISCARDED",
                  "buttonName": "Discarded - Only Status",
                  "descriptionPublicNote": ""
                },
              {
                "setReportStatusTo": "DISCARDED",
                  "buttonName": "Discarded - Insufficient Information",
                  "descriptionPublicNote": "Please resubmit the report with clear details about the violation, including what happened, when it happened, and where it occurred."
                },
              {
                "setReportStatusTo": "DISCARDED",
                  "buttonName": "Discarded - Smurf - Insufficient Information",
                  "descriptionPublicNote": "Please resubmit the report with clear details explaining why you believe this user is a smurf, including any relevant evidence."
                },
              {
                "setReportStatusTo": "PROCESSING",
                  "buttonName": "Processing - Review",
                  "descriptionPublicNote": "Thank you for your report. The moderation team will review the report and update its status once the review is complete."
                }
              ]
            }""";

    private void initTemplatesFinishReports(){
        File file = ApplicationPaths.resolveConfigurationFile(TEMPLATES_FINISH_REPORTS_FILE_NAME).toFile();
        if (!file.exists()) {
            try {
                Files.createDirectories(ApplicationPaths.resolveConfigurationDirectory());
                try (FileWriter writer = new FileWriter(file)) {
                    writer.write(JSON_CONTENT_templatesFinishReports);
                    log.info("Created {}", file);
                }
            } catch (IOException e) {
                log.warn("Failed to create {}", file, e);
            }
        }
    }

    public void createTemplateGamingModeratorTask() {
        File fileCompleted = ApplicationPaths.resolveConfigurationFile("templateGamingModeratorTask.txt").toFile();
        if (!fileCompleted.exists()) {
            String contentCompleted = """
                    Gaming Moderator Task for FAForever.com

                    You are assessing a report submitted by %reporter% against %offenderNames%. Identify all chat messages that may violate the FAF rules. Translate any non-English insults into English where necessary, and assess their severity, context, and whether they warrant moderation action.""";
            try (FileWriter writer = new FileWriter(fileCompleted)) {
                writer.write(contentCompleted);
                log.info("Created {}", fileCompleted.getPath());
            } catch (IOException e) {
                log.error("Failed to create templateGamingModeratorTask.txt", e);
            }
        }
    }

    public void openFile(String fileName) throws IOException {
        openPath(new File(fileName));
    }

    public void onOpenAiPromptButton() throws IOException {
        openFile(ApplicationPaths.resolveConfigurationFile("templateGamingModeratorTask.txt").toString());
    }

    public void onChooseUpdateBackupFolder() {
        DirectoryChooser directoryChooser = new DirectoryChooser();
        directoryChooser.setTitle("Select Update Backup Folder");

        Path initialDirectory = resolveBackupFolderFieldPathIfValid();
        if (initialDirectory != null && Files.isDirectory(initialDirectory)) {
            directoryChooser.setInitialDirectory(initialDirectory.toFile());
        } else {
            Path defaultPath = Path.of(defaultUpdateBackupFolder);
            if (Files.isDirectory(defaultPath)) {
                directoryChooser.setInitialDirectory(defaultPath.toFile());
            }
        }

        File selectedDirectory = directoryChooser.showDialog(root.getScene().getWindow());
        if (selectedDirectory != null) {
            updateBackupFolderTextField.setText(selectedDirectory.getAbsolutePath());
        }
    }

    public void onOpenUpdateBackupFolder() {
        try {
            Path folder = resolveBackupFolderFieldPathOrDefault();
            Files.createDirectories(folder);
            openPath(folder.toFile());
        } catch (InvalidPathException e) {
            showInvalidBackupFolderPath(e);
        } catch (IOException e) {
            log.error("Failed to open update backup folder", e);
        }
    }

    public void templatesAndReasonsReportButton() throws IOException {
        openFile(ApplicationPaths.resolveConfigurationFile(TEMPLATES_AND_REASONS_FILE_NAME).toString());

    }

    public void templatesFinishReportsButton() throws IOException {
        openFile(ApplicationPaths.resolveConfigurationFile(TEMPLATES_FINISH_REPORTS_FILE_NAME).toString());

    }

    public void onBackupConfigurationFolderNow() {
        try {
            if (!persistBackupFolderPreference(false)) {
                return;
            }
            Path backupArchive = applicationUpdateService.createManualConfigurationBackupArchive();
            setConfigBackupStatus("Backed up config folder to " + backupArchive);
            refreshUpdateBackupFolderInfo();
        } catch (IOException e) {
            setConfigBackupStatus("Failed to back up config folder: " + e.getMessage());
            log.error("Failed to back up configuration folder", e);
        }
    }

    public void onOpenUpdaterDataFolder() {
        try {
            Path updaterDataFolder = applicationUpdateService.resolveUpdaterBaseDirectory();
            Files.createDirectories(updaterDataFolder);
            openPath(updaterDataFolder.toFile());
            updaterDataFolderStatusLabel.setText("Opened updater folder: " + updaterDataFolder);
        } catch (IOException e) {
            updaterDataFolderStatusLabel.setText("Failed to open updater folder: " + e.getMessage());
            log.error("Failed to open updater folder", e);
        }
    }

    public void onPurgeUpdaterDataFolder() {
        runInBackground(() -> {
            try {
                ApplicationUpdateService.UpdaterFolderCleanupResult result = applicationUpdateService.purgeUpdaterFolder();
                String statusText = String.format(
                        Locale.ROOT,
                        "Purged updater folder: removed %.2f MB across %d files from %s",
                        bytesToMegabytes(result.deletedBytes()),
                        result.deletedFileCount(),
                        result.directory()
                );
                Platform.runLater(() -> {
                    updaterDataFolderStatusLabel.setText(statusText);
                    refreshUpdaterFolderInfo();
                });
            } catch (IOException e) {
                log.error("Failed to purge updater folder", e);
                Platform.runLater(() -> updaterDataFolderStatusLabel.setText("Failed to purge updater folder: " + e.getMessage()));
            }
        });
    }

    /** Bumped per Debug action, so a slow result does not replace the status of a later action. FX thread only. */
    private long debugStatusAction;

    private long setDebugStatus(String text) {
        debugStatusLabel.setText(text);
        return ++debugStatusAction;
    }

    private void setDebugStatusIfCurrent(long action, String text) {
        if (action == debugStatusAction) {
            debugStatusLabel.setText(text);
        }
    }

    public void onDebugUpdateWindow() {
        long status = setDebugStatus("Loading latest GitHub release...");
        Thread updateDebugThread = new Thread(() -> {
            try {
                applicationUpdateService.fetchLatestRelease().ifPresentOrElse(
                        release -> Platform.runLater(() -> {
                            setDebugStatusIfCurrent(status, "Loaded " + release.displayName() + " from GitHub.");
                            mainController.showUpdatePopupForDebug(release);
                        }),
                        () -> Platform.runLater(() -> setDebugStatusIfCurrent(status, "No GitHub release found."))
                );
            } catch (Exception e) {
                Platform.runLater(() -> setDebugStatusIfCurrent(status, "Failed to load latest release: " + e.getMessage()));
                log.warn("Failed to load latest release for updater debug window", e);
            }
        }, "update-debug-window");
        updateDebugThread.setDaemon(true);
        updateDebugThread.start();
    }

    public void onOpenReplayFolder() {
        try {
            replayStorageService.ensureReplayDirectoryExists();
            openPath(replayStorageService.resolveReplayDirectory().toFile());
        } catch (IOException e) {
            replayFolderStatusLabel.setText("Failed to open replay folder: " + e.getMessage());
            log.error("Failed to open replay folder", e);
        }
    }

    public void onRefreshReplayFolderInfo() {
        refreshReplayFolderInfo();
    }

    public void onPurgeOldReplayFiles() {
        boolean confirmed = ViewHelper.confirmDialog(
                "Purge all replay files",
                "This will permanently delete every regular file inside the Moderator Client temporary replay folder. It does not affect the FAF Client replay folder. Continue?"
        );
        if (!confirmed) {
            return;
        }

        runInBackground(() -> {
            try {
                ReplayStorageService.ReplayCleanupResult result = replayStorageService.purgeAllReplayFiles();
                String statusText = String.format(
                        Locale.ROOT,
                        "Purged %d replay files and freed %.2f MB.",
                        result.deletedFileCount(),
                        bytesToMegabytes(result.deletedBytes())
                );
                Platform.runLater(() -> {
                    replayFolderStatusLabel.setText(statusText);
                    refreshReplayFolderInfo();
                });
            } catch (IOException e) {
                log.error("Failed to purge replay folder", e);
                Platform.runLater(() -> replayFolderStatusLabel.setText("Failed to purge replay files: " + e.getMessage()));
            }
        });
    }

    private void initializeReplayPausePoints() {
        LocalPreferences.TabSettings tabSettings = localPreferences.getTabSettings();
        autoPauseReplayAtIncidentCheckBox.setSelected(tabSettings.isAutoPauseReplayAtIncidentCheckBox());
        autoPauseReplayAtIncidentCheckBox.selectedProperty().addListener((obs, oldVal, newVal) ->
                tabSettings.setAutoPauseReplayAtIncidentCheckBox(newVal));
        askForPauseTimeWhenUnreadableCheckBox.setSelected(tabSettings.isAskForPauseTimeWhenUnreadableCheckBox());
        // only meaningful while the incident timecode is used at all
        askForPauseTimeWhenUnreadableCheckBox.disableProperty().bind(autoPauseReplayAtIncidentCheckBox.selectedProperty().not());
        askForPauseTimeWhenUnreadableCheckBox.selectedProperty().addListener((obs, oldVal, newVal) ->
                tabSettings.setAskForPauseTimeWhenUnreadableCheckBox(newVal));
        autoUpdateReplayPauseModCheckBox.setSelected(tabSettings.isAutoUpdateReplayPauseModCheckBox());
        autoUpdateReplayPauseModCheckBox.selectedProperty().addListener((obs, oldVal, newVal) ->
                tabSettings.setAutoUpdateReplayPauseModCheckBox(newVal));
        showReplayEventsInGameCheckBox.setSelected(tabSettings.isShowReplayEventsInGameCheckBox());
        showReplayEventsInGameCheckBox.selectedProperty().addListener((obs, oldVal, newVal) ->
                tabSettings.setShowReplayEventsInGameCheckBox(newVal));
        fastForwardToPausePointCheckBox.setSelected(tabSettings.isFastForwardToPausePointCheckBox());
        fastForwardToPausePointCheckBox.selectedProperty().addListener((obs, oldVal, newVal) ->
                tabSettings.setFastForwardToPausePointCheckBox(newVal));
        focusReportedPlayerInReplayCheckBox.setSelected(tabSettings.isFocusReportedPlayerInReplayCheckBox());
        focusReportedPlayerInReplayCheckBox.selectedProperty().addListener((obs, oldVal, newVal) ->
                tabSettings.setFocusReportedPlayerInReplayCheckBox(newVal));
        replayPauseLeadInSecondsTextField.setText(tabSettings.getReplayPauseLeadInSecondsTextField());
        replayPauseLeadInSecondsTextField.textProperty().addListener((obs, oldVal, newVal) ->
                tabSettings.setReplayPauseLeadInSecondsTextField(newVal));
        // Shows the folder the FAF client uses; only a different path is stored, so an unchanged field keeps
        // following the FAF client's vault setting.
        String detectedModsFolder = replayPausePointService.detectModsDirectory().toString();
        String storedModsFolder = tabSettings.getFaModsFolderTextField();
        faModsFolderTextField.setText(storedModsFolder == null || storedModsFolder.isBlank()
                ? detectedModsFolder : storedModsFolder);
        faModsFolderTextField.setPromptText(detectedModsFolder);
        faModsFolderTextField.textProperty().addListener((obs, oldVal, newVal) -> {
            String trimmed = newVal == null ? "" : newVal.trim();
            tabSettings.setFaModsFolderTextField(trimmed.equalsIgnoreCase(detectedModsFolder) ? "" : trimmed);
            refreshReplayPauseModStatus();
        });
        refreshReplayPauseModStatus();

        // Shows the default while nothing else is set; only a different URL is stored, so the default can change
        String storedPairCompareUrl = tabSettings.getPairCompareUrlTextField();
        pairCompareUrlTextField.setText(storedPairCompareUrl == null || storedPairCompareUrl.isBlank()
                ? PairCompareLink.DEFAULT_BASE_URL : storedPairCompareUrl);
        pairCompareUrlTextField.setPromptText(PairCompareLink.DEFAULT_BASE_URL);
        pairCompareUrlTextField.textProperty().addListener((obs, oldVal, newVal) -> {
            String trimmed = newVal == null ? "" : newVal.trim();
            tabSettings.setPairCompareUrlTextField(trimmed.equals(PairCompareLink.DEFAULT_BASE_URL) ? "" : trimmed);
        });
    }

    private void refreshReplayPauseModStatus() {
        ReplayPausePointService.ModStatus status;
        try {
            status = replayPausePointService.describeMod();
        } catch (RuntimeException e) {
            log.warn("Could not check the Replay Pause Points mod", e);
            replayPauseModStatusLabel.setText("Could not check the mod: " + e.getMessage());
            return;
        }
        String text = switch (status.state()) {
            case NOT_INSTALLED -> "Not installed. Target: " + status.modFolder();
            case OUTDATED -> String.format(Locale.ROOT, "Installed v%s, bundled v%d available: %s",
                    status.installedVersion() == null ? "?" : status.installedVersion(),
                    status.bundledVersion(), status.modFolder());
            case CURRENT -> String.format(Locale.ROOT, "Installed v%d: %s", status.installedVersion(), status.modFolder());
            case FOREIGN_FOLDER -> status.modFolder() + " holds a different mod; it is left alone.";
        };
        if (status.installed()) {
            text += status.active()
                    ? ". Enabled."
                    : ". Not enabled: click Reinstall Mod with Forged Alliance closed, or enable it in the FAF client.";
        }
        replayPauseModStatusLabel.setText(text);
        installReplayPauseModButton.setText(status.state() == ReplayPausePointService.ModState.NOT_INSTALLED
                ? "Install Mod" : "Reinstall Mod");
        installReplayPauseModButton.setDisable(status.state() == ReplayPausePointService.ModState.FOREIGN_FOLDER);
    }

    public void onInstallReplayPauseMod() {
        installReplayPauseModButton.setDisable(true);
        runInBackground(() -> {
            String result;
            try {
                ReplayPausePointService.ModStatus status = replayPausePointService.installMod();
                result = String.format(Locale.ROOT,
                        "Installed v%d into %s and enabled it. It applies from the next replay.",
                        status.installedVersion(), status.modFolder());
            } catch (IOException | RuntimeException e) {
                log.error("Failed to install the Replay Pause Points mod", e);
                result = "Install failed: " + e.getMessage();
            }
            String message = result;
            Platform.runLater(() -> {
                refreshReplayPauseModStatus();
                replayPauseModStatusLabel.setText(message);
            });
        });
    }

    public void onResetNewFeatureBadges() {
        int shown = newFeatureBadgeService.resetBadges();
        setDebugStatus("Reset: " + shown + " badge(s) shown again.");
    }

    public void onOpenModsFolder() {
        Path modsFolder = replayPausePointService.resolveModsDirectory();
        try {
            if (!Files.isDirectory(modsFolder)) {
                replayPauseModStatusLabel.setText("Mods folder does not exist: " + modsFolder);
                return;
            }
            openPath(modsFolder.toFile());
        } catch (IOException | RuntimeException e) {
            replayPauseModStatusLabel.setText("Failed to open mods folder: " + e.getMessage());
            log.error("Failed to open mods folder {}", modsFolder, e);
        }
    }

    private static void openPath(File path) throws IOException {
        String os = System.getProperty("os.name").toLowerCase();
        if (os.contains("win")) {
            new ProcessBuilder("cmd", "/c", "start", "", path.getAbsolutePath()).start();
        } else if (os.contains("mac")) {
            new ProcessBuilder("open", path.getAbsolutePath()).start();
        } else {
            new ProcessBuilder("xdg-open", path.getAbsolutePath()).start();
        }
    }

    @Autowired
    private LocalPreferencesReaderWriter localPreferencesReaderWriter;

    public boolean onSave() {
        return saveSettings(true);
    }

    public boolean saveOnExit() {
        return saveSettings(false);
    }

    private boolean saveSettings(boolean applyStyleSheet) {
        log.info("Saving settings (applyStyleSheet={})", applyStyleSheet);

        localPreferences.getAutoLogin().setEnabled(rememberLoginCheckBox.isSelected());
        localPreferences.getUi().setDarkMode(darkModeCheckBox.isSelected());

        localPreferences.getTabSettings().setFetchBansOnStartupCheckBox(fetchBansOnStartupCheckBox.isSelected());
        localPreferences.getTabSettings().setAutoPurgeTempReplaysOlderThanOneDayCheckBox(
                autoPurgeTempReplaysOlderThanOneDayCheckBox.isSelected()
        );
        localPreferences.getTabSettings().setAutomaticConfigurationBackupsOnExitCheckBox(
                automaticConfigurationBackupsOnExitCheckBox.isSelected()
        );
        localPreferences.getTabIrcChat().setDebugTraffic(ircDebugTrafficCheckBox.isSelected());
        if (!persistBackupFolderPreference(true)) {
            return false;
        }

        Tab selectedTab = defaultActiveTabComboBox.getSelectionModel().getSelectedItem();
        if (selectedTab != null) {
            localPreferences.getUi().setStartUpTab(selectedTab.getId());
        }

        boolean saved = localPreferencesReaderWriter.write(localPreferences);
        if (!applyStyleSheet) {
            return saved;
        }

        Scene scene = root.getScene();
        String styleSheet = darkModeCheckBox.isSelected() ? "/style/main-dark.css" : "/style/main-light.css";

        scene.getStylesheets().clear();
        scene.getStylesheets().add(Objects.requireNonNull(getClass().getResource(styleSheet)).toExternalForm());
        return saved;
    }

    private Path resolveBackupFolderFieldPath() {
        String value = updateBackupFolderTextField.getText();
        if (value == null || value.isBlank()) {
            return null;
        }
        return Path.of(value).toAbsolutePath().normalize();
    }

    private Path resolveBackupFolderFieldPathIfValid() {
        try {
            return resolveBackupFolderFieldPath();
        } catch (InvalidPathException e) {
            log.debug("Ignoring invalid backup folder path: {}", updateBackupFolderTextField.getText(), e);
            return null;
        }
    }

    private Path resolveBackupFolderFieldPathOrDefault() {
        return Optional.ofNullable(resolveBackupFolderFieldPath())
                .orElseGet(() -> Path.of(defaultUpdateBackupFolder).toAbsolutePath().normalize());
    }

    private boolean persistBackupFolderPreference(boolean refreshInfo) {
        String backupFolder = updateBackupFolderTextField.getText() == null ? "" : updateBackupFolderTextField.getText().trim();
        if (backupFolder.isBlank()) {
            localPreferences.getTabSettings().setUpdateBackupFolder("");
            if (refreshInfo) {
                refreshUpdateBackupFolderInfo();
            }
            return true;
        }
        try {
            Path normalizedBackupFolder = resolveBackupFolderFieldPath();
            Path defaultBackupFolder = Path.of(defaultUpdateBackupFolder).toAbsolutePath().normalize();
            if (Objects.equals(normalizedBackupFolder, defaultBackupFolder)) {
                localPreferences.getTabSettings().setUpdateBackupFolder("");
            } else {
                localPreferences.getTabSettings().setUpdateBackupFolder(normalizedBackupFolder.toString());
            }
        } catch (InvalidPathException e) {
            showInvalidBackupFolderPath(e);
            log.warn("Ignoring invalid backup folder path: {}", backupFolder, e);
            return false;
        }
        if (refreshInfo) {
            refreshUpdateBackupFolderInfo();
        }
        return true;
    }

    private void runInBackground(Runnable task) {
        Thread thread = new Thread(task, "settings-background-task");
        thread.setDaemon(true);
        thread.start();
    }

    private void refreshUpdateBackupFolderInfo() {
        long generation = updateBackupFolderInfoGeneration.incrementAndGet();
        String requestedText = updateBackupFolderTextField.getText();
        Path backupFolder;
        try {
            backupFolder = resolveBackupFolderFieldPathOrDefault();
        } catch (InvalidPathException e) {
            showInvalidBackupFolderPath(e);
            updateBackupFolderInfoLabel.setText("Stored backups: unavailable");
            return;
        }

        runInBackground(() -> {
            try {
                ApplicationUpdateService.BackupFolderStats stats = applicationUpdateService.describeBackupFolder(backupFolder);
                List<ConfigurationBackups.Entry> configBackups = ConfigurationBackups.list(backupFolder);
                Optional<Path> pendingRestore = ConfigurationBackups.pendingRestore(ApplicationPaths.resolveWorkingDirectory());
                Platform.runLater(() -> {
                    if (isCurrentBackupFolderInfoRequest(generation, requestedText)) {
                        showConfigBackups(backupFolder, configBackups, pendingRestore);
                    }
                });
                String infoText = String.format(
                        Locale.ROOT,
                        "Stored backups: %.2f MB across %d files in %s",
                        bytesToMegabytes(stats.totalBytes()),
                        stats.fileCount(),
                        stats.directory()
                );
                Platform.runLater(() -> {
                    if (!isCurrentBackupFolderInfoRequest(generation, requestedText)) {
                        return;
                    }
                    updateBackupFolderInfoLabel.setText(infoText);
                    String statusText = updateBackupFolderStatusLabel.getText();
                    if (statusText == null
                            || statusText.startsWith("Invalid backup folder path")
                            || statusText.startsWith("Unable to inspect backup folder")) {
                        updateBackupFolderStatusLabel.setText("");
                    }
                });
            } catch (Exception e) {
                log.error("Failed to refresh update backup folder info", e);
                Platform.runLater(() -> {
                    if (!isCurrentBackupFolderInfoRequest(generation, requestedText)) {
                        return;
                    }
                    updateBackupFolderInfoLabel.setText("Stored backups: unavailable");
                    updateBackupFolderStatusLabel.setText("Unable to inspect backup folder: " + e.getMessage());
                });
            }
        });
    }

    private static final java.time.format.DateTimeFormatter BACKUP_TIME_FORMAT =
            java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /** The history window; null until it is first opened. Kept, so reopening shows it where it was. */
    private javafx.stage.Stage configBackupHistoryStage;
    private VBox configBackupListBox;
    private Label configBackupHistoryStatusLabel;
    private Label configBackupHistoryFolderLabel;

    public void onShowConfigBackupHistory() {
        if (configBackupHistoryStage == null) {
            configBackupListBox = new VBox(0);
            ScrollPane scrollPane = new ScrollPane(configBackupListBox);
            scrollPane.setFitToWidth(true);
            VBox.setVgrow(scrollPane, javafx.scene.layout.Priority.ALWAYS);

            Button backUpNow = new Button("Back Up Config");
            backUpNow.setOnAction(event -> onBackupConfigurationFolderNow());
            Button openFolder = new Button("Open Folder");
            openFolder.setOnAction(event -> onOpenUpdateBackupFolder());
            Button refresh = new Button("Refresh");
            refresh.setOnAction(event -> refreshUpdateBackupFolderInfo());
            HBox actions = new HBox(8, backUpNow, openFolder, refresh);
            actions.getStyleClass().add("settings-action-row");

            Label help = new Label("Automatic backups rotate through 10 slots; a locked backup is never replaced or deleted. "
                    + "Restore is applied the next time Mordor starts and first backs up the current config as 'Before restore'. "
                    + "Map-generator files and generated map previews are not backed up: Mordor downloads or renders them again.");
            help.setWrapText(true);
            help.getStyleClass().add("settings-help");
            configBackupHistoryFolderLabel = new Label();
            configBackupHistoryFolderLabel.getStyleClass().add("settings-status");
            configBackupHistoryStatusLabel = new Label();
            configBackupHistoryStatusLabel.setWrapText(true);
            configBackupHistoryStatusLabel.getStyleClass().add("settings-status");

            VBox content = new VBox(10, help, actions, configBackupHistoryFolderLabel, configBackupHistoryStatusLabel, scrollPane);
            content.setPadding(new javafx.geometry.Insets(12));
            Scene scene = new Scene(content, 820, 680);
            scene.getStylesheets().add(Objects.requireNonNull(getClass().getResource(
                    darkModeCheckBox.isSelected() ? "/style/main-dark.css" : "/style/main-light.css")).toExternalForm());
            configBackupHistoryStage = new javafx.stage.Stage();
            configBackupHistoryStage.setTitle("Config Backup History");
            configBackupHistoryStage.initOwner(root.getScene().getWindow());
            configBackupHistoryStage.setScene(scene);
            if (lastConfigBackups != null) {
                renderConfigBackupList();
            }
        }
        configBackupHistoryStage.show();
        configBackupHistoryStage.toFront();
        refreshUpdateBackupFolderInfo();
    }

    /** Status of a backup action, in Settings and in the history window where the action was clicked. */
    private void setConfigBackupStatus(String text) {
        updateBackupFolderStatusLabel.setText(text);
        if (configBackupHistoryStatusLabel != null) {
            configBackupHistoryStatusLabel.setText(text);
        }
    }

    private Path lastConfigBackupFolder;
    private List<ConfigurationBackups.Entry> lastConfigBackups;
    private Optional<Path> lastPendingRestore = Optional.empty();

    private void showConfigBackups(Path backupFolder, List<ConfigurationBackups.Entry> backups, Optional<Path> pendingRestore) {
        lastConfigBackupFolder = backupFolder;
        lastConfigBackups = backups;
        lastPendingRestore = pendingRestore;
        long locked = backups.stream().filter(ConfigurationBackups.Entry::locked).count();
        configBackupSummaryLabel.setText(backups.size() + " backups"
                + (locked > 0 ? " · " + locked + " locked" : "")
                + pendingRestore.map(archive -> " · restore of " + archive.getFileName() + " at next start").orElse(""));
        if (configBackupListBox != null) {
            renderConfigBackupList();
        }
    }

    private void renderConfigBackupList() {
        Path backupFolder = lastConfigBackupFolder;
        List<ConfigurationBackups.Entry> backups = lastConfigBackups;
        Optional<Path> pendingRestore = lastPendingRestore;
        long totalBytes = backups.stream().mapToLong(ConfigurationBackups.Entry::sizeBytes).sum();
        configBackupHistoryFolderLabel.setText(backups.size() + " backups · " + formatSize(totalBytes) + " in " + backupFolder);
        configBackupListBox.getChildren().clear();
        pendingRestore.ifPresent(archive -> {
            Button cancel = new Button("Cancel restore");
            cancel.setOnAction(event -> {
                try {
                    ConfigurationBackups.cancelPendingRestore(ApplicationPaths.resolveWorkingDirectory());
                    setConfigBackupStatus("Cancelled the restore of " + archive.getFileName());
                } catch (IOException e) {
                    setConfigBackupStatus("Could not cancel the restore: " + e.getMessage());
                }
                refreshUpdateBackupFolderInfo();
            });
            Label text = new Label("Restore of " + archive.getFileName() + " runs the next time Mordor starts.");
            text.getStyleClass().add("settings-status");
            HBox row = new HBox(10, text, cancel);
            row.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
            row.getStyleClass().add("config-backup-row");
            configBackupListBox.getChildren().add(row);
        });
        if (backups.isEmpty()) {
            Label empty = new Label("No config backups in " + backupFolder);
            empty.getStyleClass().add("settings-help");
            configBackupListBox.getChildren().add(empty);
            return;
        }
        for (int index = 0; index < backups.size(); index++) {
            configBackupListBox.getChildren().add(createConfigBackupRow(index + 1, backupFolder, backups.get(index)));
        }
    }

    private VBox createConfigBackupRow(int number, Path backupFolder, ConfigurationBackups.Entry backup) {
        Label title = new Label(number + "   " + describeBackupKind(backup));
        title.getStyleClass().add("config-backup-title");
        HBox header = new HBox(8, title);
        header.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        if (backup.locked()) {
            Label locked = new Label("Locked");
            locked.getStyleClass().addAll("config-backup-tag", "config-backup-tag-locked");
            header.getChildren().add(locked);
        }

        String files = backup.fileCount() < 0 ? "unreadable" : backup.fileCount() + " files";
        Label details = new Label(BACKUP_TIME_FORMAT.format(backup.savedAt().atZone(java.time.ZoneId.systemDefault()))
                + " · " + formatSize(backup.sizeBytes()) + " · " + files + " · " + backup.archive().getFileName());
        details.getStyleClass().add("settings-help");

        Button restore = new Button("Restore");
        restore.setDisable(backup.fileCount() <= 0);
        restore.setOnAction(event -> onRestoreConfigBackup(backupFolder, backup));
        Button delete = new Button("Delete");
        delete.setDisable(backup.locked());
        delete.setOnAction(event -> onDeleteConfigBackup(backup));
        Button lock = new Button(backup.locked() ? "Unlock" : "Lock");
        lock.setOnAction(event -> {
            try {
                ConfigurationBackups.setLocked(backup.archive(), !backup.locked());
                // the row is rebuilt by the refresh; until then a just-locked backup must not be deletable
                delete.setDisable(!backup.locked());
                lock.setDisable(true);
            } catch (IOException e) {
                setConfigBackupStatus(e.getMessage());
            }
            refreshUpdateBackupFolderInfo();
        });
        HBox actions = new HBox(8, restore, lock, delete);
        actions.getStyleClass().add("settings-action-row");

        VBox row = new VBox(4, header, details, actions);
        row.getStyleClass().add("config-backup-row");
        return row;
    }

    private static String describeBackupKind(ConfigurationBackups.Entry backup) {
        return switch (backup.kind()) {
            case AUTO -> "Automatic · slot " + backup.slot();
            case MANUAL -> "Manual";
            case BEFORE_RESTORE -> "Before restore";
        };
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024 * 1024) {
            return String.format(Locale.ROOT, "%.0f KB", Math.max(1, bytes / 1024d));
        }
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024d * 1024d));
    }

    private void onRestoreConfigBackup(Path backupFolder, ConfigurationBackups.Entry backup) {
        ButtonType restoreAndClose = new ButtonType("Restore and close Mordor", ButtonBar.ButtonData.OK_DONE);
        ButtonType restoreLater = new ButtonType("Restore at next start", ButtonBar.ButtonData.OTHER);
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, "", restoreAndClose, restoreLater, ButtonType.CANCEL);
        alert.setTitle("Restore config backup");
        alert.setHeaderText("Restore " + describeBackupKind(backup) + " from "
                + BACKUP_TIME_FORMAT.format(backup.savedAt().atZone(java.time.ZoneId.systemDefault())) + "?");
        alert.setContentText("Mordor writes its settings when it closes, so the restore is applied the next time it starts, "
                + "before the config is loaded. The current config is backed up first as 'Before restore'.\n\n"
                + "Settings, notes, templates and smurf data from the backup replace the current ones. "
                + "Files the backup does not contain are kept.");
        Optional<ButtonType> choice = alert.showAndWait();
        if (choice.isEmpty() || choice.get() == ButtonType.CANCEL) {
            return;
        }
        try {
            ConfigurationBackups.scheduleRestore(ApplicationPaths.resolveWorkingDirectory(), backup.archive(), backupFolder);
        } catch (IOException e) {
            setConfigBackupStatus("Could not schedule the restore: " + e.getMessage());
            log.error("Failed to schedule config restore of {}", backup.archive(), e);
            return;
        }
        setConfigBackupStatus("Restore of " + backup.archive().getFileName() + " runs the next time Mordor starts.");
        refreshUpdateBackupFolderInfo();
        if (choice.get() == restoreAndClose) {
            // the same path as the window's close button, so every tab still saves before exit
            if (configBackupHistoryStage != null) {
                configBackupHistoryStage.close();
            }
            javafx.stage.Window window = root.getScene().getWindow();
            window.fireEvent(new javafx.stage.WindowEvent(window, javafx.stage.WindowEvent.WINDOW_CLOSE_REQUEST));
        }
    }

    private void onDeleteConfigBackup(ConfigurationBackups.Entry backup) {
        if (ConfigurationBackups.isLocked(backup.archive())) {
            setConfigBackupStatus(backup.archive().getFileName() + " is locked; unlock it to delete it.");
            refreshUpdateBackupFolderInfo();
            return;
        }
        boolean recycleBin = java.awt.Desktop.isDesktopSupported()
                && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.MOVE_TO_TRASH);
        boolean confirmed = ViewHelper.confirmDialog("Delete config backup",
                (recycleBin ? "Move " : "Permanently delete ") + backup.archive().getFileName()
                        + " (" + formatSize(backup.sizeBytes()) + ")" + (recycleBin ? " to the Recycle Bin?" : "? This cannot be undone."));
        if (!confirmed) {
            return;
        }
        try {
            if (recycleBin) {
                if (!java.awt.Desktop.getDesktop().moveToTrash(backup.archive().toFile())) {
                    throw new IOException("The Recycle Bin refused " + backup.archive().getFileName());
                }
            } else {
                Files.delete(backup.archive());
            }
            setConfigBackupStatus("Deleted " + backup.archive().getFileName());
        } catch (IOException | RuntimeException e) {
            setConfigBackupStatus("Could not delete " + backup.archive().getFileName() + ": " + e.getMessage());
            log.error("Failed to delete config backup {}", backup.archive(), e);
        }
        refreshUpdateBackupFolderInfo();
    }

    private void scheduleUpdateBackupFolderInfoRefresh() {
        if (updateBackupFolderRefreshDelay == null) {
            refreshUpdateBackupFolderInfo();
            return;
        }
        updateBackupFolderRefreshDelay.playFromStart();
    }

    private boolean isCurrentBackupFolderInfoRequest(long generation, String requestedText) {
        return root != null
                && generation == updateBackupFolderInfoGeneration.get()
                && Objects.equals(requestedText, updateBackupFolderTextField.getText());
    }

    private void showInvalidBackupFolderPath(InvalidPathException e) {
        updateBackupFolderInfoGeneration.incrementAndGet();
        updateBackupFolderStatusLabel.setText("Invalid backup folder path: " + e.getMessage());
    }

    private void refreshUpdaterFolderInfo() {
        runInBackground(() -> {
            try {
                ApplicationUpdateService.UpdaterFolderStats stats = applicationUpdateService.describeUpdaterFolder();
                String infoText = String.format(
                        Locale.ROOT,
                        "Updater sessions, downloaded release archives, installer scripts, and apply-update.log files are stored in %s. Stored updater data: %.2f MB across %d files.",
                        stats.directory(),
                        bytesToMegabytes(stats.totalBytes()),
                        stats.fileCount()
                );
                Platform.runLater(() -> {
                    updaterDataFolderInfoLabel.setText(infoText);
                    if (updaterDataFolderStatusLabel.getText() == null) {
                        updaterDataFolderStatusLabel.setText("");
                    }
                });
            } catch (IOException e) {
                log.error("Failed to refresh updater folder info", e);
                Platform.runLater(() -> {
                    updaterDataFolderInfoLabel.setText("Updater folder: unavailable");
                    updaterDataFolderStatusLabel.setText("Unable to inspect updater folder: " + e.getMessage());
                });
            }
        });
    }

    private double bytesToMegabytes(long bytes) {
        return bytes / (1024d * 1024d);
    }

    private void refreshReplayFolderInfo() {
        runInBackground(() -> {
            try {
                ReplayStorageService.ReplayFolderStats stats = replayStorageService.describeReplayFolder();
                String infoText = String.format(
                        Locale.ROOT,
                        "Replay folder: %s. Stored replays: %.2f MB across %d files.",
                        stats.directory(),
                        bytesToMegabytes(stats.totalBytes()),
                        stats.fileCount()
                );
                Platform.runLater(() -> {
                    replayFolderInfoLabel.setText(infoText);
                    if (replayFolderStatusLabel.getText() == null) {
                        replayFolderStatusLabel.setText("");
                    }
                });
            } catch (IOException e) {
                log.error("Failed to refresh replay folder info", e);
                Platform.runLater(() -> {
                    replayFolderInfoLabel.setText("Replay folder: unavailable");
                    replayFolderStatusLabel.setText("Unable to inspect replay folder: " + e.getMessage());
                });
            }
        });
    }
}
