package com.faforever.moderatorclient.ui.main_window;

import com.faforever.commons.api.dto.BanStatus;
import com.faforever.commons.api.dto.GameOutcome;
import com.faforever.commons.api.dto.GroupPermission;
import com.faforever.commons.api.dto.Validity;
import com.faforever.commons.api.update.AvatarAssignmentUpdate;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import com.faforever.commons.replay.ReplayDataParser;
import com.faforever.commons.replay.body.Event;
import com.faforever.moderatorclient.replay.ReplayLauncher;
import com.faforever.moderatorclient.replay.ReplayStorageService;
import com.faforever.moderatorclient.api.FafApiCommunicationService;
import com.faforever.moderatorclient.api.domain.AvatarService;
import com.faforever.moderatorclient.api.domain.PermissionService;
import com.faforever.moderatorclient.api.domain.UserService;
import com.faforever.moderatorclient.config.ApplicationPaths;
import com.faforever.moderatorclient.config.local.LocalPreferences;
import com.faforever.moderatorclient.mapstruct.GamePlayerStatsMapper;
import com.faforever.moderatorclient.ui.*;
import com.faforever.moderatorclient.ui.domain.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.scene.Cursor;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.geometry.Point2D;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.util.StringConverter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;

import java.io.*;
import java.lang.reflect.Field;
import java.net.URLEncoder;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.ButtonType;
import org.springframework.web.client.HttpClientErrorException;

@Slf4j
@Component
@RequiredArgsConstructor
public class UserManagementController implements Controller<SplitPane> {
    private static final int DEFAULT_BULK_SMURF_LOOKUP_PARALLELISM = 3;
    private static final int MAX_BULK_SMURF_LOOKUP_PARALLELISM = 10;

    @FXML
    public Button checkTemporaryBansButton;
    @FXML
    public Button checkSmurfManagementAccountsButton;
    @FXML
    public Button copyAccountsReferenceTextAndImageButton;
    @FXML
    public CheckBox showForumAccountsReferenceButtonCheckBox;
    @FXML
    public Button openInNppButton;
    @FXML
    public Tooltip openInNppButtonTooltip;
    @FXML
    public CheckBox showOpenInNppButtonCheckBox;
    @FXML
    public CheckBox redoLastUserSearchOnStartupCheckBox;
    public Label userNotesLabel;
    @FXML
    public TextField maxMatchesBeforePromptSmurfVillageLookupTextField;
    @FXML
    public TextField bulkSmurfLookupWorkerCountTextField;
    @FXML
    public CheckBox promptUserOnThresholdExceededSmurfVillageLookupCheckBox;
    @FXML
    public TitledPane searchHistoryTitledPane;
    @FXML
    public TitledPane smurfVillageLookupSettingsTitledPane;
    @FXML
    public TitledPane smurfVillageLookupTitledPane;
    @FXML
    public TitledPane banCheckerSmurfManagementTitledPane;
    @FXML
    public TitledPane latestRegistrationsTitledPane;
    @FXML
    public Button toggleAllAdvancedIdentificationButton;
    @FXML
    public TextField daysToCheckRecentAccountsTextField;
    @FXML
    public Label ProgressLabelRecentAccountsSmurfCheck;
    public Label searchHistoryLabel;
    private volatile boolean cancelRequestedByUser = false;
    @FXML
    public Tab smurfOutputTab;
    @FXML
    public TextArea smurfOutputTextArea;
    @FXML
    public Button checkRecentAccountsForSmurfsButton;
    @FXML
    public Text statusTextRecentAccountsForSmurfs;
    @FXML
    public Button checkSharedGamesButton;
    public Button openGameAnalysisButton;
    public HBox gameAnalysisLoading;
    public Label gameAnalysisLoadingLabel;
    public Button removeNoteButton;
    @FXML
    public TextField
            statusTextFieldProcessingPlayerID,
            statusTextFieldProcessingItem,
            playerIDField1SharedGamesTextfield,
            playerIDField2SharedGamesTextfield,
            ratingCheckDaysField;

    @FXML
    public CheckBox
            catchFirstLayerSmurfsOnlyCheckBox,
            includeProcessorNameCheckBox;

    @FXML
    public Label
            temporaryBanProgressLabel,
            smurfManagementProgressLabel,
            progressLabelSharedGames;

    @FXML
    private Button checkRecentAccountsForSmurfsPauseButton;

    private volatile boolean isPaused = false;
    private volatile boolean isStopped = false;
    private final Object pauseLock = new Object();
    private final Object thresholdPromptLock = new Object();
    private volatile boolean thresholdPromptOpen = false;

    // Snapshot of UI state captured on FX thread before each background task starts.
    // Background threads read this instead of touching live JavaFX nodes.
    private volatile SmurfLookupSettings smurfLookupSettings = SmurfLookupSettings.defaults();
    private volatile int smurfLookupWorkerCount = DEFAULT_BULK_SMURF_LOOKUP_PARALLELISM;

    @FXML
    public Button checkRecentAccountsForSmurfsStopButton;
    private final StringBuilder logOutput = new StringBuilder();
    private final ThreadLocal<StringBuilder> bulkLookupLogBuffer = new ThreadLocal<>();
    private final UiService uiService;
    private final com.faforever.moderatorclient.ui.NewFeatureBadgeService newFeatureBadgeService;
    private final PlatformService platformService;
    private final UserService userService;
    private final AvatarService avatarService;
    private final PermissionService permissionService;
    private final GamePlayerStatsMapper gamePlayerStatsMapper;
    private final ReplayStorageService replayStorageService;
    private final ReplayLauncher replayLauncher;
    private final ObjectMapper objectMapper;

    private final ObservableList<PlayerFX> users = FXCollections.observableArrayList();
    private final ObservableList<UserNoteFX> userNotes = FXCollections.observableArrayList();
    private final ObservableList<BanInfoFX> bans = FXCollections.observableArrayList();
    private final ObservableList<NameRecordFX> nameRecords = FXCollections.observableArrayList();
    private final ObservableList<TeamkillFX> teamkills = FXCollections.observableArrayList();
    private final ObservableList<AvatarAssignmentFX> avatarAssignments = FXCollections.observableArrayList();
    private final ObjectProperty<AvatarFX> currentSelectedAvatar = new SimpleObjectProperty<>();
    private final ObservableList<UserGroupFX> userGroups = FXCollections.observableArrayList();
    private final ObservableList<GroupPermissionFX> groupPermissions = FXCollections.observableArrayList();

    private final Map<String, String> searchUserPropertyMapping = new LinkedHashMap<>();
    private final SimpleStringProperty searchHighlightTerm = new SimpleStringProperty();
    @FXML
    public TextArea searchHistoryTextArea;
    @FXML
    public TextArea userNotesTextArea;

    private static final String SEARCH_HISTORY_FILE_NAME = "searchHistory.txt";
    private static final String USER_NOTES_FILE_NAME = "userNotes.txt";
    @FXML
    public TextField smurfVillageLookupTextField;
    public CheckBox includeUUIDCheckBox;
    public CheckBox includeUIDHashCheckBox;
    public CheckBox includeMemorySerialNumberCheckBox;
    public CheckBox includeVolumeSerialNumberCheckBox;
    public CheckBox includeSerialNumberCheckBox;
    public CheckBox includeProcessorIdCheckBox;
    public CheckBox includeManufacturerCheckBox;
    public CheckBox includeIPCheckBox;
    public CheckBox onlyShowActiveAccountsCheckBox;
    public CheckBox suppressNoRelatedAccountsCheckBox;
    public CheckBox suppressExcludedItemsCheckBox;

    @Value("${faforever.vault.replay-download-url-format}")
    private String replayDownLoadFormat;
    private final FafApiCommunicationService communicationService;
    @FXML
    public SplitPane root;

    public Tab notesTab;
    public Tab bansTab;
    public Tab teamkillsTab;
    public Tab nameHistoryTab;
    public Tab lastGamesTab;
    public Tab avatarsTab;
    public Tab userGroupsTab;
    public TabPane userDetailsTabPane;
    public Tab userSettingsTab;

    public ComboBox<String> searchUserProperties;
    public TextField userSearchTextField;
    public TableView<UserNoteFX> userNoteTableView;
    public Button addNoteButton;
    public Button editNoteButton;
    public Button newBanButton;
    public Button editBanButton;
    public TableView<PlayerFX> userSearchTableView;
    public Button compareUidsButton;
    public TableView<NameRecordFX> userNameHistoryTableView;
    public TableView<BanInfoFX> userBansTableView;
    public TableView<TeamkillFX> userTeamkillsTableView;
    public TableView<AvatarAssignmentFX> userAvatarsTableView;
    public TableView<UserGroupFX> userGroupsTableView;
    public TableView<GroupPermissionFX> permissionsTableView;
    public Button giveAvatarButton;
    public Button takeAvatarButton;
    public TextField expiresAtTextfield;
    public Button setExpiresAtButton;
    public Button removeGroupButton;

    @FXML
    private Label statusLabelSmurfVillageLookup;

    public TableView<GamePlayerStatsFX> userLastGamesTable;
    public ChoiceBox<FeaturedModFX> featuredModFilterChoiceBox;

    @Autowired
    public BansController bansController;

    @Autowired
    ExcludedHardwareItemsController excludedHardwareItemsController;

    @Override
    public SplitPane getRoot() {
        return root;
    }

    private void disableTabOnMissingPermission(Tab tab, String permissionTechnicalName) {
        boolean hasPermission = communicationService.hasPermission(permissionTechnicalName);
        userDetailTabPermissionAvailable.put(tab, hasPermission);
        tab.setDisable(!hasPermission);
    }

    private final List<Tab> allUserDetailTabs = new ArrayList<>();
    private final Map<Tab, Boolean> userDetailTabPermissionAvailable = new IdentityHashMap<>();

    @FXML
    private Button minimizeSearchHistoryButton;
    @FXML
    private Button minimizeUserNotesButton;

    private final File EXCLUDED_ITEMS_FILE =
            ApplicationPaths.resolveConfigurationDirectory().resolve("excluded_items.json").toFile();

    private static final File AUTO_CONTINUE_THRESHOLD_FILE =
            ApplicationPaths.resolveConfigurationDirectory().resolve("auto_continue_threshold_values.json").toFile();
    private static final ObjectMapper AUTO_CONTINUE_OBJECT_MAPPER = new ObjectMapper();
    private final Set<String> autoContinueThresholdKeys = ConcurrentHashMap.newKeySet();

    private final LocalPreferences localPreferences;

    @FXML
    public void initialize() {
        loadAutoContinueThresholdValues();
        allUserDetailTabs.addAll(userDetailsTabPane.getTabs());
        loadStateCheckBox();
        addListeners();
        loadContent();
        configureSearchHistoryVisibility();
        configureUserNotesVisibility();
        setLastSearchTerm();
        disableTabsBasedOnPermissions();
        setupTableViews();
        setupButtonBindings();
        configureFeaturedModFilter();
        userSearchTableView.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        userSearchTableView.getSelectionModel().getSelectedItems().addListener((ListChangeListener<PlayerFX>) change -> onSelectedUser());
        initializeSearchProperties();
        bindUIElementsToPreferences();
        bindForumAccountsReferenceButtonVisibility();
        bindOpenInNppButton();
        bindBulkSmurfLookupWorkerCountTextField();
        redoLastUserSearchOnStartup();

        Tooltip tooltip = catchFirstLayerSmurfsOnlyCheckBox.getTooltip();

        tooltip.setWrapText(true);
        tooltip.setPrefWidth(300);
        tooltip.setText(
                "When enabled, only accounts directly linked to the starting account will be detected.\n" +
                        "Accounts connected through additional layers will not be checked.\n" +
                        "Use with caution, as disabling this could potentially scan all existing FAF accounts in the galaxy, " +
                        "and the 'Safeguard' above will prevent it from continuing indefinitely.\n" +
                        "\nExample:\n" +
                        "Account A is linked to B and C.\n" +
                        "B is linked to D.\n" +
                        "C is linked to E and F.\n" +
                        "With this setting enabled, only B and C are found.\n" +
                        "D, E, and F are not found.\n" +
                        "If the setting is disabled, the scan would continue to D, E, F, and any further linked accounts."
        );

        catchFirstLayerSmurfsOnlyCheckBox.setTooltip(tooltip);
        tooltip.setShowDelay(javafx.util.Duration.seconds(1));
        tooltip.setHideDelay(javafx.util.Duration.ZERO);
        tooltip.setShowDuration(javafx.util.Duration.INDEFINITE);

        toggleAllAdvancedIdentificationButton.setOnAction(event -> {
            boolean newState = !includeMemorySerialNumberCheckBox.isSelected();
            includeMemorySerialNumberCheckBox.setSelected(newState);
            includeVolumeSerialNumberCheckBox.setSelected(newState);
            includeSerialNumberCheckBox.setSelected(newState);
            includeProcessorIdCheckBox.setSelected(newState);
            includeProcessorNameCheckBox.setSelected(newState);
            includeManufacturerCheckBox.setSelected(newState);
        });

        ViewHelper.ensureColumnIds(userSearchTableView);
        ViewHelper.ensureColumnIds(userBansTableView);
        ViewHelper.ensureColumnIds(userNoteTableView);
        ViewHelper.ensureColumnIds(userNameHistoryTableView);
        ViewHelper.ensureColumnIds(userLastGamesTable);
        ViewHelper.ensureColumnIds(userAvatarsTableView);
        ViewHelper.ensureColumnIds(userGroupsTableView);
        ViewHelper.ensureColumnIds(permissionsTableView);

        Platform.runLater(() -> {
            LocalPreferences.TabUserManagement tab = localPreferences.getTabUserManagement();
            loadColumnLayout(userSearchTableView, localPreferences);
            loadSplitPanePositions(root, localPreferences);
            ViewHelper.loadColumnLayout(userBansTableView, tab.getUserBansTableColumnWidths(), tab.getUserBansTableColumnOrder());
            ViewHelper.loadColumnLayout(userNoteTableView, tab.getUserNoteTableColumnWidths(), tab.getUserNoteTableColumnOrder());
            ViewHelper.loadColumnLayout(userNameHistoryTableView, tab.getUserNameHistoryTableColumnWidths(), tab.getUserNameHistoryTableColumnOrder());
            ViewHelper.loadColumnLayout(userLastGamesTable, tab.getUserLastGamesTableColumnWidths(), tab.getUserLastGamesTableColumnOrder());
            ViewHelper.loadColumnLayout(userAvatarsTableView, tab.getUserAvatarsTableColumnWidths(), tab.getUserAvatarsTableColumnOrder());
            ViewHelper.loadColumnLayout(userGroupsTableView, tab.getUserGroupsTableColumnWidths(), tab.getUserGroupsTableColumnOrder());
            ViewHelper.loadColumnLayout(permissionsTableView, tab.getPermissionsTableColumnWidths(), tab.getPermissionsTableColumnOrder());
            String savedSubTabId = tab.getSelectedSubTabId();
            userDetailsTabPane.getTabs().stream()
                    .filter(t -> Objects.equals(t.getId(), savedSubTabId))
                    .findFirst()
                    .ifPresent(t -> userDetailsTabPane.getSelectionModel().select(t));
            startupSyncBans();

            int smurfCount = bansController.loadExistingBannedUserIds(SmurfManagementController.SMURF_MANAGEMENT_USERS_JSON_PATH).size();
            checkSmurfManagementAccountsButton.setText("Run Smurf Management: " + smurfCount);
        });
    }

    private void bindUIElementsToPreferences() {
        for (Field field : LocalPreferences.TabUserManagement.class.getDeclaredFields()) {
            field.setAccessible(true);
            String fieldName = field.getName();

            try {
                Object value = field.get(localPreferences.getTabUserManagement());

                // Only attempt binding if the controller actually has a matching UI field
                Field fxField;
                try {
                    fxField = this.getClass().getDeclaredField(fieldName);
                } catch (NoSuchFieldException e) {
                    // Skip fields that are not UI nodes (like splitPaneDividerPositions)
                    continue;
                }

                fxField.setAccessible(true);
                Object node = fxField.get(this);

                if (node instanceof TextField textField && value instanceof String) {
                    textField.setText((String) value);
                    textField.textProperty().addListener((obs, oldVal, newVal) -> {
                        try {
                            field.set(localPreferences.getTabUserManagement(), newVal);
                        } catch (IllegalAccessException ignored) {
                        }
                    });
                } else if (node instanceof TextArea textArea && value instanceof String) {
                    textArea.setText((String) value);
                    textArea.textProperty().addListener((obs, oldVal, newVal) -> {
                        try {
                            field.set(localPreferences.getTabUserManagement(), newVal);
                        } catch (IllegalAccessException ignored) {
                        }
                    });
                } else if (node instanceof CheckBox checkBox && value instanceof Boolean) {
                    checkBox.setSelected((Boolean) value);
                    checkBox.selectedProperty().addListener((obs, oldVal, newVal) -> {
                        try {
                            field.set(localPreferences.getTabUserManagement(), newVal);
                        } catch (IllegalAccessException ignored) {
                        }
                    });
                } else if (node instanceof TitledPane titledPane && value instanceof Boolean) {
                    titledPane.setExpanded((Boolean) value);
                    titledPane.expandedProperty().addListener((obs, oldVal, newVal) -> {
                        try {
                            field.set(localPreferences.getTabUserManagement(), newVal);
                        } catch (IllegalAccessException ignored) {
                        }
                    });
                }
            } catch (IllegalAccessException e) {
                log.warn("Cannot access field {}", fieldName, e);
            }
        }
    }

    private void bindBulkSmurfLookupWorkerCountTextField() {
        if (bulkSmurfLookupWorkerCountTextField == null) {
            return;
        }
        bulkSmurfLookupWorkerCountTextField.setTextFormatter(new TextFormatter<>(change ->
                change.getControlNewText().matches("\\d{0,2}") ? change : null));
    }

    private void bindForumAccountsReferenceButtonVisibility() {
        copyAccountsReferenceTextAndImageButton.visibleProperty()
                .bind(showForumAccountsReferenceButtonCheckBox.selectedProperty());
        copyAccountsReferenceTextAndImageButton.managedProperty()
                .bind(showForumAccountsReferenceButtonCheckBox.selectedProperty());
    }

    private Path findNppExecutable() {
        return ViewHelper.resolveNotepadPlusPlusPath();
    }

    private void bindOpenInNppButton() {
        openInNppButton.visibleProperty().bind(showOpenInNppButtonCheckBox.selectedProperty());
        openInNppButton.managedProperty().bind(showOpenInNppButtonCheckBox.selectedProperty());

        Path nppPath = findNppExecutable();
        if (nppPath == null) {
            openInNppButton.setDisable(true);
            openInNppButtonTooltip.setText("Notepad++ is not installed. Install it to enable this button.");
        }
    }

    @FXML
    private void openSmurfOutputInNpp() {
        Path nppPath = findNppExecutable();
        if (nppPath == null) {
            return;
        }

        try {
            Path tempFile = Files.createTempFile("smurf-village-output-", ".txt");
            tempFile.toFile().deleteOnExit();
            Files.writeString(tempFile, smurfOutputTextArea.getText());
            new ProcessBuilder(nppPath.toString(), tempFile.toString()).start();
        } catch (IOException e) {
            log.warn("Failed to open Smurf Village output in Notepad++", e);
        }
    }

    private void redoLastUserSearchOnStartup() {
        if (!redoLastUserSearchOnStartupCheckBox.isSelected()) {
            return;
        }
        if (userSearchTextField.getText() == null || userSearchTextField.getText().isBlank()) {
            return;
        }

        Platform.runLater(this::onUserSearch);
    }

    private void configureSearchHistoryVisibility() {
        LocalPreferences.TabUserManagement tabUserManagement = localPreferences.getTabUserManagement();
        boolean isSearchHistoryVisible = tabUserManagement.isSearchHistoryTexAreaVisibilityState();

        searchHistoryTextArea.setVisible(isSearchHistoryVisible);
        searchHistoryTextArea.setManaged(isSearchHistoryVisible);
        minimizeSearchHistoryButton.setText(isSearchHistoryVisible ? "Minimize" : "Restore");
        minimizeSearchHistoryButton.setOpacity(0.5);
    }

    private void configureUserNotesVisibility() {
        LocalPreferences.TabUserManagement tabUserManagement = localPreferences.getTabUserManagement();
        boolean isUserNotesVisible = tabUserManagement.isUserNotesTextAreaVisibilityState();

        userNotesTextArea.setVisible(isUserNotesVisible);
        userNotesTextArea.setManaged(isUserNotesVisible);
        minimizeUserNotesButton.setText(isUserNotesVisible ? "Minimize" : "Restore");
        minimizeUserNotesButton.setOpacity(0.5);
    }


    private void setLastSearchTerm() {
        String textAreaContent = searchHistoryTextArea.getText();
        String[] lines = textAreaContent.split("\n");
        if (lines.length > 0) {
            userSearchTextField.setText(lines[0]);
        }
    }

    private void disableTabsBasedOnPermissions() {
        disableTabOnMissingPermission(notesTab, GroupPermission.ROLE_ADMIN_ACCOUNT_NOTE);
        disableTabOnMissingPermission(bansTab, GroupPermission.ROLE_ADMIN_ACCOUNT_BAN);
        disableTabOnMissingPermission(teamkillsTab, GroupPermission.ROLE_READ_TEAMKILL_REPORT);
        disableTabOnMissingPermission(avatarsTab, GroupPermission.ROLE_WRITE_AVATAR);
        disableTabOnMissingPermission(userGroupsTab, GroupPermission.ROLE_READ_USER_GROUP);
        refreshPermissionTabVisibility();
    }

    public void refreshPermissionTabVisibility() {
        if (allUserDetailTabs.isEmpty()) {
            return;
        }
        boolean hide = localPreferences.getUi().isHideTabsWithoutPermission();
        userDetailsTabPane.getTabs().setAll(allUserDetailTabs.stream()
                .filter(tab -> !hide || userDetailTabPermissionAvailable.getOrDefault(tab, true))
                .toList());
    }

    private void setupTableViews() {
        ViewHelper.buildUserTableView(platformService, userSearchTableView, users, null,
                playerFX -> ViewHelper.loadForceRenameDialog(uiService, playerFX), true, communicationService, userService, uiService, searchHighlightTerm);
        // Same action as the button in Last Games: uses its featured mod filter and game count
        MenuItem openGameAnalysisMenuItem = new MenuItem("Open Game Analysis");
        newFeatureBadgeService.decorate(openGameAnalysisMenuItem, NewFeatureBadgeService.GAME_ANALYSIS_FEATURE);
        openGameAnalysisMenuItem.disableProperty().bind(Bindings.or(
                Bindings.size(userSearchTableView.getSelectionModel().getSelectedItems()).isNotEqualTo(1),
                openGameAnalysisButton.disableProperty()));
        openGameAnalysisMenuItem.setOnAction(event -> onOpenGameAnalysis());
        userSearchTableView.getContextMenu().getItems().addFirst(openGameAnalysisMenuItem);
        ViewHelper.buildNotesTableView(userNoteTableView, userNotes, false);
        ViewHelper.buildNameHistoryTableView(userNameHistoryTableView, nameRecords);
        ViewHelper.buildBanTableView(userBansTableView, bans, false, localPreferences, userService, uiService);
        ViewHelper.buildPlayersGamesTable(userLastGamesTable, replayDownLoadFormat, platformService);
        ViewHelper.buildUserAvatarsTableView(userAvatarsTableView, avatarAssignments);
        ViewHelper.buildUserGroupsTableView(userGroupsTableView, userGroups);
        ViewHelper.buildUserPermissionsTableView(permissionsTableView, groupPermissions);
    }

    private void setupButtonBindings() {
        addNoteButton.disableProperty().bind(userSearchTableView.getSelectionModel().selectedItemProperty().isNull());
        editNoteButton.disableProperty().bind(userNoteTableView.getSelectionModel().selectedItemProperty().isNull());
        giveAvatarButton.disableProperty().bind(
                Bindings.or(userSearchTableView.getSelectionModel().selectedItemProperty().isNull(),
                        currentSelectedAvatar.isNull()));
        expiresAtTextfield.disableProperty().bind(userAvatarsTableView.getSelectionModel().selectedItemProperty().isNull());
        setExpiresAtButton.disableProperty().bind(userAvatarsTableView.getSelectionModel().selectedItemProperty().isNull());
        takeAvatarButton.disableProperty().bind(userAvatarsTableView.getSelectionModel().selectedItemProperty().isNull());
        removeGroupButton.disableProperty().bind(userGroupsTableView.getSelectionModel().selectedItemProperty().isNull());
        editBanButton.disableProperty().bind(Bindings.createBooleanBinding(
                () -> !canEditBan(userBansTableView.getSelectionModel().getSelectedItem()),
                userBansTableView.getSelectionModel().selectedItemProperty()
        ));
        userBansTableView.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, newValue) -> updateEditBanButtonText(newValue));
        updateEditBanButtonText(null);
    }

    private void configureFeaturedModFilter() {
        featuredModFilterChoiceBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(FeaturedModFX object) {
                return object == null ? "All" : object.getDisplayName();
            }

            @Override
            public FeaturedModFX fromString(String string) {
                throw new UnsupportedOperationException("Not implemented");
            }
        });

        featuredModFilterChoiceBox.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, newValue) -> {
            PlayerFX shownUser = userSearchTableView.getSelectionModel().getSelectedItem();
            if (shownUser != null && shownUser.getId().equals(lastSelectedUserId)) {
                requestLastGames(shownUser);
            } else {
                userLastGamesTable.getItems().clear();
            }
        });
        lastGamesTab.selectedProperty().addListener((observable, wasSelected, isSelected) -> {
            if (isSelected) {
                loadPendingLastGames();
            }
        });
        selectionLoadDelay.setOnFinished(event -> loadSelectedUserDetails());

        featuredModFilterChoiceBox.getItems().add(null);
        featuredModFilterChoiceBox.getSelectionModel().select(0);
    }

    private void startupSyncBans() {
        int smurfCount = bansController.loadExistingBannedUserIds(SmurfManagementController.SMURF_MANAGEMENT_USERS_JSON_PATH).size();
        checkSmurfManagementAccountsButton.setText("Run Smurf Management: " + smurfCount);
    }

    private void initializeSearchProperties() {
            searchUserPropertyMapping.put("All In One", "allInOne");
        searchUserPropertyMapping.put("Name", "login");
        searchUserPropertyMapping.put("User ID", "id");
        searchUserPropertyMapping.put("Previous Name", "names.name");
        searchUserPropertyMapping.put("Email", "email");
        searchUserPropertyMapping.put("IP Address", "recentIpAddress");

        // uniqueIdAssignments
        searchUserPropertyMapping.put("UUID", "uniqueIdAssignments.uniqueId.uuid");
        searchUserPropertyMapping.put("Hash", "uniqueIdAssignments.uniqueId.hash");
        searchUserPropertyMapping.put("Volume Serial Number", "uniqueIdAssignments.uniqueId.volumeSerialNumber");
        searchUserPropertyMapping.put("Memory Serial Number", "uniqueIdAssignments.uniqueId.memorySerialNumber");
        searchUserPropertyMapping.put("Serial Number", "uniqueIdAssignments.uniqueId.serialNumber");
        searchUserPropertyMapping.put("Device ID", "uniqueIdAssignments.uniqueId.deviceId");
        searchUserPropertyMapping.put("CPU Name", "uniqueIdAssignments.uniqueId.name");
        searchUserPropertyMapping.put("Processor ID", "uniqueIdAssignments.uniqueId.processorId");
        searchUserPropertyMapping.put("Bios Version", "uniqueIdAssignments.uniqueId.SMBIOSBIOSVersion");
        searchUserPropertyMapping.put("Manufacturer", "uniqueIdAssignments.uniqueId.manufacturer");

        // accountLinks
        searchUserPropertyMapping.put("Steam ID", "accountLinks.serviceId");
        searchUserPropertyMapping.put("GOG ID", "accountLinks.serviceId");

        searchUserProperties.getItems().addAll(searchUserPropertyMapping.keySet());
        searchUserProperties.getSelectionModel().select(0);
    }

    @EventListener
    public void onAvatarSelected(AvatarFX avatarFX) {
        currentSelectedAvatar.setValue(avatarFX);
    }

    private String lastSelectedUserId = null;
    private final PauseTransition selectionLoadDelay = new PauseTransition(javafx.util.Duration.millis(300));
    /** Bumped per loaded selection; results of an older selection are dropped. FX thread only. */
    private long selectionGeneration;
    /** Bumped per Last Games request; results of an older request are dropped. FX thread only. */
    private long lastGamesRequest;
    /** User whose last games still have to load once the Last Games tab is opened. FX thread only. */
    private PlayerFX lastGamesPendingFor;

    private void onSelectedUser() {
        ObservableList<PlayerFX> selectedUsers = userSearchTableView.getSelectionModel().getSelectedItems();
        newBanButton.setDisable(selectedUsers == null || selectedUsers.isEmpty());
        compareUidsButton.setDisable(selectedUsers == null || selectedUsers.size() < 2);

        if (selectedUsers == null || selectedUsers.isEmpty()) {
            lastSelectedUserId = null;
            selectionLoadDelay.stop();
            return;
        }

        // Clicking or arrowing through rows fires this for every row passed; load only the row the
        // selection settles on.
        selectionLoadDelay.playFromStart();
    }

    private void loadSelectedUserDetails() {
        ObservableList<PlayerFX> selectedUsers = userSearchTableView.getSelectionModel().getSelectedItems();
        if (selectedUsers == null || selectedUsers.isEmpty()) {
            return;
        }

        PlayerFX user = selectedUsers.getFirst();
        if (lastSelectedUserId != null && lastSelectedUserId.equals(user.getId())) {
            return; // Skip reload if the same user selected again
        }
        if (selectedUsers.size() == 1 && leanPlayerIds.remove(user.getId())) {
            loadFullPlayerForSelection(user);
            return;
        }
        lastSelectedUserId = user.getId();
        long generation = ++selectionGeneration;

        // Clear data
        nameRecords.clear();
        userNameHistoryTableView.getSortOrder().clear();
        bans.clear();
        userBansTableView.getSortOrder().clear();
        userLastGamesTable.getSortOrder().clear();
        userTeamkillsTableView.getSortOrder().clear();
        teamkills.clear();
        userNoteTableView.getSortOrder().clear();
        userNotes.clear();
        avatarAssignments.clear();
        userAvatarsTableView.getSortOrder().clear();
        userGroups.clear();
        userGroupsTableView.getSortOrder().clear();

        // Already part of the loaded account, no request needed
        nameRecords.addAll(user.getNames());
        bans.addAll(user.getBans());
        avatarAssignments.addAll(user.getAvatarAssignments());

        String userId = user.getId();
        CompletableFuture.supplyAsync(() -> userService.getUserNotes(userId))
                .thenAccept(notes -> Platform.runLater(() -> {
                    ViewHelper.cacheUserNotes(userId, notes);
                    if (generation == selectionGeneration) {
                        userNotes.addAll(notes);
                    }
                }))
                .exceptionally(throwable -> {
                    log.warn("Failed to load notes for user {}", userId, throwable);
                    return null;
                });

        if (!userGroupsTab.isDisable()) {
            permissionService.getPlayersUserGroups(user).thenAccept(playerGroups -> Platform.runLater(() -> {
                if (generation != selectionGeneration) {
                    return;
                }
                userGroups.addAll(playerGroups);
                groupPermissions.addAll(
                        playerGroups.stream()
                                .flatMap(userGroupFX -> userGroupFX.getPermissions().stream())
                                .distinct()
                                .toList()
                );
            }));
        }

        requestLastGames(user);
    }

    /** The last 1000 games are a heavy request, so they load only while the Last Games tab is open. */
    private void requestLastGames(PlayerFX user) {
        lastGamesRequest++;
        userLastGamesTable.getItems().clear();
        lastGamesPendingFor = user;
        if (lastGamesTab.isSelected()) {
            loadPendingLastGames();
        }
    }

    private void loadPendingLastGames() {
        PlayerFX user = lastGamesPendingFor;
        if (user == null) {
            return;
        }
        lastGamesPendingFor = null;
        long request = ++lastGamesRequest;
        FeaturedModFX featuredMod = featuredModFilterChoiceBox.getSelectionModel().getSelectedItem();
        CompletableFuture
                .supplyAsync(() -> gamePlayerStatsMapper.map(
                        userService.getLastThousandPlayedGamesByFeaturedMod(user.getId(), 1, featuredMod)))
                .thenAccept(gamePlayerStats -> Platform.runLater(() -> {
                    if (request == lastGamesRequest) {
                        userLastGamesTable.getItems().addAll(gamePlayerStats);
                    }
                }))
                .exceptionally(throwable -> {
                    log.warn("Failed to load last games for user {}", user.getId(), throwable);
                    return null;
                });
    }

    public void onUserSearch() {
        clearUserSearchResults();

        String searchParameter = searchUserPropertyMapping.get(searchUserProperties.getValue());
        String searchPattern = userSearchTextField.getText();

        previousUserSearchTerm = currentUserSearchTerm;
        currentUserSearchTerm = userSearchTextField.getText();

        if (Objects.equals(searchParameter, "allInOne")) {
            searchParameter = determineSearchParameter(searchPattern);
            assert searchParameter != null;
            if (searchParameter.equals("unknown")) {
                log.debug("Unknown searchParameter");
            }
        }

        if (Objects.equals(searchParameter, "login")) {
            if (searchPattern.contains("[id ") && searchPattern.contains("]")) {
                int startIndex = searchPattern.indexOf("[id ") + 4;
                int endIndex = searchPattern.indexOf("]", startIndex);
                String number = searchPattern.substring(startIndex, endIndex);
                int userID = Integer.parseInt(number);
                searchPattern = String.valueOf(userID);
                searchParameter = "id";
            }
        }

        if (searchParameter.equals("uniqueIdAssignments.uniqueId.deviceId")) {
            searchPattern = URLEncoder.encode(searchPattern, StandardCharsets.UTF_8);
        }

        String finalSearchParameter = searchParameter;
        String finalSearchPattern = searchPattern;

        Task<List<PlayerFX>> searchTask = new Task<>() {
            @Override
            protected List<PlayerFX> call() {
                return userService.findUsersByAttribute(finalSearchParameter, finalSearchPattern);
            }
        };

        searchTask.setOnSucceeded(event -> {
            users.addAll(searchTask.getValue());
            searchHighlightTerm.set(finalSearchPattern);

            String userSearchText = userSearchTextField.getText();
            String currentHistory = searchHistoryTextArea.getText();

            if (!currentHistory.startsWith(userSearchText + "\n")) {
                searchHistoryTextArea.setText(userSearchText + "\n" + currentHistory);
            }
        });

        searchTask.setOnFailed(event -> log.error("User search failed", searchTask.getException()));

        new Thread(searchTask).start();
    }

    public void searchUserByLogin(String login) {
        if (login == null || login.isBlank()) {
            return;
        }

        searchUserProperties.getSelectionModel().select("All In One");
        userSearchTextField.setText(login);
        onUserSearch();
    }

    private String determineSearchParameter(String searchPattern) {
        if (isDeviceId(searchPattern)) {
            return "uniqueIdAssignments.uniqueId.deviceId";
        }
        if (isUUID(searchPattern)) {
            return "uniqueIdAssignments.uniqueId.uuid";
        }
        if (isValidIp(searchPattern)) {
            return "recentIpAddress";
        }
        if (isEmail(searchPattern)) {
            return "email";
        }
        if (isHash(searchPattern)) {
            return "uniqueIdAssignments.uniqueId.hash";
        }
        if (Character.isDigit(searchPattern.charAt(0))) {
            return "id";
        }
        if (isLoginName(searchPattern)) {
            return "login";
        }
        if (isLoginAndName(searchPattern)) {
            return "login";
        }

        // Show info popup if search parameter could not be detected
        Alert alert = new Alert(AlertType.INFORMATION);
        alert.setTitle("Search Parameter Not Detected");
        alert.setHeaderText(null);
        alert.setContentText("The value \"" + searchPattern + "\" could not be automatically detected. Please select it manually from the dropdown menu.");
        alert.showAndWait();

        return null;
    }

    private boolean isDeviceId(String searchPattern) {
        Pattern pattern = Pattern.compile(".*\\\\.*(VEN_|DEV_|SUBSYS_|REV_).*(.*)+");
        Matcher matcher = pattern.matcher(searchPattern);
        return matcher.matches();
    }

    private boolean isEmail(String searchPattern) {
        Pattern pattern = Pattern.compile("^.*@[A-Za-z0-9.-]+\\.[A-Z|a-z]{2,}$");
        Matcher matcher = pattern.matcher(searchPattern);
        return matcher.matches();
    }

    private boolean isHash(String searchPattern) {
        String trimmedPattern = searchPattern.replaceAll("^\\s+|\\s+$", "");
        return trimmedPattern.matches("^[a-fA-F0-9]+$") && searchPattern.length() == 32;
    }

    private boolean isLoginName(String searchPattern) {
        String trimmedPattern = searchPattern.replaceAll("^\\s+|\\s+$", "");
        return trimmedPattern.indexOf('@') == -1 && (!Character.isDigit(searchPattern.charAt(0)));
    }

    private boolean isLoginAndName(String searchPattern) {
        return searchPattern.contains("[id ") && searchPattern.contains("]");
    }

    private boolean isUUID(String searchPattern) {
        String trimmedPattern = searchPattern.replaceAll("^\\s+|\\s+$", "");
        Pattern pattern = Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
        Matcher matcher = pattern.matcher(trimmedPattern);
        return matcher.matches();
    }

    private boolean isValidIp(String searchPattern) {
        if (!searchPattern.contains("*")) {
            String[] octets = searchPattern.split("\\.");
            if (octets.length != 4) {
                return false;
            }
            for (String octet : octets) {
                int value = Integer.parseInt(octet);
                if (value < 0 || value > 255) {
                    return false;
                }
            }
            return true;
        } else {
            String[] parts = searchPattern.split("\\.");
            if (parts.length < 2) {
                return false;
            }
            boolean hasDot = false;
            boolean hasNumber = false;
            for (String part : parts) {
                if (part.equals("*")) {
                    hasDot = true;
                } else {
                    try {
                        int number = Integer.parseInt(part);
                        if (number >= 0 && number <= 255) {
                            hasNumber = true;
                        } else {
                            return false;
                        }
                    } catch (NumberFormatException e) {
                        return false;
                    }
                }
            }
            return hasDot && hasNumber;
        }
    }

    public void onNewBan() {
        PlayerFX selectedPlayer = userSearchTableView.getSelectionModel().getSelectedItem();
        Assert.notNull(selectedPlayer, "You need to select a player to create a ban.");

        BanInfoFX banInfoFX = new BanInfoFX()
                .setPlayer(selectedPlayer);

        openBanDialog(banInfoFX, true);
    }

    public void onEditBan() {
        BanInfoFX selectedBan = userBansTableView.getSelectionModel().getSelectedItem();
        Assert.notNull(selectedBan, "You need to select a ban to edit it.");
        if (!canEditBan(selectedBan)) {
            ViewHelper.errorDialog("Permission required",
                    "Disabled ban records require senior admin permission to edit.");
            return;
        }

        openBanDialog(selectedBan, false);
    }

    private void openBanDialog(BanInfoFX banInfoFX, boolean isNew) {
        BanInfoController banInfoController = uiService.loadFxml("ui/banInfo.fxml");
        banInfoController.setBanInfo(banInfoFX);
        if (isNew) {
            banInfoController.addPostedListener(bans::add);
        }

        Stage banInfoDialog = new Stage();
        banInfoDialog.setTitle(banInfoController.getDialogTitle());
        banInfoDialog.setScene(new Scene(banInfoController.getRoot()));
        banInfoDialog.showAndWait();
    }

    public void addNote() {
        PlayerFX selectedPlayer = userSearchTableView.getSelectionModel().getSelectedItem();
        Assert.notNull(selectedPlayer, "You need to select a player to create a userNote.");

        UserNoteFX userNoteFX = new UserNoteFX();
        userNoteFX.setPlayer(selectedPlayer);

        openUserNoteDialog(userNoteFX, true);
    }

    public void editNote() {
        UserNoteFX selectedUserNote = userNoteTableView.getSelectionModel().getSelectedItem();
        Assert.notNull(selectedUserNote, "You need to select a player note to edit it.");

        openUserNoteDialog(selectedUserNote, false);
    }

    public void removeNote() {
        UserNoteFX selectedUserNote = userNoteTableView.getSelectionModel().getSelectedItem();
        Assert.notNull(selectedUserNote, "You need to select a player note to delete it.");

        if (showConfirmationDialog("Are you sure you want to delete this note?")) {
            try {
                userService.deleteUserNote(selectedUserNote.getId());

                userNotes.remove(selectedUserNote);
                userNoteTableView.getItems().remove(selectedUserNote);
            } catch (Exception e) {
                log.debug("Failed to delete the note: {}", e.getMessage());
            }
        }
    }

    private void openUserNoteDialog(UserNoteFX userNoteFX, boolean isNew) {
        UserNoteController userNoteController = uiService.loadFxml("ui/userNote.fxml");
        userNoteController.setUserNoteFX(userNoteFX);
        if (isNew) {
            userNoteController.addPostedListener(userNotes::add);
        }

        Stage userNoteDialog = new Stage();
        userNoteDialog.setTitle(isNew ? "Add new player note" : "Edit player note");
        userNoteDialog.setScene(new Scene(userNoteController.getRoot()));
        userNoteDialog.showAndWait();
    }

    public boolean showConfirmationDialog(String message) {
        Alert alert = new Alert(AlertType.CONFIRMATION);
        alert.setTitle("Confirmation");
        alert.setHeaderText(null);
        alert.setContentText(message);

        alert.getButtonTypes().setAll(ButtonType.YES, ButtonType.NO);

        Optional<ButtonType> result = alert.showAndWait();

        return result.isPresent() && result.get() == ButtonType.YES;
    }

    private void updateEditBanButtonText(BanInfoFX selectedBan) {
        if (selectedBan == null) {
            editBanButton.setText("Replace selected ban");
            return;
        }

        if (selectedBan.getBanStatus() == BanStatus.DISABLED) {
            editBanButton.setText("Edit disabled ban (needs permission)");
            return;
        }

        editBanButton.setText(selectedBan.getBanStatus() == BanStatus.BANNED
                ? "Replace or disable active ban"
                : "Edit expired ban");
    }

    private boolean canEditBan(BanInfoFX selectedBan) {
        return selectedBan != null && selectedBan.getBanStatus() != BanStatus.DISABLED;
    }

    public void onGiveAvatar() {
        PlayerFX selectedPlayer = userSearchTableView.getSelectionModel().getSelectedItem();
        Assert.notNull(selectedPlayer, "You need to select a player.");
        Assert.notNull(currentSelectedAvatar.get(), "You need to select an avatar.");

        AvatarAssignmentFX avatarAssignmentFX = new AvatarAssignmentFX();
        avatarAssignmentFX.setAvatar(currentSelectedAvatar.get());
        avatarAssignmentFX.setPlayer(selectedPlayer);
        avatarAssignmentFX.setSelected(false);

        String id = avatarService.createAvatarAssignment(avatarAssignmentFX);
        avatarAssignmentFX.setId(id);

        selectedPlayer.getAvatarAssignments().add(avatarAssignmentFX);
        userAvatarsTableView.getItems().add(avatarAssignmentFX);
    }

    public void onSetExpiresAt() {
        AvatarAssignmentFX avatarAssignmentFX = userAvatarsTableView.getSelectionModel().getSelectedItem();
        Assert.notNull(avatarAssignmentFX, "You need to select a user's avatar.");

        try {
            OffsetDateTime expiresAtODT = null;
            if (!expiresAtTextfield.getText().isEmpty()) {
                LocalDateTime dateTime = LocalDateTime.parse(expiresAtTextfield.getText(), DateTimeFormatter.ISO_LOCAL_DATE_TIME);
                expiresAtODT = OffsetDateTime.of(dateTime, ZoneOffset.UTC);
            }
            AvatarAssignmentUpdate update = new AvatarAssignmentUpdate(avatarAssignmentFX.getId(), null, Optional.ofNullable(expiresAtODT));
            avatarService.patchAvatarAssignment(update);
            avatarAssignmentFX.setExpiresAt(expiresAtODT);
        } catch (DateTimeParseException e) {
            ViewHelper.errorDialog("Validation failed", "Expiration date is invalid. Must be ISO code (i.e. 2018-12-31T23:59:59");
        }
    }

    public void onTakeAvatar() {
        AvatarAssignmentFX avatarAssignmentFX = userAvatarsTableView.getSelectionModel().getSelectedItem();
        Assert.notNull(avatarAssignmentFX, "You need to select a user's avatar.");

        avatarService.removeAvatarAssignment(avatarAssignmentFX);
        userAvatarsTableView.getItems().remove(avatarAssignmentFX);
        avatarAssignmentFX.getPlayer().getAvatarAssignments().remove(avatarAssignmentFX);
    }

    public void openGroupDialog() {
        PlayerFX selectedPlayer = userSearchTableView.getSelectionModel().getSelectedItem();
        Assert.notNull(selectedPlayer, "You need to select a player.");

        GroupAddUserController groupAddUserController = uiService.loadFxml("ui/groupAddUser.fxml");
        groupAddUserController.setPlayer(selectedPlayer);
        groupAddUserController.addAddedListener(userGroups::add);

        Stage userGroupDialog = new Stage();
        userGroupDialog.setTitle("Add User Group");
        userGroupDialog.setScene(new Scene(groupAddUserController.getRoot()));
        userGroupDialog.showAndWait();
    }

    public void onRemoveGroup() {
        PlayerFX selectedPlayer = userSearchTableView.getSelectionModel().getSelectedItem();
        Assert.notNull(selectedPlayer, "You need to select a player.");

        UserGroupFX userGroupFX = userGroupsTableView.getSelectionModel().getSelectedItem();
        Assert.notNull(userGroupFX, "You need to select a user group.");

        if (userGroupFX.getMembers().remove(selectedPlayer)) {
            permissionService.patchUserGroup(userGroupFX);
        }

        userGroups.remove(userGroupFX);
    }

    private void loadStateCheckBox() {
        LocalPreferences.TabUserManagement settings = localPreferences.getTabUserManagement();

        includeUUIDCheckBox.setSelected(settings.isIncludeUUIDCheckBox());
        includeUIDHashCheckBox.setSelected(settings.isIncludeUIDHashCheckBox());
        includeMemorySerialNumberCheckBox.setSelected(settings.isIncludeMemorySerialNumberCheckBox());
        includeVolumeSerialNumberCheckBox.setSelected(settings.isIncludeVolumeSerialNumberCheckBox());
        includeSerialNumberCheckBox.setSelected(settings.isIncludeSerialNumberCheckBox());
        includeProcessorIdCheckBox.setSelected(settings.isIncludeProcessorIdCheckBox());
        includeManufacturerCheckBox.setSelected(settings.isIncludeManufacturerCheckBox());
        includeIPCheckBox.setSelected(settings.isIncludeIPCheckBox());
        includeProcessorNameCheckBox.setSelected(settings.isIncludeProcessorNameCheckBox());
        catchFirstLayerSmurfsOnlyCheckBox.setSelected(settings.isCatchFirstLayerSmurfsOnlyCheckBox());
        onlyShowActiveAccountsCheckBox.setSelected(settings.isOnlyShowActiveAccountsCheckBox());
        suppressExcludedItemsCheckBox.setSelected(settings.isSuppressExcludedItemsCheckBox());

    }

    public void saveOnExitContent() {
        try {
            Files.createDirectories(ApplicationPaths.resolveConfigurationDirectory());
            Files.writeString(ApplicationPaths.resolveConfigurationFile(SEARCH_HISTORY_FILE_NAME), searchHistoryTextArea.getText());
            Files.writeString(ApplicationPaths.resolveConfigurationFile(USER_NOTES_FILE_NAME), userNotesTextArea.getText());
        } catch (IOException e) {
            log.warn("Failed to save search history/user notes", e);
        }
    }

    private void loadContent() {
        try {
            if (Files.exists(ApplicationPaths.resolveConfigurationFile(SEARCH_HISTORY_FILE_NAME))) {
                String searchHistory = Files.readString(ApplicationPaths.resolveConfigurationFile(SEARCH_HISTORY_FILE_NAME));
                searchHistoryTextArea.setText(searchHistory);
            }
            if (Files.exists(ApplicationPaths.resolveConfigurationFile(USER_NOTES_FILE_NAME))) {
                String userNotes = Files.readString(ApplicationPaths.resolveConfigurationFile(USER_NOTES_FILE_NAME));
                userNotesTextArea.setText(userNotes);
            }
        } catch (IOException e) {
            log.warn("Failed to load search history/user notes", e);
        }
    }

    private String previousUserSearchTerm = "";
    private String currentUserSearchTerm = "";

    public void onUserPreviousSearch() {
        if (!previousUserSearchTerm.isEmpty()) {
            userSearchTextField.setText(previousUserSearchTerm);
            onUserSearch();
        }
    }

    private void clearUserSearchResults() {
        users.clear();
        leanPlayerIds.clear();
        userSearchTableView.getSortOrder().clear();
        userSearchTableView.getSelectionModel().clearSelection();
        searchHighlightTerm.set(null);
    }

    private boolean isValidPlayerId(String playerId) {
        if (playerId == null || playerId.isEmpty()) {
            return false;
        }
        try {
            Integer.parseInt(playerId);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    public void onCheckSharedGames() {
        List<PlayerFX> selectedItems = new ArrayList<>(userSearchTableView.getSelectionModel().getSelectedItems());

        String playerID1 = playerIDField1SharedGamesTextfield.getText().trim();
        String playerID2 = playerIDField2SharedGamesTextfield.getText().trim();

        if (playerID1.isEmpty() || playerID2.isEmpty()) {
            if (selectedItems.size() == 2) {
                playerID1 = selectedItems.get(0).getId();
                playerID2 = selectedItems.get(1).getId();
            } else {
                showSharedGamesInputWarning("Select two players or enter two player IDs.");
                return;
            }
        }

        if (!isValidPlayerId(playerID1) || !isValidPlayerId(playerID2)) {
            showSharedGamesInputWarning("Enter valid player IDs.");
            return;
        }

        // Show animated "Processing..." label
        progressLabelSharedGames.setText("Processing");
        progressLabelSharedGames.setVisible(true);

        // Timeline animation
        Timeline timeline = new Timeline(new KeyFrame(javafx.util.Duration.millis(500), e -> {
            String text = progressLabelSharedGames.getText();
            if (text.endsWith("...")) {
                progressLabelSharedGames.setText("Processing");
            } else {
                progressLabelSharedGames.setText(text + ".");
            }
        }));
        timeline.setCycleCount(Timeline.INDEFINITE);
        timeline.play();

        userLastGamesTable.getItems().clear();

        String finalPlayerID = playerID1;
        String finalPlayerID1 = playerID2;

        Task<Set<GamePlayerStatsFX>> task = new Task<>() {
            @Override
            protected Set<GamePlayerStatsFX> call() {
                List<GamePlayerStatsFX> allPlayer1Games = gamePlayerStatsMapper.map(
                        userService.getLastThousandPlayedGamesByFeaturedMod(
                                finalPlayerID, 1, featuredModFilterChoiceBox.getSelectionModel().getSelectedItem())
                );

                List<GamePlayerStatsFX> allPlayer2Games = gamePlayerStatsMapper.map(
                        userService.getLastThousandPlayedGamesByFeaturedMod(
                                finalPlayerID1, 1, featuredModFilterChoiceBox.getSelectionModel().getSelectedItem())
                );

                Set<GameFX> player1Games = allPlayer1Games.stream()
                        .map(GamePlayerStatsFX::getGame)
                        .collect(Collectors.toSet());

                Set<GameFX> player2Games = allPlayer2Games.stream()
                        .map(GamePlayerStatsFX::getGame)
                        .collect(Collectors.toSet());

                Set<GameFX> commonGames = new HashSet<>(player1Games);
                commonGames.retainAll(player2Games);

                return allPlayer1Games.stream()
                        .filter(stats -> commonGames.contains(stats.getGame()))
                        .collect(Collectors.toSet());
            }
        };

        task.setOnSucceeded(workerStateEvent -> {
            Set<GamePlayerStatsFX> result = task.getValue();
            userLastGamesTable.getItems().setAll(result);

            timeline.stop();
            progressLabelSharedGames.setVisible(false);

            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setTitle("Shared Games Check");
            alert.setHeaderText(null);

            if (result.isEmpty()) {
                alert.setContentText("No common games found between the selected players.");
            } else {
                alert.setContentText("Found " + result.size() + " shared game(s) between the selected players.");
            }

            alert.showAndWait();
        });

        task.setOnFailed(workerStateEvent -> {
            log.warn("Error during API request: ", task.getException());
            timeline.stop();
            progressLabelSharedGames.setVisible(false);
        });

        new Thread(task).start();
    }


    private void showSharedGamesInputWarning(String message) {
        Alert alert = new Alert(Alert.AlertType.WARNING, message, ButtonType.OK);
        alert.setTitle("Find Shared Games");
        applyDialogStylesheet(alert);
        alert.showAndWait();
    }

    public void addListeners() {
        minimizeSearchHistoryButton.setOnAction(event -> {
            handleMinimizeSearchHistory();
        });

        minimizeUserNotesButton.setOnAction(event -> {
            handleMinimizeUserNotes();
        });
    }

    @FXML
    private void handleMinimizeSearchHistory() {
        LocalPreferences.TabUserManagement tabUserManagement = localPreferences.getTabUserManagement();
        boolean isVisible = tabUserManagement.isSearchHistoryTexAreaVisibilityState();

        if (isVisible) {
            searchHistoryTextArea.setVisible(false);
            searchHistoryTextArea.setManaged(false);
            minimizeSearchHistoryButton.setText("Restore");
            tabUserManagement.setSearchHistoryTexAreaVisibilityState(false);
        } else {
            searchHistoryTextArea.setVisible(true);
            searchHistoryTextArea.setManaged(true);
            minimizeSearchHistoryButton.setText("Minimize");
            tabUserManagement.setSearchHistoryTexAreaVisibilityState(true);
        }
    }

    @FXML
    private void handleMinimizeUserNotes() {
        LocalPreferences.TabUserManagement tabUserManagement = localPreferences.getTabUserManagement();
        boolean isVisible = tabUserManagement.isUserNotesTextAreaVisibilityState();

        if (isVisible) {
            userNotesTextArea.setVisible(false);
            userNotesTextArea.setManaged(false);
            minimizeUserNotesButton.setText("Restore");
            tabUserManagement.setUserNotesTextAreaVisibilityState(false);
        } else {
            userNotesTextArea.setVisible(true);
            userNotesTextArea.setManaged(true);
            minimizeUserNotesButton.setText("Minimize");
            tabUserManagement.setUserNotesTextAreaVisibilityState(true);
        }
    }

    public void handleCheckTemporaryBans() {
        smurfOutputTextArea.setText("");
        clearUserSearchResults();
        checkTemporaryBansButton.setDisable(true);
        checkTemporaryBansButton.setText("Check Temporary Bans (awaiting data...)");
        temporaryBanProgressLabel.setText("Fetching temporary bans...");

        bansController.syncTempBannedUsersJson(() -> {
            Platform.runLater(() -> {
                int count = bansController.loadExistingBannedUserIds(bansController.PATH_TEMP_BANNED_USERS_JSON).size();
                checkTemporaryBansButton.setText("Check Temporary Bans: " + count);
                checkTemporaryBansButton.setDisable(false);
                processBannedUsers(bansController.PATH_TEMP_BANNED_USERS_JSON, temporaryBanProgressLabel, "temporary ban");
            });
        });
    }

    public void handleCheckSmurfManagementAccounts() {
        smurfOutputTextArea.setText("");
        processBannedUsers(SmurfManagementController.SMURF_MANAGEMENT_USERS_JSON_PATH, smurfManagementProgressLabel, "smurf management");
    }

    private void processBannedUsers(Path filePath, Label progressLabel, String taskName) {
        captureSmurfCheckSettings(false);
        clearUserSearchResults();
        resetPreviousStateSmurfVillageLookup();
        cancelRequestedByUser = false;
        Set<String> userIds = bansController.loadExistingBannedUserIds(filePath);
        int workerCount = smurfLookupWorkerCount;

        if (userIds.isEmpty()) {
            Platform.runLater(() -> progressLabel.setText("Sync in banTab first."));
            return;
        }

        Task<Void> task = new Task<>() {
            private long startTime;
            private final AtomicInteger processedCount = new AtomicInteger();

            @Override
            protected Void call() throws InterruptedException {
                startTime = System.currentTimeMillis();
                runBulkSmurfLookup(userIds, workerCount, "smurf management".equals(taskName),
                        processedCount, progressLabel, this::isCancelled);
                return null;
            }

            @Override
            protected void succeeded() {
                Platform.runLater(() -> {
                    long durationMs = System.currentTimeMillis() - startTime;

                    long totalSeconds = durationMs / 1000;
                    long hours = totalSeconds / 3600;
                    long minutes = (totalSeconds % 3600) / 60;
                    long seconds = totalSeconds % 60;

                    String formattedTime;
                    if (hours > 0) {
                        formattedTime = String.format("%dh %dm %ds", hours, minutes, seconds);
                    } else if (minutes > 0) {
                        formattedTime = String.format("%dm %ds", minutes, seconds);
                    } else {
                        formattedTime = String.format("%ds", seconds);
                    }

                    int processed = processedCount.get();
                    if (cancelRequestedByUser) {
                        progressLabel.setText("Cancelled: " + processed + "/" + userIds.size() + " users in " + formattedTime + ".");
                    } else {
                        progressLabel.setText("Done: " + processed + "/" + userIds.size() + " users in " + formattedTime + ".");
                    }
                });
            }

            @Override
            protected void failed() {
                Platform.runLater(() -> progressLabel.setText("Error during " + taskName + " check."));
            }

            @Override
            protected void cancelled() {
                Platform.runLater(() -> progressLabel.setText("Operation cancelled."));
            }
        };

        new Thread(task).start();
    }

    /**
     * Checks {@code userIds} with {@code workerCount} users in flight at once. Every API call still goes
     * through the client-wide request limit, so more workers only keep that budget busy instead of idling
     * on one response at a time. Each user's log is buffered on its worker thread and appended as one block,
     * the already-checked sets are shared so a value is queried once per run, and threshold prompts are
     * shown one at a time while the other workers wait.
     */
    private void runBulkSmurfLookup(Set<String> userIds, int workerCount, boolean saveToSmurfManagement,
                                    AtomicInteger processedCount, Label progressLabel,
                                    java.util.function.BooleanSupplier taskCancelled) throws InterruptedException {
        int total = userIds.size();
        int workers = Math.max(1, Math.min(workerCount, total));
        Map<String, PlayerFX> refreshedPlayers = new ConcurrentHashMap<>();
        Platform.runLater(() -> progressLabel.setText("Processing " + total + " users with " + workers + " worker(s)..."));

        AtomicInteger threadNumber = new AtomicInteger();
        ExecutorService executor = Executors.newFixedThreadPool(workers, runnable -> {
            Thread thread = new Thread(runnable, "bulk-smurf-lookup-" + threadNumber.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
        try {
            for (String userId : userIds) {
                executor.execute(() -> {
                    if (taskCancelled.getAsBoolean() || cancelRequestedByUser) {
                        return;
                    }
                    try {
                        if (saveToSmurfManagement && waitUntilLookupMayContinue(false)) {
                            PlayerFX playerFX = findUserById(userId);
                            if (playerFX != null) {
                                refreshedPlayers.put(userId, playerFX);
                            }
                        }
                        onSmurfVillageLookup(userId);
                    } catch (RuntimeException e) {
                        if (!isUserCancellation(e)) {
                            log.error("Error processing user ID {}", userId, e);
                        }
                    }
                    int processed = processedCount.incrementAndGet();
                    Platform.runLater(() -> progressLabel.setText(
                            processed + "/" + total + " users processed (" + workers + " worker(s))..."));
                });
            }
            executor.shutdown();
            while (!executor.awaitTermination(1, TimeUnit.SECONDS)) {
                if (taskCancelled.getAsBoolean()) {
                    cancelRequestedByUser = true;
                }
            }
        } finally {
            executor.shutdownNow();
            if (!refreshedPlayers.isEmpty()) {
                ViewHelper.applyBulkPlayerUpdates(refreshedPlayers,
                        SmurfManagementController.SMURF_MANAGEMENT_USERS_JSON_PATH, "Added by Run Smurf Management");
            }
        }
    }

    private String captureLookupOutput(Runnable lookupAction) {
        StringBuilder existingBuffer = bulkLookupLogBuffer.get();
        if (existingBuffer != null) {
            lookupAction.run();
            return "";
        }

        bulkLookupLogBuffer.set(new StringBuilder());
        try {
            lookupAction.run();
        } catch (RuntimeException e) {
            log.error("Error while capturing lookup output", e);
        }
        return drainBulkLookupLogBuffer();
    }

    private int readBulkSmurfLookupParallelism() {
        String configuredValue = bulkSmurfLookupWorkerCountTextField == null
                ? ""
                : bulkSmurfLookupWorkerCountTextField.getText();
        String trimmedValue = configuredValue == null ? "" : configuredValue.trim();
        int parsedValue;
        try {
            parsedValue = Integer.parseInt(trimmedValue);
        } catch (RuntimeException e) {
            parsedValue = DEFAULT_BULK_SMURF_LOOKUP_PARALLELISM;
        }

        int normalizedValue = Math.max(1, Math.min(MAX_BULK_SMURF_LOOKUP_PARALLELISM, parsedValue));
        if (bulkSmurfLookupWorkerCountTextField != null
                && !String.valueOf(normalizedValue).equals(trimmedValue)) {
            bulkSmurfLookupWorkerCountTextField.setText(String.valueOf(normalizedValue));
        }
        return normalizedValue;
    }

    /**
     * Synchronous method to find a user by ID.
     */
    private PlayerFX findUserById(String userId) {
        try {
            List<PlayerFX> results = userService.findUsersByAttribute("id", userId);
            return results.isEmpty() ? null : results.getFirst();
        } catch (Exception e) {
            log.error("Error finding user ID {}", userId, e);
            return null;
        }
    }

    public void userSearchSmurfVillageAddToUserTable(String userID) {
        List<PlayerFX> usersFound = userService.findUsersByAttribute("id", userID);
        Platform.runLater(() -> {
            if (users.stream().noneMatch(u -> u.getId().equals(userID))) {
                users.addAll(usersFound);
            }
        });
    }

    public List<Map<String, Object>> loadExcludedItemsFromJson() {
        File excludedItemsFile = EXCLUDED_ITEMS_FILE;
        List<Map<String, Object>> excludedItems = new ArrayList<>();

        try {
            if (excludedItemsFile.exists() && excludedItemsFile.length() > 0) {
                ObjectMapper mapper = new ObjectMapper();
                TypeReference<Map<String, List<Map<String, Object>>>> typeRef = new TypeReference<>() {
                };
                Map<String, List<Map<String, Object>>> rootData = mapper.readValue(excludedItemsFile, typeRef);
                excludedItems = rootData.getOrDefault("excluded_items", new ArrayList<>());
            } else {
                log.debug("Excluded items file is empty or missing: {}", excludedItemsFile.getAbsolutePath());
            }
        } catch (IOException e) {
            log.error("Failed to load excluded items: {}", e.getMessage());
        }

        return excludedItems;
    }

    @FXML
    private void checkRecentAccountsForSmurfsPause() {
        synchronized (pauseLock) {
            // Toggle pause/resume state
            isPaused = !isPaused;

            if (isPaused) {
                checkRecentAccountsForSmurfsPauseButton.setText("Resume");
            } else {
                checkRecentAccountsForSmurfsPauseButton.setText("Pause");
                pauseLock.notifyAll();
            }
        }
    }

    @FXML
    public void checkRecentAccountsForSmurfsStop() {
        synchronized (pauseLock) {
            isPaused = false;
            isStopped = true;
            cancelRequestedByUser = true;
            checkRecentAccountsForSmurfsPauseButton.setText("Pause");
            pauseLock.notifyAll();
        }
    }

    private static String displayAttribute(String property) {
        return property.contains(".") ? property.substring(property.lastIndexOf('.') + 1) : property;
    }

    /**
     * Looks up all attributes of one account. With more than one attribute left this is a single request that
     * ORs them, instead of one request per attribute; the matches are then grouped back per attribute from the
     * returned accounts' own hardware ids, so the output and the per-attribute threshold handling stay the same.
     * Falls back to one request per attribute when the combined result may be incomplete (probe cap reached, an
     * account that matches no queried value, or the server rejecting the combined query).
     */
    private void lookupAttributes(Map<String, Set<String>> valuesByProperty, Map<String, String> typeByProperty,
                                  Map<String, PlayerFX> cumulativeAccounts, PlayerFX currentPlayer,
                                  List<Map<String, Object>> excludedItems) {
        if (valuesByProperty.isEmpty() || cancelRequestedByUser) return;
        if (valuesByProperty.size() == 1) {
            Map.Entry<String, Set<String>> only = valuesByProperty.entrySet().iterator().next();
            lookupAttributeValues(only.getValue(), only.getKey(), typeByProperty.get(only.getKey()),
                    cumulativeAccounts, currentPlayer, excludedItems);
            return;
        }

        int valueCount = valuesByProperty.values().stream().mapToInt(Set::size).sum();
        Platform.runLater(() -> statusTextFieldProcessingItem.setText(
                valuesByProperty.size() + " attributes: [" + valueCount + " value(s)]"));
        if (!waitUntilLookupMayContinue(true)) {
            return;
        }

        int probeLimit = smurfLookupSettings.promptOnThreshold() ? thresholdProbeLimit(currentPlayer != null) : Integer.MAX_VALUE;
        int cap = probeLimit == Integer.MAX_VALUE
                ? Integer.MAX_VALUE
                : (int) Math.min((long) probeLimit * valuesByProperty.size(), Integer.MAX_VALUE - 1L);
        List<PlayerFX> users;
        try {
            users = userService.findUsersForSmurfLookupAnyOf(valuesByProperty, cap);
        } catch (org.springframework.web.client.RestClientResponseException e) {
            log.debug("Combined smurf lookup failed ({}), using one request per attribute", e.getStatusCode());
            users = null;
        } catch (RuntimeException e) {
            if (isUserCancellation(e)) return;
            throw e;
        }

        Map<String, List<PlayerFX>> matchesByProperty = users == null || users.size() >= cap
                ? null
                : groupByMatchedAttribute(users, valuesByProperty, currentPlayer);
        if (matchesByProperty == null) {
            for (Map.Entry<String, Set<String>> entry : valuesByProperty.entrySet()) {
                if (cancelRequestedByUser) return;
                lookupAttributeValues(entry.getValue(), entry.getKey(), typeByProperty.get(entry.getKey()),
                        cumulativeAccounts, currentPlayer, excludedItems);
            }
            return;
        }

        for (Map.Entry<String, Set<String>> entry : valuesByProperty.entrySet()) {
            if (cancelRequestedByUser) return;
            reportAttributeMatches(entry.getValue(), entry.getKey(), displayAttribute(entry.getKey()),
                    matchesByProperty.get(entry.getKey()), cumulativeAccounts, currentPlayer, excludedItems);
        }
    }

    /**
     * Splits a combined lookup result into the accounts matched per attribute, or {@code null} if an account
     * other than the checked one matches none of the queried values (the server matched it some other way,
     * e.g. by case), in which case the groups cannot be trusted.
     */
    private Map<String, List<PlayerFX>> groupByMatchedAttribute(List<PlayerFX> users, Map<String, Set<String>> valuesByProperty,
                                                                PlayerFX currentPlayer) {
        Map<String, List<PlayerFX>> matchesByProperty = new LinkedHashMap<>();
        valuesByProperty.keySet().forEach(property -> matchesByProperty.put(property, new ArrayList<>()));
        String currentPlayerId = currentPlayer != null ? currentPlayer.getId() : null;
        for (PlayerFX user : users) {
            boolean matched = false;
            for (Map.Entry<String, Set<String>> entry : valuesByProperty.entrySet()) {
                if (!getMatchingAttributeValues(user, entry.getKey(), entry.getValue()).isEmpty()) {
                    matchesByProperty.get(entry.getKey()).add(user);
                    matched = true;
                }
            }
            if (!matched && !Objects.equals(user.getId(), currentPlayerId)) {
                log.debug("Combined smurf lookup returned account {} that matches no queried value", user.getId());
                return null;
            }
        }
        return matchesByProperty;
    }

    /** Drops values already checked in this run and values on the exclusion list (logging the excluded ones). */
    private Set<String> filterLookupValues(Set<String> items, String property, Set<String> alreadyCheckedSet,
                                           String type, List<Map<String, Object>> excludedItems) {
        String displayAttr = displayAttribute(property);
        Set<String> toProcess = new LinkedHashSet<>();
        for (String item : items) {
            if (item == null || item.isBlank()) continue;
            if (!alreadyCheckedSet.add(item)) {
                log.debug("Ignoring duplicate: {} [{}] already processed.", type, item);
                continue;
            }
            boolean excluded = false;
            for (Map<String, Object> exItem : excludedItems) {
                Object val = exItem.get(property);
                if (val != null && item.equals(String.valueOf(val))) {
                    excluded = true;
                    break;
                }
            }
            if (excluded) {
                if (!smurfLookupSettings.suppressExcludedItems()) {
                    updateSmurfVillageLogTextArea(String.format(
                            "\n[excluded] [%s] = [%s] (in excluded_items.json, skipping)", displayAttr, item));
                }
            } else {
                toProcess.add(item);
            }
        }
        return toProcess;
    }

    /** One attribute in one request, then reported. */
    private void lookupAttributeValues(Set<String> toProcess, String property, String type,
                                       Map<String, PlayerFX> cumulativeAccounts, PlayerFX currentPlayer,
                                       List<Map<String, Object>> excludedItems) {
        if (toProcess.isEmpty() || cancelRequestedByUser) return;
        String displayAttr = displayAttribute(property);

        Platform.runLater(() -> statusTextFieldProcessingItem.setText(type + ": [" + toProcess.size() + " value(s)]"));

        if (!waitUntilLookupMayContinue(true)) {
            return;
        }

        List<PlayerFX> users;
        try {
            users = userService.findUsersForSmurfLookup(property, toProcess,
                    smurfLookupSettings.promptOnThreshold() ? thresholdProbeLimit(currentPlayer != null) : Integer.MAX_VALUE);
        } catch (HttpClientErrorException e) {
            updateSmurfVillageLogTextArea(String.format(
                    "\n[error] fetching users for [%s] batch: %s\n", displayAttr, e.getMessage()));
            return;
        } catch (RuntimeException e) {
            if (isUserCancellation(e)) return;
            throw e;
        }

        reportAttributeMatches(toProcess, property, displayAttr, users, cumulativeAccounts, currentPlayer, excludedItems);
    }

    /**
     * Prints the accounts {@code users} found for one attribute's values and queues them for the related-account
     * check. Over the threshold, each value is looked up on its own so it can be excluded, continued or cancelled.
     */
    private void reportAttributeMatches(Set<String> toProcess, String property, String displayAttr, List<PlayerFX> users,
                                        Map<String, PlayerFX> cumulativeAccounts, PlayerFX currentPlayer,
                                        List<Map<String, Object>> excludedItems) {
        if (smurfLookupSettings.promptOnThreshold() && users.size() > smurfLookupSettings.threshold()) {
            // Batch exceeded threshold — fall back to per-value so each hot value
            // can be individually excluded, continued, or used to cancel.
            updateSmurfVillageLogTextArea(String.format(
                    "\n[%s] batch exceeded threshold (%d) - switching to per-value for exclusion control",
                    displayAttr, smurfLookupSettings.threshold()));
            for (String value : toProcess) {
                if (cancelRequestedByUser) return;
                processSingleValue(value, property, displayAttr, cumulativeAccounts, currentPlayer, excludedItems);
            }
            return;
        }

        String currentPlayerId = currentPlayer != null ? currentPlayer.getId() : null;
        String headerLine = formatLookupHeader(displayAttr, toProcess);
        boolean showMatchedValues = toProcess.size() > 1;

        // Deduplicate by player ID — API may return the same player for multiple matching values
        Map<String, PlayerFX> deduplicated = new LinkedHashMap<>();
        for (PlayerFX p : users) {
            if (p.getId() != null) deduplicated.putIfAbsent(p.getId(), p);
        }

        List<PlayerFX> otherAccounts = deduplicated.values().stream()
                .filter(p -> !p.getId().equals(currentPlayerId))
                .toList();

        StringBuilder localLog = new StringBuilder();
        boolean headerEmitted = false;
        if (!smurfLookupSettings.onlyShowActive()) {
            localLog.append(headerLine);
            headerEmitted = true;
        }

        if (otherAccounts.isEmpty()) {
            if (!smurfLookupSettings.onlyShowActive()) localLog.append("\n(no matches)");
        } else {
            if (currentPlayer != null) addPlayerDirectlyToTable(currentPlayer);
            List<String> activeLines = new ArrayList<>();
            for (PlayerFX user : otherAccounts) {
                BanInfoFX ban = user.getBans().stream()
                        .filter(b -> b.getBanStatus() == BanStatus.BANNED)
                        .findFirst()
                        .orElse(null);
                if (smurfLookupSettings.onlyShowActive() && ban != null) continue;
                String banInfo;
                String prefix;
                if (ban == null) {
                    banInfo = "ACTIVE";
                    prefix = "+";
                } else if (ban.getExpiresAt() == null) {
                    banInfo = "PERM-BANNED";
                    prefix = "-";
                } else {
                    banInfo = "TEMP-BANNED until " + ban.getExpiresAt()
                            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
                    prefix = "~";
                }
                activeLines.add(String.format("\n    %s  %s  id: %s   %s",
                        prefix, user.getLogin(), user.getId(), banInfo));
                if (showMatchedValues) {
                    List<String> matchedValues = getMatchingAttributeValues(user, property, toProcess);
                    if (!matchedValues.isEmpty()) {
                        activeLines.add(String.format("\n      shared %s: %s", displayAttr, String.join(" | ", matchedValues)));
                    }
                }
                addPlayerDirectlyToTable(user);
                cumulativeAccounts.putIfAbsent(user.getId(), user);
            }
            if (!activeLines.isEmpty()) {
                if (smurfLookupSettings.onlyShowActive() && !headerEmitted) localLog.append(headerLine);
                activeLines.forEach(localLog::append);
            }
        }

        if (localLog.length() > 0) updateSmurfVillageLogTextArea(localLog.toString());
    }

    private void processSingleValue(String value, String property, String displayAttr,
                                     Map<String, PlayerFX> cumulativeAccounts, PlayerFX currentPlayer,
                                     List<Map<String, Object>> excludedItems) {
        if (cancelRequestedByUser) return;

        Platform.runLater(() -> statusTextFieldProcessingItem.setText(displayAttr + ": [" + value + "]"));

        if (!waitUntilLookupMayContinue(false)) {
            return;
        }

        List<PlayerFX> foundUsers;
        try {
            foundUsers = userService.findUsersForSmurfLookup(property, List.of(value),
                    smurfLookupSettings.promptOnThreshold() ? thresholdProbeLimit(currentPlayer != null) : Integer.MAX_VALUE);
        } catch (HttpClientErrorException e) {
            updateSmurfVillageLogTextArea(String.format(
                    "\n[error] fetching users for [%s] = [%s]: %s\n", displayAttr, value, e.getMessage()));
            return;
        } catch (RuntimeException e) {
            if (isUserCancellation(e)) return;
            throw e;
        }

        List<PlayerFX> otherAccounts = findOtherAccounts(foundUsers, currentPlayer);

        if (smurfLookupSettings.promptOnThreshold() && otherAccounts.size() > smurfLookupSettings.threshold()) {
            if (isAutoContinueThreshold(property, value)) {
                otherAccounts = findOtherAccounts(
                        userService.findUsersForSmurfLookup(property, value, Integer.MAX_VALUE, smurfLookupWorkerCount, ignored -> {}),
                        currentPlayer);
            } else {
                ThresholdDecision decision = resolveThresholdDecision(value, property, displayAttr, otherAccounts, currentPlayer);
                switch (decision) {
                    case CANCEL -> {
                        cancelRequestedByUser = true;
                        return;
                    }
                    case EXCLUDE -> {
                        Map<String, Object> newExcluded = new LinkedHashMap<>();
                        newExcluded.put(property, value);
                        newExcluded.put("AddedOn", LocalDateTime.now().toString());
                        newExcluded.put(
                                "comment",
                                String.format(
                                        "Excluded by user prompt: more than %d related accounts found for [%s = %s]",
                                        smurfLookupSettings.threshold(),
                                        property,
                                        value));
                        excludedItems.add(newExcluded);
                        excludedHardwareItemsController.saveExcludedItem(newExcluded);
                        updateSmurfVillageLogTextArea(String.format(
                                "\n[excluded] [%s] = [%s] (added to exclusion list)", displayAttr, value));
                        return;
                    }
                    case CONTINUE -> otherAccounts = findOtherAccounts(
                            userService.findUsersForSmurfLookup(property, value, Integer.MAX_VALUE, smurfLookupWorkerCount, ignored -> {}),
                            currentPlayer);
                    case CONTINUE_ALWAYS -> {
                        saveAutoContinueThresholdValue(property, value);
                        otherAccounts = findOtherAccounts(
                                userService.findUsersForSmurfLookup(property, value, Integer.MAX_VALUE, smurfLookupWorkerCount, ignored -> {}),
                                currentPlayer);
                    }
                }
            }
        }

        String headerLine = String.format("\n[%s]  %s", displayAttr, value);
        StringBuilder localLog = new StringBuilder();
        boolean headerEmitted = false;

        if (!smurfLookupSettings.onlyShowActive()) {
            localLog.append(headerLine);
            headerEmitted = true;
        }

        if (otherAccounts.isEmpty()) {
            if (!smurfLookupSettings.onlyShowActive()) localLog.append("\n(no matches)");
        } else {
            if (currentPlayer != null) addPlayerDirectlyToTable(currentPlayer);
            List<String> activeLines = new ArrayList<>();
            for (PlayerFX user : otherAccounts) {
                BanInfoFX ban = user.getBans().stream()
                        .filter(b -> b.getBanStatus() == BanStatus.BANNED)
                        .findFirst().orElse(null);
                if (smurfLookupSettings.onlyShowActive() && ban != null) continue;
                String banInfo;
                String prefix;
                if (ban == null) {
                    banInfo = "ACTIVE"; prefix = "+";
                } else if (ban.getExpiresAt() == null) {
                    banInfo = "PERM-BANNED"; prefix = "-";
                } else {
                    banInfo = "TEMP-BANNED until " + ban.getExpiresAt()
                            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
                    prefix = "~";
                }
                activeLines.add(String.format("\n    %s  %s  id: %s   %s",
                        prefix, user.getLogin(), user.getId(), banInfo));
                addPlayerDirectlyToTable(user);
                cumulativeAccounts.putIfAbsent(user.getId(), user);
            }
            if (!activeLines.isEmpty()) {
                if (smurfLookupSettings.onlyShowActive() && !headerEmitted) localLog.append(headerLine);
                activeLines.forEach(localLog::append);
            }
        }

        if (localLog.length() > 0) updateSmurfVillageLogTextArea(localLog.toString());
    }

    private int thresholdProbeLimit(boolean probeIncludesCurrentPlayer) {
        if (smurfLookupSettings.threshold() >= Integer.MAX_VALUE - 1) {
            return Integer.MAX_VALUE;
        }
        // findOtherAccounts() strips the current player out of the probe results before comparing against
        // the threshold, so the raw fetch needs one extra slot to avoid the current player's own match
        // silently swallowing a truncated "other account" and hiding a real threshold breach.
        int limit = smurfLookupSettings.threshold() + 1;
        return Math.max(1, probeIncludesCurrentPlayer ? limit + 1 : limit);
    }

    private List<PlayerFX> findOtherAccounts(List<PlayerFX> users, PlayerFX currentPlayer) {
        String currentPlayerId = currentPlayer != null ? currentPlayer.getId() : null;

        Map<String, PlayerFX> deduplicated = new LinkedHashMap<>();
        for (PlayerFX p : users) {
            if (p.getId() != null) deduplicated.putIfAbsent(p.getId(), p);
        }

        return deduplicated.values().stream()
                .filter(p -> !p.getId().equals(currentPlayerId))
                .toList();
    }

    private boolean waitUntilLookupMayContinue(boolean logManualPause) {
        try {
            synchronized (pauseLock) {
                while (isPaused) {
                    if (logManualPause) {
                        updateSmurfVillageLogTextArea("\n[paused] Waiting for resume.\n");
                    }
                    pauseLock.wait();
                }
            }

            synchronized (thresholdPromptLock) {
                while (thresholdPromptOpen) {
                    thresholdPromptLock.wait();
                }
            }

            return !cancelRequestedByUser;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private ThresholdDecision resolveThresholdDecision(String value, String property, String displayAttr,
                                                       List<PlayerFX> otherAccounts, PlayerFX currentPlayer) {
        try {
            synchronized (thresholdPromptLock) {
                while (thresholdPromptOpen) {
                    thresholdPromptLock.wait();
                }
                thresholdPromptOpen = true;
            }

            boolean decided = false;
            while (!decided && !cancelRequestedByUser) {
                CountDownLatch latch = new CountDownLatch(1);
                AtomicReference<ThresholdDecision> choice = new AtomicReference<>(ThresholdDecision.CONTINUE);
                AtomicReference<Boolean> showAccounts = new AtomicReference<>(false);

                Platform.runLater(() -> {
                    Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
                    alert.setTitle("Threshold Exceeded");
                    alert.setHeaderText(String.format("[%s] = [%s]%nReturned more than %d results",
                            displayAttr, value, smurfLookupSettings.threshold()));
                    alert.setContentText("How do you want to handle this value?");

                    ButtonType addToExclude = new ButtonType("Add to exclusion list and skip");
                    ButtonType continueBtn = new ButtonType("Continue");
                    ButtonType continueAlwaysBtn = new ButtonType("Continue & Don't Ask Again");
                    ButtonType showAccountsButton = new ButtonType("Show Related Accounts");
                    ButtonType cancelProcess = new ButtonType("Cancel Process", ButtonBar.ButtonData.CANCEL_CLOSE);

                    alert.getButtonTypes().setAll(addToExclude, continueBtn, continueAlwaysBtn, showAccountsButton, cancelProcess);
                    Optional<ButtonType> result = alert.showAndWait();

                    if (result.isPresent()) {
                        if (result.get() == addToExclude) {
                            choice.set(ThresholdDecision.EXCLUDE);
                        } else if (result.get() == continueBtn) {
                            choice.set(ThresholdDecision.CONTINUE);
                        } else if (result.get() == continueAlwaysBtn) {
                            choice.set(ThresholdDecision.CONTINUE_ALWAYS);
                        } else if (result.get() == showAccountsButton) {
                            showAccounts.set(true);
                        } else {
                            choice.set(ThresholdDecision.CANCEL);
                        }
                    }
                    latch.countDown();
                });

                latch.await();

                if (showAccounts.get()) {
                    CountDownLatch showLatch = new CountDownLatch(1);
                    AtomicInteger fetchedAccountCount = new AtomicInteger(otherAccounts.size());
                    Platform.runLater(() -> showUserDetailsWindow(
                            () -> findOtherAccounts(
                                    userService.findUsersByAttribute(
                                            property,
                                            value,
                                            Integer.MAX_VALUE,
                                            smurfLookupWorkerCount,
                                            fetchedAccountCount::set),
                                    currentPlayer),
                            displayAttr,
                            value,
                            fetchedAccountCount,
                            showLatch));
                    showLatch.await();
                    continue;
                }

                return choice.get();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ThresholdDecision.CANCEL;
        } finally {
            synchronized (thresholdPromptLock) {
                thresholdPromptOpen = false;
                thresholdPromptLock.notifyAll();
            }
        }

        return ThresholdDecision.CANCEL;
    }

    private enum ThresholdDecision {
        CONTINUE,
        CONTINUE_ALWAYS,
        EXCLUDE,
        CANCEL
    }

    private static String autoContinueThresholdKey(String property, String value) {
        return property + " " + value;
    }

    private boolean isAutoContinueThreshold(String property, String value) {
        return autoContinueThresholdKeys.contains(autoContinueThresholdKey(property, value));
    }

    private void loadAutoContinueThresholdValues() {
        try {
            if (AUTO_CONTINUE_THRESHOLD_FILE.exists() && AUTO_CONTINUE_THRESHOLD_FILE.length() > 0) {
                TypeReference<List<Map<String, String>>> typeRef = new TypeReference<>() {};
                List<Map<String, String>> entries =
                        AUTO_CONTINUE_OBJECT_MAPPER.readValue(AUTO_CONTINUE_THRESHOLD_FILE, typeRef);
                entries.forEach(entry ->
                        autoContinueThresholdKeys.add(autoContinueThresholdKey(entry.get("property"), entry.get("value"))));
            }
        } catch (IOException e) {
            log.error("Failed to load auto-continue threshold values", e);
        }
    }

    private void saveAutoContinueThresholdValue(String property, String value) {
        if (!autoContinueThresholdKeys.add(autoContinueThresholdKey(property, value))) {
            return;
        }
        CompletableFuture.runAsync(() -> {
            synchronized (AUTO_CONTINUE_THRESHOLD_FILE) {
                try {
                    List<Map<String, String>> entries = new ArrayList<>();
                    for (String key : autoContinueThresholdKeys) {
                        int separatorIndex = key.indexOf(' ');
                        Map<String, String> entry = new LinkedHashMap<>();
                        entry.put("property", key.substring(0, separatorIndex));
                        entry.put("value", key.substring(separatorIndex + 1));
                        entries.add(entry);
                    }
                    AUTO_CONTINUE_THRESHOLD_FILE.getParentFile().mkdirs();
                    AUTO_CONTINUE_OBJECT_MAPPER.writeValue(AUTO_CONTINUE_THRESHOLD_FILE, entries);
                } catch (IOException e) {
                    log.error("Failed to save auto-continue threshold values", e);
                }
            }
        });
    }

    private String formatLookupHeader(String displayAttr, Collection<String> values) {
        List<String> orderedValues = new ArrayList<>(values);
        if (orderedValues.size() <= 3) {
            return String.format("\n[%s]  %s", displayAttr, String.join("|", orderedValues));
        }

        return String.format("\n[%s]  %d values queried", displayAttr, orderedValues.size());
    }

    private List<String> getMatchingAttributeValues(PlayerFX player, String property, Collection<String> queriedValues) {
        Set<String> playerValues = getPlayerAttributeValues(player, property);
        if (playerValues.isEmpty()) {
            return List.of();
        }

        return queriedValues.stream()
                .filter(playerValues::contains)
                .distinct()
                .toList();
    }

    private Set<String> getPlayerAttributeValues(PlayerFX player, String property) {
        if (player == null || property == null || property.isBlank()) {
            return Set.of();
        }

        Set<String> values = new LinkedHashSet<>();
        if ("recentIpAddress".equals(property)) {
            addIfNotBlank(values, player.getRecentIpAddress());
            return values;
        }

        for (UniqueIdAssignmentFx assignment : player.getUniqueIdAssignments()) {
            UniqueIdFx uniqueId = assignment.getUniqueId();
            if (uniqueId == null) {
                continue;
            }

            switch (property) {
                case "uniqueIdAssignments.uniqueId.uuid" -> addIfNotBlank(values, uniqueId.getUuid());
                case "uniqueIdAssignments.uniqueId.hash" -> addIfNotBlank(values, uniqueId.getHash());
                case "uniqueIdAssignments.uniqueId.memorySerialNumber" -> addIfNotBlank(values, uniqueId.getMemorySerialNumber());
                case "uniqueIdAssignments.uniqueId.volumeSerialNumber" -> addIfNotBlank(values, uniqueId.getVolumeSerialNumber());
                case "uniqueIdAssignments.uniqueId.serialNumber" -> addIfNotBlank(values, uniqueId.getSerialNumber());
                case "uniqueIdAssignments.uniqueId.deviceId" -> addIfNotBlank(values, uniqueId.getDeviceId());
                case "uniqueIdAssignments.uniqueId.name" -> addIfNotBlank(values, uniqueId.getName());
                case "uniqueIdAssignments.uniqueId.processorId" -> addIfNotBlank(values, uniqueId.getProcessorId());
                case "uniqueIdAssignments.uniqueId.manufacturer" -> addIfNotBlank(values, uniqueId.getManufacturer());
                case "uniqueIdAssignments.uniqueId.SMBIOSBIOSVersion" -> addIfNotBlank(values, uniqueId.getSMBIOSBIOSVersion());
                default -> {
                    return Set.of();
                }
            }
        }

        return values;
    }

    private void showUserDetailsWindow(List<PlayerFX> users) {
        showUserDetailsWindowContent(users, null);
    }

    private void showUserDetailsWindow(Supplier<List<PlayerFX>> usersLoader, String displayAttr, String value,
                                       AtomicInteger fetchedAccountCount, CountDownLatch closedLatch) {
        Stage detailsStage = new Stage();
        detailsStage.setTitle("Related Accounts");

        ProgressIndicator progressIndicator = new ProgressIndicator();
        progressIndicator.setMaxSize(48, 48);
        Label loadingLabel = new Label("Fetching related accounts...");
        loadingLabel.setStyle("-fx-font-weight: bold;");
        Label detailsLabel = new Label(String.format("Checking all accounts for [%s] = [%s].", displayAttr, value));
        detailsLabel.setWrapText(true);
        Label progressLabel = new Label(String.format(
                "Still checking. The API has fetched at least %d matching accounts.",
                fetchedAccountCount.get()));
        progressLabel.setWrapText(true);
        Label returnLabel = new Label("Stopping returns to the threshold prompt.");
        returnLabel.setWrapText(true);
        Button stopButton = new Button("Stop and go back");

        VBox loadingLayout = new VBox(12, progressIndicator, loadingLabel, detailsLabel, progressLabel, returnLabel, stopButton);
        loadingLayout.setAlignment(Pos.CENTER);
        loadingLayout.setPadding(new Insets(20));

        Scene scene = new Scene(loadingLayout, 700, 400);
        detailsStage.setScene(scene);
        detailsStage.initModality(Modality.APPLICATION_MODAL);
        AtomicReference<Thread> loaderThread = new AtomicReference<>();
        long loadTaskStartTime = System.currentTimeMillis();
        Timeline progressTicker = new Timeline(
                new KeyFrame(javafx.util.Duration.seconds(1), event -> {
                    long elapsedSeconds = Math.max(1, loadTaskElapsedSeconds(loadTaskStartTime));
                    progressLabel.setText(String.format(
                            "Still checking. The API has fetched at least %d matching accounts. Elapsed: %ds.",
                            fetchedAccountCount.get(),
                            elapsedSeconds));
                })
        );
        progressTicker.setCycleCount(Animation.INDEFINITE);

        Task<List<PlayerFX>> loadTask = new Task<>() {
            @Override
            protected List<PlayerFX> call() {
                return usersLoader.get();
            }
        };

        stopButton.setOnAction(event -> {
            loadTask.cancel(true);
            Thread thread = loaderThread.get();
            if (thread != null) {
                thread.interrupt();
            }
            detailsStage.close();
        });

        loadTask.setOnSucceeded(event -> {
            progressTicker.stop();
            showUserDetailsWindowContent(loadTask.getValue(), detailsStage);
        });
        loadTask.setOnFailed(event -> {
            progressTicker.stop();
            Throwable failure = loadTask.getException();
            log.warn("Failed to fetch related accounts", failure);
            Label errorLabel = new Label("Failed to fetch related accounts.");
            errorLabel.setStyle("-fx-font-weight: bold;");
            Label errorDetailsLabel = new Label(failure == null ? "Unknown error" : failure.getMessage());
            errorDetailsLabel.setWrapText(true);
            Button closeButton = new Button("Close");
            closeButton.setOnAction(e -> detailsStage.close());
            VBox errorLayout = new VBox(10, errorLabel, errorDetailsLabel, closeButton);
            errorLayout.setAlignment(Pos.CENTER);
            errorLayout.setPadding(new Insets(20));
            detailsStage.getScene().setRoot(errorLayout);
        });
        loadTask.setOnCancelled(event -> progressTicker.stop());

        detailsStage.setOnHidden(event -> {
            if (loadTask.isRunning()) {
                loadTask.cancel(true);
                Thread activeLoaderThread = loaderThread.get();
                if (activeLoaderThread != null) {
                    activeLoaderThread.interrupt();
                }
            }
            progressTicker.stop();
            closedLatch.countDown();
        });
        Thread thread = new Thread(loadTask, "related-accounts-loader");
        thread.setDaemon(true);
        loaderThread.set(thread);
        thread.start();
        progressTicker.play();
        detailsStage.show();
    }

    private long loadTaskElapsedSeconds(long startTime) {
        return (System.currentTimeMillis() - startTime) / 1000;
    }

    @SuppressWarnings("unchecked")
    private void showUserDetailsWindowContent(List<PlayerFX> users, Stage existingStage) {
        Stage detailsStage = existingStage == null ? new Stage() : existingStage;
        detailsStage.setTitle("Related Accounts");

        TableView<PlayerFX> table = new TableView<>();

        TableColumn<PlayerFX, String> nameCol = new TableColumn<>("Username");
        nameCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getRepresentation()));

        TableColumn<PlayerFX, String> idCol = new TableColumn<>("ID");
        idCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getId()));

        TableColumn<PlayerFX, String> banStatusCol = new TableColumn<>("Ban Status");
        banStatusCol.setCellValueFactory(data -> {
            BanInfoFX ban = data.getValue().getBans().stream()
                    .filter(b -> b.getBanStatus() == BanStatus.BANNED)
                    .findFirst()
                    .orElse(null);

            String status;
            if (ban == null) {
                status = "Active";
            } else if (ban.getExpiresAt() == null) {
                status = "Permanent";
            } else {
                status = "Temporary (" + ban.getExpiresAt()
                        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) + ")";
            }
            return new SimpleStringProperty(status);
        });

        TableColumn<PlayerFX, String> lastLoginCol = new TableColumn<>("Last Login");
        lastLoginCol.setCellValueFactory(data -> {
            if (data.getValue().getLastLogin() != null) {
                return new SimpleStringProperty(
                        data.getValue().getLastLogin()
                                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                );
            } else {
                return new SimpleStringProperty("Unknown");
            }
        });

        table.getColumns().addAll(nameCol, idCol, banStatusCol, lastLoginCol);
        table.setItems(FXCollections.observableArrayList(users));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        Label label = new Label(String.format("Found %d related accounts:", users.size()));
        label.setStyle("-fx-font-weight: bold; -fx-padding: 5 0 5 0;");

        Button closeButton = new Button("Close");
        closeButton.setOnAction(e -> detailsStage.close());

        HBox buttonBox = new HBox(closeButton);
        buttonBox.setAlignment(Pos.CENTER_RIGHT);
        buttonBox.setPadding(new Insets(10, 0, 0, 0));

        VBox layout = new VBox(10, label, table, buttonBox);
        layout.setPadding(new Insets(10));

        if (detailsStage.getScene() == null) {
            Scene scene = new Scene(layout, 700, 400);
            detailsStage.setScene(scene);
            detailsStage.initModality(Modality.APPLICATION_MODAL);
            detailsStage.showAndWait();
        } else {
            detailsStage.getScene().setRoot(layout);
        }
    }

    /** Ids of user-table rows added by Smurf Village with the lean lookup data; loaded in full on selection. */
    private final Set<String> leanPlayerIds = ConcurrentHashMap.newKeySet();
    private Set<String> alreadyCheckedUsers = ConcurrentHashMap.newKeySet();
    private Set<String> alreadyCheckedUuids = ConcurrentHashMap.newKeySet();
    private Set<String> alreadyCheckedHashes = ConcurrentHashMap.newKeySet();
    private Set<String> alreadyCheckedIps = ConcurrentHashMap.newKeySet();
    private Set<String> alreadyCheckedMemorySerialNumbers = ConcurrentHashMap.newKeySet();
    private Set<String> alreadyCheckedVolumeSerialNumbers = ConcurrentHashMap.newKeySet();
    private Set<String> alreadyCheckedSerialNumbers = ConcurrentHashMap.newKeySet();
    private Set<String> alreadyCheckedProcessorIds = ConcurrentHashMap.newKeySet();
    private Set<String> alreadyCheckedCpuNames = ConcurrentHashMap.newKeySet();
    private Set<String> alreadyCheckedManufacturers = ConcurrentHashMap.newKeySet();

    void setStatusWorking() {
        statusLabelSmurfVillageLookup.setStyle("-fx-background-color: orange; -fx-text-fill: black; -fx-background-radius: 1;");
        statusLabelSmurfVillageLookup.setText("Processing");
    }

    private void setStatusDone() {
        statusLabelSmurfVillageLookup.setStyle("-fx-background-color: green; -fx-background-radius: 5;");
        statusLabelSmurfVillageLookup.setText("Complete  ");
        statusTextFieldProcessingPlayerID.setText("Status");
    }

    public void onSmurfVillageLookup(String playerID) {
        onSmurfVillageLookup(playerID, null);
    }

    /**
     * @param knownPlayer the account if the caller already holds it with its hardware ids, so it is not
     *                    fetched again; {@code null} to fetch it
     */
    private void onSmurfVillageLookup(String playerID, PlayerFX knownPlayer) {
        String lookupOutput = captureLookupOutput(() -> runSingleSmurfLookup(playerID, knownPlayer));
        if (!lookupOutput.isEmpty()) {
            updateSmurfVillageLogTextArea(lookupOutput);
        }
    }

    private void runSingleSmurfLookup(String playerID, PlayerFX knownPlayer) {
        if (cancelRequestedByUser) {
            updateSmurfVillageLogTextArea("\n[cancelled] Process canceled before starting lookup.\n");
            return;
        }

        String checkingHeader = String.format("\n== Checking PlayerID: %s ==", playerID);
        updateSmurfVillageLogTextArea(checkingHeader);
        Platform.runLater(() -> statusTextFieldProcessingPlayerID.setText(playerID));

        if (!alreadyCheckedUsers.add(playerID)) {
            if (!smurfLookupSettings.suppressCleanOutput()) {
                updateSmurfVillageLogTextArea("\n[skip] already checked account: " + playerID);
            }
            return;
        }

        // Retrieve property mappings
        String propertyId = searchUserPropertyMapping.get("User ID");
        String propertyUUID = searchUserPropertyMapping.get("UUID");
        String propertyHash = searchUserPropertyMapping.get("Hash");
        String propertyIP = searchUserPropertyMapping.get("IP Address");
        String propertyMemorySerialNumber = searchUserPropertyMapping.get("Memory Serial Number");
        String propertyVolumeSerialNumber = searchUserPropertyMapping.get("Volume Serial Number");
        String propertySerialNumber = searchUserPropertyMapping.get("Serial Number");
        String propertyProcessorId = searchUserPropertyMapping.get("Processor ID");
        String propertyCPUName = searchUserPropertyMapping.get("CPU Name");
        String propertyManufacturer = searchUserPropertyMapping.get("Manufacturer");

        // Fetch player data (unless the caller already has it) and extract hardware attributes
        List<PlayerFX> userFoundList;
        if (knownPlayer != null && playerID.equals(knownPlayer.getId())) {
            userFoundList = List.of(knownPlayer);
        } else {
            if (!waitUntilLookupMayContinue(false)) {
                return;
            }
            userFoundList = userService.findUsersForSmurfLookup(propertyId, List.of(playerID), Integer.MAX_VALUE);
        }
        PlayerFX currentPlayer = userFoundList.isEmpty() ? null : userFoundList.getFirst();

        // Load excluded items once for the entire attribute scan
        List<Map<String, Object>> excludedItems = loadExcludedItemsFromJson();

        Set<String> uuids = new HashSet<>();
        Set<String> hashes = new HashSet<>();
        Set<String> ips = new HashSet<>();
        Set<String> memorySerialNumbers = new HashSet<>();
        Set<String> volumeSerialNumbers = new HashSet<>();
        Set<String> serialNumbers = new HashSet<>();
        Set<String> processorIds = new HashSet<>();
        Set<String> cpuNames = new HashSet<>();
        Set<String> manufacturers = new HashSet<>();

        for (PlayerFX user : userFoundList) {
            if (smurfLookupSettings.includeIP()) addIfNotBlank(ips, user.getRecentIpAddress());
            for (var item : user.getUniqueIdAssignments()) {
                var uid = item.getUniqueId();
                if (uid == null) continue;
                if (smurfLookupSettings.includeCpuName())       addIfNotBlank(cpuNames, uid.getName());
                if (smurfLookupSettings.includeUUID())          addIfNotBlank(uuids, uid.getUuid());
                if (smurfLookupSettings.includeHash())          addIfNotBlank(hashes, uid.getHash());
                if (smurfLookupSettings.includeMemorySerial())  addIfNotBlank(memorySerialNumbers, uid.getMemorySerialNumber());
                if (smurfLookupSettings.includeVolumeSerial())  addIfNotBlank(volumeSerialNumbers, uid.getVolumeSerialNumber());
                if (smurfLookupSettings.includeSerial())        addIfNotBlank(serialNumbers, uid.getSerialNumber());
                if (smurfLookupSettings.includeProcessorId())   addIfNotBlank(processorIds, uid.getProcessorId());
                if (smurfLookupSettings.includeManufacturer())  addIfNotBlank(manufacturers, uid.getManufacturer());
            }
        }

        // Related accounts as returned by the attribute lookups; they already carry their hardware ids,
        // so the recursive check below does not fetch them again.
        Map<String, PlayerFX> accountsWithSharedAttributes = new LinkedHashMap<>();

        // Attribute metadata helper
        class AttributeSet {
            Set<String> set;
            String property;
            Set<String> alreadyCheckedSet;
            String type;

            AttributeSet(Set<String> set, String property, Set<String> alreadyCheckedSet, String type) {
                this.set = set;
                this.property = property;
                this.alreadyCheckedSet = alreadyCheckedSet;
                this.type = type;
            }
        }

        List<AttributeSet> attributeSets = List.of(
                new AttributeSet(uuids, propertyUUID, alreadyCheckedUuids, "uuid"),
                new AttributeSet(hashes, propertyHash, alreadyCheckedHashes, "hash"),
                new AttributeSet(ips, propertyIP, alreadyCheckedIps, "ip"),
                new AttributeSet(memorySerialNumbers, propertyMemorySerialNumber, alreadyCheckedMemorySerialNumbers, "memorySerialNumber"),
                new AttributeSet(volumeSerialNumbers, propertyVolumeSerialNumber, alreadyCheckedVolumeSerialNumbers, "volumeSerialNumber"),
                new AttributeSet(serialNumbers, propertySerialNumber, alreadyCheckedSerialNumbers, "serialNumber"),
                new AttributeSet(processorIds, propertyProcessorId, alreadyCheckedProcessorIds, "processorId"),
                new AttributeSet(cpuNames, propertyCPUName, alreadyCheckedCpuNames, "cpu"),
                new AttributeSet(manufacturers, propertyManufacturer, alreadyCheckedManufacturers, "manufacturer")
        );

        Map<String, Set<String>> valuesByProperty = new LinkedHashMap<>();
        Map<String, String> typeByProperty = new LinkedHashMap<>();
        for (AttributeSet attr : attributeSets) {
            Set<String> toProcess = filterLookupValues(attr.set, attr.property, attr.alreadyCheckedSet, attr.type, excludedItems);
            if (!toProcess.isEmpty()) {
                valuesByProperty.put(attr.property, toProcess);
                typeByProperty.put(attr.property, attr.type);
            }
        }

        if (cancelRequestedByUser) {
            updateSmurfVillageLogTextArea("\n[cancelled] Process canceled during attribute scanning.\n");
            return;
        }
        lookupAttributes(valuesByProperty, typeByProperty, accountsWithSharedAttributes, currentPlayer, excludedItems);

        if (cancelRequestedByUser) {
            updateSmurfVillageLogTextArea("\n[cancelled] Process canceled before recursion.\n");
            return;
        }

        if (!accountsWithSharedAttributes.isEmpty()) {
            updateSmurfVillageLogTextArea("\n" + playerID + " → related: " + new ArrayList<>(accountsWithSharedAttributes.keySet()) + "\n");
        } else if (!smurfLookupSettings.suppressCleanOutput()) {
            updateSmurfVillageLogTextArea("\n→ no related accounts\n");
        }

        if (smurfLookupSettings.catchFirstLayerOnly()) {
            log.trace("Smurf tracing is disabled.");
            return;
        }

        for (Map.Entry<String, PlayerFX> related : accountsWithSharedAttributes.entrySet()) {
            if (cancelRequestedByUser) {
                updateSmurfVillageLogTextArea("\n[cancelled] Process canceled during recursive lookup.\n");
                return;
            }
            runSingleSmurfLookup(related.getKey(), related.getValue());
        }
    }

    private static void addIfNotBlank(Set<String> set, String value) {
        if (value != null && !value.isBlank()) set.add(value);
    }

    private boolean isUserCancellation(Throwable throwable) {
        if (!cancelRequestedByUser && !Thread.currentThread().isInterrupted()) return false;
        for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
            if (cause instanceof InterruptedException) return true;
        }
        return Thread.currentThread().isInterrupted() || cancelRequestedByUser;
    }

    /** Adds a Smurf Village result to the user table; it carries only the lean lookup data until selected. */
    private void addPlayerDirectlyToTable(PlayerFX player) {
        if (player == null) return;
        Platform.runLater(() -> {
            if (users.stream().noneMatch(u -> u.getId().equals(player.getId()))) {
                leanPlayerIds.add(player.getId());
                users.add(player);
            }
        });
    }

    /**
     * Replaces a lean Smurf Village row with the fully loaded account (name history, avatars, ban authors) and
     * selects it again, so the detail tabs show the same data as for a normal search.
     */
    private void loadFullPlayerForSelection(PlayerFX leanPlayer) {
        String playerId = leanPlayer.getId();
        CompletableFuture.supplyAsync(() -> userService.findUsersByAttribute("id", playerId))
                .whenComplete((found, throwable) -> Platform.runLater(() -> {
                    if (throwable != null || found == null || found.isEmpty()) {
                        log.warn("Could not load full account {} for the user tab", playerId, throwable);
                        lastSelectedUserId = null;
                        onSelectedUser();
                        return;
                    }
                    int index = users.indexOf(leanPlayer);
                    if (index < 0) {
                        return;
                    }
                    boolean wasSelected = userSearchTableView.getSelectionModel().getSelectedItems().contains(leanPlayer);
                    PlayerFX fullPlayer = found.getFirst();
                    if (wasSelected) {
                        lastSelectedUserId = null;
                    }
                    users.set(index, fullPlayer);
                    if (wasSelected) {
                        if (!userSearchTableView.getSelectionModel().getSelectedItems().contains(fullPlayer)) {
                            userSearchTableView.getSelectionModel().select(fullPlayer);
                        }
                        onSelectedUser();
                    }
                }));
    }

    private SmurfLookupSettings readSmurfLookupSettingsFromUi() {
        return new SmurfLookupSettings(
                includeUUIDCheckBox.isSelected(),
                includeUIDHashCheckBox.isSelected(),
                includeIPCheckBox.isSelected(),
                includeMemorySerialNumberCheckBox.isSelected(),
                includeVolumeSerialNumberCheckBox.isSelected(),
                includeSerialNumberCheckBox.isSelected(),
                includeProcessorIdCheckBox.isSelected(),
                includeProcessorNameCheckBox.isSelected(),
                includeManufacturerCheckBox.isSelected(),
                SmurfLookupSettings.parseThreshold(maxMatchesBeforePromptSmurfVillageLookupTextField.getText()),
                promptUserOnThresholdExceededSmurfVillageLookupCheckBox.isSelected(),
                onlyShowActiveAccountsCheckBox.isSelected(),
                suppressNoRelatedAccountsCheckBox.isSelected(),
                suppressExcludedItemsCheckBox.isSelected(),
                catchFirstLayerSmurfsOnlyCheckBox.isSelected());
    }

    private void captureSmurfCheckSettings(boolean forceEnableAllSettings) {
        SmurfLookupSettings settings = readSmurfLookupSettingsFromUi();
        smurfLookupSettings = forceEnableAllSettings ? settings.withAllLookupIdentifiersEnabled() : settings;
        smurfLookupWorkerCount = readBulkSmurfLookupParallelism();
    }

    private void resetPreviousStateSmurfVillageLookup() {
        alreadyCheckedUsers.clear();
        alreadyCheckedUuids.clear();
        alreadyCheckedHashes.clear();
        alreadyCheckedIps.clear();
        alreadyCheckedMemorySerialNumbers.clear();
        alreadyCheckedVolumeSerialNumbers.clear();
        alreadyCheckedSerialNumbers.clear();
        alreadyCheckedProcessorIds.clear();
        alreadyCheckedCpuNames.clear();
        alreadyCheckedManufacturers.clear();
        statusTextFieldProcessingPlayerID.setText("Status");
        statusTextFieldProcessingItem.setText("Detailed Status Information");
        logOutput.setLength(0);
        isPaused = false;
    }

    public void onLookupSmurfVillage() {
        startSmurfVillageLookup(false);
    }

    public void onLookupSmurfVillageAllEnabled() {
        startSmurfVillageLookup(true);
    }

    public void selectUserSettingsTab() {
        if (userSettingsTab != null && userSettingsTab.getTabPane() != null) {
            userSettingsTab.getTabPane().getSelectionModel().select(userSettingsTab);
        }
    }

    private void startSmurfVillageLookup(boolean forceEnableAllSettings) {
        captureSmurfCheckSettings(forceEnableAllSettings);
        clearUserSearchResults();

        setStatusWorking();

        Task<Void> task = new Task<>() {
            @Override
            protected Void call() {
                isStopped = false;
                smurfOutputTextArea.setText("");
                logOutput.setLength(0);
                cancelRequestedByUser = false;
                String lookupInput = smurfVillageLookupTextField.getText().trim();

                try {
                    String searchParameter;

                    // Check if the input is numeric
                    if (lookupInput.matches("\\d+")) {
                        searchParameter = "id";
                    } else {
                        searchParameter = determineSearchParameter(lookupInput);
                    }

                    if (searchParameter == null) {
                        Platform.runLater(() ->
                                smurfOutputTextArea.appendText("Cannot determine search parameter for input: " + lookupInput + "\n")
                        );
                        return null;
                    }

                    String userID;

                    if (searchParameter.equals("id")) {
                        // numeric input, treat id as userID
                        userID = lookupInput;
                    } else {
                        // search by name or another attribute
                        List<PlayerFX> results = userService.findUsersByAttribute(searchParameter, lookupInput);

                        if (results.isEmpty()) {
                            Platform.runLater(() ->
                                    smurfOutputTextArea.appendText("Player not found: " + lookupInput + "\n")
                            );
                            return null;
                        }

                        // extract the ID from the first matching player
                        userID = String.valueOf(results.getFirst().getId());
                    }

                    startTaskTimer();
                    onSmurfVillageLookup(userID);

                } catch (Exception e) {
                    if (isUserCancellation(e)) return null;
                    Platform.runLater(() ->
                            smurfOutputTextArea.appendText("Error: " + e.getMessage() + "\n")
                    );
                }

                return null;
            }

            @Override
            protected void succeeded() {
                Platform.runLater(() -> {
                    setStatusDone();
                    resetPreviousStateSmurfVillageLookup();

                    LocalDateTime now = LocalDateTime.now();
                    DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
                    String formattedDateTime = now.format(formatter);

                    Duration duration = Duration.between(taskStartTime, Instant.now());
                    long minutes = duration.toMinutes();
                    long seconds = duration.minusMinutes(minutes).getSeconds();

                    smurfOutputTextArea.appendText(
                            "\n\nTask Done at " + formattedDateTime + " (Duration: " + minutes + "m " + seconds + "s)"
                    );
                });
            }

            @Override
            protected void failed() {
                Platform.runLater(() -> log.debug("Task failed"));
            }
        };

        new Thread(task).start();
    }

    private Instant taskStartTime;

    private void startTaskTimer() {
        taskStartTime = Instant.now();
    }

    public void updateSmurfVillageLogTextArea(String... texts) {
        StringBuilder bufferedOutput = bulkLookupLogBuffer.get();
        if (bufferedOutput != null) {
            if (texts != null) {
                for (String text : texts) {
                    if (text != null) {
                        bufferedOutput.append(text);
                    }
                }
            }
            return;
        }

        Platform.runLater(() -> {
            try {
                if (texts != null) {
                    for (String text : texts) {
                        if (text != null) {
                            smurfOutputTextArea.appendText(text);
                        }
                    }
                }
            } catch (IndexOutOfBoundsException e) {
                log.error("IndexOutOfBoundsException in updateSmurfVillageLogTextArea: {}", e.getMessage(), e);
            } catch (RuntimeException e) {
                log.error("RuntimeException in updateSmurfVillageLogTextArea: {}", e.getMessage(), e);
            }
        });
    }

    private String drainBulkLookupLogBuffer() {
        StringBuilder bufferedOutput = bulkLookupLogBuffer.get();
        bulkLookupLogBuffer.remove();
        if (bufferedOutput == null || bufferedOutput.isEmpty()) {
            return "";
        }

        return bufferedOutput.toString();
    }

    @FXML
    private void copyAccountsReferenceTextAndImage() {
        String referenceBody = extractForumReferenceBody();
        int rowCount = userSearchTableView.getItems().size();
        if (referenceBody == null || rowCount == 0) {
            return;
        }

        ClipboardContent content = new ClipboardContent();
        content.putImage(snapshotFullUserSearchTable(rowCount));
        content.putString("\n\n```\n" + referenceBody + "\n```");
        Clipboard.getSystemClipboard().setContent(content);
    }

    private String extractForumReferenceBody() {
        String output = smurfOutputTextArea.getText();
        if (output == null || output.isBlank()) {
            return null;
        }
        String strippedOutput = output.strip();
        if (strippedOutput.startsWith("Accounts Reference:")) {
            strippedOutput = strippedOutput.substring("Accounts Reference:".length()).strip();
        }
        return strippedOutput;
    }

    // Upper bound on how many times we'll grow the table while trying to realize every
    // row - each attempt at least doubles the previous guess, so this covers many orders
    // of magnitude of under-estimation without risking an infinite loop.
    private static final int MAX_SNAPSHOT_SIZE_PASSES = 8;

    private WritableImage snapshotFullUserSearchTable(int rowCount) {
        double originalMinWidth = userSearchTableView.getMinWidth();
        double originalPrefWidth = userSearchTableView.getPrefWidth();
        double originalMaxWidth = userSearchTableView.getMaxWidth();
        double originalMinHeight = userSearchTableView.getMinHeight();
        double originalPrefHeight = userSearchTableView.getPrefHeight();
        double originalMaxHeight = userSearchTableView.getMaxHeight();
        double originalWidth = userSearchTableView.getWidth();
        double originalHeight = userSearchTableView.getHeight();
        boolean originalManaged = userSearchTableView.isManaged();

        double fullWidth = estimateFullUserSearchTableWidth();

        try {
            userSearchTableView.setManaged(false);
            double contentHeight = growUserSearchTableUntilAllRowsRealized(rowCount, fullWidth);

            WritableImage snapshot = userSearchTableView.snapshot(null, null);
            int croppedWidth = Math.max(1, Math.min((int) Math.ceil(fullWidth), (int) snapshot.getWidth()));
            int croppedHeight = Math.max(1, Math.min((int) Math.ceil(contentHeight), (int) snapshot.getHeight()));
            return new WritableImage(snapshot.getPixelReader(), 0, 0, croppedWidth, croppedHeight);
        } finally {
            userSearchTableView.setMinWidth(originalMinWidth);
            userSearchTableView.setPrefWidth(originalPrefWidth);
            userSearchTableView.setMaxWidth(originalMaxWidth);
            userSearchTableView.setMinHeight(originalMinHeight);
            userSearchTableView.setPrefHeight(originalPrefHeight);
            userSearchTableView.setMaxHeight(originalMaxHeight);
            userSearchTableView.setManaged(originalManaged);
            userSearchTableView.resize(originalWidth, originalHeight);
            stabilizeUserSearchTableLayout();
        }
    }

    /**
     * Row heights vary a lot (each row can expand to show multiple unique-ID
     * assignments), so a single heuristic guess at the table's full height can come up
     * short. A short guess doesn't just misjudge the crop - the virtual flow simply
     * never realizes rows beyond the guessed viewport, so they're silently missing from
     * the screenshot entirely. Instead, keep growing the table and re-checking which
     * rows actually got realized until all of them have, then return the exact content
     * height measured from their real bounds.
     */
    private double growUserSearchTableUntilAllRowsRealized(int rowCount, double fullWidth) {
        double heightGuess = estimateFullUserSearchTableHeight();
        for (int attempt = 0; attempt < MAX_SNAPSHOT_SIZE_PASSES; attempt++) {
            resizeUserSearchTableForSnapshot(fullWidth, heightGuess);
            stabilizeUserSearchTableLayout();

            Map<Integer, Double> rowHeightsByIndex = collectRealizedUserSearchTableRowHeights(rowCount);
            if (rowHeightsByIndex.size() >= rowCount) {
                double rowsHeight = rowHeightsByIndex.values().stream().mapToDouble(Double::doubleValue).sum();
                return Math.ceil(measureUserSearchTableHeaderHeight() + rowsHeight + 2);
            }
            heightGuess = heightGuess * 1.75 + 500;
        }

        log.warn("Could not realize all {} rows of the user search table for the reference screenshot after {} attempts; the image may be incomplete.",
                rowCount, MAX_SNAPSHOT_SIZE_PASSES);
        return heightGuess;
    }

    private void stabilizeUserSearchTableLayout() {
        // A single applyCss()/layout() pass isn't enough for every virtualized row to
        // finish relaying out its cells to the new column widths after a big resize -
        // trailing rows can still show stale, narrower cell content. Run a couple of
        // extra passes so all rows converge before the snapshot is taken.
        for (int i = 0; i < 3; i++) {
            userSearchTableView.applyCss();
            userSearchTableView.layout();
        }
    }

    private double estimateFullUserSearchTableWidth() {
        double columnsWidth = userSearchTableView.getColumns().stream()
                .filter(TableColumnBase::isVisible)
                .mapToDouble(TableColumnBase::getWidth)
                .sum();
        return Math.max(userSearchTableView.getWidth(), columnsWidth + 2);
    }

    private double estimateFullUserSearchTableHeight() {
        double estimatedRowsHeight = userSearchTableView.getItems().stream()
                .mapToDouble(user -> Math.max(64, 16 + 22 * Math.max(1, user.getUniqueIdAssignments().size())))
                .sum();
        return 64 + estimatedRowsHeight;
    }

    private void resizeUserSearchTableForSnapshot(double width, double height) {
        userSearchTableView.setMinWidth(width);
        userSearchTableView.setPrefWidth(width);
        userSearchTableView.setMaxWidth(width);
        userSearchTableView.setMinHeight(height);
        userSearchTableView.setPrefHeight(height);
        userSearchTableView.setMaxHeight(height);
        userSearchTableView.resize(width, height);
    }

    private double measureUserSearchTableHeaderHeight() {
        return Optional.ofNullable(userSearchTableView.lookup(".column-header-background"))
                .map(node -> node.getBoundsInParent().getHeight())
                .orElse(28.0);
    }

    private Map<Integer, Double> collectRealizedUserSearchTableRowHeights(int rowCount) {
        return userSearchTableView.lookupAll(".table-row-cell").stream()
                .filter(TableRow.class::isInstance)
                .map(TableRow.class::cast)
                .filter(row -> !row.isEmpty() && row.getIndex() >= 0 && row.getIndex() < rowCount)
                .collect(Collectors.toMap(TableRow::getIndex, row -> row.getBoundsInParent().getHeight(), Math::max));
    }

    private Timeline loadingAnimation;
    private String currentLoginText = "";

    public void checkRecentAccountsForSmurfs() {
        smurfOutputTextArea.setText("");
        int daysBack;
        try {
            daysBack = Integer.parseInt(daysToCheckRecentAccountsTextField.getText().trim());
        } catch (NumberFormatException e) {
            statusTextRecentAccountsForSmurfs.setText("Invalid number format for days.");
            return;
        }

        captureSmurfCheckSettings(false);
        smurfLookupSettings = smurfLookupSettings.withSuppressCleanOutput(true);
        clearUserSearchResults();
        resetPreviousStateSmurfVillageLookup();
        smurfOutputTextArea.setText("");
        stopLoadingAnimation();
        setStatusWorking();
        startLoadingAnimation();
        checkRecentAccountsForSmurfsButton.setDisable(true);

        final int finalDaysBack = daysBack;
        Task<Void> task = new Task<>() {
            private int count = 0;

            @Override
            protected Void call() {
                cancelRequestedByUser = false;
                isStopped = false;

                List<PlayerFX> accounts = userService.findLatestRegistrations();

                if (accounts == null || accounts.isEmpty()) {
                    Platform.runLater(() -> statusTextRecentAccountsForSmurfs.setText("No accounts found."));
                    return null;
                }

                LocalDate cutoffDate = LocalDate.now().minusDays(finalDaysBack - 1);
                Instant cutoff = cutoffDate.atStartOfDay(ZoneId.systemDefault()).toInstant();
                log.debug("Cutoff date: {}", cutoff);

                for (PlayerFX account : accounts) {
                    if (isStopped) {
                        isStopped = false;
                        break;
                    }

                    // Honour pause between accounts so the UI responds instantly
                    synchronized (pauseLock) {
                        while (isPaused && !isStopped) {
                            try {
                                pauseLock.wait();
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                isStopped = true;
                            }
                        }
                    }
                    if (isStopped) {
                        isStopped = false;
                        break;
                    }

                    Instant lastLoginTime = null;
                    try {
                        if (account.getLastLogin() != null) {
                            lastLoginTime = account.getLastLogin().toInstant();
                        }
                    } catch (Exception e) {
                        log.warn("Invalid last login format for account: {}", account.getId(), e);
                    }

                    if (lastLoginTime == null || lastLoginTime.isBefore(cutoff)) {
                        continue;
                    }

                    onSmurfVillageLookup(account.getId(), account);
                    count++;

                    final int currentCount = count;
                    final String formattedDate = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                            .withZone(ZoneId.systemDefault())
                            .format(lastLoginTime);

                    Platform.runLater(() -> {
                        statusTextRecentAccountsForSmurfs.setText("Checked: " + currentCount);
                        currentLoginText = "Last login: " + formattedDate;
                    });
                }

                return null;
            }

            @Override
            protected void failed() {
                super.failed();
                stopLoadingAnimation();
                Platform.runLater(() -> checkRecentAccountsForSmurfsButton.setDisable(false));
                log.error("Task failed", getException());
            }

            @Override
            protected void succeeded() {
                super.succeeded();
                stopLoadingAnimation();
                Platform.runLater(() -> {
                    setStatusDone();
                    statusTextRecentAccountsForSmurfs.setText("Completed: " + count + " accounts.");
                    checkRecentAccountsForSmurfsButton.setDisable(false);
                });
                log.debug("Task completed successfully.");
            }
        };

        new Thread(task).start();
    }

    private void startLoadingAnimation() {
        stopLoadingAnimation();
        loadingAnimation = new Timeline(
                new KeyFrame(javafx.util.Duration.ZERO, e -> updateLoadingLabel(0)),
                new KeyFrame(javafx.util.Duration.seconds(0.5), e -> updateLoadingLabel(1)),
                new KeyFrame(javafx.util.Duration.seconds(1), e -> updateLoadingLabel(2)),
                new KeyFrame(javafx.util.Duration.seconds(1.5), e -> updateLoadingLabel(3))
        );
        loadingAnimation.setCycleCount(Animation.INDEFINITE);
        loadingAnimation.play();
    }

    private void updateLoadingLabel(int dotCount) {
        String dots = switch (dotCount) {
            case 1 -> ".";
            case 2 -> "..";
            case 3 -> "...";
            default -> "";
        };
        ProgressLabelRecentAccountsSmurfCheck.setText(currentLoginText + dots);
    }

    private void stopLoadingAnimation() {
        if (loadingAnimation != null) {
            loadingAnimation.stop();
            loadingAnimation = null;
        }
        ProgressLabelRecentAccountsSmurfCheck.setText("");
    }

    private static void saveColumnRecursive(TableColumn<?, ?> column, Map<String, Double> widths, List<String> order) {
        String id = column.getId();
        if (id != null) {
            widths.put(id, column.getWidth());
            order.add(id);
            log.debug("Added column: id={}, width={}", id, column.getWidth());
        } else {
            log.debug("Skipped column with no ID. Text={}, width={}", column.getText(), column.getWidth());
        }

        for (TableColumn<?, ?> subColumn : column.getColumns()) {
            saveColumnRecursive(subColumn, widths, order);
        }
    }

    public static void saveColumnLayout(TableView<?> tableView, LocalPreferences localPreferences) {
        if (tableView == null || localPreferences == null) return;

        Map<String, Double> widths = new HashMap<>();
        List<String> order = new ArrayList<>();

        log.debug("Starting to save column layout. Total top-level columns: {}", tableView.getColumns().size());

        for (TableColumn<?, ?> column : tableView.getColumns()) {
            saveColumnRecursive(column, widths, order);
        }

        log.debug("Final column order list: {}", order);
        log.debug("Final column width map: {}", widths);

        localPreferences.getTabUserManagement().setUserSearchTableTableColumnWidthsTabUserManagement(widths);
        localPreferences.getTabUserManagement().setUserSearchTableColumnOrderTabUserManagement(order);

        log.debug("Saved column layout to localPreferences.");
    }

    public static void loadColumnLayout(TableView<?> tableView, LocalPreferences localPreferences) {
        if (tableView == null) {
            log.debug("TableView is null, cannot load layout.");
            return;
        }
        if (localPreferences == null) {
            log.debug("LocalPreferences is null, cannot load layout.");
            return;
        }

        Map<String, Double> widths = localPreferences.getTabUserManagement()
                .getUserSearchTableTableColumnWidthsTabUserManagement();
        List<String> order = localPreferences.getTabUserManagement()
                .getUserSearchTableColumnOrderTabUserManagement();

        log.debug("Loading column layout. Saved widths: {}, saved order: {}", widths, order);

        if (order != null && !order.isEmpty()) {
            tableView.getColumns().sort(Comparator.comparingInt(col -> {
                int index = order.indexOf(col.getId());
                if (index == -1) {
                    log.debug("Column {} not found in saved order, placing at end", col.getId());
                }
                return index >= 0 ? index : Integer.MAX_VALUE;
            }));
            log.debug("Applied column order to TableView.");
        }

        for (TableColumn<?, ?> column : tableView.getColumns()) {
            if (column.getId() != null && widths != null && widths.containsKey(column.getId())) {
                double width = widths.get(column.getId());
                if (column.prefWidthProperty().isBound()) {
                    column.prefWidthProperty().unbind();
                    log.debug("Unbound prefWidth for column {}", column.getId());
                }
                column.setPrefWidth(width);
                log.debug("Set width for column {}: {}", column.getId(), width);
            } else {
                log.debug("Skipping column {}: no saved width", column.getId());
            }
        }

        log.debug("Finished loading column layout.");
    }

    public static void saveSplitPanePositions(SplitPane splitPane, LocalPreferences localPreferences) {
        if (splitPane == null || localPreferences == null) return;

        List<Double> positions = splitPane.getDividers().stream()
                .map(SplitPane.Divider::getPosition)
                .collect(Collectors.toList());

        localPreferences.getTabUserManagement().setRootSplitPaneDividerPositionsTabUserManagement(positions);
        log.debug("Saved SplitPane positions: {}", positions);
    }

    public static void loadSplitPanePositions(SplitPane splitPane, LocalPreferences localPreferences) {
        if (splitPane == null || localPreferences == null) return;

        List<Double> positions = localPreferences.getTabUserManagement().getRootSplitPaneDividerPositionsTabUserManagement();
        if (positions != null && !positions.isEmpty()) {
            ObservableList<SplitPane.Divider> dividers = splitPane.getDividers();
            for (int i = 0; i < Math.min(dividers.size(), positions.size()); i++) {
                dividers.get(i).setPosition(positions.get(i));
            }
            log.debug("Loaded SplitPane positions: {}", positions);
        } else {
            log.debug("No saved SplitPane positions to load.");
        }
    }

    public void onOpenGameAnalysis() {
        List<PlayerFX> selectedPlayers = userSearchTableView.getSelectionModel().getSelectedItems();
        if (selectedPlayers.size() != 1) {
            showRatingCheckAlert(Alert.AlertType.WARNING, "Select one player to check their game history.");
            return;
        }

        PlayerFX player = selectedPlayers.getFirst();
        FeaturedModFX featuredMod = featuredModFilterChoiceBox.getValue();
        int days = parsePositiveLimit(ratingCheckDaysField.getText());
        if (days < 0) {
            showRatingCheckAlert(Alert.AlertType.WARNING, "Enter a positive number of days or leave the field blank for all games.");
            return;
        }

        loadGameAnalysis(player, featuredMod, days == Integer.MAX_VALUE ? null : days, null);
    }

    /**
     * Games loaded for the analysis: those of the last {@code days} days (all games when null), and how many games
     * the player has in total with the same featured mod, when the API reports it.
     */
    private record GameHistory(List<GamePlayerStatsFX> games, Integer days, java.util.OptionalLong total) {
    }

    /**
     * Loads the history off the FX thread and opens the analysis. {@code replacing} is an analysis dialog that is
     * reloaded (for example with all games): it closes once the new one is open, and the user selection is not checked.
     */
    private void loadGameAnalysis(PlayerFX player, FeaturedModFX featuredMod, Integer days, Dialog<?> replacing) {
        List<PlayerFX> selectedPlayers = userSearchTableView.getSelectionModel().getSelectedItems();
        openGameAnalysisButton.setDisable(true);
        setGameAnalysisLoading("Loading game history for " + player.getLogin() + "...");
        CompletableFuture.supplyAsync(() -> {
                    java.time.Instant since = days == null ? null
                            : java.time.Instant.now().minus(java.time.Duration.ofDays(days));
                    java.util.OptionalLong total = userService.countPlayedGames(player.getId(), featuredMod, null);
                    java.util.OptionalLong inRange = since == null ? total
                            : userService.countPlayedGames(player.getId(), featuredMod, since);
                    int expected = inRange.isPresent() ? (int) Math.min(Integer.MAX_VALUE, inRange.getAsLong())
                            : Integer.MAX_VALUE;
                    var games = userService.getRecentPlayedGames(player.getId(), featuredMod, Integer.MAX_VALUE, since,
                            loaded -> Platform.runLater(() -> gameAnalysisLoadingLabel.setText(
                                    formatGameHistoryProgress(loaded, expected))));
                    Platform.runLater(() -> gameAnalysisLoadingLabel.setText(
                            String.format("Preparing %,d games...", games.size())));
                    return new GameHistory(gamePlayerStatsMapper.map(games), days, total);
                })
                .whenComplete((history, error) -> Platform.runLater(() -> {
                    // A reload keeps its dialog's player; a first load only opens for the player still selected
                    java.util.function.BooleanSupplier selectionChanged = () -> replacing == null
                            && (selectedPlayers.size() != 1 || selectedPlayers.getFirst() != player
                            || !Objects.equals(featuredModFilterChoiceBox.getValue(), featuredMod));
                    if (selectionChanged.getAsBoolean()) {
                        clearGameAnalysisLoading();
                        return;
                    }
                    List<GamePlayerStatsFX> games = history == null ? List.of() : history.games();
                    if (error != null) {
                        clearGameAnalysisLoading();
                        log.warn("Could not load game history for rating check of player {}", player.getId(), error);
                        showRatingCheckAlert(Alert.AlertType.ERROR, "Could not load game history. Try again.");
                    } else if (games.isEmpty()) {
                        clearGameAnalysisLoading();
                        long total = history.total().orElse(0);
                        if (history.days() != null && total > 0) {
                            offerFullHistory(player, featuredMod, history.days(), total);
                        } else {
                            showRatingCheckAlert(Alert.AlertType.WARNING, "No games found for the selected player and filter.");
                        }
                    } else {
                        // Building the dialog blocks the FX thread for large histories; let the status render first
                        setGameAnalysisLoading(String.format("Building analysis for %,d games...", games.size()));
                        PauseTransition renderStatus = new PauseTransition(javafx.util.Duration.millis(120));
                        renderStatus.setOnFinished(e -> {
                            if (selectionChanged.getAsBoolean()) {
                                clearGameAnalysisLoading();
                                return;
                            }
                            long started = System.nanoTime();
                            Dialog<ButtonType> opened;
                            try {
                                opened = showGameAnalysis(player, featuredMod, games, history.days(), history.total());
                                if (replacing != null) replacing.close();
                            } finally {
                                // Closing the owned status window activates the main window; raise the analysis after it
                                clearGameAnalysisLoading();
                            }
                            log.debug("Game analysis for {} games built in {} ms", games.size(),
                                    (System.nanoTime() - started) / 1_000_000);
                            if (opened.getDialogPane().getScene().getWindow() instanceof Stage analysisStage) {
                                Platform.runLater(() -> {
                                    analysisStage.toFront();
                                    analysisStage.requestFocus();
                                });
                            }
                        });
                        renderStatus.play();
                    }
                }));
    }

    /** The day range has no games but older ones exist: offer the full history instead of a dead end. */
    private void offerFullHistory(PlayerFX player, FeaturedModFX featuredMod, int days, long total) {
        ButtonType loadAll = new ButtonType(String.format("Load all %,d games", total), ButtonBar.ButtonData.OK_DONE);
        Alert alert = new Alert(Alert.AlertType.INFORMATION, String.format(
                "No games in the last %,d days. The player has %,d older games with this filter.", days, total),
                loadAll, ButtonType.CANCEL);
        alert.setTitle("Game Analysis");
        applyDialogStylesheet(alert);
        if (alert.showAndWait().orElse(ButtonType.CANCEL) == loadAll) {
            loadGameAnalysis(player, featuredMod, null, null);
        }
    }

    private Stage gameAnalysisStatusStage;

    /**
     * Shows the status in the Last Games row and in a small window over the client, so it is visible however the
     * analysis was started (button or user context menu).
     */
    private void setGameAnalysisLoading(String status) {
        gameAnalysisLoadingLabel.setText(status);
        gameAnalysisLoading.setManaged(true);
        gameAnalysisLoading.setVisible(true);
        if (userSearchTableView.getScene() != null) userSearchTableView.getScene().setCursor(Cursor.WAIT);
        if (gameAnalysisStatusStage == null && userSearchTableView.getScene() != null
                && userSearchTableView.getScene().getWindow() instanceof Stage owner) {
            ProgressIndicator spinner = new ProgressIndicator();
            spinner.setPrefSize(28, 28);
            Label text = new Label();
            text.textProperty().bind(gameAnalysisLoadingLabel.textProperty());
            HBox box = new HBox(12, spinner, text);
            box.setAlignment(Pos.CENTER_LEFT);
            box.setPadding(new Insets(14, 20, 14, 16));
            box.getStyleClass().add("root");
            Scene scene = new Scene(box);
            scene.setCursor(Cursor.WAIT);
            String stylesheet = localPreferences.getTabSettings().isDarkModeCheckBox()
                    ? "/style/main-dark.css" : "/style/main-light.css";
            var resource = getClass().getResource(stylesheet);
            if (resource != null) scene.getStylesheets().add(resource.toExternalForm());
            Stage stage = new Stage(javafx.stage.StageStyle.UTILITY);
            stage.initOwner(owner);
            stage.initModality(Modality.NONE);
            stage.setTitle("Game Analysis");
            stage.setResizable(false);
            stage.setScene(scene);
            stage.setOnShown(e -> {
                stage.setX(owner.getX() + (owner.getWidth() - stage.getWidth()) / 2);
                stage.setY(owner.getY() + (owner.getHeight() - stage.getHeight()) / 2);
            });
            gameAnalysisStatusStage = stage;
            stage.show();
        }
    }

    private void clearGameAnalysisLoading() {
        gameAnalysisLoading.setVisible(false);
        gameAnalysisLoading.setManaged(false);
        openGameAnalysisButton.setDisable(false);
        if (userSearchTableView.getScene() != null) userSearchTableView.getScene().setCursor(Cursor.DEFAULT);
        if (gameAnalysisStatusStage != null) {
            gameAnalysisStatusStage.close();
            gameAnalysisStatusStage = null;
        }
    }

    private static String formatGameHistoryProgress(int loaded, int limit) {
        return limit == Integer.MAX_VALUE
                ? String.format("%,d games loaded", loaded)
                : String.format("%,d of %,d games loaded", loaded, limit);
    }

    private void showRatingCheckAlert(Alert.AlertType type, String message) {
        Alert alert = new Alert(type, message, ButtonType.OK);
        alert.setTitle("Game Analysis");
        applyDialogStylesheet(alert);
        alert.showAndWait();
    }

    private Dialog<ButtonType> showGameAnalysis(PlayerFX player, FeaturedModFX featuredMod, List<GamePlayerStatsFX> loadedGames,
                                                Integer days, java.util.OptionalLong totalGames) {
        List<GamePlayerStatsFX> games = loadedGames.stream()
                .sorted((g1, g2) -> {
                    OffsetDateTime t1 = g1.getGame() != null ? g1.getGame().getStartTime() : null;
                    OffsetDateTime t2 = g2.getGame() != null ? g2.getGame().getStartTime() : null;
                    if (t1 == null && t2 == null) return 0;
                    if (t1 == null) return 1;
                    if (t2 == null) return -1;
                    return t2.compareTo(t1); // Descending order (newest first)
                })
                .toList();
        List<GamePlayerStatsFX> ratedGames = games.stream()
                .filter(g -> g.ratingChangeProperty().get() != null)
                .toList();

        // --- Settings tab: threshold spinners ---
        // Latest multi-selection in any game list or on the chart; a Co-Players source
        ObjectProperty<List<GamePlayerStatsFX>> selectedGames = new SimpleObjectProperty<>(List.of());

        // Values are saved, so a moderator's own thresholds survive closing the dialog
        LocalPreferences.TabUserManagement ip = localPreferences.getTabUserManagement();
        Spinner<Double> spLossRate     = new Spinner<>(new SpinnerValueFactory.DoubleSpinnerValueFactory(0, 100, ip.getIndicatorLossRatePct(), 5));
        Spinner<Integer> spNetRating   = new Spinner<>(new SpinnerValueFactory.IntegerSpinnerValueFactory(-5000, -1, ip.getIndicatorNetRatingMin(), 50));
        Spinner<Integer> spStreak      = new Spinner<>(new SpinnerValueFactory.IntegerSpinnerValueFactory(1, 200, ip.getIndicatorLossStreakMin(), 1));
        Spinner<Integer> spDropPerGame = new Spinner<>(new SpinnerValueFactory.IntegerSpinnerValueFactory(1, 500, ip.getIndicatorDropPerGame(), 5));
        Spinner<Double> spDropShare    = new Spinner<>(new SpinnerValueFactory.DoubleSpinnerValueFactory(0, 100, ip.getIndicatorDropSharePct(), 1));
        Spinner<Double> spInvalidRatio = new Spinner<>(new SpinnerValueFactory.DoubleSpinnerValueFactory(0, 100, ip.getIndicatorInvalidPct(), 5));
        Spinner<Double> spQuickLoss    = new Spinner<>(new SpinnerValueFactory.DoubleSpinnerValueFactory(0, 100, ip.getIndicatorQuickLossPct(), 5));
        for (Spinner<?> sp : List.of(spLossRate, spNetRating, spStreak, spDropPerGame, spDropShare, spInvalidRatio, spQuickLoss)) {
            sp.setEditable(true);
            sp.setPrefWidth(110);
        }
        spLossRate.valueProperty().addListener((obs, o, n) -> ip.setIndicatorLossRatePct(n));
        spNetRating.valueProperty().addListener((obs, o, n) -> ip.setIndicatorNetRatingMin(n));
        spStreak.valueProperty().addListener((obs, o, n) -> ip.setIndicatorLossStreakMin(n));
        spDropPerGame.valueProperty().addListener((obs, o, n) -> ip.setIndicatorDropPerGame(n));
        spDropShare.valueProperty().addListener((obs, o, n) -> ip.setIndicatorDropSharePct(n));
        spInvalidRatio.valueProperty().addListener((obs, o, n) -> ip.setIndicatorInvalidPct(n));
        spQuickLoss.valueProperty().addListener((obs, o, n) -> ip.setIndicatorQuickLossPct(n));

        GridPane settingsGrid = new GridPane();
        settingsGrid.setHgap(12);
        settingsGrid.setVgap(8);
        settingsGrid.setPadding(new Insets(16));
        String[][] settingsRows = {
            {"Loss Rate flag when above (%)",                         "default: 70 | share of rated games lost"},
            {"Net Rating Change flag when below (pts)",               "default: −200 | oldest to newest rated game"},
            {"Consecutive Loss Streak flag when >= (games)",          "default: 10"},
            {"Big single-game drop: rating lost in one game (pts)",   "default: 40"},
            {"Big single-game drops flag when above (% of rated)",    "default: 5"},
            {"Result-invalid Games flag when above (%)",              "default: 20 | too short, unknown result, desyncs, mutual draw"},
            {"Quick Rated Losses flag when above (% of losses)",      "default: 20 | game length limit set on Drop Flags tab"},
        };
        Spinner<?>[] spinners = {spLossRate, spNetRating, spStreak, spDropPerGame, spDropShare, spInvalidRatio, spQuickLoss};
        for (int i = 0; i < settingsRows.length; i++) {
            settingsGrid.add(new Label(settingsRows[i][0]), 0, i);
            settingsGrid.add(spinners[i], 1, i);
            Label hint = new Label(settingsRows[i][1]);
            hint.setStyle("-fx-text-fill: gray; -fx-font-size: 11;");
            settingsGrid.add(hint, 2, i);
        }

        // --- Analysis tab ---
        TextArea textArea = new TextArea();
        textArea.setEditable(false);
        textArea.setWrapText(false);
        textArea.setStyle("-fx-font-family: monospace; -fx-font-size: 12;");
        textArea.setPrefWidth(840);
        textArea.setPrefHeight(170);
        textArea.setMinHeight(150);

        // Games behind each indicator, refreshed together with the summary text
        Map<String, List<GamePlayerStatsFX>> indicatorGames = new LinkedHashMap<>();
        ComboBox<String> indicatorChoice = new ComboBox<>();
        TableView<GamePlayerStatsFX> indicatorGamesTable = buildIndicatorGamesTable();
        Label indicatorGamesHint = new Label();

        // Recomputes the analysis text from the current spinner values and updates textArea
        // Validity does not need rating data, so these lists exist even without rated games
        List<GamePlayerStatsFX> invalidGames = games.stream()
                .filter(g -> g.getGame() != null && RESULT_INVALIDITY.contains(g.getGame().getValidity()))
                .toList();
        List<GamePlayerStatsFX> setupInvalidGames = games.stream()
                .filter(g -> g.getGame() != null && g.getGame().getValidity() != null
                        && g.getGame().getValidity() != Validity.VALID
                        && !RESULT_INVALIDITY.contains(g.getGame().getValidity()))
                .toList();
        Runnable runAnalysis = () -> {
            indicatorGames.clear();
            if (ratedGames.isEmpty()) {
                textArea.setText(String.format("No rating journal data available for the selected games.%n%n"
                                + "Result-invalid games: %d of %d | Setup-invalid games: %d",
                        invalidGames.size(), games.size(), setupInvalidGames.size()));
                putIndicatorGames(indicatorGames, false, "Result-invalid games", invalidGames);
                putIndicatorGames(indicatorGames, false, "Setup-invalid games", setupInvalidGames);
                refreshIndicatorGames(indicatorChoice, indicatorGames, indicatorGamesTable);
                return;
            }
            double lossRatePct  = spLossRate.getValue();
            int netRatingMin    = spNetRating.getValue();
            int streakMin       = spStreak.getValue();
            int dropPerGame     = spDropPerGame.getValue();
            double dropSharePct = spDropShare.getValue();
            double invalidPct   = spInvalidRatio.getValue();
            double quickLossPct = spQuickLoss.getValue();
            int quickMinutes    = localPreferences.getTabUserManagement().getDropFlagShortGameMinutes();

            int fc = 0;
            StringBuilder report = new StringBuilder();
            report.append(String.format("%-8s %-53s %s%n", "Status", "Indicator", "Result"));
            report.append("─".repeat(100)).append("\n");

            // Check 1: Loss rate
            List<GamePlayerStatsFX> lossGames = ratedGames.stream()
                    .filter(g -> g.ratingChangeProperty().get().doubleValue() < 0)
                    .toList();
            long losses = lossGames.size();
            double lossRate = (double) losses / ratedGames.size() * 100.0;
            boolean lossRateFlag = lossRate > lossRatePct;
            if (lossRateFlag) fc++;
            report.append(formatCheckLine(lossRateFlag,
                    String.format("Loss Rate (threshold: >%.0f%%)", lossRatePct),
                    String.format("%.1f%% (%d / %d games)", lossRate, losses, ratedGames.size())));

            // Check 2: Net rating trend
            List<GamePlayerStatsFX> withFull = ratedGames.stream()
                    .filter(g -> g.beforeRatingProperty().get() != null && g.afterRatingProperty().get() != null)
                    .toList();
            int netRatingChange = 0;
            boolean netRatingFlag = false;
            if (!withFull.isEmpty()) {
                int newestAfter = withFull.get(0).afterRatingProperty().get();
                int oldestBefore = withFull.get(withFull.size() - 1).beforeRatingProperty().get();
                netRatingChange = newestAfter - oldestBefore;
                netRatingFlag = netRatingChange < netRatingMin;
                if (netRatingFlag) fc++;
            }
            report.append(formatCheckLine(netRatingFlag,
                    String.format("Net Rating Change (threshold: <%d)", netRatingMin),
                    String.format("%+d points", netRatingChange)));

            // Check 3: Max consecutive loss streak
            int maxStreak = 0, cur = 0, maxStreakEnd = -1;
            for (int i = 0; i < ratedGames.size(); i++) {
                if (ratedGames.get(i).ratingChangeProperty().get().doubleValue() < 0) {
                    cur++;
                    if (cur > maxStreak) { maxStreak = cur; maxStreakEnd = i; }
                } else cur = 0;
            }
            List<GamePlayerStatsFX> streakGames = maxStreak == 0 ? List.of()
                    : ratedGames.subList(maxStreakEnd - maxStreak + 1, maxStreakEnd + 1);
            boolean streakFlag = maxStreak >= streakMin;
            if (streakFlag) fc++;
            report.append(formatCheckLine(streakFlag,
                    String.format("Longest Consecutive Loss Streak (threshold: >=%d)", streakMin),
                    maxStreak + " games in a row"));

            // Check 4: Heavy per-game rating drops
            List<GamePlayerStatsFX> heavyDropGames = ratedGames.stream()
                    .filter(g -> g.ratingChangeProperty().get().doubleValue() <= -dropPerGame)
                    .toList();
            // A fixed count means nothing across 50 vs 1,000 games, so compare against the rated-game share
            long heavyDrops = heavyDropGames.size();
            double heavyDropShare = (double) heavyDrops / ratedGames.size() * 100.0;
            boolean heavyDropFlag = heavyDropShare > dropSharePct;
            if (heavyDropFlag) fc++;
            report.append(formatCheckLine(heavyDropFlag,
                    String.format("Big single-game drops %d+ pts (threshold: >%.0f%%)", dropPerGame, dropSharePct),
                    String.format("%.1f%% (%d / %d games)", heavyDropShare, heavyDrops, ratedGames.size())));

            // Check 5: Invalid games. Only results that can hide throwing count; lobby setup (AI, cheats/sandbox,
            // mods, maps, uneven/FFA/coop, restrictions) makes games unranked without being abuse.
            long invalidCount = invalidGames.size();
            double invalidRate = (double) invalidCount / games.size() * 100.0;
            boolean invalidFlag = invalidRate > invalidPct;
            if (invalidFlag) fc++;
            report.append(formatCheckLine(invalidFlag,
                    String.format("Result-invalid Games (threshold: >%.0f%%)", invalidPct),
                    String.format("%.1f%% (%d / %d games)", invalidRate, invalidCount, games.size())));

            // Check 6: Quick rated losses (leaving early). Replaces the old score check: the score field is the
            // reported result (+10/-10/0), so "score <= 0" only repeated losses plus no-result/sandbox games.
            List<GamePlayerStatsFX> quickLossGames = lossGames.stream()
                    .filter(g -> { Duration d = gameDuration(g); return d != null && d.toMinutes() < quickMinutes; })
                    .toList();
            long timedLosses = lossGames.stream().filter(g -> gameDuration(g) != null).count();
            double quickLossRate = timedLosses == 0 ? 0 : (double) quickLossGames.size() / timedLosses * 100.0;
            boolean quickLossFlag = quickLossRate > quickLossPct;
            if (quickLossFlag) fc++;
            report.append(formatCheckLine(quickLossFlag,
                    String.format("Rated losses under %d min (threshold: >%.0f%%)", quickMinutes, quickLossPct),
                    String.format("%.1f%% (%d / %d losses)", quickLossRate, quickLossGames.size(), timedLosses)));

            // Check 7: Large rating drops (settings on the Drop Flags tab)
            List<DropFlag> dropFlags = computeDropFlags(games);
            List<DropFlag> signalledDrops = dropFlags.stream().filter(f -> !f.signals().isEmpty()).toList();
            boolean dropFlag = !signalledDrops.isEmpty();
            if (dropFlag) fc++;
            LocalPreferences.TabUserManagement dropPrefs = localPreferences.getTabUserManagement();
            report.append(formatCheckLine(dropFlag,
                    String.format("Rating drops >=%d pts in <=%d games with signals",
                            dropPrefs.getDropFlagMinPoints(), dropPrefs.getDropFlagMaxGames()),
                    String.format("%d of %d drops (see Drop Flags tab)", signalledDrops.size(), dropFlags.size())));

            report.append(String.format("[%-4s]  %-53s %s%n", "INFO", "Setup-invalid games (not counted)",
                    String.format("%d games: AI, cheats/sandbox, mods, maps, unranked setups", setupInvalidGames.size())));
            report.append("─".repeat(100)).append("\n");
            textArea.setText(String.format("%d indicators flagged | thresholds: Indicator Thresholds tab (saved)%n%n", fc)
                    + report);

            putIndicatorGames(indicatorGames, streakFlag, "Longest loss streak", streakGames);
            putIndicatorGames(indicatorGames, heavyDropFlag, "Single-game drops of " + dropPerGame + "+ points", heavyDropGames);
            putIndicatorGames(indicatorGames, invalidFlag, "Result-invalid games", invalidGames);
            putIndicatorGames(indicatorGames, quickLossFlag, "Rated losses under " + quickMinutes + " min", quickLossGames);
            putIndicatorGames(indicatorGames, false, "Setup-invalid games", setupInvalidGames);
            putIndicatorGames(indicatorGames, lossRateFlag, "Losses", lossGames);
            putIndicatorGames(indicatorGames, dropFlag, "Games in signalled drops",
                    signalledDrops.stream().flatMap(f -> f.games().stream()).distinct().toList());
            refreshIndicatorGames(indicatorChoice, indicatorGames, indicatorGamesTable);
        };

        indicatorChoice.valueProperty().addListener((obs, o, n) -> {
            List<GamePlayerStatsFX> selected = n == null ? List.of() : indicatorGames.getOrDefault(n, List.of());
            indicatorGamesTable.getItems().setAll(selected);
            indicatorGamesHint.setText(n == null ? ""
                    : String.format("%,d games | double-click a row to start its replay", selected.size()));
        });
        runAnalysis.run();
        for (Spinner<?> sp : spinners) sp.valueProperty().addListener((obs, o, n) -> runAnalysis.run());

        Label indicatorChoiceLabel = new Label("Games for");
        indicatorChoiceLabel.setLabelFor(indicatorChoice);
        HBox indicatorControls = new HBox(8, indicatorChoiceLabel, indicatorChoice,
                buildGameTableActions(indicatorGamesTable, selectedGames), indicatorGamesHint);
        indicatorControls.setAlignment(Pos.CENTER_LEFT);
        VBox indicatorsContent = new VBox(8, textArea, indicatorControls, indicatorGamesTable);
        indicatorsContent.setPadding(new Insets(8, 0, 0, 0));
        VBox.setVgrow(indicatorGamesTable, javafx.scene.layout.Priority.ALWAYS);

        // --- Rating History chart tab ---
        // Reverse so index 0 = oldest game (left of chart)
        List<GamePlayerStatsFX> chronological = new ArrayList<>(games);
        Collections.reverse(chronological);

        // Build one series per leaderboard, using epoch-seconds as X so the axis shows real dates.
        LinkedHashMap<String, XYChart.Series<Number, Number>> seriesMap = new LinkedHashMap<>();
        long minEpoch = Long.MAX_VALUE;
        long maxEpoch = Long.MIN_VALUE;

        for (GamePlayerStatsFX g : chronological) {
            OffsetDateTime time = g.getScoreTime();
            if (time == null && g.getGame() != null) time = g.getGame().getStartTime();
            if (time == null) continue;
            long epochSec = time.toEpochSecond();
            minEpoch = Math.min(minEpoch, epochSec);
            maxEpoch = Math.max(maxEpoch, epochSec);

            for (LeaderboardRatingJournalFX journal : g.getLeaderboardRatingJournals()) {
                LeaderboardFX lb = journal.getLeaderboard();
                String lbName = lb != null && lb.getTechnicalName() != null ? lb.getTechnicalName()
                        : lb != null && lb.getNameKey() != null ? lb.getNameKey()
                        : "unknown";
                Double beforeMean = journal.getMeanBefore();
                Double beforeDev = journal.getDeviationBefore();
                if (beforeMean == null || beforeDev == null) continue;
                int beforeRating = (int) (beforeMean - 3 * beforeDev);
                XYChart.Series<Number, Number> series = seriesMap.computeIfAbsent(lbName, n -> {
                    XYChart.Series<Number, Number> s = new XYChart.Series<>();
                    s.setName(n);
                    return s;
                });
                XYChart.Data<Number, Number> point = new XYChart.Data<>(epochSec, beforeRating);
                point.setExtraValue(new RatingChartPoint(g, journal, lbName, false));
                series.getData().add(point);
            }
        }
        // Append final afterRating for each leaderboard from the newest game
        if (!chronological.isEmpty()) {
            GamePlayerStatsFX newest = chronological.get(chronological.size() - 1);
            OffsetDateTime newestTime = newest.getScoreTime();
            if (newestTime == null && newest.getGame() != null) newestTime = newest.getGame().getStartTime();
            long newestEpoch = newestTime != null ? newestTime.toEpochSecond() + 1 : maxEpoch + 1;
            for (LeaderboardRatingJournalFX journal : newest.getLeaderboardRatingJournals()) {
                LeaderboardFX lb = journal.getLeaderboard();
                String lbName = lb != null && lb.getTechnicalName() != null ? lb.getTechnicalName()
                        : lb != null && lb.getNameKey() != null ? lb.getNameKey()
                        : "unknown";
                Double afterMean = journal.getMeanAfter();
                Double afterDev = journal.getDeviationAfter();
                if (afterMean == null || afterDev == null) continue;
                int afterRating = (int) (afterMean - 3 * afterDev);
                XYChart.Series<Number, Number> s = seriesMap.get(lbName);
                if (s != null) {
                    XYChart.Data<Number, Number> point = new XYChart.Data<>(newestEpoch, afterRating);
                    point.setExtraValue(new RatingChartPoint(newest, journal, lbName, true));
                    s.getData().add(point);
                }
            }
        }

        int totalPoints = seriesMap.values().stream().mapToInt(s -> s.getData().size()).sum();

        // Compute tick unit: aim for ~8 labelled ticks, rounded to whole days
        long rangeSeconds = minEpoch == Long.MAX_VALUE ? 86400L : Math.max(86400L, maxEpoch - minEpoch);
        long tickUnit = Math.max(86400L, (rangeSeconds / 8 / 86400 + 1) * 86400L);
        long axisMin = minEpoch == Long.MAX_VALUE ? 0L : minEpoch - 86400L;
        long axisMax = minEpoch == Long.MAX_VALUE ? 86400L : maxEpoch + 86400L;

        DateTimeFormatter axisDateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        NumberAxis xAxis = new NumberAxis(axisMin, axisMax, tickUnit);
        xAxis.setLabel("Date");
        xAxis.setMinorTickVisible(false);
        xAxis.setTickLabelRotation(40);
        DateTimeFormatter axisTimeFmt = DateTimeFormatter.ofPattern("MM-dd HH:mm");
        xAxis.setTickLabelFormatter(new StringConverter<>() {
            @Override public String toString(Number v) {
                // Show times once zoomed in to a few days, otherwise dates
                boolean zoomedIn = xAxis.getUpperBound() - xAxis.getLowerBound() < 3 * 86400L;
                return Instant.ofEpochSecond(v.longValue()).atZone(ZoneId.systemDefault())
                        .format(zoomedIn ? axisTimeFmt : axisDateFmt);
            }
            @Override public Number fromString(String s) { return null; }
        });

        NumberAxis yAxis = new NumberAxis();
        yAxis.setLabel("Rating");
        yAxis.setAutoRanging(true);
        yAxis.setForceZeroInRange(false);
        yAxis.setTickLabelFormatter(new StringConverter<>() {
            @Override public String toString(Number v) { return String.valueOf(Math.round(v.doubleValue())); }
            @Override public Number fromString(String s) { return null; }
        });

        LineChart<Number, Number> chart = new LineChart<>(xAxis, yAxis);
        chart.setAnimated(false);
        chart.setLegendVisible(seriesMap.size() > 1);
        chart.setCreateSymbols(true);
        chart.setPrefWidth(840);
        chart.setPrefHeight(440);
        // Series colors without red/green, so the win/loss point colors stay readable on top of the lines
        StringBuilder chartColors = new StringBuilder();
        for (int i = 0; i < RATING_CHART_COLORS.length; i++) {
            chartColors.append("CHART_COLOR_").append(i + 1).append(": ").append(RATING_CHART_COLORS[i]).append("; ");
        }
        chart.setStyle(chartColors.toString());
        chart.getData().addAll(seriesMap.values());
        for (XYChart.Series<Number, Number> series : chart.getData()) {
            if (series.getNode() != null) series.getNode().setStyle("-fx-stroke-width: 1.5px;");
        }

        String chartHint = "Click a point: start replay | Ctrl+click or Shift+drag: select | Right-click: copy IDs | "
                + "Wheel or drag: zoom, double-click: reset | Green = win, red = loss";
        Label chartStatus = new Label(chartHint);
        chartStatus.setMaxWidth(Double.MAX_VALUE);
        RatingChartSelection chartSelection = new RatingChartSelection();
        Tooltip chartHoverTip = new Tooltip();
        chartHoverTip.setAutoHide(true);
        RatingChartContext chartContext = new RatingChartContext(chartStatus, chartHint,
                new SimpleBooleanProperty(false), chartSelection, chartHoverTip);
        var chartCss = getClass().getResource("/style/game-analysis.css");
        if (chartCss != null) chart.getStylesheets().add(chartCss.toExternalForm());
        for (XYChart.Series<Number, Number> series : chart.getData()) {
            for (XYChart.Data<Number, Number> data : series.getData()) {
                if (data.getNode() != null && data.getExtraValue() instanceof RatingChartPoint point) {
                    decorateRatingChartPoint(data.getNode(), point, chartContext);
                }
            }
        }
        Button copySelectedIdsButton = new Button();
        copySelectedIdsButton.textProperty().bind(Bindings.format("Copy Selected IDs (%d)",
                chartSelection.selectedGameCountProperty()));
        copySelectedIdsButton.disableProperty().bind(chartSelection.selectedGameCountProperty().isEqualTo(0));
        copySelectedIdsButton.setOnAction(e -> copyToClipboard(String.join(", ", chartSelection.selectedGameIds())));
        Button clearSelectionButton = new Button("Clear Selection");
        clearSelectionButton.disableProperty().bind(chartSelection.selectedGameCountProperty().isEqualTo(0));
        clearSelectionButton.setOnAction(e -> chartSelection.clear());
        AtomicReference<List<GamePlayerStatsFX>> chartPublished = new AtomicReference<>(List.of());
        chartSelection.selectedGameCountProperty().addListener((obs, o, n) -> {
            if (n.intValue() > 0) {
                chartPublished.set(chartSelection.selectedGames());
                selectedGames.set(chartPublished.get());
            } else if (selectedGames.get() == chartPublished.get()) {
                // Only withdraw the chart's own selection, not a newer one from a game list
                selectedGames.set(List.of());
            }
        });
        chart.setOnContextMenuRequested(e -> ratingChartSelectionMenu(chartSelection).show(chart, e.getScreenX(), e.getScreenY()));

        // Leaderboard toggles replace the built-in legend; the range controls own the axes from here on
        chart.setLegendVisible(false);
        yAxis.setAutoRanging(false);
        RatingChartRange rangeControls = new RatingChartRange(chart, xAxis, yAxis, axisMin, axisMax);
        HBox leaderboardToggles = new HBox(10);
        leaderboardToggles.setAlignment(Pos.CENTER_LEFT);
        List<String> hiddenLeaderboards = localPreferences.getTabUserManagement().getRatingChartHiddenLeaderboards();
        for (int i = 0; i < chart.getData().size(); i++) {
            XYChart.Series<Number, Number> series = chart.getData().get(i);
            CheckBox toggle = new CheckBox(series.getName());
            toggle.setGraphic(new javafx.scene.shape.Circle(5, Color.web(RATING_CHART_COLORS[i % RATING_CHART_COLORS.length])));
            toggle.setSelected(!hiddenLeaderboards.contains(series.getName()));
            toggle.selectedProperty().addListener((obs, o, shown) -> {
                setSeriesVisible(series, shown);
                hiddenLeaderboards.remove(series.getName());
                if (!shown) hiddenLeaderboards.add(series.getName());
                rangeControls.fitY();
            });
            setSeriesVisible(series, toggle.isSelected());
            leaderboardToggles.getChildren().add(toggle);
        }
        rangeControls.showRange(axisMin, axisMax, true);

        // Drag-select zoom: draw a selection box; on release, zoom to that region.
        // Double-click resets to full view.
        Rectangle selectionRect = new Rectangle(0, 0, 0, 0);
        selectionRect.setFill(Color.CORNFLOWERBLUE.deriveColor(0, 1, 1, 0.25));
        selectionRect.setStroke(Color.CORNFLOWERBLUE);
        selectionRect.setStrokeWidth(1);
        selectionRect.setVisible(false);
        selectionRect.setMouseTransparent(true);
        Pane overlay = new Pane(selectionRect);
        overlay.setMouseTransparent(true);
        installRatingChartCrosshair(chart, xAxis, yAxis, overlay);
        StackPane chartContainer = new StackPane(chart, overlay);

        final double[] dragAnchor = {0, 0};
        chart.setOnMousePressed(e -> {
            if (e.isPrimaryButtonDown()) {
                dragAnchor[0] = e.getX();
                dragAnchor[1] = e.getY();
                selectionRect.setX(e.getX());
                selectionRect.setY(e.getY());
                selectionRect.setWidth(0);
                selectionRect.setHeight(0);
                selectionRect.setVisible(true);
            }
        });
        chart.setOnMouseDragged(e -> {
            if (e.isPrimaryButtonDown()) {
                double x = Math.min(e.getX(), dragAnchor[0]);
                double y = Math.min(e.getY(), dragAnchor[1]);
                selectionRect.setX(x);
                selectionRect.setY(y);
                selectionRect.setWidth(Math.abs(e.getX() - dragAnchor[0]));
                selectionRect.setHeight(Math.abs(e.getY() - dragAnchor[1]));
            }
        });
        chart.setOnMouseReleased(e -> {
            if (!selectionRect.isVisible()) return;
            selectionRect.setVisible(false);
            double w = selectionRect.getWidth();
            double h = selectionRect.getHeight();
            if (w < 10 || h < 10) return; // ignore tiny drags / clicks
            if (e.isShiftDown()) {
                // Shift+drag adds every point inside the box to the selection instead of zooming
                javafx.geometry.Bounds box = new javafx.geometry.BoundingBox(
                        selectionRect.getX(), selectionRect.getY(), w, h);
                List<javafx.scene.Node> inBox = new ArrayList<>();
                chartSelection.points().keySet().forEach(node -> {
                    if (!node.isVisible() || node.getScene() == null) return;
                    javafx.geometry.Bounds b = chart.sceneToLocal(node.localToScene(node.getBoundsInLocal()));
                    if (box.contains(b.getCenterX(), b.getCenterY())) inBox.add(node);
                });
                chartSelection.select(inBox);
                return;
            }
            // Convert chart-local pixel coords to data values via axis coordinate transforms
            double x1 = selectionRect.getX();
            double x2 = x1 + w;
            double y1 = selectionRect.getY();
            double y2 = y1 + h;
            double dataX1 = xAxis.getValueForDisplay(xAxis.sceneToLocal(chart.localToScene(x1, y1)).getX()).doubleValue();
            double dataX2 = xAxis.getValueForDisplay(xAxis.sceneToLocal(chart.localToScene(x2, y1)).getX()).doubleValue();
            double dataY1 = yAxis.getValueForDisplay(yAxis.sceneToLocal(chart.localToScene(x1, y1)).getY()).doubleValue();
            double dataY2 = yAxis.getValueForDisplay(yAxis.sceneToLocal(chart.localToScene(x1, y2)).getY()).doubleValue();
            rangeControls.showRange((long) Math.min(dataX1, dataX2), (long) Math.max(dataX1, dataX2), false);
            yAxis.setLowerBound(Math.min(dataY1, dataY2));
            yAxis.setUpperBound(Math.max(dataY1, dataY2));
        });
        // Double-click resets zoom to the full data range
        chart.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) rangeControls.showRange(axisMin, axisMax, true);
        });
        // Wheel zooms the time axis around the date under the cursor
        chart.setOnScroll(e -> {
            if (e.getDeltaY() == 0) return;
            double notches = e.getDeltaY() / (e.getMultiplierY() == 0 ? 40 : e.getMultiplierY());
            double anchor = xAxis.getValueForDisplay(xAxis.sceneToLocal(e.getSceneX(), e.getSceneY()).getX()).doubleValue();
            rangeControls.zoomAt(anchor, Math.pow(0.8, notches));
            e.consume();
        });

        // Non-modal and unowned: the client stays usable and the main window can be brought in front of the analysis
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initModality(Modality.NONE);
        if (openGameAnalysisButton.getScene().getWindow() instanceof Stage mainStage
                && dialog.getDialogPane().getScene().getWindow() instanceof Stage dialogStage) {
            dialogStage.getIcons().setAll(mainStage.getIcons());
        }
        dialog.setTitle("Game Analysis - " + player.getLogin());
        dialog.setResizable(true);
        ButtonType screenshotType = new ButtonType("Copy Screenshot", ButtonBar.ButtonData.OTHER);
        dialog.getDialogPane().getButtonTypes().addAll(screenshotType, ButtonType.CLOSE);
        Button screenshotButton = (Button) dialog.getDialogPane().lookupButton(screenshotType);
        screenshotButton.setTooltip(new Tooltip("Copy an image of this window to the clipboard"));
        screenshotButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume(); // keep the dialog open
            copyWindowScreenshot(dialog.getDialogPane(), screenshotButton, screenshotType.getText());
        });

        // Buttons keep their full text; the hint line is what shrinks on narrow windows
        copySelectedIdsButton.setMinWidth(Region.USE_PREF_SIZE);
        clearSelectionButton.setMinWidth(Region.USE_PREF_SIZE);
        chartStatus.setMinWidth(0);
        HBox chartFooter = new HBox(8, chartStatus, copySelectedIdsButton, clearSelectionButton);
        chartFooter.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(chartStatus, javafx.scene.layout.Priority.ALWAYS);
        // Wraps onto a second line when the dialog is narrow
        javafx.scene.layout.FlowPane chartToolbar = new javafx.scene.layout.FlowPane(16, 6, leaderboardToggles,
                rangeControls.controls());
        chartToolbar.setAlignment(Pos.CENTER_LEFT);
        chartToolbar.setPadding(new Insets(6, 8, 0, 0));
        VBox chartContent = new VBox(4, chartToolbar, rangeControls.panRow(), chartContainer, chartFooter);
        chartContent.setPadding(new Insets(0, 0, 4, 8));
        VBox.setVgrow(chartContainer, javafx.scene.layout.Priority.ALWAYS);
        Tab chartTab = new Tab("Rating History", totalPoints == 0
                ? new StackPane(new Label("No rating history is available for these games."))
                : chartContent);
        Tab indicatorsTab = new Tab("Rating Indicators", indicatorsContent);
        Tab desyncTab = new Tab("Replay Desyncs", buildReplayDesyncControls(dialog, player.getId(), featuredMod));
        Tab thresholdsTab = new Tab("Indicator Thresholds", settingsGrid);

        ObjectProperty<List<GamePlayerStatsFX>> swingWindowGames = new SimpleObjectProperty<>(List.of());
        ObjectProperty<List<GamePlayerStatsFX>> selectedDropGames = new SimpleObjectProperty<>(List.of());
        ObjectProperty<List<GamePlayerStatsFX>> reportedGames = new SimpleObjectProperty<>(List.of());
        Map<String, ObjectProperty<List<GamePlayerStatsFX>>> coPlayerScopes = new LinkedHashMap<>();
        coPlayerScopes.put(SCOPE_SELECTED, selectedGames);
        coPlayerScopes.put(SCOPE_DROP, selectedDropGames);
        coPlayerScopes.put(SCOPE_SWING, swingWindowGames);
        coPlayerScopes.put(SCOPE_REPORTED, reportedGames);
        coPlayerScopes.put(SCOPE_ALL, new SimpleObjectProperty<>(games));
        ParticipantCache participantCache = new ParticipantCache();
        CoPlayerView coPlayerView = buildCoPlayerTab(dialog, player, coPlayerScopes, participantCache);
        Tab coPlayersTab = new Tab("Co-Players", coPlayerView.content());
        TabPane tabPane = new TabPane();
        java.util.function.Consumer<String> checkCoPlayers = scopeName -> {
            tabPane.getSelectionModel().select(coPlayersTab);
            coPlayerView.analyze().accept(scopeName);
        };
        Tab swingTab = new Tab("Rating Swings", buildRatingSwingTab(games, swingWindowGames, selectedGames,
                () -> checkCoPlayers.accept(SCOPE_SWING)));
        // Select the games' points on the chart (all leaderboards of those games)
        java.util.function.Consumer<List<GamePlayerStatsFX>> showOnChart = chosenGames -> {
            Set<GamePlayerStatsFX> wanted = Collections.newSetFromMap(new IdentityHashMap<>());
            wanted.addAll(chosenGames);
            List<javafx.scene.Node> nodes = new ArrayList<>();
            chartSelection.points().forEach((node, point) -> {
                if (!point.afterGame() && wanted.contains(point.stats())) nodes.add(node);
            });
            chartSelection.replaceWith(nodes);
            tabPane.getSelectionModel().select(chartTab);
        };
        Tab dropFlagsTab = new Tab("Drop Flags", buildDropFlagsTab(games, runAnalysis, showOnChart,
                selectedDropGames, selectedGames, () -> checkCoPlayers.accept(SCOPE_DROP)));
        // Games before this were not loaded (null: the whole history is loaded)
        OffsetDateTime loadedFrom = days == null ? null : OffsetDateTime.now().minusDays(days);
        Tab reportedTab = new Tab("Reported Games", buildReportedGamesTab(dialog, player, games, loadedFrom, showOnChart,
                reportedGames, selectedGames, () -> checkCoPlayers.accept(SCOPE_REPORTED), participantCache));
        tabPane.getTabs().setAll(chartTab, indicatorsTab, reportedTab, dropFlagsTab, swingTab, coPlayersTab, desyncTab, thresholdsTab);
        tabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        String modName = featuredMod == null ? "All featured mods" : featuredMod.getDisplayName();
        boolean partial = totalGames.isPresent() && totalGames.getAsLong() > games.size();
        String range = days == null ? "all time" : String.format("last %,d days", days);
        String loadedText = totalGames.isPresent()
                ? String.format("%,d games in %s (%,d total)", games.size(), range, totalGames.getAsLong())
                : String.format("%,d games in %s", games.size(), range);
        Label scope = new Label(String.format("%s | %s | %,d with rating data", modName, loadedText, ratedGames.size()));
        HBox header = new HBox(10, scope);
        header.setAlignment(Pos.CENTER_LEFT);
        if (partial) {
            Button loadAll = new Button(String.format("Load all %,d games", totalGames.getAsLong()));
            loadAll.setTooltip(new Tooltip("Reload the full history and reopen this analysis. "
                    + "The Days to analyze field is not changed."));
            loadAll.disableProperty().bind(openGameAnalysisButton.disableProperty());
            loadAll.setOnAction(e -> loadGameAnalysis(player, featuredMod, null, dialog));
            header.getChildren().add(loadAll);
        }
        VBox content = new VBox(8, header, tabPane);
        VBox.setVgrow(tabPane, javafx.scene.layout.Priority.ALWAYS);
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().setPrefWidth(880);
        dialog.getDialogPane().setPrefHeight(680);
        applyDialogStylesheet(dialog.getDialogPane());
        dialog.show();
        return dialog;
    }

    /** A rating chart point: the rating before {@code stats}' game, or after it for the series' final point. */
    private record RatingChartPoint(GamePlayerStatsFX stats, LeaderboardRatingJournalFX journal, String leaderboard,
                                    boolean afterGame) {
    }

    private static Integer displayedRating(Double mean, Double deviation) {
        return mean == null || deviation == null ? null : (int) (mean - 3 * deviation);
    }

    private static String describeRatingChartPoint(RatingChartPoint point) {
        GamePlayerStatsFX stats = point.stats();
        GameFX game = stats.getGame();
        Integer before = displayedRating(point.journal().getMeanBefore(), point.journal().getDeviationBefore());
        Integer after = displayedRating(point.journal().getMeanAfter(), point.journal().getDeviationAfter());
        OffsetDateTime time = gameTime(stats);
        String map = game != null && game.getMapVersion() != null && game.getMapVersion().getMap() != null
                ? game.getMapVersion().getMap().getDisplayName() : null;
        StringBuilder text = new StringBuilder();
        text.append("Game ").append(game == null ? "?" : game.getId());
        if (time != null) text.append(" | ").append(time.atZoneSameInstant(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
        text.append(" | ").append(point.leaderboard());
        if (before != null && after != null) {
            text.append(String.format(" | %d → %d (%+d)", before, after, after - before));
        }
        if (game != null && game.getName() != null) text.append(" | ").append(game.getName());
        if (map != null) text.append(" | ").append(map);
        if (game != null && game.getValidity() != null && game.getValidity() != Validity.VALID) {
            text.append(" | ").append(game.getValidity().name());
        }
        if (point.afterGame()) text.append(" | rating after the newest game");
        return text.toString();
    }

    /** Leaderboard line colors, without red/green so the win/loss point colors stay readable on top of them. */
    private static final String[] RATING_CHART_COLORS =
            {"#5b9bd5", "#e0b84c", "#b38ee6", "#4fc3c7", "#d98cb3", "#9fa8b8", "#f0a35e", "#7f8fe0"};

    private static void setSeriesVisible(XYChart.Series<Number, Number> series, boolean visible) {
        if (series.getNode() != null) series.getNode().setVisible(visible);
        for (XYChart.Data<Number, Number> data : series.getData()) {
            if (data.getNode() != null) data.getNode().setVisible(visible);
        }
    }

    /**
     * Time window of the rating chart: date pickers, quick ranges and a slider that pans the window through the
     * history. The rating axis always fits the visible leaderboards inside the window.
     */
    private static final class RatingChartRange {
        private static final long DAY = 86400L;
        private final LineChart<Number, Number> chart;
        private final NumberAxis xAxis;
        private final NumberAxis yAxis;
        private final long fullMin;
        private final long fullMax;
        private final DatePicker fromPicker = new DatePicker();
        private final DatePicker toPicker = new DatePicker();
        private final Slider panSlider = new Slider();
        private final HBox controls;
        private final HBox panRow;
        private final Label windowCount = new Label();
        private boolean syncing;

        RatingChartRange(LineChart<Number, Number> chart, NumberAxis xAxis, NumberAxis yAxis, long fullMin, long fullMax) {
            this.chart = chart;
            this.xAxis = xAxis;
            this.yAxis = yAxis;
            this.fullMin = fullMin;
            this.fullMax = fullMax;
            for (DatePicker picker : List.of(fromPicker, toPicker)) {
                picker.setPrefWidth(125);
                picker.valueProperty().addListener((obs, o, n) -> applyPickers());
            }
            HBox presets = new HBox(4);
            for (Object[] preset : new Object[][]{{"7D", 7}, {"14D", 14}, {"1M", 30}, {"3M", 91}, {"6M", 182}, {"1Y", 365}, {"All", 0}}) {
                Button button = new Button((String) preset[0]);
                int days = (Integer) preset[1];
                // Quick ranges end at the current window end, so they zoom out/in around what is being looked at
                button.setOnAction(e -> {
                    if (days == 0) showRange(fullMin, fullMax, true);
                    else {
                        long end = (long) xAxis.getUpperBound();
                        showRange(Math.max(fullMin, end - days * DAY), end, true);
                    }
                });
                presets.getChildren().add(button);
            }
            windowCount.setStyle("-fx-font-weight: bold;");
            controls = new HBox(6, new Label("From"), fromPicker, new Label("to"), toPicker, presets, windowCount);
            controls.setAlignment(Pos.CENTER_LEFT);

            panSlider.setTooltip(new Tooltip("Slide the time window through the history"));
            panSlider.getStyleClass().add("pan-slider");
            HBox.setHgrow(panSlider, javafx.scene.layout.Priority.ALWAYS);
            Label panHint = new Label();
            panHint.textProperty().bind(Bindings.when(panSlider.disabledProperty())
                    .then("Showing the full history: pick a shorter range (7D, 1M...) or drag-zoom to pan")
                    .otherwise("Drag to move the window back or forward in time"));
            panHint.setStyle("-fx-opacity: 0.75;");
            panRow = new HBox(8, new Label("Time window"), panSlider, panHint);
            panRow.setAlignment(Pos.CENTER_LEFT);
            var css = RatingChartRange.class.getResource("/style/game-analysis.css");
            if (css != null) panRow.getStylesheets().add(css.toExternalForm());
            panSlider.valueProperty().addListener((obs, o, n) -> {
                if (syncing) return;
                long width = (long) (xAxis.getUpperBound() - xAxis.getLowerBound());
                long start = n.longValue();
                showRange(start, start + width, true);
            });
        }

        HBox controls() {
            return controls;
        }

        HBox panRow() {
            return panRow;
        }

        /** Scales the time window by {@code factor} (below 1 zooms in), keeping {@code anchor} where it is on screen. */
        void zoomAt(double anchor, double factor) {
            double lower = xAxis.getLowerBound();
            double upper = xAxis.getUpperBound();
            double width = upper - lower;
            if (width <= 0) return;
            anchor = Math.max(lower, Math.min(upper, anchor));
            double newWidth = Math.max(3600, Math.min(fullMax - fullMin, width * factor));
            if (newWidth == width) return;
            double from = anchor - (anchor - lower) * newWidth / width;
            from = Math.max(fullMin, Math.min(fullMax - newWidth, from));
            showRange(Math.round(from), Math.round(from + newWidth), true);
        }

        private void applyPickers() {
            if (syncing || fromPicker.getValue() == null || toPicker.getValue() == null) return;
            ZoneId zone = ZoneId.systemDefault();
            long from = fromPicker.getValue().atStartOfDay(zone).toEpochSecond();
            long to = toPicker.getValue().plusDays(1).atStartOfDay(zone).toEpochSecond();
            if (to > from && from < fullMax && to > fullMin) {
                showRange(from, to, true);
            } else {
                // No overlap with the loaded history: put the pickers back on the shown range
                showRange((long) xAxis.getLowerBound(), (long) xAxis.getUpperBound(), false);
            }
        }

        /** Shows [from, to]; {@code fitY} false keeps the rating range the caller sets (drag zoom). */
        void showRange(long from, long to, boolean fitY) {
            from = Math.min(Math.max(fullMin, from), fullMax);
            to = Math.min(fullMax, Math.max(to, from + 3600));
            if (to - from < 3600) from = Math.max(fullMin, to - 3600);
            long width = to - from;
            xAxis.setLowerBound(from);
            xAxis.setUpperBound(to);
            xAxis.setTickUnit(width >= 3 * DAY ? Math.max(DAY, (width / 8 / DAY) * DAY) : Math.max(3600L, width / 8));
            syncing = true;
            try {
                ZoneId zone = ZoneId.systemDefault();
                fromPicker.setValue(Instant.ofEpochSecond(from).atZone(zone).toLocalDate());
                toPicker.setValue(Instant.ofEpochSecond(to).atZone(zone).toLocalDate());
                long panRange = (fullMax - fullMin) - width;
                panSlider.setDisable(panRange <= 0);
                panSlider.setMin(fullMin);
                panSlider.setMax(Math.max(fullMin, fullMax - width));
                panSlider.setValue(from);
            } finally {
                syncing = false;
            }
            if (fitY) fitY();
            else updateWindowCount();
        }

        /** Games of the shown leaderboards inside the time window, against all games on the chart. */
        private void updateWindowCount() {
            double lower = xAxis.getLowerBound();
            double upper = xAxis.getUpperBound();
            // A game rated on several shown leaderboards has a point on each; count it once
            Set<Object> inWindow = new HashSet<>();
            Set<Object> onChart = new HashSet<>();
            for (XYChart.Series<Number, Number> series : chart.getData()) {
                if (series.getNode() != null && !series.getNode().isVisible()) continue;
                for (XYChart.Data<Number, Number> data : series.getData()) {
                    Object game = data;
                    if (data.getExtraValue() instanceof RatingChartPoint point) {
                        if (point.afterGame()) continue;
                        String gameId = gameIdOf(point);
                        game = gameId != null ? gameId : point.stats();
                    }
                    onChart.add(game);
                    double x = data.getXValue().doubleValue();
                    if (x >= lower && x <= upper) inWindow.add(game);
                }
            }
            windowCount.setText(String.format("%,d of %,d games in view", inWindow.size(), onChart.size()));
        }

        /** Fits the rating axis to the visible leaderboards' points inside the time window. */
        void fitY() {
            updateWindowCount();
            double lower = xAxis.getLowerBound();
            double upper = xAxis.getUpperBound();
            double min = Double.MAX_VALUE;
            double max = -Double.MAX_VALUE;
            for (XYChart.Series<Number, Number> series : chart.getData()) {
                if (series.getNode() != null && !series.getNode().isVisible()) continue;
                for (XYChart.Data<Number, Number> data : series.getData()) {
                    double x = data.getXValue().doubleValue();
                    if (x < lower || x > upper) continue;
                    min = Math.min(min, data.getYValue().doubleValue());
                    max = Math.max(max, data.getYValue().doubleValue());
                }
            }
            if (min > max) return; // nothing visible: keep the current rating range
            double pad = Math.max(10, (max - min) * 0.05);
            yAxis.setLowerBound(Math.floor(min - pad));
            yAxis.setUpperBound(Math.ceil(max + pad));
            yAxis.setTickUnit(Math.max(1, Math.round((max - min + 2 * pad) / 10)));
        }
    }

    /**
     * Crosshair over the plot area with the date/time under the cursor on the time axis and the rating on the
     * rating axis, so the position stays readable while panning or drag-zooming.
     */
    private static void installRatingChartCrosshair(LineChart<Number, Number> chart, NumberAxis xAxis, NumberAxis yAxis,
                                                    Pane overlay) {
        javafx.scene.shape.Line vertical = new javafx.scene.shape.Line();
        javafx.scene.shape.Line horizontal = new javafx.scene.shape.Line();
        for (javafx.scene.shape.Line line : List.of(vertical, horizontal)) {
            line.setStroke(Color.web("#ffffff", 0.45));
            line.getStrokeDashArray().setAll(4.0, 4.0);
            line.setMouseTransparent(true);
        }
        String tagStyle = "-fx-background-color: #2b5d8f; -fx-text-fill: white; -fx-padding: 1 5 1 5; "
                + "-fx-background-radius: 3; -fx-font-size: 11px;";
        Label dateTag = new Label();
        Label ratingTag = new Label();
        dateTag.setStyle(tagStyle);
        ratingTag.setStyle(tagStyle);
        dateTag.setMouseTransparent(true);
        ratingTag.setMouseTransparent(true);
        List<javafx.scene.Node> parts = List.of(vertical, horizontal, dateTag, ratingTag);
        parts.forEach(part -> part.setVisible(false));
        overlay.getChildren().addAll(parts);
        DateTimeFormatter tagFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

        javafx.event.EventHandler<javafx.scene.input.MouseEvent> track = e -> {
            Point2D onX = xAxis.sceneToLocal(e.getSceneX(), e.getSceneY());
            Point2D onY = yAxis.sceneToLocal(e.getSceneX(), e.getSceneY());
            boolean inPlot = onX.getX() >= 0 && onX.getX() <= xAxis.getWidth()
                    && onY.getY() >= 0 && onY.getY() <= yAxis.getHeight();
            parts.forEach(part -> part.setVisible(inPlot));
            if (!inPlot) return;
            // Plot edges in chart (= overlay) coordinates
            Point2D plotTopLeft = chart.sceneToLocal(xAxis.localToScene(0, 0).getX(), yAxis.localToScene(0, 0).getY());
            double left = plotTopLeft.getX();
            double top = plotTopLeft.getY();
            double right = left + xAxis.getWidth();
            double bottom = top + yAxis.getHeight();
            Point2D mouse = chart.sceneToLocal(e.getSceneX(), e.getSceneY());
            vertical.setStartX(mouse.getX());
            vertical.setEndX(mouse.getX());
            vertical.setStartY(top);
            vertical.setEndY(bottom);
            horizontal.setStartX(left);
            horizontal.setEndX(right);
            horizontal.setStartY(mouse.getY());
            horizontal.setEndY(mouse.getY());

            long epoch = xAxis.getValueForDisplay(onX.getX()).longValue();
            double rating = yAxis.getValueForDisplay(onY.getY()).doubleValue();
            dateTag.setText(Instant.ofEpochSecond(epoch).atZone(ZoneId.systemDefault()).format(tagFormat));
            ratingTag.setText(String.valueOf(Math.round(rating)));
            dateTag.autosize();
            ratingTag.autosize();
            // Date sits on the time axis line, rating on the rating axis line; both stay inside the plot
            dateTag.relocate(Math.max(left, Math.min(right - dateTag.getWidth(), mouse.getX() - dateTag.getWidth() / 2)),
                    bottom - dateTag.getHeight());
            ratingTag.relocate(left, Math.max(top, Math.min(bottom - ratingTag.getHeight(),
                    mouse.getY() - ratingTag.getHeight() / 2)));
        };
        // Filters, so the readout keeps following over the point symbols and during drag-zoom
        chart.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_MOVED, track);
        chart.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_DRAGGED, track);
        chart.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_EXITED, e -> {
            if (e.getTarget() == chart) parts.forEach(part -> part.setVisible(false));
        });
    }

    /** Copies an image of {@code pane} to the clipboard at the screen's output scale, for pasting into forum posts. */
    private static void copyWindowScreenshot(javafx.scene.layout.Region pane, Button feedbackButton, String label) {
        javafx.scene.SnapshotParameters params = new javafx.scene.SnapshotParameters();
        javafx.stage.Window window = pane.getScene() == null ? null : pane.getScene().getWindow();
        double scale = window == null ? 1 : Math.max(1, window.getOutputScaleX());
        params.setTransform(javafx.scene.transform.Transform.scale(scale, scale));
        WritableImage image = pane.snapshot(params, null);
        ClipboardContent content = new ClipboardContent();
        content.putImage(image);
        boolean copied = Clipboard.getSystemClipboard().setContent(content);
        if (!copied) log.warn("Clipboard did not accept the analysis screenshot");

        feedbackButton.setText(copied ? "Copied" : "Copy failed");
        Timeline restore = new Timeline(new KeyFrame(javafx.util.Duration.seconds(1.5),
                e -> feedbackButton.setText(label)));
        restore.play();
    }

    private static void copyToClipboard(String text) {
        ClipboardContent clipboardContent = new ClipboardContent();
        clipboardContent.putString(text);
        Clipboard.getSystemClipboard().setContent(clipboardContent);
    }

    private static String gameIdOf(RatingChartPoint point) {
        return point.stats().getGame() == null ? null : point.stats().getGame().getId();
    }

    /** Points the moderator picked on the rating chart (Ctrl+click, Shift+drag), highlighted with a white ring. */
    private static final class RatingChartSelection {
        private static final String SELECTED_CLASS = "rating-point-selected";
        private final Map<javafx.scene.Node, RatingChartPoint> points = new LinkedHashMap<>();
        private final Set<javafx.scene.Node> selected = new LinkedHashSet<>();
        private final IntegerProperty selectedGameCount = new SimpleIntegerProperty();

        void register(javafx.scene.Node node, RatingChartPoint point, String resultClass) {
            points.put(node, point);
            node.getStyleClass().add("rating-point");
            if (resultClass != null) node.getStyleClass().add(resultClass);
        }

        Map<javafx.scene.Node, RatingChartPoint> points() {
            return points;
        }

        boolean isSelected(javafx.scene.Node node) {
            return selected.contains(node);
        }

        void setSelected(javafx.scene.Node node, boolean select) {
            if (mark(node, select)) publishCount();
        }

        /** Adds the nodes and publishes the new count once. */
        void select(Collection<javafx.scene.Node> nodes) {
            boolean changed = false;
            for (javafx.scene.Node node : nodes) changed |= mark(node, true);
            if (changed) publishCount();
        }

        /** Selects exactly the nodes and publishes the new count once. */
        void replaceWith(Collection<javafx.scene.Node> nodes) {
            Set<javafx.scene.Node> wanted = new HashSet<>(nodes);
            boolean changed = false;
            for (javafx.scene.Node node : new ArrayList<>(selected)) {
                if (!wanted.contains(node)) changed |= mark(node, false);
            }
            for (javafx.scene.Node node : nodes) changed |= mark(node, true);
            if (changed) publishCount();
        }

        void clear() {
            replaceWith(List.of());
        }

        private boolean mark(javafx.scene.Node node, boolean select) {
            if (!points.containsKey(node) || (select ? !selected.add(node) : !selected.remove(node))) return false;
            if (select) node.getStyleClass().add(SELECTED_CLASS);
            else node.getStyleClass().remove(SELECTED_CLASS);
            return true;
        }

        private void publishCount() {
            selectedGameCount.set(selectedGameIds().size());
        }

        /** Distinct game ids of the selected points, oldest game first. */
        List<String> selectedGameIds() {
            return selected.stream()
                    .map(points::get)
                    .sorted(Comparator.comparing((RatingChartPoint p) -> gameTime(p.stats()),
                            Comparator.nullsLast(Comparator.naturalOrder())))
                    .map(UserManagementController::gameIdOf)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
        }

        IntegerProperty selectedGameCountProperty() {
            return selectedGameCount;
        }

        /** Distinct games of the selected points, oldest first. */
        List<GamePlayerStatsFX> selectedGames() {
            Set<GamePlayerStatsFX> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            return selected.stream()
                    .map(points::get)
                    .map(RatingChartPoint::stats)
                    .filter(seen::add)
                    .sorted(Comparator.comparing(UserManagementController::gameTime,
                            Comparator.nullsLast(Comparator.naturalOrder())))
                    .toList();
        }
    }

    private record RatingChartContext(Label status, String idleHint, BooleanProperty replayStarting,
                                      RatingChartSelection selection, Tooltip hoverTip) {
    }

    private ContextMenu ratingChartSelectionMenu(RatingChartSelection selection) {
        int count = selection.selectedGameCountProperty().get();
        MenuItem copySelected = new MenuItem(String.format("Copy %d Selected Game IDs", count));
        copySelected.setDisable(count == 0);
        copySelected.setOnAction(e -> copyToClipboard(String.join(", ", selection.selectedGameIds())));
        MenuItem clear = new MenuItem("Clear Selection");
        clear.setDisable(count == 0);
        clear.setOnAction(e -> selection.clear());
        return new ContextMenu(copySelected, clear);
    }

    private void decorateRatingChartPoint(javafx.scene.Node node, RatingChartPoint point, RatingChartContext context) {
        Integer before = displayedRating(point.journal().getMeanBefore(), point.journal().getDeviationBefore());
        Integer after = displayedRating(point.journal().getMeanAfter(), point.journal().getDeviationAfter());
        String resultClass = point.afterGame() || before == null || after == null || before.equals(after) ? null
                : after > before ? "rating-point-win" : "rating-point-loss";
        context.selection().register(node, point, resultClass);
        node.setCursor(javafx.scene.Cursor.HAND);
        Label status = context.status();
        // One tooltip for the whole chart, text built on hover: a Tooltip per point makes large histories freeze
        node.setOnMouseEntered(e -> {
            node.setScaleX(2);
            node.setScaleY(2);
            node.toFront();
            String description = describeRatingChartPoint(point);
            if (!context.replayStarting().get()) status.setText(description);
            context.hoverTip().setText(description.replace(" | ", "\n")
                    + "\nClick: start replay | Ctrl+click: select | Right-click: menu");
            context.hoverTip().show(node, e.getScreenX() + 14, e.getScreenY() + 14);
        });
        node.setOnMouseExited(e -> {
            node.setScaleX(1);
            node.setScaleY(1);
            context.hoverTip().hide();
            if (!context.replayStarting().get()) status.setText(context.idleHint());
        });
        // Keep clicks on points from starting the drag-zoom selection or resetting the zoom
        node.setOnMousePressed(javafx.event.Event::consume);
        node.setOnMouseReleased(javafx.event.Event::consume);
        node.setOnMouseClicked(e -> {
            e.consume();
            if (e.getButton() != javafx.scene.input.MouseButton.PRIMARY || e.getClickCount() != 1) return;
            if (e.isShortcutDown()) {
                context.selection().setSelected(node, !context.selection().isSelected(node));
            } else {
                startReplayOf(point.stats(), status.textProperty(), context.idleHint(), context.replayStarting());
            }
        });
        node.setOnContextMenuRequested(e -> {
            e.consume();
            String gameId = gameIdOf(point);
            MenuItem start = new MenuItem("Start Replay " + (gameId == null ? "" : gameId));
            start.setDisable(gameId == null || context.replayStarting().get());
            start.setOnAction(a -> startReplayOf(point.stats(), status.textProperty(), context.idleHint(),
                    context.replayStarting()));
            MenuItem copyId = new MenuItem("Copy Game ID");
            copyId.setDisable(gameId == null);
            copyId.setOnAction(a -> copyToClipboard(gameId));
            boolean selected = context.selection().isSelected(node);
            MenuItem toggle = new MenuItem(selected ? "Remove from Selection" : "Add to Selection");
            toggle.setOnAction(a -> context.selection().setSelected(node, !selected));
            ContextMenu menu = ratingChartSelectionMenu(context.selection());
            menu.getItems().addAll(0, List.of(start, copyId, toggle, new SeparatorMenuItem()));
            menu.show(node, e.getScreenX(), e.getScreenY());
        });
    }

    // Co-Players game sources: each tab fills its own, so they never overwrite each other
    private static final String SCOPE_SELECTED = "Selected games";
    private static final String SCOPE_DROP = "Selected drop (Drop Flags)";
    private static final String SCOPE_SWING = "Rating swing (Rating Swings)";
    private static final String SCOPE_REPORTED = "Reported games";
    private static final String SCOPE_ALL = "All loaded games";
    private static final Map<String, String> SCOPE_HINTS = Map.of(
            SCOPE_SELECTED, "Empty: select games in any game list (Ctrl/Shift+click) or on the chart (Ctrl+click, Shift+drag).",
            SCOPE_DROP, "Empty: select a drop on the Drop Flags tab.",
            SCOPE_SWING, "Empty: the Rating Swings tab found no swing with its settings.",
            SCOPE_REPORTED, "Empty: paste game IDs on the Reported Games tab and press Analyze.",
            SCOPE_ALL, "No games loaded.");

    private record CoPlayerView(VBox content, java.util.function.Consumer<String> analyze) {
    }

    /**
     * Players of games with their ratings, loaded once per analysis dialog and shared by the Reported Games and
     * Co-Players tabs. Only touched on the FX thread.
     */
    private final class ParticipantCache {
        private final Map<String, List<GameHistoryPatterns.Participant>> byGame = new HashMap<>();

        long missingCount(Collection<String> gameIds) {
            return gameIds.stream().filter(id -> !byGame.containsKey(id)).distinct().count();
        }

        /** Loads the games not cached yet; completes on the FX thread once they are in the cache. */
        CompletableFuture<Void> load(Collection<String> gameIds, java.util.function.IntConsumer processedGames) {
            List<String> missing = gameIds.stream().filter(id -> !byGame.containsKey(id)).distinct().toList();
            CompletableFuture<Void> done = new CompletableFuture<>();
            if (missing.isEmpty()) {
                done.complete(null);
                return done;
            }
            CompletableFuture.supplyAsync(() -> userService.getGameParticipants(missing, processedGames))
                    .whenComplete((dtos, error) -> Platform.runLater(() -> {
                        if (error != null) {
                            done.completeExceptionally(error);
                            return;
                        }
                        Map<String, List<GameHistoryPatterns.Participant>> loaded = new HashMap<>();
                        missing.forEach(id -> loaded.put(id, new ArrayList<>()));
                        for (com.faforever.commons.api.dto.GamePlayerStats dto : dtos) {
                            if (dto.getGame() == null) continue;
                            loaded.computeIfAbsent(dto.getGame().getId(), id -> new ArrayList<>()).add(toParticipant(dto));
                        }
                        // A concurrent load of the same games may have finished first; keep its lists
                        loaded.forEach(byGame::putIfAbsent);
                        done.complete(null);
                    }));
            return done;
        }

        List<GameHistoryPatterns.Participant> of(String gameId) {
            return byGame.getOrDefault(gameId, List.of());
        }
    }

    /** AI players get a null player id: they count for team odds but never as co-players. */
    private static GameHistoryPatterns.Participant toParticipant(com.faforever.commons.api.dto.GamePlayerStats dto) {
        String playerId = dto.isAi() || dto.getPlayer() == null ? null : dto.getPlayer().getId();
        String login = dto.isAi() || dto.getPlayer() == null ? null : dto.getPlayer().getLogin();
        Double meanBefore = null, deviationBefore = null;
        Integer change = null;
        List<com.faforever.commons.api.dto.LeaderboardRatingJournal> journals = dto.getLeaderboardRatingJournals();
        if (journals != null && !journals.isEmpty()) {
            var journal = journals.getFirst();
            meanBefore = journal.getMeanBefore();
            deviationBefore = journal.getDeviationBefore();
            Integer before = displayedRating(journal.getMeanBefore(), journal.getDeviationBefore());
            Integer after = displayedRating(journal.getMeanAfter(), journal.getDeviationAfter());
            change = before == null || after == null ? null : after - before;
        }
        return new GameHistoryPatterns.Participant(dto.getGame().getId(), playerId, login, (int) dto.getTeam(),
                meanBefore, deviationBefore, change);
    }

    /**
     * Rating points per leaderboard, oldest game first. Ratings of different leaderboards are not comparable, and a
     * game can carry a rating journal for several leaderboards, so every journal is used, not only the first.
     */
    private static Map<String, List<GameHistoryPatterns.RatingPoint<GamePlayerStatsFX>>> ratingPointsByLeaderboard(
            List<GamePlayerStatsFX> newestFirst) {
        List<GamePlayerStatsFX> chronological = new ArrayList<>(newestFirst);
        Collections.reverse(chronological);
        Map<String, List<GameHistoryPatterns.RatingPoint<GamePlayerStatsFX>>> byLeaderboard = new LinkedHashMap<>();
        for (GamePlayerStatsFX g : chronological) {
            for (LeaderboardRatingJournalFX journal : g.getLeaderboardRatingJournals()) {
                Integer before = displayedRating(journal.getMeanBefore(), journal.getDeviationBefore());
                Integer after = displayedRating(journal.getMeanAfter(), journal.getDeviationAfter());
                if (before == null || after == null) continue;
                byLeaderboard.computeIfAbsent(leaderboardName(journal.getLeaderboard()), k -> new ArrayList<>())
                        .add(new GameHistoryPatterns.RatingPoint<>(g, before, after, gameTime(g)));
            }
        }
        // Swing windows are measured on gameTime (score time), so order by it too; the sort is stable on ties
        byLeaderboard.values().forEach(points -> points.sort(Comparator.comparing(
                GameHistoryPatterns.RatingPoint::time, Comparator.nullsFirst(Comparator.naturalOrder()))));
        return byLeaderboard;
    }

    private static Duration gameDuration(GamePlayerStatsFX stats) {
        GameFX game = stats.getGame();
        return game == null || game.getStartTime() == null || game.getEndTime() == null
                ? null : Duration.between(game.getStartTime(), game.getEndTime());
    }

    /** A flagged drop with the signals that make it worth a closer look. */
    private record DropFlag(String leaderboard, GameHistoryPatterns.DropEpisode<GamePlayerStatsFX> episode,
                            List<GamePlayerStatsFX> games, int wins, int losses, int shortLosses, int invalid,
                            List<String> signals) {
        int drop() {
            return -episode.swing().change();
        }
    }

    /** Drop episodes over all leaderboards with the current Drop Flags settings, most suspicious first. */
    private List<DropFlag> computeDropFlags(List<GamePlayerStatsFX> newestFirst) {
        LocalPreferences.TabUserManagement prefs = localPreferences.getTabUserManagement();
        int shortMinutes = prefs.getDropFlagShortGameMinutes();
        List<DropFlag> flags = new ArrayList<>();
        ratingPointsByLeaderboard(newestFirst).forEach((leaderboard, points) -> {
            for (var episode : GameHistoryPatterns.dropEpisodes(points, prefs.getDropFlagMinPoints(),
                    prefs.getDropFlagMaxGames(), null)) {
                List<GameHistoryPatterns.RatingPoint<GamePlayerStatsFX>> pts = episode.swing().points();
                List<GamePlayerStatsFX> games = pts.stream().map(GameHistoryPatterns.RatingPoint::item).toList();
                int wins = (int) pts.stream().filter(p -> p.after() > p.before()).count();
                List<GamePlayerStatsFX> lostGames = pts.stream().filter(p -> p.after() < p.before())
                        .map(GameHistoryPatterns.RatingPoint::item).toList();
                int shortLosses = (int) lostGames.stream().map(UserManagementController::gameDuration)
                        .filter(d -> d != null && d.toMinutes() < shortMinutes).count();
                int invalid = (int) games.stream().filter(g -> g.getGame() != null && g.getGame().getValidity() != null
                        && g.getGame().getValidity() != Validity.VALID).count();
                int drop = -episode.swing().change();
                List<String> signals = new ArrayList<>();
                if (games.size() >= 5 && lostGames.size() >= 0.8 * games.size()) {
                    signals.add(String.format("%.0f%% losses", 100.0 * lostGames.size() / games.size()));
                }
                if (!lostGames.isEmpty() && shortLosses >= Math.max(2, 0.3 * lostGames.size())) {
                    signals.add(shortLosses + " losses under " + shortMinutes + " min");
                }
                if (invalid >= Math.max(2, 0.3 * games.size())) {
                    signals.add(invalid + " invalid games");
                }
                if (episode.rebound() != null && episode.rebound() >= 0.5 * drop) {
                    signals.add("rebounds +" + episode.rebound());
                }
                flags.add(new DropFlag(leaderboard, episode, games, wins, lostGames.size(), shortLosses, invalid, signals));
            }
        });
        flags.sort(Comparator.comparingInt((DropFlag f) -> f.signals().size()).reversed()
                .thenComparing(Comparator.comparingInt(DropFlag::drop).reversed()));
        return flags;
    }

    private VBox buildDropFlagsTab(List<GamePlayerStatsFX> newestFirst, Runnable onSettingsChanged,
                                   java.util.function.Consumer<List<GamePlayerStatsFX>> showOnChart,
                                   ObjectProperty<List<GamePlayerStatsFX>> selectedDropGames,
                                   ObjectProperty<List<GamePlayerStatsFX>> selectedGames,
                                   Runnable checkCoPlayers) {
        LocalPreferences.TabUserManagement prefs = localPreferences.getTabUserManagement();
        Spinner<Integer> minPoints = new Spinner<>(new SpinnerValueFactory.IntegerSpinnerValueFactory(
                10, 2000, prefs.getDropFlagMinPoints(), 10));
        Spinner<Integer> maxGames = new Spinner<>(new SpinnerValueFactory.IntegerSpinnerValueFactory(
                2, 1000, prefs.getDropFlagMaxGames(), 5));
        Spinner<Integer> shortMinutes = new Spinner<>(new SpinnerValueFactory.IntegerSpinnerValueFactory(
                1, 60, prefs.getDropFlagShortGameMinutes(), 1));
        for (Spinner<Integer> sp : List.of(minPoints, maxGames, shortMinutes)) {
            sp.setEditable(true);
            sp.setPrefWidth(85);
        }
        HBox controls = new HBox(8, new Label("Flag drops of at least"), minPoints, new Label("points within"),
                maxGames, new Label("games | short game under"), shortMinutes, new Label("min"));
        controls.setAlignment(Pos.CENTER_LEFT);

        DateTimeFormatter dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        TableView<DropFlag> flagTable = new TableView<>();
        flagTable.setPlaceholder(new Label("No drops above the threshold."));
        flagTable.setPrefHeight(200);
        flagTable.getColumns().addAll(List.of(
                dropFlagColumn("Leaderboard", 110, DropFlag::leaderboard),
                dropFlagColumn("Period", 170, f -> {
                    OffsetDateTime from = f.episode().swing().points().getFirst().time();
                    OffsetDateTime to = f.episode().swing().points().getLast().time();
                    return (from == null ? "?" : from.format(dateFormat)) + " → " + (to == null ? "?" : to.format(dateFormat));
                }),
                dropFlagColumn("Rating", 95, f -> f.episode().swing().startRating() + " → " + f.episode().swing().endRating()),
                dropFlagColumn("Drop", 55, f -> "-" + f.drop()),
                dropFlagColumn("Games", 55, f -> String.valueOf(f.games().size())),
                dropFlagColumn("W-L", 55, f -> f.wins() + "-" + f.losses()),
                dropFlagColumn("Short losses", 85, f -> String.valueOf(f.shortLosses())),
                dropFlagColumn("Invalid", 60, f -> String.valueOf(f.invalid())),
                dropFlagColumn("Rebound", 65, f -> f.episode().rebound() == null ? "-" : String.format("%+d", f.episode().rebound())),
                dropFlagColumn("Signals", 260, f -> f.signals().isEmpty() ? "none" : String.join(", ", f.signals()))));
        sortNumerically(flagTable, "Rating", "Drop", "Games", "W-L", "Short losses", "Invalid", "Rebound");
        flagTable.setRowFactory(tv -> new TableRow<>() {
            @Override
            protected void updateItem(DropFlag item, boolean empty) {
                super.updateItem(item, empty);
                setStyle(!empty && item != null && !item.signals().isEmpty() ? "-fx-font-weight: bold;" : "");
            }
        });

        TableView<GamePlayerStatsFX> games = buildIndicatorGamesTable();
        games.setPlaceholder(new Label("Select a flagged drop to list its games."));
        flagTable.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> {
            games.getItems().setAll(n == null ? List.of() : n.games());
            selectedDropGames.set(n == null ? List.of() : n.games());
        });
        Button showOnChartButton = new Button("Show on Chart");
        Button coPlayersButton = new Button("Check Co-Players");
        showOnChartButton.disableProperty().bind(flagTable.getSelectionModel().selectedItemProperty().isNull());
        coPlayersButton.disableProperty().bind(flagTable.getSelectionModel().selectedItemProperty().isNull());
        showOnChartButton.setOnAction(e -> showOnChart.accept(flagTable.getSelectionModel().getSelectedItem().games()));
        coPlayersButton.setOnAction(e -> checkCoPlayers.run());
        HBox actions = new HBox(8, buildGameTableActions(games, selectedGames), showOnChartButton, coPlayersButton);
        actions.setAlignment(Pos.CENTER_LEFT);

        Label summary = new Label();
        Runnable recompute = () -> {
            List<DropFlag> flags = computeDropFlags(newestFirst);
            flagTable.getItems().setAll(flags);
            long withSignals = flags.stream().filter(f -> !f.signals().isEmpty()).count();
            summary.setText(String.format("%d drops found, %d with signals (bold). Signals: 80%%+ losses, "
                    + "30%%+ short losses, 30%%+ invalid games, or a rebound of half the drop within the window.",
                    flags.size(), withSignals));
            if (!flags.isEmpty()) flagTable.getSelectionModel().selectFirst();
        };
        minPoints.valueProperty().addListener((obs, o, n) -> { prefs.setDropFlagMinPoints(n); recompute.run(); onSettingsChanged.run(); });
        maxGames.valueProperty().addListener((obs, o, n) -> { prefs.setDropFlagMaxGames(n); recompute.run(); onSettingsChanged.run(); });
        shortMinutes.valueProperty().addListener((obs, o, n) -> { prefs.setDropFlagShortGameMinutes(n); recompute.run(); onSettingsChanged.run(); });
        recompute.run();
        summary.setWrapText(true);

        VBox content = new VBox(8, controls, summary, flagTable, actions, games);
        content.setPadding(new Insets(12));
        VBox.setVgrow(flagTable, javafx.scene.layout.Priority.ALWAYS);
        VBox.setVgrow(games, javafx.scene.layout.Priority.ALWAYS);
        return content;
    }

    /** Cell values are formatted text; sort the named columns by number instead of alphabetically. */
    @SuppressWarnings("unchecked")
    private static void sortNumerically(TableView<?> table, String... columnTitles) {
        Set<String> titles = Set.of(columnTitles);
        for (TableColumn<?, ?> column : table.getColumns()) {
            if (titles.contains(column.getText())) {
                ((TableColumn<?, String>) column).setComparator(GameHistoryPatterns.NUMERIC_TEXT_ORDER);
            }
        }
    }

    /**
     * Reported Games: paste the game ids from a report and see each game in the context of the history (drop it belongs
     * to, how big the loss was compared to all others, that day's session) before watching replays.
     */
    private VBox buildReportedGamesTab(Dialog<?> dialog, PlayerFX player, List<GamePlayerStatsFX> newestFirst,
                                       OffsetDateTime loadedFrom,
                                       java.util.function.Consumer<List<GamePlayerStatsFX>> showOnChart,
                                       ObjectProperty<List<GamePlayerStatsFX>> reportedGames,
                                       ObjectProperty<List<GamePlayerStatsFX>> selectedGames,
                                       Runnable checkCoPlayers, ParticipantCache participantCache) {
        TextField idsField = new TextField();
        idsField.setPromptText("Game IDs from the report, e.g. #27741211 #27775170 27775261");
        HBox.setHgrow(idsField, javafx.scene.layout.Priority.ALWAYS);
        Button analyzeButton = new Button("Analyze");
        analyzeButton.setMinWidth(Region.USE_PREF_SIZE);
        HBox inputRow = new HBox(8, new Label("Reported games"), idsField, analyzeButton);
        inputRow.setAlignment(Pos.CENTER_LEFT);

        TextArea details = new TextArea();
        details.setEditable(false);
        details.setWrapText(false);
        details.setStyle("-fx-font-family: monospace; -fx-font-size: 12;");
        details.setPrefHeight(220);

        TableView<GamePlayerStatsFX> table = buildIndicatorGamesTable();
        table.setPlaceholder(new Label("Paste game IDs and press Analyze."));
        Button showOnChartButton = new Button("Show on Chart");
        Button coPlayersButton = new Button("Check Shared Players");
        showOnChartButton.disableProperty().bind(Bindings.isEmpty(table.getItems()));
        coPlayersButton.disableProperty().bind(Bindings.isEmpty(table.getItems()));
        showOnChartButton.setOnAction(e -> showOnChart.accept(List.copyOf(table.getItems())));
        coPlayersButton.setOnAction(e -> checkCoPlayers.run());
        HBox actions = new HBox(8, buildGameTableActions(table, selectedGames), showOnChartButton, coPlayersButton);
        actions.setAlignment(Pos.CENTER_LEFT);

        Map<String, GamePlayerStatsFX> byId = new HashMap<>();
        for (GamePlayerStatsFX g : newestFirst) {
            if (g.getGame() != null && g.getGame().getId() != null) byId.putIfAbsent(g.getGame().getId(), g);
        }
        DateTimeFormatter timeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
        DateTimeFormatter dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd");

        // Bumped on every Analyze so a slow player load cannot overwrite a newer result
        int[] generation = {0};
        Runnable analyze = () -> {
            int run = ++generation[0];
            List<String> ids = GameHistoryPatterns.parseGameIds(idsField.getText());
            if (ids.isEmpty()) {
                details.setText("No game IDs found in the text.");
                table.getItems().clear();
                reportedGames.set(List.of());
                return;
            }
            // All rated losses, biggest first, to rank each reported loss against the player's normal losses
            List<Integer> allLosses = newestFirst.stream()
                    .map(GamePlayerStatsFX::getRatingChange).filter(Objects::nonNull)
                    .map(Number::intValue).filter(c -> c < 0).sorted().toList();
            List<DropFlag> dropFlags = computeDropFlags(newestFirst);

            // One text block per pasted id; the team odds line is added to a block once the players are loaded
            List<Map.Entry<GamePlayerStatsFX, String>> blocks = new ArrayList<>();
            List<GamePlayerStatsFX> found = new ArrayList<>();
            for (String id : ids) {
                StringBuilder text = new StringBuilder();
                GamePlayerStatsFX g = byId.get(id);
                if (g == null) {
                    text.append(String.format("%s  NOT IN THE LOADED GAMES (raise the game count or check the player)%n", id));
                    blocks.add(new AbstractMap.SimpleImmutableEntry<>(null, text.toString()));
                    continue;
                }
                found.add(g);
                GameFX game = g.getGame();
                OffsetDateTime time = gameTime(g);
                Number change = g.getRatingChange();
                Duration duration = gameDuration(g);
                text.append(String.format("%s  %s | %s | %s | %s | %s%n", id,
                        time == null ? "?" : time.format(timeFormat),
                        change == null ? "unrated" : String.format("%+d (%d → %d)", change.intValue(), g.getBeforeRating(), g.getAfterRating()),
                        duration == null ? "length ?" : String.format("%d:%02d", duration.toMinutes(), duration.toSecondsPart()),
                        game.getValidity() == null ? "?" : game.getValidity().name(),
                        game.getName() == null ? "" : game.getName()));
                if (change != null && change.intValue() < 0) {
                    long bigger = allLosses.stream().filter(c -> c < change.intValue()).count();
                    double median = allLosses.isEmpty() ? 0 : allLosses.get(allLosses.size() / 2);
                    text.append(String.format("    Loss size: #%d of %d rated losses (typical loss %.0f)%n",
                            bigger + 1, allLosses.size(), median));
                }
                if (duration != null && duration.toMinutes() < localPreferences.getTabUserManagement().getDropFlagShortGameMinutes()) {
                    text.append("    Short game: ended early, check for leaving or not playing\n");
                }
                dropFlags.stream().filter(f -> f.games().contains(g)).findFirst().ifPresentOrElse(f -> text.append(String.format(
                                "    In flagged drop: %s %s → %s, %d → %d (-%d) over %d games, %s%n",
                                f.leaderboard(),
                                f.episode().swing().points().getFirst().time() == null ? "?" : f.episode().swing().points().getFirst().time().format(dateFormat),
                                f.episode().swing().points().getLast().time() == null ? "?" : f.episode().swing().points().getLast().time().format(dateFormat),
                                f.episode().swing().startRating(), f.episode().swing().endRating(), f.drop(), f.games().size(),
                                f.signals().isEmpty() ? "no warning signs" : "signs: " + String.join(", ", f.signals()))),
                        () -> text.append("    Not part of a flagged drop\n"));
                if (time != null) {
                    // The rest of that day's session shows whether the loss was part of a run
                    List<GamePlayerStatsFX> sameDay = newestFirst.stream().filter(o -> {
                        OffsetDateTime t = gameTime(o);
                        return t != null && t.toLocalDate().equals(time.toLocalDate());
                    }).toList();
                    long dayWins = sameDay.stream().filter(o -> o.getRatingChange() != null && o.getRatingChange().intValue() > 0).count();
                    long dayLosses = sameDay.stream().filter(o -> o.getRatingChange() != null && o.getRatingChange().intValue() < 0).count();
                    int dayChange = sameDay.stream().filter(o -> o.getRatingChange() != null).mapToInt(o -> o.getRatingChange().intValue()).sum();
                    text.append(String.format("    That day: %d games, %d-%d, %+d rating%n", sameDay.size(), dayWins, dayLosses, dayChange));
                }
                blocks.add(new AbstractMap.SimpleImmutableEntry<>(g, text.toString()));
            }
            String summary = reportedGamesSummary(found, ids.size(), newestFirst, loadedFrom);
            String footer = found.size() > 1 ? String.format("%d of %d reported games found. Next: Check Shared Players for "
                    + "someone in all of them (Share = 100%%), then watch the replays.%n", found.size(), ids.size()) : "";
            java.util.function.BiFunction<String, Map<GamePlayerStatsFX, String>, String> render = (oddsSection, oddsLines) -> {
                StringBuilder out = new StringBuilder(summary).append(oddsSection).append('\n');
                for (var block : blocks) {
                    out.append(block.getValue());
                    String odds = block.getKey() == null ? null : oddsLines.get(block.getKey());
                    if (odds != null) out.append(odds).append('\n');
                    out.append('\n');
                }
                return out.append(footer).toString();
            };
            table.getItems().setAll(found);
            reportedGames.set(List.copyOf(found));
            if (found.isEmpty()) {
                details.setText(render.apply("", Map.of()));
                return;
            }
            List<String> foundIds = found.stream().map(g -> g.getGame().getId()).toList();
            details.setText(render.apply(String.format("    Team odds and repeated opponents: loading players of %d games...%n",
                    participantCache.missingCount(foundIds)), Map.of()));
            participantCache.load(foundIds, processed -> { }).whenComplete((ignored, error) -> {
                if (run != generation[0] || !dialog.isShowing()) return;
                if (error != null) {
                    log.warn("Could not load players of reported games for player {}", player.getId(), error);
                    details.setText(render.apply("    Team odds: could not load the players of these games. Press Analyze to retry.\n",
                            Map.of()));
                    return;
                }
                Map<GamePlayerStatsFX, String> oddsLines = new IdentityHashMap<>();
                String section = reportedTeamOdds(found, player.getId(), participantCache, oddsLines);
                details.setText(render.apply(section, oddsLines));
            });
        };
        analyzeButton.setOnAction(e -> analyze.run());
        idsField.setOnAction(e -> analyze.run());

        VBox content = new VBox(8, inputRow, details, actions, table);
        content.setPadding(new Insets(12));
        VBox.setVgrow(details, javafx.scene.layout.Priority.ALWAYS);
        VBox.setVgrow(table, javafx.scene.layout.Priority.ALWAYS);
        return content;
    }

    /** Days compared before the first and after the last reported game. */
    private static final int REPORT_CONTEXT_DAYS = 30;
    /** Win chance from which a lost game counts as lost as the favourite. */
    private static final double FAVOURITE_WIN_CHANCE = 0.6;

    /** True for a win, false for a loss, null when unknown. Falls back to the rating change when the result is missing. */
    private static Boolean wonGame(GamePlayerStatsFX g) {
        if (g.getResult() == GameOutcome.VICTORY) return true;
        if (g.getResult() == GameOutcome.DEFEAT) return false;
        if (g.getResult() != null && g.getResult() != GameOutcome.UNKNOWN) return null;
        Number change = g.getRatingChange();
        return change == null || change.intValue() == 0 ? null : change.intValue() > 0;
    }

    /** "35%" for ordinary chances, "1 in 4,300,000" for small ones, "2.3e-15" below one in a billion. */
    private static String formatChance(double p) {
        if (p >= 0.01) return String.format("%.0f%%", p * 100);
        if (p <= 0) return "practically zero";
        // The reciprocal of a tiny chance overflows to infinity (e.g. 1e-311)
        if (p < 1e-9) return String.format("%.1e", p);
        return String.format("1 in %,.0f", 1 / p);
    }

    private static String periodLine(String label, List<GamePlayerStatsFX> games) {
        long wins = games.stream().filter(g -> Boolean.TRUE.equals(wonGame(g))).count();
        long losses = games.stream().filter(g -> Boolean.FALSE.equals(wonGame(g))).count();
        int change = games.stream().map(GamePlayerStatsFX::getRatingChange).filter(Objects::nonNull)
                .mapToInt(Number::intValue).sum();
        return String.format("%s: %d games, %d-%d, %+d rating", label, games.size(), wins, losses, change);
    }

    /**
     * Summary over all found reported games: their result against the player's normal win rate, the
     * {@value #REPORT_CONTEXT_DAYS} days before and after them, and how fast the rating came back.
     */
    private static String reportedGamesSummary(List<GamePlayerStatsFX> found, int requested,
                                               List<GamePlayerStatsFX> newestFirst, OffsetDateTime loadedFrom) {
        if (found.isEmpty()) return "";
        StringBuilder text = new StringBuilder(String.format("SUMMARY of %d reported games (%d found)%n", requested, found.size()));
        Set<GamePlayerStatsFX> reported = Collections.newSetFromMap(new IdentityHashMap<>());
        reported.addAll(found);
        int wins = (int) found.stream().filter(g -> Boolean.TRUE.equals(wonGame(g))).count();
        int decided = (int) found.stream().filter(g -> wonGame(g) != null).count();
        int otherWins = (int) newestFirst.stream().filter(g -> !reported.contains(g) && Boolean.TRUE.equals(wonGame(g))).count();
        int otherDecided = (int) newestFirst.stream().filter(g -> !reported.contains(g) && wonGame(g) != null).count();
        text.append(String.format("    Result: %d-%d (%s won) | other loaded games: %d-%d (%s won)%n",
                wins, decided - wins, decided == 0 ? "-" : String.format("%.0f%%", 100.0 * wins / decided),
                otherWins, otherDecided - otherWins,
                otherDecided == 0 ? "-" : String.format("%.0f%%", 100.0 * otherWins / otherDecided)));
        if (decided > 0 && otherDecided >= 10) {
            double rate = (double) otherWins / otherDecided;
            if (wins < decided * rate) {
                text.append(String.format("    Chance of %d or fewer wins in %d games at the normal %.0f%% win rate: %s%n",
                        wins, decided, rate * 100, formatChance(GameHistoryPatterns.binomialAtMost(decided, wins, rate))));
            } else {
                text.append("    Reported games were won at or above the normal win rate\n");
            }
        }

        List<OffsetDateTime> times = found.stream().map(UserManagementController::gameTime).filter(Objects::nonNull).sorted().toList();
        if (!times.isEmpty()) {
            OffsetDateTime first = times.getFirst();
            OffsetDateTime last = times.getLast();
            List<GamePlayerStatsFX> before = new ArrayList<>(), during = new ArrayList<>(), after = new ArrayList<>();
            for (GamePlayerStatsFX g : newestFirst) {
                OffsetDateTime t = gameTime(g);
                if (t == null) continue;
                if (t.isBefore(first)) {
                    if (!t.isBefore(first.minusDays(REPORT_CONTEXT_DAYS))) before.add(g);
                } else if (t.isAfter(last)) {
                    if (!t.isAfter(last.plusDays(REPORT_CONTEXT_DAYS))) after.add(g);
                } else {
                    during.add(g);
                }
            }
            DateTimeFormatter day = DateTimeFormatter.ofPattern("yyyy-MM-dd");
            // Totals only cover what was loaded; say so when a window reaches past the loaded range or into the future
            OffsetDateTime beforeStart = first.minusDays(REPORT_CONTEXT_DAYS);
            String beforeLabel = REPORT_CONTEXT_DAYS + " days before" + (loadedFrom != null && loadedFrom.isAfter(beforeStart)
                    ? (loadedFrom.isBefore(first) ? " (incomplete: loaded from " + loadedFrom.format(day) + ")"
                    : " (not loaded)") : "");
            String afterLabel = REPORT_CONTEXT_DAYS + " days after"
                    + (last.plusDays(REPORT_CONTEXT_DAYS).isAfter(OffsetDateTime.now()) ? " (to date)" : "");
            text.append("    ").append(periodLine(beforeLabel, before)).append('\n');
            text.append("    ").append(periodLine("Reported span " + first.format(day) + " → " + last.format(day)
                    + " (all games)", during)).append('\n');
            text.append("    ").append(periodLine(afterLabel, after)).append('\n');
        }
        text.append(reportedRecovery(reported, newestFirst));
        return text.toString();
    }

    /** On the leaderboard most reported games were rated in: rating before the first, after the last, and the way back. */
    private static String reportedRecovery(Set<GamePlayerStatsFX> reported, List<GamePlayerStatsFX> newestFirst) {
        String leaderboard = null;
        List<GameHistoryPatterns.RatingPoint<GamePlayerStatsFX>> points = null;
        long most = 0;
        for (var entry : ratingPointsByLeaderboard(newestFirst).entrySet()) {
            long count = entry.getValue().stream().filter(p -> reported.contains(p.item())).count();
            if (count > most) {
                most = count;
                leaderboard = entry.getKey();
                points = entry.getValue();
            }
        }
        if (points == null) return "";
        // Position of every game in play order, so the report's real first and last game count even when unrated
        Map<GamePlayerStatsFX, Integer> order = new IdentityHashMap<>();
        for (int i = 0; i < newestFirst.size(); i++) order.put(newestFirst.get(i), newestFirst.size() - 1 - i);
        int firstReported = reported.stream().mapToInt(order::get).min().orElseThrow();
        int lastReported = reported.stream().mapToInt(order::get).max().orElseThrow();
        int firstIndex = -1, lastIndex = -1;
        for (int i = 0; i < points.size(); i++) {
            if (reported.contains(points.get(i).item())) {
                if (firstIndex < 0) firstIndex = i;
                lastIndex = i;
            }
        }
        int start = points.get(firstIndex).before();
        int end = points.get(lastIndex).after();
        boolean startIsFirstGame = order.get(points.get(firstIndex).item()) == firstReported;
        boolean endIsLastGame = order.get(points.get(lastIndex).item()) == lastReported;
        StringBuilder text = new StringBuilder(String.format("    %s: %d %s, %d %s (%+d)", leaderboard,
                start, startIsFirstGame ? "before the first reported game" : "before its first rated reported game",
                end, endIsLastGame ? "after the last" : "after its last rated reported game", end - start));
        if (end >= start) return text.append('\n').toString();
        // Recovery only counts games played after the whole report, rated or not
        List<GameHistoryPatterns.RatingPoint<GamePlayerStatsFX>> later = points.stream()
                .filter(p -> order.get(p.item()) > lastReported).toList();
        if (later.isEmpty()) return text.append("; no rated games after the report\n").toString();
        for (int j = 0; j < later.size(); j++) {
            if (later.get(j).after() >= start) {
                OffsetDateTime when = later.get(j).time();
                return text.append(String.format("; back to %d after %d games%s%n", start, j + 1,
                        when == null ? "" : " (" + when.format(DateTimeFormatter.ofPattern("yyyy-MM-dd")) + ")")).toString();
            }
        }
        return text.append(String.format("; not back to %d in the %d games since (now %d)%n",
                start, later.size(), later.getLast().after())).toString();
    }

    /**
     * Team odds of every reported game (into {@code oddsLines}) and a section with expected against actual wins and
     * the opponents who met the player in more than one reported game.
     */
    private static String reportedTeamOdds(List<GamePlayerStatsFX> found, String playerId, ParticipantCache participants,
                                           Map<GamePlayerStatsFX, String> oddsLines) {
        List<Double> chances = new ArrayList<>();
        int wins = 0;
        int favouriteLosses = 0;
        boolean anyOdds = false;
        for (GamePlayerStatsFX g : found) {
            Boolean won = wonGame(g);
            Integer team = g.getTeam() == null ? null : g.getTeam().intValue();
            var odds = GameHistoryPatterns.teamOdds(participants.of(g.getGame().getId()), team);
            if (odds.isEmpty()) {
                oddsLines.put(g, "    Team odds: n/a (not a rated game of two teams)");
                continue;
            }
            double chance = odds.get().winProbability();
            anyOdds = true;
            boolean lostAsFavourite = Boolean.FALSE.equals(won) && chance >= FAVOURITE_WIN_CHANCE;
            oddsLines.put(g, String.format("    Team odds: team avg %.0f vs %.0f, %.0f%% expected win%s",
                    odds.get().ownAverage(), odds.get().enemyAverage(), chance * 100,
                    lostAsFavourite ? ", LOST AS FAVOURITE" : ""));
            if (won == null) continue;
            chances.add(chance);
            if (won) wins++;
            if (lostAsFavourite) favouriteLosses++;
        }
        StringBuilder text = new StringBuilder();
        if (chances.isEmpty()) {
            text.append(anyOdds ? "    Team odds: none of the games with odds has a win or loss result\n"
                    : "    Team odds: none of the games is a rated game of two teams\n");
        } else {
            double expected = chances.stream().mapToDouble(Double::doubleValue).sum();
            text.append(String.format("    Team odds over %d games: expected %.1f wins, actual %d", chances.size(), expected, wins));
            if (wins < expected) {
                text.append(String.format("; chance of %d or fewer: %s", wins,
                        formatChance(GameHistoryPatterns.atMostWins(chances, wins))));
            }
            text.append(String.format("; lost %d as favourite (%.0f%%+)%n", favouriteLosses, FAVOURITE_WIN_CHANCE * 100));
        }

        List<GameHistoryPatterns.TargetGame<GamePlayerStatsFX>> targetGames = found.stream()
                .map(g -> new GameHistoryPatterns.TargetGame<>(g, g.getGame().getId(),
                        g.getTeam() == null ? null : g.getTeam().intValue(), wonGame(g)))
                .toList();
        List<GameHistoryPatterns.Participant> all = found.stream()
                .flatMap(g -> participants.of(g.getGame().getId()).stream()).toList();
        List<String> repeated = GameHistoryPatterns.coPlayers(targetGames, all, playerId).stream()
                .filter(c -> c.asOpponent >= 2)
                .sorted(Comparator.<GameHistoryPatterns.CoPlayer<GamePlayerStatsFX>>comparingInt(c -> c.asOpponent).reversed()
                        .thenComparing(Comparator.<GameHistoryPatterns.CoPlayer<GamePlayerStatsFX>>comparingInt(c -> c.gainAsOpponent).reversed()))
                .limit(8)
                .map(c -> String.format("%s %d games (%+d)", c.login == null ? c.playerId : c.login, c.asOpponent, c.gainAsOpponent))
                .toList();
        text.append(repeated.isEmpty() ? "    Repeated opponents: nobody faced the player in more than one of these games\n"
                : "    Repeated opponents (their rating gain): " + String.join(", ", repeated) + "\n");
        return text.toString();
    }

    private static TableColumn<DropFlag, String> dropFlagColumn(String title, double width,
                                                                java.util.function.Function<DropFlag, String> value) {
        TableColumn<DropFlag, String> column = new TableColumn<>(title);
        column.setCellValueFactory(d -> new SimpleStringProperty(value.apply(d.getValue())));
        column.setPrefWidth(width);
        return column;
    }

    private static String leaderboardName(LeaderboardFX lb) {
        return lb == null ? "unknown"
                : lb.getTechnicalName() != null ? lb.getTechnicalName()
                : lb.getNameKey() != null ? lb.getNameKey() : "unknown";
    }

    private static OffsetDateTime gameTime(GamePlayerStatsFX stats) {
        OffsetDateTime time = stats.getScoreTime();
        return time == null && stats.getGame() != null ? stats.getGame().getStartTime() : time;
    }

    private VBox buildRatingSwingTab(List<GamePlayerStatsFX> newestFirst,
                                     ObjectProperty<List<GamePlayerStatsFX>> windowGames,
                                     ObjectProperty<List<GamePlayerStatsFX>> selectedGames,
                                     Runnable checkCoPlayers) {
        LocalPreferences.TabUserManagement prefs = localPreferences.getTabUserManagement();
        var byLeaderboard = ratingPointsByLeaderboard(newestFirst);

        ComboBox<String> leaderboardChoice = new ComboBox<>(FXCollections.observableArrayList(byLeaderboard.keySet()));
        leaderboardChoice.setConverter(new StringConverter<>() {
            @Override public String toString(String name) {
                return name == null ? "" : String.format("%s (%,d games)", name, byLeaderboard.get(name).size());
            }
            @Override public String fromString(String s) { return s; }
        });
        leaderboardChoice.setValue(byLeaderboard.entrySet().stream()
                .max(Comparator.comparingInt(e -> e.getValue().size()))
                .map(Map.Entry::getKey).orElse(null));
        Spinner<Integer> windowSize = new Spinner<>(new SpinnerValueFactory.IntegerSpinnerValueFactory(
                1, 10_000, Math.max(1, prefs.getRatingSwingWindowSize()), 1));
        windowSize.setEditable(true);
        windowSize.setPrefWidth(90);
        ComboBox<String> unit = new ComboBox<>(FXCollections.observableArrayList("games", "days"));
        unit.setValue("days".equals(prefs.getRatingSwingWindowUnit()) ? "days" : "games");
        ComboBox<String> direction = new ComboBox<>(FXCollections.observableArrayList("Biggest drop", "Biggest rise"));
        direction.setValue("Biggest drop");

        HBox controls = new HBox(8, new Label("Leaderboard"), leaderboardChoice, direction,
                new Label("within"), windowSize, unit);
        controls.setAlignment(Pos.CENTER_LEFT);

        Label summary = new Label();
        summary.setWrapText(true);
        TableView<GamePlayerStatsFX> table = buildIndicatorGamesTable();
        table.setPlaceholder(new Label("No rating swing in this window."));
        Button coPlayersButton = new Button("Check Co-Players of These Games");
        coPlayersButton.disableProperty().bind(Bindings.isEmpty(table.getItems()));
        coPlayersButton.setOnAction(e -> checkCoPlayers.run());
        HBox actions = new HBox(8, buildGameTableActions(table, selectedGames), coPlayersButton);
        actions.setAlignment(Pos.CENTER_LEFT);

        DateTimeFormatter dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        Runnable recompute = () -> {
            boolean drop = "Biggest drop".equals(direction.getValue());
            boolean days = "days".equals(unit.getValue());
            int size = windowSize.getValue();
            var points = byLeaderboard.getOrDefault(leaderboardChoice.getValue(), List.of());
            var swing = GameHistoryPatterns.biggestSwing(points, drop,
                    days ? Integer.MAX_VALUE : size, days ? Duration.ofDays(size) : null);
            if (swing.isEmpty()) {
                summary.setText(points.isEmpty() ? "No rating data for this leaderboard."
                        : "No rating " + (drop ? "drop" : "rise") + " found within " + size + " " + unit.getValue() + ".");
                table.getItems().clear();
                windowGames.set(List.of());
                return;
            }
            var s = swing.get();
            List<GamePlayerStatsFX> swingGames = s.points().stream().map(GameHistoryPatterns.RatingPoint::item).toList();
            long wins = s.points().stream().filter(p -> p.after() > p.before()).count();
            long losses = s.points().stream().filter(p -> p.after() < p.before()).count();
            OffsetDateTime from = s.points().getFirst().time();
            OffsetDateTime to = s.points().getLast().time();
            summary.setText(String.format("%+d points: %d → %d over %d games (%s → %s) | %d wins, %d losses",
                    s.change(), s.startRating(), s.endRating(), swingGames.size(),
                    from == null ? "?" : from.format(dateFormat), to == null ? "?" : to.format(dateFormat),
                    wins, losses));
            table.getItems().setAll(swingGames);
            windowGames.set(swingGames);
        };
        leaderboardChoice.valueProperty().addListener((obs, o, n) -> recompute.run());
        direction.valueProperty().addListener((obs, o, n) -> recompute.run());
        unit.valueProperty().addListener((obs, o, n) -> {
            prefs.setRatingSwingWindowUnit(n);
            recompute.run();
        });
        windowSize.valueProperty().addListener((obs, o, n) -> {
            prefs.setRatingSwingWindowSize(n);
            recompute.run();
        });
        recompute.run();

        Label hint = new Label("Finds the largest rating change from the start of one game to the end of a later game "
                + "inside the window. Games are listed oldest first.");
        hint.setStyle("-fx-text-fill: gray; -fx-font-size: 11;");
        hint.setWrapText(true);
        VBox content = new VBox(8, controls, summary, actions, table, hint);
        content.setPadding(new Insets(12));
        VBox.setVgrow(table, javafx.scene.layout.Priority.ALWAYS);
        return content;
    }

    private CoPlayerView buildCoPlayerTab(Dialog<?> dialog, PlayerFX player,
                                          Map<String, ObjectProperty<List<GamePlayerStatsFX>>> scopes,
                                          ParticipantCache participantCache) {
        ComboBox<String> scope = new ComboBox<>(FXCollections.observableArrayList(scopes.keySet()));
        scope.setValue(SCOPE_DROP);
        Button loadButton = new Button("Load Co-Players");
        loadButton.setMinWidth(Region.USE_PREF_SIZE);
        Label scopeInfo = new Label();
        scopeInfo.setStyle("-fx-text-fill: gray;");
        DateTimeFormatter scopeDateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        Runnable refreshScopeInfo = () -> {
            List<GamePlayerStatsFX> scopeGames = scopes.get(scope.getValue()).get();
            if (scopeGames.isEmpty()) {
                scopeInfo.setText(SCOPE_HINTS.get(scope.getValue()));
                return;
            }
            OffsetDateTime from = scopeGames.stream().map(UserManagementController::gameTime).filter(Objects::nonNull)
                    .min(Comparator.naturalOrder()).orElse(null);
            OffsetDateTime to = scopeGames.stream().map(UserManagementController::gameTime).filter(Objects::nonNull)
                    .max(Comparator.naturalOrder()).orElse(null);
            scopeInfo.setText(String.format("%,d games%s", scopeGames.size(), from == null ? ""
                    : ", " + from.format(scopeDateFormat) + " → " + to.format(scopeDateFormat)));
        };
        scope.valueProperty().addListener((obs, o, n) -> refreshScopeInfo.run());
        scopes.values().forEach(p -> p.addListener((obs, o, n) -> refreshScopeInfo.run()));
        refreshScopeInfo.run();
        BooleanProperty loading = new SimpleBooleanProperty(false);
        loadButton.disableProperty().bind(Bindings.createBooleanBinding(
                () -> loading.get() || scopes.get(scope.getValue()).get().isEmpty(),
                loading, scope.valueProperty(), scopes.get(SCOPE_SELECTED), scopes.get(SCOPE_DROP),
                scopes.get(SCOPE_SWING), scopes.get(SCOPE_REPORTED)));
        Label status = new Label("Loads every player of the chosen games and counts the games they shared with this player.");
        status.setWrapText(true);
        HBox controls = new HBox(8, new Label("Games from"), scope, loadButton, scopeInfo);
        controls.setAlignment(Pos.CENTER_LEFT);

        TableView<GameHistoryPatterns.CoPlayer<GamePlayerStatsFX>> coTable = new TableView<>();
        coTable.setPlaceholder(new Label("No co-players loaded."));
        coTable.setPrefHeight(230);
        IntegerProperty scopeSize = new SimpleIntegerProperty(1);
        coTable.getColumns().addAll(List.of(
                coPlayerColumn("Player", 160, c -> c.login == null ? "" : c.login),
                coPlayerColumn("ID", 80, c -> c.playerId),
                coPlayerColumn("Games", 60, c -> String.valueOf(c.gamesTogether())),
                coPlayerColumn("Share", 60, c -> String.format("%.0f%%", 100.0 * c.gamesTogether() / Math.max(1, scopeSize.get()))),
                coPlayerColumn("As ally", 65, c -> String.valueOf(c.asAlly)),
                coPlayerColumn("As opponent", 85, c -> String.valueOf(c.asOpponent)),
                coPlayerColumn("W-L with ally", 95, c -> c.winsWithAlly + "-" + c.lossesWithAlly),
                coPlayerColumn("W-L vs opponent", 110, c -> c.winsAgainst + "-" + c.lossesAgainst),
                coPlayerColumn("Gain as opponent", 115, c -> c.asOpponent == 0 ? "" : String.format("%+d", c.gainAsOpponent))));
        sortNumerically(coTable, "ID", "Games", "Share", "As ally", "As opponent", "W-L with ally", "W-L vs opponent",
                "Gain as opponent");
        coTable.setRowFactory(tv -> new TableRow<>() {
            @Override
            protected void updateItem(GameHistoryPatterns.CoPlayer<GamePlayerStatsFX> item, boolean empty) {
                super.updateItem(item, empty);
                setStyle(!empty && item != null && isRecurringCoPlayer(item, scopeSize.get()) ? "-fx-font-weight: bold;" : "");
            }
        });

        TableView<GamePlayerStatsFX> sharedGames = buildIndicatorGamesTable();
        sharedGames.setPlaceholder(new Label("Select a co-player to list the shared games."));
        coTable.getSelectionModel().selectedItemProperty().addListener((obs, o, n) ->
                sharedGames.getItems().setAll(n == null ? List.of() : n.games));
        HBox sharedActions = new HBox(8, new Label("Shared games"), buildGameTableActions(sharedGames, scopes.get(SCOPE_SELECTED)));
        sharedActions.setAlignment(Pos.CENTER_LEFT);

        Runnable analyze = () -> {
            if (loading.get()) return;
            String scopeName = scope.getValue();
            List<GamePlayerStatsFX> withId = scopes.get(scopeName).get().stream()
                    .filter(g -> g.getGame() != null && g.getGame().getId() != null)
                    .toList();
            if (withId.isEmpty()) {
                status.setText(SCOPE_HINTS.get(scopeName));
                return;
            }
            List<String> gameIds = withId.stream().map(g -> g.getGame().getId()).toList();
            long missing = participantCache.missingCount(gameIds);
            loading.set(true);
            scope.setDisable(true);
            status.setText(String.format("Loading players of %,d games...", missing));
            participantCache.load(gameIds, processed -> Platform.runLater(() -> status.setText(String.format(
                            "Loading players: %,d of %,d games", processed, missing))))
                    .whenComplete((ignored, error) -> {
                        loading.set(false);
                        scope.setDisable(false);
                        if (!dialog.isShowing()) return;
                        if (error != null) {
                            log.warn("Could not load co-players for player {}", player.getId(), error);
                            status.setText("Could not load game participants. Try again.");
                            return;
                        }
                        List<GameHistoryPatterns.TargetGame<GamePlayerStatsFX>> targetGames = withId.stream()
                                .map(g -> new GameHistoryPatterns.TargetGame<>(g, g.getGame().getId(),
                                        g.getTeam() == null ? null : g.getTeam().intValue(),
                                        g.getResult() == GameOutcome.VICTORY ? Boolean.TRUE
                                                : g.getResult() == GameOutcome.DEFEAT ? Boolean.FALSE : null))
                                .toList();
                        List<GameHistoryPatterns.Participant> participants = withId.stream()
                                .flatMap(g -> participantCache.of(g.getGame().getId()).stream())
                                .toList();
                        var coPlayers = GameHistoryPatterns.coPlayers(targetGames, participants, player.getId());
                        scopeSize.set(withId.size());
                        coTable.getItems().setAll(coPlayers);
                        long recurring = coPlayers.stream().filter(c -> isRecurringCoPlayer(c, withId.size())).count();
                        status.setText(String.format("%s: %,d co-players across %,d games. %d in bold shared at least %d games "
                                        + "(10%% of the games, minimum 3). W-L is this player's result in the shared games; "
                                        + "Gain as opponent is the co-player's own rating change in the games against them.",
                                scopeName, coPlayers.size(), withId.size(), recurring, recurringThreshold(withId.size())));
                    });
        };
        loadButton.setOnAction(e -> analyze.run());

        VBox content = new VBox(8, controls, status, coTable, sharedActions, sharedGames);
        content.setPadding(new Insets(12));
        VBox.setVgrow(coTable, javafx.scene.layout.Priority.ALWAYS);
        VBox.setVgrow(sharedGames, javafx.scene.layout.Priority.ALWAYS);
        return new CoPlayerView(content, scopeName -> {
            // The running load's result would land under the new scope's name
            if (loading.get()) {
                status.setText("Co-players are still loading for " + scope.getValue() + ". Try again when done.");
                return;
            }
            scope.setValue(scopeName);
            analyze.run();
        });
    }

    private static int recurringThreshold(int scopeSize) {
        return Math.max(3, (int) Math.ceil(scopeSize * 0.1));
    }

    private static boolean isRecurringCoPlayer(GameHistoryPatterns.CoPlayer<?> coPlayer, int scopeSize) {
        return coPlayer.gamesTogether() >= recurringThreshold(scopeSize);
    }

    private static TableColumn<GameHistoryPatterns.CoPlayer<GamePlayerStatsFX>, String> coPlayerColumn(
            String title, double width, java.util.function.Function<GameHistoryPatterns.CoPlayer<GamePlayerStatsFX>, String> value) {
        TableColumn<GameHistoryPatterns.CoPlayer<GamePlayerStatsFX>, String> column = new TableColumn<>(title);
        column.setCellValueFactory(d -> new SimpleStringProperty(value.apply(d.getValue())));
        column.setPrefWidth(width);
        return column;
    }

    /** Game ids of the given rows in table order (follows the current sort), without duplicates. */
    private static String joinGameIds(List<GamePlayerStatsFX> rows) {
        return rows.stream()
                .map(g -> g.getGame() == null ? null : g.getGame().getId())
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.joining(", "));
    }

    private static List<GamePlayerStatsFX> selectedInTableOrder(TableView<GamePlayerStatsFX> table) {
        Set<GamePlayerStatsFX> selected = Collections.newSetFromMap(new IdentityHashMap<>());
        selected.addAll(table.getSelectionModel().getSelectedItems());
        return table.getItems().stream().filter(selected::contains).toList();
    }

    /**
     * Start Replay / Copy buttons for a game table. Rows multi-select with Ctrl/Shift+click; Ctrl+C and the row menu
     * copy the selected game ids; double-clicking a row starts its replay.
     */
    private HBox buildGameTableActions(TableView<GamePlayerStatsFX> table,
                                       ObjectProperty<List<GamePlayerStatsFX>> selectedGames) {
        table.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        // The latest non-empty selection becomes the Co-Players "Selected games" source
        table.getSelectionModel().getSelectedItems().addListener((ListChangeListener<GamePlayerStatsFX>) change -> {
            if (!table.getSelectionModel().getSelectedItems().isEmpty()) {
                selectedGames.set(selectedInTableOrder(table));
            }
        });
        Button startButton = new Button("Start Replay");
        Button copySelectedButton = new Button();
        Button copyAllButton = new Button();
        BooleanProperty replayStarting = new SimpleBooleanProperty(false);
        var selectedItems = table.getSelectionModel().getSelectedItems();
        startButton.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull().or(replayStarting));
        startButton.setOnAction(e -> startReplayOf(table.getSelectionModel().getSelectedItem(), startButton, replayStarting));

        copySelectedButton.textProperty().bind(Bindings.format("Copy Selected IDs (%d)", Bindings.size(selectedItems)));
        copySelectedButton.disableProperty().bind(Bindings.isEmpty(selectedItems));
        Runnable copySelected = () -> {
            if (!selectedItems.isEmpty()) copyToClipboard(joinGameIds(selectedInTableOrder(table)));
        };
        copySelectedButton.setOnAction(e -> copySelected.run());
        copyAllButton.textProperty().bind(Bindings.format("Copy All IDs (%d)", Bindings.size(table.getItems())));
        copyAllButton.disableProperty().bind(Bindings.isEmpty(table.getItems()));
        copyAllButton.setOnAction(e -> copyToClipboard(joinGameIds(table.getItems())));

        table.setOnKeyPressed(e -> {
            if (e.isShortcutDown() && e.getCode() == javafx.scene.input.KeyCode.C) {
                copySelected.run();
                e.consume();
            }
        });
        table.setRowFactory(tv -> {
            TableRow<GamePlayerStatsFX> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY && e.getClickCount() == 2
                        && !row.isEmpty() && !e.isShortcutDown() && !e.isShiftDown()) {
                    startReplayOf(row.getItem(), startButton, replayStarting);
                }
            });
            row.setOnContextMenuRequested(e -> {
                if (row.isEmpty()) return;
                if (!row.isSelected()) table.getSelectionModel().clearAndSelect(row.getIndex());
                MenuItem start = new MenuItem("Start Replay " + (row.getItem().getGame() == null ? "" : row.getItem().getGame().getId()));
                start.setDisable(replayStarting.get());
                start.setOnAction(a -> startReplayOf(row.getItem(), startButton, replayStarting));
                MenuItem copy = new MenuItem(String.format("Copy %d Selected Game IDs", selectedItems.size()));
                copy.setOnAction(a -> copySelected.run());
                MenuItem selectAll = new MenuItem("Select All");
                selectAll.setOnAction(a -> table.getSelectionModel().selectAll());
                new ContextMenu(start, copy, selectAll).show(row, e.getScreenX(), e.getScreenY());
                e.consume();
            });
            return row;
        });
        for (Button button : List.of(startButton, copySelectedButton, copyAllButton)) {
            button.setMinWidth(Region.USE_PREF_SIZE);
        }
        HBox box = new HBox(8, startButton, copySelectedButton, copyAllButton);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    private static void putIndicatorGames(Map<String, List<GamePlayerStatsFX>> target, boolean flagged,
                                          String name, List<GamePlayerStatsFX> games) {
        if (!games.isEmpty()) {
            target.put((flagged ? "[FLAG] " : "[OK] ") + name + " (" + games.size() + ")", games);
        }
    }

    private static void refreshIndicatorGames(ComboBox<String> choice, Map<String, List<GamePlayerStatsFX>> indicatorGames,
                                              TableView<GamePlayerStatsFX> table) {
        String previous = choice.getValue();
        String previousName = previous == null ? null : indicatorName(previous);
        choice.getItems().setAll(indicatorGames.keySet());
        // Keep the user's indicator selected across threshold changes; otherwise default to the first (flagged first)
        String next = indicatorGames.keySet().stream()
                .filter(k -> indicatorName(k).equals(previousName))
                .findFirst()
                .orElseGet(() -> indicatorGames.keySet().stream()
                        .filter(k -> k.startsWith("[FLAG]"))
                        .findFirst()
                        .orElse(indicatorGames.keySet().stream().findFirst().orElse(null)));
        choice.setValue(null);
        choice.setValue(next);
        if (next == null) {
            table.getItems().clear();
        }
    }

    /** Strips status prefix, count suffix and threshold values so a selection survives threshold changes. */
    private static String indicatorName(String key) {
        return key.replaceFirst("^\\[[A-Z]+] ", "")
                .replaceFirst(" \\(\\d+\\)$", "")
                .replaceAll("\\d+", "#");
    }

    private TableView<GamePlayerStatsFX> buildIndicatorGamesTable() {
        TableView<GamePlayerStatsFX> table = new TableView<>();
        table.setPlaceholder(new Label("No games for this indicator."));
        table.setPrefHeight(260);
        DateTimeFormatter dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

        TableColumn<GamePlayerStatsFX, String> idColumn = new TableColumn<>("Game ID");
        idColumn.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getGame() == null ? "" : d.getValue().getGame().getId()));
        idColumn.setPrefWidth(100);

        TableColumn<GamePlayerStatsFX, String> dateColumn = new TableColumn<>("Date");
        dateColumn.setCellValueFactory(d -> {
            OffsetDateTime time = d.getValue().getScoreTime();
            if (time == null && d.getValue().getGame() != null) time = d.getValue().getGame().getStartTime();
            return new SimpleStringProperty(time == null ? "" : time.format(dateFormat));
        });
        dateColumn.setPrefWidth(130);

        TableColumn<GamePlayerStatsFX, String> nameColumn = new TableColumn<>("Game");
        nameColumn.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getGame() == null || d.getValue().getGame().getName() == null
                        ? "" : d.getValue().getGame().getName()));
        nameColumn.setPrefWidth(230);

        TableColumn<GamePlayerStatsFX, String> ratingColumn = new TableColumn<>("Rating change");
        ratingColumn.setCellValueFactory(d -> {
            Number change = d.getValue().ratingChangeProperty().get();
            return new SimpleStringProperty(change == null ? "" : String.format("%+d", change.intValue()));
        });
        ratingColumn.setPrefWidth(100);

        TableColumn<GamePlayerStatsFX, String> durationColumn = new TableColumn<>("Duration");
        durationColumn.setCellValueFactory(d -> {
            Duration duration = gameDuration(d.getValue());
            return new SimpleStringProperty(duration == null ? ""
                    : String.format("%d:%02d", duration.toMinutes(), duration.toSecondsPart()));
        });
        durationColumn.setPrefWidth(70);

        TableColumn<GamePlayerStatsFX, String> scoreColumn = new TableColumn<>("Score");
        scoreColumn.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getScore() == null ? "" : String.valueOf(d.getValue().getScore())));
        scoreColumn.setPrefWidth(60);

        TableColumn<GamePlayerStatsFX, String> validityColumn = new TableColumn<>("Validity");
        validityColumn.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getGame() == null || d.getValue().getGame().getValidity() == null
                        ? "" : d.getValue().getGame().getValidity().name()));
        validityColumn.setPrefWidth(170);

        table.getColumns().addAll(List.of(idColumn, dateColumn, nameColumn, ratingColumn, durationColumn, scoreColumn, validityColumn));
        sortNumerically(table, "Game ID", "Rating change", "Duration", "Score");
        return table;
    }

    private void startReplayOf(GamePlayerStatsFX stats, Button startButton, BooleanProperty replayStarting) {
        startReplayOf(stats, startButton.textProperty(), "Start Replay", replayStarting);
    }

    /** Downloads and opens the game's replay off the FX thread; {@code statusText} shows progress, then {@code idleText}. */
    private void startReplayOf(GamePlayerStatsFX stats, javafx.beans.property.StringProperty statusText, String idleText,
                               BooleanProperty replayStarting) {
        if (stats == null || stats.getGame() == null || stats.getGame().getId() == null || replayStarting.get()) {
            return;
        }
        String gameId = stats.getGame().getId();
        replayStarting.set(true);
        statusText.set("Starting replay " + gameId + "...");
        CompletableFuture.supplyAsync(() -> replayLauncher.downloadAndOpen(gameId))
                .whenComplete((started, error) -> Platform.runLater(() -> {
                    statusText.set(idleText);
                    replayStarting.set(false);
                    if (error != null || !Boolean.TRUE.equals(started)) {
                        log.warn("Could not start replay {} from game analysis", gameId, error);
                        showRatingCheckAlert(Alert.AlertType.ERROR, "Could not download or start replay " + gameId + ".");
                    }
                }));
    }

    private VBox buildReplayDesyncControls(Dialog<?> dialog, String playerId, FeaturedModFX featuredMod) {
        TextField countField = new TextField(localPreferences.getTabUserManagement().getDesyncCheckGamesCountField());
        countField.textProperty().addListener((obs, o, n) ->
                localPreferences.getTabUserManagement().setDesyncCheckGamesCountField(n));
        countField.setPromptText("All games");
        countField.setPrefColumnCount(7);
        Label countLabel = new Label("Recent replays");
        countLabel.setLabelFor(countField);
        Button checkButton = new Button("Check Replays");
        HBox controls = new HBox(8, countLabel, countField, checkButton);
        controls.setAlignment(Pos.CENTER_LEFT);

        Label status = new Label("Each replay is downloaded and checked individually.");
        TextArea results = new TextArea();
        results.setEditable(false);
        VBox content = new VBox(8, controls, status, results);
        content.setPadding(new Insets(12));
        VBox.setVgrow(results, javafx.scene.layout.Priority.ALWAYS);

        checkButton.setOnAction(event -> {
            int limit = parsePositiveLimit(countField.getText());
            if (limit < 0) {
                status.setText("Enter a positive replay count or leave the field blank for all games.");
                return;
            }

            Task<Void> task = new Task<>() {
                @Override
                protected Void call() {
                    updateMessage("Loading replay history...");
                    List<GamePlayerStatsFX> games = gamePlayerStatsMapper.map(
                            userService.getRecentPlayedGames(playerId, featuredMod, limit,
                                    loaded -> updateMessage(formatGameHistoryProgress(loaded, limit))));
                    if (!isCancelled()) {
                        checkReplayDesyncs(games, this, results, this::updateMessage);
                    }
                    return null;
                }
            };

            results.clear();
            checkButton.setDisable(true);
            countField.setDisable(true);
            status.textProperty().bind(task.messageProperty());
            task.setOnSucceeded(finished -> finishReplayCheck(status, countField, checkButton));
            task.setOnFailed(failed -> {
                finishReplayCheck(status, countField, checkButton);
                log.warn("Could not check replays for player {}", playerId, task.getException());
                status.setText("Could not load or check replay history. Try again.");
            });
            dialog.setOnHidden(hidden -> task.cancel());
            CompletableFuture.runAsync(task);
        });

        return content;
    }

    private void finishReplayCheck(Label status, TextField countField, Button checkButton) {
        String message = status.getText();
        status.textProperty().unbind();
        status.setText(message);
        countField.setDisable(false);
        checkButton.setDisable(false);
    }

    private void checkReplayDesyncs(List<GamePlayerStatsFX> games, Task<?> task, TextArea results,
                                    java.util.function.Consumer<String> progress) {
        HttpClient httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(java.time.Duration.ofSeconds(15))
                .build();
        int checked = 0;
        int found = 0;
        for (int i = 0; i < games.size() && !task.isCancelled(); i++) {
            GameFX game = games.get(i).getGame();
            progress.accept(String.format("Checking replay %d of %d...", i + 1, games.size()));
            if (game == null || game.getId() == null) {
                continue;
            }
            Path replayFile = null;
            try {
                String replayUrl = game.getReplayUrl(replayDownLoadFormat);
                if (replayUrl == null || replayUrl.isBlank()) {
                    continue;
                }
                replayFile = replayStorageService.createTemporaryReplayFile("rating-desync-");
                FafApiCommunicationService.checkRateLimit();
                HttpRequest request = HttpRequest.newBuilder(URI.create(replayUrl))
                        .timeout(java.time.Duration.ofSeconds(30))
                        .build();
                HttpResponse<Path> response = httpClient.send(request, HttpResponse.BodyHandlers.ofFile(replayFile));
                if (response.statusCode() != 200) {
                    continue;
                }
                try (ReplayStorageService.PreparedReplay prepared = replayStorageService.prepareReplayForParsing(replayFile)) {
                    ReplayDataParser parser = new ReplayDataParser(prepared.path(), objectMapper);
                    boolean desync = ReplayAnalysisController.checkReplayEventsForDesync(parser.getEvents()).desync();
                    checked++;
                    if (desync) {
                        found++;
                        OffsetDateTime time = games.get(i).getScoreTime();
                        if (time == null) {
                            time = game.getStartTime();
                        }
                        String date = time == null ? "Unknown date" : time.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
                        Platform.runLater(() -> {
                            if (!task.isCancelled()) {
                                results.appendText("Game " + game.getId() + " | " + date + " | Desync detected\n");
                            }
                        });
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.debug("Could not check replay for game {}", game.getId(), e);
            } finally {
                if (replayFile != null) {
                    try {
                        Files.deleteIfExists(replayFile);
                    } catch (IOException e) {
                        log.debug("Could not delete temporary replay {}", replayFile, e);
                    }
                }
            }
        }
        progress.accept(String.format("%d desyncs found. %d of %d replays checked.", found, checked, games.size()));
    }

    /** Invalid reasons tied to how a game ended; every other reason comes from the lobby setup. */
    private static final Set<Validity> RESULT_INVALIDITY = EnumSet.of(
            Validity.TOO_SHORT, Validity.UNKNOWN_RESULT, Validity.TOO_MANY_DESYNCS, Validity.MUTUAL_DRAW);

    private static String formatCheckLine(boolean flagged, String checkName, String value) {
        return String.format("[%-4s]  %-53s %s%n", flagged ? "FLAG" : "OK", checkName, value);
    }

    private static int parsePositiveLimit(String text) {
        String count = text.trim();
        if (count.isEmpty() || count.equalsIgnoreCase("all")) {
            return Integer.MAX_VALUE;
        }
        try {
            int value = Integer.parseInt(count);
            return value > 0 ? value : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private void applyDialogStylesheet(Alert alert) {
        applyDialogStylesheet(alert.getDialogPane());
    }

    private void applyDialogStylesheet(javafx.scene.control.DialogPane pane) {
        String stylesheet = localPreferences.getTabSettings().isDarkModeCheckBox()
                ? "/style/main-dark.css" : "/style/main-light.css";
        var resource = getClass().getResource(stylesheet);
        if (resource != null) {
            pane.getStylesheets().add(resource.toExternalForm());
        }
    }

    public void onCompareUids() {
        List<PlayerFX> selected = List.copyOf(userSearchTableView.getSelectionModel().getSelectedItems());
        if (selected.size() < 2) return;

        // field label -> value -> (player name -> latest assignment timestamp)
        Map<String, Map<String, Map<String, OffsetDateTime>>> byField = new LinkedHashMap<>();
        for (String label : new String[]{"Hash", "UUID", "Volume S/N", "Memory S/N", "Serial Number",
                "Processor ID", "Device ID", "CPU Name", "Manufacturer", "BIOS Version"}) {
            byField.put(label, new LinkedHashMap<>());
        }

        for (PlayerFX player : selected) {
            String playerName = player.getRepresentation();
            for (UniqueIdAssignmentFx assignment : player.getUniqueIdAssignments()) {
                UniqueIdFx uid = assignment.getUniqueId();
                if (uid == null) continue;
                OffsetDateTime ts = assignment.getUpdateTime();
                recordUidValue(byField, "Hash",         uid.getHash(),              playerName, ts);
                recordUidValue(byField, "UUID",         uid.getUuid(),              playerName, ts);
                recordUidValue(byField, "Volume S/N",   uid.getVolumeSerialNumber(), playerName, ts);
                recordUidValue(byField, "Memory S/N",   uid.getMemorySerialNumber(), playerName, ts);
                recordUidValue(byField, "Serial Number",uid.getSerialNumber(),       playerName, ts);
                recordUidValue(byField, "Processor ID", uid.getProcessorId(),        playerName, ts);
                recordUidValue(byField, "Device ID",    uid.getDeviceId(),           playerName, ts);
                recordUidValue(byField, "CPU Name",     uid.getName(),               playerName, ts);
                recordUidValue(byField, "Manufacturer", uid.getManufacturer(),       playerName, ts);
                recordUidValue(byField, "BIOS Version", uid.getSMBIOSBIOSVersion(),  playerName, ts);
            }
        }

        List<SharedUidEntry> entries = new ArrayList<>();
        for (Map.Entry<String, Map<String, Map<String, OffsetDateTime>>> fieldEntry : byField.entrySet()) {
            for (Map.Entry<String, Map<String, OffsetDateTime>> valueEntry : fieldEntry.getValue().entrySet()) {
                Map<String, OffsetDateTime> players = valueEntry.getValue();
                if (players.size() < 2) continue;
                OffsetDateTime lastSeen = players.values().stream()
                        .filter(Objects::nonNull)
                        .max(Comparator.naturalOrder())
                        .orElse(null);
                entries.add(new SharedUidEntry(
                        fieldEntry.getKey(), valueEntry.getKey(),
                        String.join(", ", players.keySet()), lastSeen));
            }
        }

        showUidComparisonWindow(selected, entries);
    }

    private void recordUidValue(Map<String, Map<String, Map<String, OffsetDateTime>>> byField,
                                String field, String value, String playerName, OffsetDateTime ts) {
        if (value == null || value.isBlank()) return;
        byField.get(field)
               .computeIfAbsent(value, k -> new LinkedHashMap<>())
               .merge(playerName, ts, (a, b) -> {
                   if (a == null) return b;
                   if (b == null) return a;
                   return b.isAfter(a) ? b : a;
               });
    }

    @SuppressWarnings("unchecked")
    private void showUidComparisonWindow(List<PlayerFX> players, List<SharedUidEntry> entries) {
        String names = players.stream().map(PlayerFX::getRepresentation).collect(Collectors.joining(", "));
        Stage stage = new Stage();
        stage.setTitle("UID Comparison — " + names);

        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

        TableColumn<SharedUidEntry, String> fieldCol = new TableColumn<>("Field");
        fieldCol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().fieldLabel()));
        fieldCol.setPrefWidth(110);

        TableColumn<SharedUidEntry, String> valueCol = new TableColumn<>("Value");
        valueCol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().value()));
        valueCol.setPrefWidth(260);

        TableColumn<SharedUidEntry, String> sharedByCol = new TableColumn<>("Shared By");
        sharedByCol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().sharedBy()));
        sharedByCol.setPrefWidth(200);

        TableColumn<SharedUidEntry, String> lastSeenCol = new TableColumn<>("Last Seen");
        lastSeenCol.setCellValueFactory(d -> {
            OffsetDateTime ts = d.getValue().lastSeen();
            return new SimpleStringProperty(ts != null ? ts.format(fmt) : "—");
        });
        lastSeenCol.setPrefWidth(130);

        TableView<SharedUidEntry> table = new TableView<>();
        table.getColumns().addAll(fieldCol, valueCol, sharedByCol, lastSeenCol);
        table.setItems(FXCollections.observableArrayList(entries));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        VBox.setVgrow(table, javafx.scene.layout.Priority.ALWAYS);

        String summary = entries.isEmpty()
                ? "No shared UID identifiers found between the selected accounts."
                : String.format("Found %d shared identifier(s) across %d selected accounts:", entries.size(), players.size());
        Label label = new Label(summary);
        label.setStyle("-fx-font-weight: bold; -fx-padding: 5 0 5 0;");

        Button closeButton = new Button("Close");
        closeButton.setOnAction(e -> stage.close());
        HBox buttonBox = new HBox(closeButton);
        buttonBox.setAlignment(Pos.CENTER_RIGHT);
        buttonBox.setPadding(new Insets(10, 0, 0, 0));

        VBox layout = new VBox(10, label, table, buttonBox);
        layout.setPadding(new Insets(10));

        stage.setScene(new Scene(layout, 820, 460));
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.showAndWait();
    }

    private record SharedUidEntry(String fieldLabel, String value, String sharedBy, OffsetDateTime lastSeen) {}

    public void onSave() {
        saveColumnLayout(userSearchTableView, localPreferences);
        saveSplitPanePositions(root, localPreferences);
        LocalPreferences.TabUserManagement tab = localPreferences.getTabUserManagement();
        Tab selectedSubTab = userDetailsTabPane.getSelectionModel().getSelectedItem();
        if (selectedSubTab != null && selectedSubTab.getId() != null && selectedSubTab != userSettingsTab) {
            tab.setSelectedSubTabId(selectedSubTab.getId());
        }
        ViewHelper.saveColumnLayout(userBansTableView, tab.getUserBansTableColumnWidths(), tab.getUserBansTableColumnOrder());
        ViewHelper.saveColumnLayout(userNoteTableView, tab.getUserNoteTableColumnWidths(), tab.getUserNoteTableColumnOrder());
        ViewHelper.saveColumnLayout(userNameHistoryTableView, tab.getUserNameHistoryTableColumnWidths(), tab.getUserNameHistoryTableColumnOrder());
        ViewHelper.saveColumnLayout(userLastGamesTable, tab.getUserLastGamesTableColumnWidths(), tab.getUserLastGamesTableColumnOrder());
        ViewHelper.saveColumnLayout(userAvatarsTableView, tab.getUserAvatarsTableColumnWidths(), tab.getUserAvatarsTableColumnOrder());
        ViewHelper.saveColumnLayout(userGroupsTableView, tab.getUserGroupsTableColumnWidths(), tab.getUserGroupsTableColumnOrder());
        ViewHelper.saveColumnLayout(permissionsTableView, tab.getPermissionsTableColumnWidths(), tab.getPermissionsTableColumnOrder());
    }
}
