package com.faforever.moderatorclient.ui.moderation_reports;

import com.faforever.moderatorclient.ui.moderation_reports.ModeratorStatisticsFormatter.ModeratorActivity;
import com.faforever.moderatorclient.ui.main_window.ReportStatisticsController;
import com.faforever.moderatorclient.ui.main_window.UserManagementController;
import com.faforever.commons.api.dto.BanDurationType;
import com.faforever.commons.api.dto.BanStatus;
import com.faforever.commons.api.dto.ModerationReportStatus;
import com.faforever.commons.replay.ChatMessage;
import com.faforever.commons.replay.ModeratorEvent;
import com.faforever.commons.replay.ReplayDataParser;
import com.faforever.commons.replay.ReplayMetadata;
import com.faforever.commons.replay.GameOption;
import com.faforever.commons.replay.body.Event;
import com.faforever.commons.replay.body.EventCommandType;
import com.faforever.commons.replay.shared.LuaData;
import com.faforever.commons.map.PreviewGenerator;
import com.faforever.moderatorclient.api.FafApiCommunicationService;
import com.faforever.moderatorclient.api.domain.BanService;
import com.faforever.moderatorclient.api.domain.ModerationReportService;
import com.faforever.moderatorclient.api.domain.UserService;
import com.faforever.moderatorclient.config.ApplicationPaths;
import com.faforever.moderatorclient.config.TemplateAndReasonConfig;
import com.faforever.moderatorclient.replay.IncidentTimecodeParser;
import com.faforever.moderatorclient.replay.ReplayLauncher;
import com.faforever.moderatorclient.replay.ReplayPausePointService;
import com.faforever.moderatorclient.replay.ReplayStorageService;
import com.faforever.moderatorclient.ui.*;
import com.faforever.moderatorclient.ui.domain.BanInfoFX;
import com.faforever.moderatorclient.ui.domain.GameFX;
import com.faforever.moderatorclient.ui.domain.GamePlayerStatsFX;
import com.faforever.moderatorclient.mapstruct.GamePlayerStatsMapper;
import com.faforever.moderatorclient.ui.domain.MapVersionFX;
import com.faforever.moderatorclient.ui.domain.ModerationReportFX;
import com.faforever.moderatorclient.ui.domain.PlayerFX;
import com.faforever.moderatorclient.config.local.LocalPreferences;
import javafx.animation.KeyFrame;
import javafx.animation.Animation;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.collections.*;
import javafx.scene.input.Clipboard;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import javafx.util.Duration;
import org.springframework.beans.factory.annotation.Autowired;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.base.Strings;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.LongProperty;
import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.*;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.shape.Circle;
import javafx.stage.Modality;
import javafx.stage.Stage;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.compress.utils.Lists;
import org.apache.commons.lang3.time.DurationFormatUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.datatransfer.StringSelection;
import java.io.*;
import java.lang.reflect.Field;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javafx.scene.paint.Color;

import static java.text.MessageFormat.format;



@Component
@Slf4j
@RequiredArgsConstructor
public class ModerationReportController implements Controller<Region> {
    static final String WARNING_TEMPLATE_NAME = "Warning";
    static final String WARNING_TEMPLATE_FORMAT = "{reportIds}\n\nWarning - ReplayID {gameIds} - {reason}";
    private static final String CHEATS_ENABLED_KEY = "CheatsEnabled";
    private static final String VICTORY_KEY = "Victory";
    private static final String SHARE_KEY = "Share";
    private static final String COMMON_ARMY_KEY = "CommonArmy";
    private static final String DEMORALIZATION = "demoralization";
    private static final String ASSASSINATION = "Assassination (default)";
    private static final String OFF_STRING = "Off";
    private static final String REPORTER_TEXT_STYLE = "-fx-text-fill: lightblue;";
    private static final String OFFENDER_TEXT_STYLE = "-fx-text-fill: lightcoral;";
    private static final double RECENT_BANS_DIALOG_DEFAULT_WIDTH = 1400;
    private static final double RECENT_BANS_DIALOG_DEFAULT_HEIGHT = 640;
    private static final double RECENT_BANS_DIALOG_MIN_WIDTH = 800;
    private static final double RECENT_BANS_DIALOG_MIN_HEIGHT = 300;
    private static final ExecutorService BACKGROUND_EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r);
        t.setDaemon(true);
        return t;
    });

    private final ObjectMapper objectMapper;
    private final ModerationReportService moderationReportService;
    private final UiService uiService;
    private final FafApiCommunicationService fafApiCommunicationService;
    private final PlatformService platformService;
    private final ObservableList<PlayerFX> accountPlayersOfCurrentlySelectedReport = FXCollections.observableArrayList();
    private final ObservableList<PlayerFX> reportedPlayersOfCurrentlySelectedReport = FXCollections.observableArrayList();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.ALWAYS)
            .build();
    private final BanService banService;
    private final UserService userService;
    private final GamePlayerStatsMapper gamePlayerStatsMapper;
    /** Team of each player of the selected report's game, by player id; filled once the game's players load. */
    private final Map<String, Byte> teamsOfCurrentlySelectedReportGame = new HashMap<>();
    private final ReplayStorageService replayStorageService;
    private final ReplayLauncher replayLauncher;
    private final ReplayPausePointService replayPausePointService;
    public Button createReportForumReporterButton;
    public Button createReportForumOffenderButton;
    public GridPane reportStatsGrid;
    /** Says whether the stats cover every report or only the first page while the rest still load. */
    public Label reportStatsTitleLabel;
    /** Coalesces list changes: loading adds reports one by one, the stats are counted once per batch. */
    private final java.util.concurrent.atomic.AtomicBoolean reportStatsUpdatePending = new java.util.concurrent.atomic.AtomicBoolean();
    public TableColumn lastActivity;
    @FXML
    public Button copyModeratorEventsButton;
    @FXML
    public Button copyChatLogButtonOffenderOnly;
    @FXML
    public Button copyAllForAiButton;
    /** Pieces of the "Copy All for AI" text for the selected game; null until that part has loaded. */
    private String aiChatLog;
    private String aiModeratorEvents;
    /** The report the AI-copy parts above were loaded for. */
    private String aiReportId;
    @FXML
    public Text moderatorStatisticsLastWeekText;
    @FXML
    public Text moderatorStatisticsThisWeekText;
    @FXML
    public Text moderatorStatisticsLastMonthText;
    @FXML
    public Text moderatorStatisticsThisMonthText;
    @FXML
    public TextField quotaUserInputTextField;
    @FXML
    public Text quotaResultModeratorsText;
    @FXML
    public Button calculateQuotaButton;
    @FXML
    public TextField initialReportsLoadingTextField;
    @FXML
    public CheckBox fetchReportsOnStartupCheckBox;
    @FXML
    private CheckBox showEnforceRatingCheckBox;
    @FXML
    private CheckBox showGameResultCheckBox;
    @FXML
    private CheckBox showJsonStatsCheckBox;
    @FXML
    private CheckBox showGameEndedCheckBox;
    @FXML
    private FilteredList<ModerationReportFX> filteredItemList;
    @FXML
    private ObservableMap<Integer, ModerationReportFX> itemMap;
    @FXML
    private ObservableList<ModerationReportFX> itemList;
    private ModerationReportFX currentlySelectedItemNotNull;
    private volatile ReplayTimeline replayTimeline;

    public Button copyReporterIdButton;
    @FXML
    public TableView<Offender> mostReportedAccountsTableView;
    @FXML
    public TextArea moderatorStatisticsTextArea;
    @FXML
    public CheckBox showNotifyChatMessages;
    @FXML
    public CheckBox autoLoadChatLogCheckBox;
    public Button useTemplateWithoutReasonsButton;
    public TableView<ModeratorStatistics> moderatorStatisticsTableView;
    public Button useTemplateWithReasonsButton;
    @FXML
    public TextFlow moderatorEventTextFlow;
    @FXML
    public Canvas paintingCanvas;
    @FXML
    public Canvas paintingOverviewCanvas;
    @FXML
    public Slider paintingTimeSlider;
    @FXML
    public TextField replayTimeTextField;
    @FXML
    public TextField replayDrawingFadeSecondsTextField;
    @FXML
    public TextField replayMarkerFadeSecondsTextField;
    @FXML
    public TextField replayPlaybackSpeedTextField;
    @FXML
    public Button replayPlayPauseButton;
    @FXML
    public Label replayEventDetailLabel;
    @FXML
    public ListView<ReplayTimelineEntry> replayTimelineListView;
    @FXML
    public VBox replayPlayersLegend;
    @FXML
    public ListView<ReplayDetailEntry> replayDetailListView;
    @FXML
    public Label replayDetailSummaryLabel;
    @FXML
    public ComboBox<String> replayDetailPlayerFilterComboBox;
    @FXML
    public ComboBox<String> replayDetailEventFilterComboBox;
    @FXML
    public TextField replayDetailSearchTextField;
    private static final String REPLAY_DETAIL_FILTER_ALL = "All";
    private static final String REPLAY_VAULT_URL = "https://vault.jipwijnia.nl/replay/";
    private String replayVaultGameId;
    private List<ReplayDetailEntry> currentReplayDetailEntries = List.of();
    private Map<String, ReplayFaction> currentReplayPlayerFactions = Map.of();
    private List<PaintingBrushStroke> currentPaintingStrokes = new ArrayList<>();
    private List<ReplayMapMarker> currentReplayMapMarkers = new ArrayList<>();
    private List<ReplayTimelineEntry> currentReplayTimeline = new ArrayList<>();
    private Image replayMapPreview;
    private Map<String, Color> currentReplayPlayerColors = new LinkedHashMap<>();
    /** The player colors plus one for every other name that drew or marked something on the map. */
    private Map<String, Color> currentReplayMapColors = Map.of();
    private Timeline replayPlaybackTimeline;
    private boolean synchronizingReplayTimelineSelection;
    private boolean selectingReplayTimelineFromUser;
    private int currentReplayTimelineIndex = -1;
    private float replayMapWidth;
    private float replayMapHeight;
    private float paintingMinX, paintingMinZ, paintingMaxX, paintingMaxZ;
    /** Strokes on the overview as last drawn; it only grows or shrinks with the time. */
    private long paintingOverviewStrokeCount;
    @FXML
    public TextField getModeratorEventsForReplayIdTextField;
    @FXML
    public Button getModeratorEventsReplayIdButton;
    @FXML
    public Text manualReplayLookupInfoText;
    @FXML
    public CheckBox pingOfTypeMoveFilterCheckBox;
    @FXML
    public CheckBox pingOfTypeAttackFilterCheckBox;
    @FXML
    public CheckBox pingOfTypeAlertFilterCheckBox;
    @FXML
    public CheckBox showSelfDestructionUnitsCheckBox;
    @FXML
    public TextField thresholdToShowSelfDestructionUnitsEventTextField;
    @FXML
    public CheckBox showFocusArmyFromCheckBox;
    @FXML
    public CheckBox showTextMarkersCheckBox;
    public ChoiceBox<ChooseableStatus> statusChoiceBox;
    @FXML
    public SplitPane root;
    @FXML
    public TextField playerNameFilterTextField;
    @FXML
    public TableView<ModerationReportFX> reportTableView;
    @FXML
    public Button editReportButton;
    @FXML
    public TableView<PlayerFX> reportedPlayerTableView;
    @FXML
    public CheckBox autoSearchReportedAccountInUserManagementCheckBox;
    @FXML
    public CheckBox enableManualReplayLookupCheckBox;
    @FXML
    public CheckBox showOpenLogsInNotepadPlusPlusButtonCheckBox;
    public CheckBox showCopyChatLogButtonCheckBox;
    public CheckBox showCopyChatOffenderButtonCheckBox;
    public CheckBox showCopyModeratorEventsButtonCheckBox;
    public CheckBox showCopyAllForAiButtonCheckBox;
    @FXML
    public CheckBox showReportPlayerRoleLabelsCheckBox;
    @FXML
    public TabPane reportDetailsTabPane;
    @FXML
    public Tab reportSettingsTab;
    @FXML
    public TextFlow chatLogTextFlow;
    public Button copyReportedUserIdButton;
    public Button copyChatLogButton;
    public Button openLogsInNotepadPlusPlusButton;
    public Button copyReportIdButton;
    public Button copyGameIdButton;
    public Button startReplayButton;

    private final LocalPreferences localPreferences;

    @Autowired
    public ReportStatisticsController reportStatisticsController;

    @Autowired
    public UserManagementController userManagementController;

    @Value("${faforever.vault.replay-download-url-format}")
    private String replayDownLoadFormat;

    @Override
    public SplitPane getRoot() {
        return root;
    }

    public void onCopyReportedUserID() {
        setSysClipboardText(copyReportedUserIdButton.getId());
    }

    public void onCopyChatLog() {
        copyWithFeedback(copyChatLogButton, copyChatLogButton.getId());
    }

    private static final String COPIED_TEXT = "Copied";

    /** Copies the text and briefly shows "Copied" on the button; nothing happens while the content is not loaded. */
    private void copyWithFeedback(Button button, String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        setSysClipboardText(text);
        String label = button.getText();
        if (COPIED_TEXT.equals(label)) {
            return; // second click while the feedback still shows; the first click restores the label
        }
        button.setText(COPIED_TEXT);
        PauseTransition pause = new PauseTransition(Duration.millis(1000));
        // a report switch may relabel the button meanwhile ("Loading ..."): only undo our own label
        pause.setOnFinished(e -> {
            if (COPIED_TEXT.equals(button.getText())) {
                button.setText(label);
            }
        });
        pause.play();
    }

    public void onOpenLogsInNotepadPlusPlus() {
        String chatLog = copyChatLogButton.getId();
        String moderatorEvents = copyModeratorEventsButton.getId();
        if (chatLog == null || chatLog.isBlank()) {
            ViewHelper.errorDialog("Logs unavailable", "Load a report chat log before opening logs in Notepad++.");
            return;
        }
        if (moderatorEvents == null || moderatorEvents.isBlank()) {
            ViewHelper.errorDialog("Logs unavailable", "Load moderator events before opening logs in Notepad++.");
            return;
        }

        try {
            Path chatLogFile = Files.createTempFile("faf-chat-log-", ".txt");
            Path moderatorEventsFile = Files.createTempFile("faf-moderator-events-", ".txt");
            chatLogFile.toFile().deleteOnExit();
            moderatorEventsFile.toFile().deleteOnExit();
            Files.writeString(chatLogFile, chatLog, StandardCharsets.UTF_8);
            Files.writeString(moderatorEventsFile, moderatorEvents, StandardCharsets.UTF_8);
            new ProcessBuilder(resolveNotepadPlusPlusExecutable(),
                    chatLogFile.toAbsolutePath().toString(),
                    moderatorEventsFile.toAbsolutePath().toString()).start();
        } catch (IOException e) {
            log.error("Failed to open logs in Notepad++", e);
            ViewHelper.errorDialog("Notepad++ required",
                    "Install Notepad++ in the standard location or make sure notepad++ is available on PATH, then try again.");
        }
    }

    private String resolveNotepadPlusPlusExecutable() {
        Path path = ViewHelper.resolveNotepadPlusPlusPath();
        return path != null ? path.toString() : "notepad++";
    }

    public void onCopyChatLogButtonOffenderOnly() {
        copyWithFeedback(copyChatLogButtonOffenderOnly, copyChatLogButtonOffenderOnly.getId());
    }

    public void onCopyModeratorEvents() {
        copyWithFeedback(copyModeratorEventsButton, copyModeratorEventsButton.getId());
    }

    public void onCopyAllForAi() {
        List<ModerationReportFX> selected = selectedReportsForAi();
        if (selected.size() > 1) {
            copyAllForAiOfReports(selected);
            return;
        }
        ModerationReportFX report = currentlySelectedItemNotNull;
        if (aiChatLog == null || aiModeratorEvents == null || report == null
                || !Objects.equals(aiReportId, report.getId())) {
            return;
        }
        // read now, so a prompt edited in Settings after the replay loaded is the one copied
        copyWithFeedback(copyAllForAiButton,
                buildAllForAiText(report, aiChatLog, aiModeratorEvents, gamingModeratorPrompt(report)));
    }

    /** One report's copy, headed by who reported whom and the report description. */
    static String buildAllForAiText(ModerationReportFX report, String chatLog, String moderatorEvents, String prompt) {
        return buildAllForAiText(reportSummaryLine(report) + "\n\n" + chatLog, moderatorEvents, prompt);
    }

    /** True while "Copy All for AI" downloads the replays of several selected reports. */
    private volatile boolean copyAllForAiOfReportsRunning;

    /** The selected reports in table order, one entry per report. */
    private List<ModerationReportFX> selectedReportsForAi() {
        if (reportTableView == null) {
            return List.of();
        }
        return reportTableView.getSelectionModel().getSelectedItems().stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    /**
     * Copies every selected report: each game's replay is loaded once, its chat log and moderator events follow
     * the reports made about it, and one prompt naming all offenders and reporters comes last.
     */
    private void copyAllForAiOfReports(List<ModerationReportFX> reports) {
        if (copyAllForAiOfReportsRunning) {
            return;
        }
        Map<String, List<ModerationReportFX>> reportsByGame = new LinkedHashMap<>();
        List<ModerationReportFX> withoutGame = new ArrayList<>();
        for (ModerationReportFX report : reports) {
            if (report.getGame() == null || report.getGame().getId() == null) {
                withoutGame.add(report);
            } else {
                reportsByGame.computeIfAbsent(report.getGame().getId(), id -> new ArrayList<>()).add(report);
            }
        }
        String prompt = gamingModeratorPrompt(
                reports.stream().flatMap(r -> r.getReportedUsers() == null ? Stream.empty() : r.getReportedUsers().stream())
                        .map(PlayerFX::getRepresentation).distinct().collect(Collectors.joining(", ")),
                reports.stream().map(ModerationReportFX::getReporter).filter(Objects::nonNull)
                        .map(PlayerFX::getRepresentation).distinct().collect(Collectors.joining(", ")));

        copyAllForAiOfReportsRunning = true;
        copyAllForAiButton.setDisable(true);
        copyAllForAiButton.setText("Loading All for AI (0/" + reportsByGame.size() + ")");
        BACKGROUND_EXECUTOR.submit(() -> {
            StringBuilder text = new StringBuilder();
            int done = 0;
            int failed = 0;
            try {
                for (List<ModerationReportFX> gameReports : reportsByGame.values()) {
                    String section = buildAiSectionOfGame(gameReports);
                    if (section == null) {
                        failed++;
                    }
                    text.append(section == null ? unavailableAiSection(gameReports) : section).append("\n\n");
                    int progress = ++done;
                    Platform.runLater(() -> copyAllForAiButton.setText(
                            "Loading All for AI (" + progress + "/" + reportsByGame.size() + ")"));
                }
                for (ModerationReportFX report : withoutGame) {
                    text.append(reportSummaryLine(report)).append("\n(no game attached to this report)\n\n");
                }
                if (prompt != null && !prompt.isBlank()) {
                    text.append(prompt.strip());
                }
                String result = text.toString().strip() + "\n";
                int failedGames = failed;
                Platform.runLater(() -> {
                    copyAllForAiOfReportsRunning = false;
                    refreshCopyAllForAiState();
                    copyWithFeedback(copyAllForAiButton, result);
                    if (failedGames > 0) {
                        log.warn("Copy All for AI: {} of {} replays could not be loaded", failedGames, reportsByGame.size());
                    }
                });
            } catch (Exception e) {
                log.error("Copy All for AI failed for {} reports", reports.size(), e);
                Platform.runLater(() -> {
                    copyAllForAiOfReportsRunning = false;
                    refreshCopyAllForAiState();
                });
            }
        });
    }

    /** One game's chat log and moderator events, headed by the reports made about it; null if the replay failed. */
    private String buildAiSectionOfGame(List<ModerationReportFX> gameReports) {
        ModerationReportFX first = gameReports.getFirst();
        GameFX game = first.getGame();
        Path tempFilePath = createTempFile(game);
        if (tempFilePath == null) {
            return null;
        }
        try {
            HttpResponse<Path> response = downloadReplay(game, tempFilePath);
            if (response == null || response.statusCode() != 200) {
                log.warn("Copy All for AI: replay {} not available (status {})", game.getId(),
                        response == null ? "none" : response.statusCode());
                return null;
            }
            try (ReplayStorageService.PreparedReplay preparedReplay = replayStorageService.prepareReplayForParsing(tempFilePath)) {
                ReplayDataParser parser = new ReplayDataParser(preparedReplay.path(), objectMapper);
                StringBuilder chatLog = new StringBuilder(formatChatHeader(gameReports, game));
                for (ModerationReportFX report : gameReports) {
                    chatLog.append(reportSummaryLine(report)).append("\n");
                }
                chatLog.append("\n")
                        .append(generateMetadataInfo(parser, first))
                        .append(filterAndAppendChatLog(generateChatLog(parser)));
                String moderatorEvents = formatModeratorEvents(parser.getModeratorEvents(), playerInfoMapOf(parser)).stream()
                        .map(event -> String.format("%s from %s : %s",
                                formatChatMessageTime(event.timeMillis()), event.source(), event.message()))
                        .collect(Collectors.joining("\n"));
                return buildAllForAiText(chatLog.toString(), moderatorEvents, null).strip();
            }
        } catch (Exception e) {
            log.error("Copy All for AI: failed to read replay {}", game.getId(), e);
            return null;
        } finally {
            deleteTempFile(tempFilePath);
        }
    }

    private String unavailableAiSection(List<ModerationReportFX> gameReports) {
        StringBuilder text = new StringBuilder(formatChatHeader(gameReports, gameReports.getFirst().getGame()));
        for (ModerationReportFX report : gameReports) {
            text.append(reportSummaryLine(report)).append("\n");
        }
        return text.append("\n(replay not available, chat log and moderator events missing)").toString();
    }

    /** "Report 58948: Rogerstalker -> boss1100 at 16:00: description", so the AI knows which report claims what. */
    static String reportSummaryLine(ModerationReportFX report) {
        String reporter = report.getReporter() == null ? "?" : report.getReporter().getRepresentation();
        String offenders = report.getReportedUsers() == null || report.getReportedUsers().isEmpty() ? "?"
                : report.getReportedUsers().stream().map(PlayerFX::getRepresentation).collect(Collectors.joining(", "));
        String timecode = report.getGameIncidentTimecode();
        String description = report.getReportDescription() == null ? "" : report.getReportDescription().strip()
                .replaceAll("\\s*\\R\\s*", " / ");
        return "Report " + report.getId() + ": " + reporter + " -> " + offenders
                + (timecode == null || timecode.isBlank() ? "" : " at " + timecode.strip())
                + (description.isEmpty() ? "" : ": " + description);
    }

    /** The AI prompt from templateGamingModeratorTask.txt, with this report's offender and reporter filled in. */
    private String gamingModeratorPrompt(ModerationReportFX report) {
        String offenderNames = report.getReportedUsers() == null ? "" : report.getReportedUsers().stream()
                .map(PlayerFX::getRepresentation)
                .collect(Collectors.joining(", "));
        String reporter = report.getReporter() == null ? "" : String.valueOf(report.getReporter().getRepresentation());
        return gamingModeratorPrompt(offenderNames, reporter);
    }

    private String gamingModeratorPrompt(String offenderNames, String reporter) {
        Path template = ApplicationPaths.resolveConfigurationFile("templateGamingModeratorTask.txt");
        StringBuilder prompt = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new FileReader(template.toFile()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                prompt.append(line.replace("%offenderNames%", offenderNames).replace("%reporter%", reporter)).append("\n");
            }
        } catch (IOException e) {
            log.warn("Failed to read gaming moderator task template", e);
        }
        return prompt.toString();
    }

    /** Full chat log, then every moderator event, then the AI prompt last so it reads as the instruction. */
    static String buildAllForAiText(String chatLog, String moderatorEvents, String prompt) {
        StringBuilder text = new StringBuilder(chatLog.stripTrailing())
                .append("\n\nMODERATOR EVENTS\n\n")
                .append(moderatorEvents.isBlank() ? "(none)" : moderatorEvents.strip());
        if (prompt != null && !prompt.isBlank()) {
            text.append("\n\n").append(prompt.strip());
        }
        return text.append("\n").toString();
    }

    private void resetCopyAllForAi() {
        aiReportId = null;
        aiChatLog = null;
        aiModeratorEvents = null;
        refreshCopyAllForAiState();
    }

    /** Keeps a loaded log part for "Copy All for AI"; a part of another report first clears the old parts. */
    private void claimCopyAllForAi(String reportId) {
        if (!Objects.equals(aiReportId, reportId)) {
            resetCopyAllForAi();
            aiReportId = reportId;
        }
    }

    private void refreshCopyAllForAiState() {
        if (copyAllForAiOfReportsRunning) {
            return; // the multi-report copy shows its own progress
        }
        int selectedReports = selectedReportsForAi().size();
        if (selectedReports > 1) {
            // the replays of all selected reports are loaded on click
            copyAllForAiButton.setDisable(false);
            copyAllForAiButton.setText("Copy All for AI (" + selectedReports + ")");
            return;
        }
        boolean ready = aiChatLog != null && aiModeratorEvents != null;
        copyAllForAiButton.setDisable(!ready);
        copyAllForAiButton.setText(ready ? "Copy All for AI" : "All for AI n/a");
    }

    public void onCopyReporterIdButton() {
        setSysClipboardText(copyReporterIdButton.getId());
    }

    public void onCopyReportID() {
        setSysClipboardText(copyReportIdButton.getId() + ",");
    }

    public void onCopyGameID() {
        setSysClipboardText(copyGameIdButton.getId());
    }

    public void onStartReplay() {
        String gameId = startReplayButton.getId();
        ModerationReportFX report = currentlySelectedItemNotNull;
        String incidentTimecode = report != null && report.getGame() != null
                && Objects.equals(report.getGame().getId(), gameId)
                ? report.getGameIncidentTimecode()
                : null;
        if (!offerModInstallOnce()) {
            return; // cancelled: the replay is not started
        }
        if (needsPauseTimePrompt(incidentTimecode)) {
            Optional<String> chosen = askForPauseTime(incidentTimecode);
            if (chosen.isEmpty()) {
                return; // cancelled: the replay is not started
            }
            incidentTimecode = chosen.get();
        }
        ReplayTimeline timeline = replayTimeline;
        // several reports can share a game: the offender to watch belongs to the report, not the game
        boolean timelineMatches = timeline != null && Objects.equals(timeline.gameId(), gameId)
                && report != null && Objects.equals(timeline.reportId(), report.getId());
        List<ReplayPausePointService.TimelineEvent> events = timelineMatches ? timeline.events() : List.of();
        String focusPlayer = timelineMatches ? timeline.offenderReplayName() : null;
        replayLauncher.downloadAndOpen(gameId, incidentTimecode, events, focusPlayer,
                timelineMatches ? timeline.reporterReplayName() : null, focusPlayer);
    }

    /**
     * The first Start Replay without the Replay Pause Points mod offers to install it; after that answer it is
     * never asked again, and Settings is where to change it. Returns false when the user cancels the replay.
     */
    private boolean offerModInstallOnce() {
        LocalPreferences.TabSettings settings = localPreferences.getTabSettings();
        if (settings.isReplayPauseModInstallOffered()) {
            return true;
        }
        ReplayPausePointService.ModStatus status;
        try {
            status = replayPausePointService.describeMod();
        } catch (RuntimeException e) {
            log.warn("Could not check whether the Replay Pause Points mod is installed", e);
            return true;
        }
        if (status.state() != ReplayPausePointService.ModState.NOT_INSTALLED) {
            return true;
        }

        ButtonType install = new ButtonType("Install and Start", ButtonBar.ButtonData.OK_DONE);
        ButtonType skip = new ButtonType("Start Without", ButtonBar.ButtonData.NO);
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, "", install, skip, ButtonType.CANCEL);
        alert.setTitle("Start Replay");
        alert.setHeaderText("Install the Replay Pause Points mod?");
        alert.setContentText("""
                The mod pauses the replay at the report's incident time, fast-forwards to it, watches from the \
                reported player's view and lists the report's events and chat in-game.

                It is copied into your FA mods folder and enabled in Game.prefs. You are asked only this once: \
                Settings > Replay Pause Points can install it later and has more information.""");
        alert.getDialogPane().setMinHeight(Region.USE_PREF_SIZE);
        if (startReplayButton.getScene() != null) {
            alert.initOwner(startReplayButton.getScene().getWindow());
        }
        applyCurrentTheme(alert.getDialogPane().getScene());
        Optional<ButtonType> answer = alert.showAndWait();
        if (answer.isEmpty() || answer.get() == ButtonType.CANCEL) {
            return false; // not answered: ask again next time
        }
        settings.setReplayPauseModInstallOffered(true);
        if (answer.get() == install) {
            try {
                replayPausePointService.installMod();
            } catch (IOException | RuntimeException e) {
                log.warn("Could not install the Replay Pause Points mod from Start Replay", e);
                Alert failed = new Alert(Alert.AlertType.WARNING,
                        "The mod could not be installed: " + (e.getMessage() == null ? e : e.getMessage())
                                + "\n\nThe replay starts without it. Settings > Replay Pause Points can try again.");
                failed.setHeaderText("Replay Pause Points");
                if (startReplayButton.getScene() != null) {
                    failed.initOwner(startReplayButton.getScene().getWindow());
                }
                applyCurrentTheme(failed.getDialogPane().getScene());
                failed.showAndWait();
            }
        }
        return true;
    }

    private boolean needsPauseTimePrompt(String incidentTimecode) {
        LocalPreferences.TabSettings settings = localPreferences.getTabSettings();
        return settings.isAutoPauseReplayAtIncidentCheckBox()
                && settings.isAskForPauseTimeWhenUnreadableCheckBox()
                && IncidentTimecodeParser.parse(incidentTimecode).isEmpty();
    }

    /**
     * Asks when to pause because the report's timecode has no readable time. Returns the time typed, an empty
     * string for no pause, or empty when cancelled.
     */
    private Optional<String> askForPauseTime(String incidentTimecode) {
        ButtonType pauseThere = new ButtonType("Pause There", ButtonBar.ButtonData.OK_DONE);
        ButtonType noPause = new ButtonType("No Pause", ButtonBar.ButtonData.OTHER);
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("Start Replay");
        dialog.setHeaderText(incidentTimecode == null || incidentTimecode.isBlank()
                ? "The report has no incident timecode."
                : "The incident timecode \"" + incidentTimecode.strip() + "\" has no readable game time.");
        dialog.setContentText("Pause at (HH:MM:SS, MM:SS or minutes):");
        dialog.getDialogPane().getButtonTypes().setAll(pauseThere, noPause, ButtonType.CANCEL);
        if (startReplayButton.getScene() != null) {
            dialog.initOwner(startReplayButton.getScene().getWindow());
        }
        applyCurrentTheme(dialog.getDialogPane().getScene());
        Node pauseButton = dialog.getDialogPane().lookupButton(pauseThere);
        // only a time the replay can use enables "Pause There"
        pauseButton.disableProperty().bind(Bindings.createBooleanBinding(
                () -> IncidentTimecodeParser.parse(dialog.getEditor().getText()).isEmpty(),
                dialog.getEditor().textProperty()));
        dialog.setResultConverter(button -> button == pauseThere ? dialog.getEditor().getText()
                : button == noPause ? "" : null);
        return dialog.showAndWait();
    }

    private void removeTrailingComma(StringBuilder sb) {
        if (!sb.isEmpty() && sb.charAt(sb.length() - 1) == ',') {
            sb.deleteCharAt(sb.length() - 1);
        }
    }

    public void onUseTemplateWithoutReasonsButton() {
        ObservableList<ModerationReportFX> selectedItems = reportTableView.getSelectionModel().getSelectedItems();
        if (selectedItems == null || selectedItems.isEmpty()) {
            return;
        }

        String selectedReportIds = selectedItems.stream()
                .map(item -> String.valueOf(item.getId()))
                .collect(Collectors.joining(","));

        String selectedGameIds = selectedItems.stream()
                .map(ModerationReportFX::getGame)
                .filter(Objects::nonNull)
                .map(game -> String.valueOf(game.getId()))
                .distinct()
                .collect(Collectors.joining(","));

        TemplateAndReasonConfig templateAndReasonConfig = loadTemplateAndReasonConfig();
        if (templateAndReasonConfig == null || templateAndReasonConfig.getTemplates() == null || templateAndReasonConfig.getTemplates().isEmpty()) {
            log.warn("No ban template found in templatesAndReasons.json");
            return;
        }

        String result = formatTemplate(templateAndReasonConfig.getTemplates().getFirst(), selectedReportIds, selectedGameIds, "SOME_REASON");
        ClipboardContent clipboardContent = new ClipboardContent();
        clipboardContent.putString(result);
        Clipboard.getSystemClipboard().setContent(clipboardContent);

        useTemplateWithoutReasonsButton.setText("Copied");
        PauseTransition pause = new PauseTransition(Duration.millis(750));
        pause.setOnFinished(e -> useTemplateWithoutReasonsButton.setText("Template No Reasons"));
        pause.play();
    }

    public void onUseTemplateWithReasonsButton() {
        try {
            ObservableList<ModerationReportFX> selectedItems = reportTableView.getSelectionModel().getSelectedItems();

            String selectedIds = selectedItems.stream()
                    .map(item -> String.valueOf(item.getId()))
                    .collect(Collectors.joining(","));

            String selectedGameIds = selectedItems.stream()
                    .map(ModerationReportFX::getGame)
                    .filter(Objects::nonNull)
                    .map(game -> String.valueOf(game.getId()))
                    .distinct()
                    .collect(Collectors.joining(","));

            TemplateAndReasonConfig templateAndReasonConfig = loadTemplateAndReasonConfig();
            if (templateAndReasonConfig == null) {
                log.error("Error importing templatesAndReasons.json - Maybe JSON style errors.");
                return;
            }

            List<TemplateAndReasonConfig> templates = templateAndReasonConfig.getTemplates();
            List<String> reasons = templateAndReasonConfig.getReasons();

            Platform.runLater(() -> {
                Stage templateStage = new Stage();
                templateStage.setTitle("Select Template");

                GridPane gridPane = new GridPane();
                gridPane.setHgap(10);
                gridPane.setVgap(10);
                gridPane.setPadding(new Insets(10));

                ComboBox<TemplateAndReasonConfig> templateComboBox = new ComboBox<>();
                templateComboBox.getItems().addAll(templates);
                if (!templates.isEmpty()) {
                    templateComboBox.setValue(templates.getFirst());
                }
                templateComboBox.setCellFactory(param -> new ListCell<TemplateAndReasonConfig>() {
                    @Override
                    protected void updateItem(TemplateAndReasonConfig item, boolean empty) {
                        super.updateItem(item, empty);
                        setText(empty ? "" : item.getName());
                    }
                });
                templateComboBox.setButtonCell(new ListCell<TemplateAndReasonConfig>() {
                    @Override
                    protected void updateItem(TemplateAndReasonConfig item, boolean empty) {
                        super.updateItem(item, empty);
                        setText(empty ? "" : item.getName());
                    }
                });

                gridPane.add(new Label("Template:"), 0, 0);
                gridPane.add(templateComboBox, 1, 0);

                List<CheckBox> reasonCheckBoxes = reasons.stream()
                        .map(CheckBox::new)
                        .toList();

                for (int i = 0; i < reasonCheckBoxes.size(); i++) {
                    gridPane.add(reasonCheckBoxes.get(i), 0, i + 1);
                }

                Button okButton = new Button("Copy Ban Template");
                Button warningOkButton = new Button("Copy Warning Template");
                Button referenceOkButton = new Button("Copy Reference Template");
                HBox buttonRow = new HBox(10, okButton, warningOkButton, referenceOkButton);
                for (Button button : List.of(okButton, warningOkButton, referenceOkButton)) {
                    button.setMinWidth(150);
                    button.setMaxWidth(Double.MAX_VALUE);
                    HBox.setHgrow(button, javafx.scene.layout.Priority.ALWAYS);
                }
                gridPane.add(buttonRow, 0, reasonCheckBoxes.size() + 1, 2, 1);

                Scene scene = new Scene(gridPane);
                templateStage.setScene(scene);
                templateStage.show();

                okButton.setOnAction(event -> {
                    TemplateAndReasonConfig selectedTemplate = templateComboBox.getValue();
                    if (selectedTemplate == null) {
                        return;
                    }

                    copyTemplateToClipboard(selectedTemplate, reasonCheckBoxes, selectedIds, selectedGameIds);
                    closeTemplateStageAfterCopy(templateStage);
                });

                warningOkButton.setOnAction(event -> {
                    TemplateAndReasonConfig warningTemplate = findWarningTemplate(templates);
                    copyTemplateToClipboard(warningTemplate, reasonCheckBoxes, selectedIds, selectedGameIds);
                    closeTemplateStageAfterCopy(templateStage);
                });

                referenceOkButton.setOnAction(event -> {
                    copyReferenceTemplateToClipboard(reasonCheckBoxes, selectedIds, selectedGameIds);
                    closeTemplateStageAfterCopy(templateStage);
                });
            });
        } catch (Exception e) {
            log.warn("Error in template-with-reasons button", e);
        }
    }

    private void copyTemplateToClipboard(TemplateAndReasonConfig selectedTemplate, List<CheckBox> reasonCheckBoxes, String selectedIds, String selectedGameIds) {
        String selectedReasons = reasonCheckBoxes.stream()
                .filter(CheckBox::isSelected)
                .map(CheckBox::getText)
                .collect(Collectors.joining(", "));

        String result = formatTemplate(selectedTemplate, selectedIds, selectedGameIds, selectedReasons);

        ClipboardContent clipboardContent = new ClipboardContent();
        clipboardContent.putString(result);
        Clipboard.getSystemClipboard().setContent(clipboardContent);
    }

    private String formatTemplate(TemplateAndReasonConfig selectedTemplate, String selectedIds, String selectedGameIds, String selectedReasons) {
        String result = selectedTemplate.getFormat()
                .replace("{reportIds}", selectedIds)
                .replace("{reason}", selectedReasons);

        if (selectedGameIds.isEmpty()) {
            result = result.replace("ReplayID", "");
            result = result.replace(" -  {gameIds}", "");
            result = result.replace("{gameIds}", "");
        } else {
            result = result.replace("{gameIds}", selectedGameIds);
        }

        return result;
    }

    private void copyReferenceTemplateToClipboard(List<CheckBox> reasonCheckBoxes, String selectedIds, String selectedGameIds) {
        String selectedReasons = reasonCheckBoxes.stream()
                .filter(CheckBox::isSelected)
                .map(CheckBox::getText)
                .collect(Collectors.joining(", "));

        String result;
        if (selectedGameIds.isEmpty()) {
            result = selectedIds + "\n\n" + "Reference - " + selectedReasons;
        } else {
            result = selectedIds + "\n\n" + "Reference - ReplayID " + selectedGameIds + " - " + selectedReasons;
        }

        ClipboardContent clipboardContent = new ClipboardContent();
        clipboardContent.putString(result);
        Clipboard.getSystemClipboard().setContent(clipboardContent);
    }

    private void closeTemplateStageAfterCopy(Stage templateStage) {
        useTemplateWithReasonsButton.setText("Copied");
        templateStage.close();

        PauseTransition pause = new PauseTransition(Duration.millis(750));
        pause.setOnFinished(e -> useTemplateWithReasonsButton.setText("Template With Reasons"));
        pause.play();
    }

    private TemplateAndReasonConfig loadTemplateAndReasonConfig() {
        File templatesAndReasonsFile = ApplicationPaths.resolveConfigurationFile("templatesAndReasons.json").toFile();
        try {
            return objectMapper.readValue(templatesAndReasonsFile, TemplateAndReasonConfig.class);
        } catch (IOException e) {
            log.warn("Failed to load templates and reasons config", e);
        }
        return null;
    }

    static TemplateAndReasonConfig findWarningTemplate(List<TemplateAndReasonConfig> templates) {
        if (templates != null) {
            Optional<TemplateAndReasonConfig> warningTemplate = templates.stream()
                    .filter(template -> WARNING_TEMPLATE_NAME.equalsIgnoreCase(template.getName()))
                    .findFirst();
            if (warningTemplate.isPresent()) {
                return warningTemplate.get();
            }
        }

        TemplateAndReasonConfig warningTemplate = new TemplateAndReasonConfig();
        warningTemplate.setName(WARNING_TEMPLATE_NAME);
        warningTemplate.setFormat(WARNING_TEMPLATE_FORMAT);
        return warningTemplate;
    }

    /** Set up once: handlers added per refresh would pile up and each keep that refresh's reports in memory. */
    private void initializeMostReportedAccountsTable() {
        showFullReportersOnHover();

        mostReportedAccountsTableView.getSelectionModel().selectedItemProperty().addListener((obs, oldSelection, newSelection) -> {
            if (newSelection != null) {
                String fullPlayer = newSelection.getPlayer();
                String playerNameOnly = fullPlayer.split("\\s*\\[")[0];
                playerNameFilterTextField.setText(playerNameOnly);
            }
        });

        // Ctrl + C copy functionality
        mostReportedAccountsTableView.setOnKeyPressed(event -> {
            if (event.isControlDown() && event.getCode() == KeyCode.C) {
                Offender selectedOffender = mostReportedAccountsTableView.getSelectionModel().getSelectedItem();
                if (selectedOffender != null) {
                    StringSelection stringSelection = new StringSelection(selectedOffender.getPlayer());
                    java.awt.datatransfer.Clipboard clipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
                    clipboard.setContents(stringSelection, null);
                }
            }
        });
    }

    private void showInTableRepeatedOffenders(List<ModerationReportFX> reps) {
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() {
                List<ModerationReportFX> reports = Lists.newArrayList(reps.listIterator());

                Map<String, Long> offendersAwaitingReports = reports.stream()
                        .filter(report -> report.getReportStatus().equals(ModerationReportStatus.AWAITING))
                        .flatMap(report -> report.getReportedUsers().stream())
                        .collect(Collectors.groupingBy(PlayerFX::getRepresentation, Collectors.counting()));

                Map<String, Long> offendersCompletedReports = reports.stream()
                        .filter(report -> report.getReportStatus().equals(ModerationReportStatus.COMPLETED))
                        .flatMap(report -> report.getReportedUsers().stream())
                        .collect(Collectors.groupingBy(PlayerFX::getRepresentation, Collectors.counting()));

                Map<String, Long> offendersDiscardedReports = reports.stream()
                        .filter(report -> report.getReportStatus().equals(ModerationReportStatus.DISCARDED))
                        .flatMap(report -> report.getReportedUsers().stream())
                        .collect(Collectors.groupingBy(PlayerFX::getRepresentation, Collectors.counting()));

                Map<String, Long> offendersProcessingReports = reports.stream()
                        .filter(report -> report.getReportStatus().equals(ModerationReportStatus.PROCESSING))
                        .flatMap(report -> report.getReportedUsers().stream())
                        .collect(Collectors.groupingBy(PlayerFX::getRepresentation, Collectors.counting()));

                Map<String, Long> sortedOffendersAwaitingReports = offendersAwaitingReports.entrySet().stream()
                        .sorted(Map.Entry.comparingByValue(Comparator.reverseOrder()))
                        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (e1, e2) -> e1, LinkedHashMap::new));

                List<Offender> offenders = sortedOffendersAwaitingReports.entrySet().stream().map(entry -> {
                            String offenderUsername = entry.getKey();
                            Long offenderReportCount = entry.getValue();
                            Long offenderTotalReportCountCompleted = offendersCompletedReports.getOrDefault(offenderUsername, 0L);
                            Long offenderTotalReportCountDiscarded = offendersDiscardedReports.getOrDefault(offenderUsername, 0L);
                            Long offenderTotalReportCountProcessing = offendersProcessingReports.getOrDefault(offenderUsername, 0L);

                            Optional<ModerationReportFX> latestReport = reports.stream()
                                    .filter(report -> report.getCreateTime() != null)
                                    .filter(report -> report.getReportedUsers().stream()
                                            .anyMatch(user -> user.getRepresentation().equals(offenderUsername)))
                                    .max(Comparator.comparing(ModerationReportFX::getCreateTime));

                            if (latestReport.isPresent()) {
                                LocalDateTime lastReported = latestReport.get().getCreateTime().toLocalDateTime();
                                // the reporters behind the Current Offense Count, i.e. the open reports
                                List<ModerationReportFX> awaitingReportsOfOffender = reports.stream()
                                        .filter(report -> report.getReportStatus() == ModerationReportStatus.AWAITING)
                                        .filter(report -> report.getReportedUsers().stream()
                                                .anyMatch(user -> user.getRepresentation().equals(offenderUsername)))
                                        .toList();
                                return new Offender(
                                        formatReporters(awaitingReportsOfOffender),
                                        offenderUsername,
                                        offenderReportCount != null ? offenderReportCount.intValue() : 0,
                                        offenderTotalReportCountCompleted != null ? offenderTotalReportCountCompleted.intValue() : 0,
                                        offenderTotalReportCountDiscarded != null ? offenderTotalReportCountDiscarded.intValue() : 0,
                                        offenderTotalReportCountProcessing != null ? offenderTotalReportCountProcessing.intValue() : 0,
                                        lastReported
                                );
                            } else {
                                log.debug("MaxCreateTime is not present.");
                                return null;
                            }
                        }).filter(Objects::nonNull)
                        .collect(Collectors.toList());

                Platform.runLater(() -> {
                    mostReportedAccountsTableView.setItems(FXCollections.observableArrayList(offenders));
                });

                return null;
            }
        };
        BACKGROUND_EXECUTOR.submit(task);
    }

    /** A long reporter list does not fit the column, so the cell's tooltip shows all of it. */
    @SuppressWarnings("unchecked")
    private void showFullReportersOnHover() {
        mostReportedAccountsTableView.getColumns().stream()
                .filter(column -> "Reporters".equals(column.getText()))
                .findFirst()
                .ifPresent(column -> ((TableColumn<Offender, String>) column).setCellFactory(param -> new TableCell<>() {
                    @Override
                    protected void updateItem(String reporters, boolean empty) {
                        super.updateItem(reporters, empty);
                        setText(empty ? null : reporters);
                        setTooltip(empty || reporters == null || reporters.isEmpty() ? null : new Tooltip(reporters));
                    }
                }));
    }

    /** Each reporter once, most reports first, then most recent: "A ×3, B, C". */
    static String formatReporters(List<ModerationReportFX> reports) {
        Map<String, Long> reportCounts = new HashMap<>();
        Map<String, OffsetDateTime> latestReportTimes = new HashMap<>();
        for (ModerationReportFX report : reports) {
            if (report.getReporter() == null || report.getReporter().getLogin() == null) {
                continue;
            }
            String reporter = report.getReporter().getLogin();
            reportCounts.merge(reporter, 1L, Long::sum);
            if (report.getCreateTime() != null) {
                latestReportTimes.merge(reporter, report.getCreateTime(),
                        (a, b) -> a.isAfter(b) ? a : b);
            }
        }
        return reportCounts.keySet().stream()
                .sorted(Comparator.<String, Long>comparing(reportCounts::get).reversed()
                        .thenComparing(latestReportTimes::get, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(String.CASE_INSENSITIVE_ORDER))
                .map(reporter -> reportCounts.get(reporter) > 1 ? reporter + " ×" + reportCounts.get(reporter) : reporter)
                .collect(Collectors.joining(", "));
    }

    public void onModeratorEventsReplayIdButton() {
        String replayID = getModeratorEventsForReplayIdTextField.getText();

        if (replayID == null || replayID.isEmpty()) {
            return;
        }

        try {
            Integer.parseInt(replayID);
        } catch (NumberFormatException e) {
            log.warn("Replay ID must be a valid integer.");
            return;
        }

        // Create and initialize the ModerationReportFX, PlayerFX, and GameFX objects
        // with the necessary default data for processing it in the showChatLog method.
        ModerationReportFX fakeReport = new ModerationReportFX();
        PlayerFX playerFX = new PlayerFX();
        GameFX gameFX = new GameFX();

        playerFX.setLogin("");
        fakeReport.setReporter(playerFX);
        gameFX.setId(replayID);
        fakeReport.setGame(gameFX);
        currentlySelectedItemNotNull = fakeReport;

        showChatLog(fakeReport);
    }

    public void handleCopyAllStatsButtonAction() {
        StringBuilder content = new StringBuilder(moderatorStatisticsTextArea.getText() + "\n\n");
        content.append("**Moderator Statistics**\n\n");
        content.append("| **Moderator** | **All Reports** | **Completed** | **Discarded** | **Processing** | **Last Activity** |\n");
        content.append("|---------------|-----------------|---------------|---------------|----------------|-------------------|\n");

        // Iterate through the moderatorStatisticsTableView rows and format them into a Markdown table
        for (int i = 0; i < moderatorStatisticsTableView.getItems().size(); i++) {
            for (TableColumn<?, ?> column : moderatorStatisticsTableView.getColumns()) {
                Object cellData = column.getCellData(i);
                content.append("| ").append(cellData == null ? "" : cellData.toString()).append(" ");
            }
            content.append("|\n");
        }

        content.append("\n\n");

        /*banService.getLatestBans().thenAccept(banInfos -> {
            if (banInfos.isEmpty()) {
                log.warn("No ban information retrieved.");
                return;
            }

            log.info("Retrieved ban information: {} entries.", banInfos.size());

            // Calculate total bans for each moderator
            Map<String, Long> modTotalBansCount = new HashMap<>();
            banInfos.forEach(info -> {
                String moderatorLogin = info.getAuthor().getLogin();
                modTotalBansCount.put(moderatorLogin, modTotalBansCount.getOrDefault(moderatorLogin, 0L) + 1);
            });

            // Filter for moderators with at least 10 total bans
            Map<String, Long> filteredMods = modTotalBansCount.entrySet().stream()
                    .filter(entry -> entry.getValue() >= 10)
                    .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

            Map<String, Long> modPermanentBansCount = banInfos.stream()
                    .filter(info -> "PERMANENT".equalsIgnoreCase(String.valueOf(info.getDuration())))
                    .collect(Collectors.groupingBy(info -> info.getAuthor().getLogin(), Collectors.counting()));

            Map<String, Long> modTemporaryBansCount = banInfos.stream()
                    .filter(info -> "TEMPORARY".equalsIgnoreCase(String.valueOf(info.getDuration())))
                    .collect(Collectors.groupingBy(info -> info.getAuthor().getLogin(), Collectors.counting()));

            content.append("**Moderator Ban Statistics**\n\n");
            content.append("| **Moderator** | **Total Bans** | **Permanent Bans** | **Temporary Bans** |\n");
            content.append("|---------------|----------------|-------------------|-------------------|\n");

            // Create a list of moderators sorted by total bans in descending order
            List<String> sortedModerators = filteredMods.keySet().stream()
                    .sorted((m1, m2) -> Long.compare(
                            filteredMods.get(m2),
                            filteredMods.get(m1)))
                    .toList();

            for (String moderator : sortedModerators) {
                long permanentBanCount = modPermanentBansCount.getOrDefault(moderator, 0L);
                long temporaryBanCount = modTemporaryBansCount.getOrDefault(moderator, 0L);
                long totalBanCount = permanentBanCount + temporaryBanCount;

                content.append("| ")
                        .append(moderator)
                        .append(" | ")
                        .append(totalBanCount)
                        .append(" | ")
                        .append(permanentBanCount)
                        .append(" | ")
                        .append(temporaryBanCount)
                        .append(" |\n");
            }

            // Add summary about ban statistics
            int totalBans = banInfos.size();
            long permanentBans = banInfos.stream()
                    .filter(info -> "PERMANENT".equalsIgnoreCase(String.valueOf(info.getDuration())))
                    .count();
            long temporaryBans = banInfos.stream()
                    .filter(info -> "TEMPORARY".equalsIgnoreCase(String.valueOf(info.getDuration())))
                    .count();

            content.append("\n**Summary**\n\n");
            content.append("- **Total Bans**: ").append(totalBans).append("\n");
            content.append("- **Permanent Bans**: ").append(permanentBans).append("\n");
            content.append("- **Temporary Bans**: ").append(temporaryBans).append("\n");

            Platform.runLater(() -> {
                Clipboard clipboard = Clipboard.getSystemClipboard();
                ClipboardContent clipboardContent = new ClipboardContent();
                clipboardContent.putString(content.toString());
                clipboard.setContent(clipboardContent);
                System.out.println("Content copied to clipboard.");
            });
        })*/;
    }

    public void handleCopyBanStatsButtonAction() {
        String stats = moderatorStatisticsTextArea == null ? "" : moderatorStatisticsTextArea.getText();
        ClipboardContent clipboardContent = new ClipboardContent();
        clipboardContent.putString(stats == null ? "" : stats);
        Clipboard.getSystemClipboard().setContent(clipboardContent);
    }

    public static class ModeratorStatistics {
        private final StringProperty moderator;
        private final LongProperty completedReports;
        private final LongProperty discardedReports;
        private final LongProperty processingReports;
        private final LongProperty allReports;
        @Setter
        private LocalDateTime lastActivity;

        public ModeratorStatistics(String moderator) {
            this.moderator = new SimpleStringProperty(moderator);
            this.completedReports = new SimpleLongProperty(0L);
            this.discardedReports = new SimpleLongProperty(0L);
            this.processingReports = new SimpleLongProperty(0L);
            this.allReports = new SimpleLongProperty(0L);
        }

        public String getLastActivity() {
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
            return lastActivity.format(formatter);
        }

        public String getModerator() {
            return moderator.get();
        }

        public void setModerator(String moderator) {
            this.moderator.set(moderator);
        }

        public Long getCompletedReports() {
            return completedReports.get();
        }

        public void setCompletedReports(Long completedReports) {
            this.completedReports.set(completedReports);
        }

        public Long getDiscardedReports() {
            return discardedReports.get();
        }

        public void setDiscardedReports(Long discardedReports) {
            this.discardedReports.set(discardedReports);
        }

        public Long getProcessingReports() {
            return processingReports.get();
        }

        public void setProcessingReports(Long processingReports) {
            this.processingReports.set(processingReports);
        }

        public Long getAllReports() {
            return allReports.get();
        }

        public void setAllReports(Long allReports) {
            this.allReports.set(allReports);
        }

    }

    private void processStatisticsModerator(List<ModerationReportFX> reps) {
        Task<Void> task = new Task<>() {
            @SuppressWarnings("unchecked")
            @Override
            protected Void call() {
                ArrayList<ModerationReportFX> reports = Lists.newArrayList(reps.iterator());
                updateModeratorStatistics();


                //moderatorStatisticsLastWeekTextArea.appendText("**Moderator Statistics**\n\n");
                //List list;
                //list = getModeratorActivityReport(ModeratorActivityPeriod.valueOf("LAST_WEEK"));
                //moderatorStatisticsLastWeekTextArea.appendText(list.toString());

                if (reports.isEmpty()) {
                    log.debug("processStatisticsModerator List is Empty");
                    return null;
                }

                Map<PlayerFX, Map<ModerationReportStatus, Integer>> moderatorReportCounts = new HashMap<>();
                for (ModerationReportFX report : reports) {
                    if (report.getLastModerator() != null) {
                        moderatorReportCounts.computeIfAbsent(report.getLastModerator(), k -> new HashMap<>());
                        moderatorReportCounts.get(report.getLastModerator()).compute(report.getReportStatus(), (k, v) -> v == null ? 1 : v + 1);
                    }
                }

                Map<ModerationReportStatus, Integer> totalReportCounts = new HashMap<>();
                for (ModerationReportFX report : reports) {
                    totalReportCounts.compute(report.getReportStatus(), (k, v) -> v == null ? 1 : v + 1);
                }

                int totalReports = 0;
                for (Integer count : totalReportCounts.values()) {
                    totalReports += count;
                }

                StringBuilder sb = new StringBuilder();
                sb.append("All Reports: ").append(totalReports).append(" | ");
                sb.append("Completed: ").append(totalReportCounts.getOrDefault(ModerationReportStatus.COMPLETED, 0)).append(" | ");
                sb.append("Discarded: ").append(totalReportCounts.getOrDefault(ModerationReportStatus.DISCARDED, 0)).append(" | ");
                sb.append("Awaiting: ").append(totalReportCounts.getOrDefault(ModerationReportStatus.AWAITING, 0)).append(" | ");
                sb.append("Processing: ").append(totalReportCounts.getOrDefault(ModerationReportStatus.PROCESSING, 0));

                Set<String> uniqueModerators = new HashSet<>();
                for (ModerationReportFX report : reports) {
                    if (report.getLastModerator() != null) {
                        uniqueModerators.add(report.getLastModerator().getRepresentation());
                    }
                }

                ObservableList<ModeratorStatistics> data = FXCollections.observableArrayList();
                for (String moderator : uniqueModerators) {
                    data.add(new ModeratorStatistics(moderator));
                }

                Map<String, Long> reportsByModeratorAndStatus = reports.stream()
                        .filter(report -> report.getLastModerator() != null)
                        .filter(report -> report.getReportStatus().equals(ModerationReportStatus.DISCARDED)
                                || report.getReportStatus().equals(ModerationReportStatus.COMPLETED)
                                || report.getReportStatus().equals(ModerationReportStatus.PROCESSING))
                        .collect(Collectors.groupingBy(r -> r.getLastModerator().getRepresentation() + "-" + r.getReportStatus().name(), Collectors.counting()));

                for (ModeratorStatistics moderatorStat : data) {
                    moderatorStat.setCompletedReports(reportsByModeratorAndStatus.getOrDefault(moderatorStat.getModerator() + "-COMPLETED", 0L));
                    moderatorStat.setDiscardedReports(reportsByModeratorAndStatus.getOrDefault(moderatorStat.getModerator() + "-DISCARDED", 0L));
                    moderatorStat.setProcessingReports(reportsByModeratorAndStatus.getOrDefault(moderatorStat.getModerator() + "-PROCESSING", 0L));
                }

                Map<String, Long> allReportsByModerator = reports.stream()
                        .filter(report -> report.getLastModerator() != null)
                        .filter(report -> report.getReportStatus().equals(ModerationReportStatus.DISCARDED)
                                || report.getReportStatus().equals(ModerationReportStatus.COMPLETED)
                                || report.getReportStatus().equals(ModerationReportStatus.PROCESSING))
                        .collect(Collectors.groupingBy(r -> r.getLastModerator().getRepresentation(), Collectors.counting()));

                for (ModeratorStatistics moderatorStat : data) {
                    moderatorStat.setAllReports(allReportsByModerator.getOrDefault(moderatorStat.getModerator(), 0L));
                }

                Map<String, OffsetDateTime> maxLastActivityByModerator = reports.stream()
                        .filter(report -> report.getLastModerator() != null)
                        .collect(Collectors.groupingBy(report -> report.getLastModerator().getRepresentation(),
                                Collectors.mapping(ModerationReportFX::getUpdateTime, Collectors.maxBy(Comparator.naturalOrder()))
                        ))
                        .entrySet().stream()
                        .filter(entry -> entry.getValue().isPresent())
                        .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().get()));

                for (ModeratorStatistics moderatorStat : data) {
                    moderatorStat.setLastActivity(maxLastActivityByModerator.get(moderatorStat.getModerator()).toLocalDateTime());
                }

                Platform.runLater(() -> {
                    moderatorStatisticsTableView.setItems(data);
                    moderatorStatisticsTableView.getSortOrder().add(lastActivity);
                    lastActivity.setSortType(TableColumn.SortType.DESCENDING);
                    moderatorStatisticsTableView.sort();
                    if (moderatorStatisticsTextArea != null) {
                        if (moderatorStatisticsTextArea.getText() != null) {
                            moderatorStatisticsTextArea.setText(sb.toString());
                        }
                    }
                    reportStatisticsController.onUpdateStatisticsButtonLastYear();
                });
                return null;
            }
        };
        BACKGROUND_EXECUTOR.submit(task);
    }

    @Getter
    @Setter
    public static class Offender {
        private static final DateTimeFormatter LAST_REPORTED_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

        private final String reporters;
        private final StringProperty player;
        private final Integer currentOffenseCount;
        private final Integer totalOffenseCountCompleted;
        private final Integer totalOffenseCountDiscarded;
        private final Integer totalOffenseCountProcessing;
        @Getter(AccessLevel.NONE)
        private LocalDateTime lastReported;

        public Offender(String reporters,
                        String player,
                        int offenseCount,
                        int totalOffenseCountCompleted,
                        int totalOffenseCountDiscarded,
                        int totalOffenseCountProcessing,
                        LocalDateTime lastReported) {

            this.reporters = reporters;
            this.player = new SimpleStringProperty(player);
            this.currentOffenseCount = offenseCount;
            this.totalOffenseCountCompleted = totalOffenseCountCompleted;
            this.totalOffenseCountProcessing = totalOffenseCountProcessing;
            this.totalOffenseCountDiscarded = totalOffenseCountDiscarded;
            this.lastReported = lastReported;
        }

        public String getPlayer() {
            return player.get();
        }

        public String getLastReported() {
            if (lastReported == null) {
                return "";
            }
            return lastReported.format(LAST_REPORTED_FORMATTER);
        }

    }

    private void resetButtonsToInvalidState() {
        resetGameButtonsToInvalidState();
        copyReporterIdButton.setText(formatPlayerRoleButtonText("Reporter", "Reporter n/a"));
        styleReportAccountButton(copyReporterIdButton, "Reporter");
        copyReporterIdButton.setId("");
        copyReportedUserIdButton.setText(formatPlayerRoleButtonText("Offender", "Reported User n/a"));
        styleReportAccountButton(copyReportedUserIdButton, "Offender");
        copyReportedUserIdButton.setId("");
        createReportForumReporterButton.setId("");
        createReportForumReporterButton.setText("Search Forum Reporter:\nn/a");
        styleReportAccountButton(createReportForumReporterButton, "Reporter");
        createReportForumOffenderButton.setId("");
        createReportForumOffenderButton.setText("Search Forum Offender:\nn/a");
        styleReportAccountButton(createReportForumOffenderButton, "Offender");
        accountPlayersOfCurrentlySelectedReport.clear();
        reportedPlayersOfCurrentlySelectedReport.clear();
        teamsOfCurrentlySelectedReportGame.clear();
    }

    private void resetGameButtonsToInvalidState() {
        copyChatLogButton.setText("Chat Log n/a");
        copyChatLogButton.setId("");
        openLogsInNotepadPlusPlusButton.setDisable(true);
        copyChatLogButtonOffenderOnly.setText("Chat Offender n/a");
        copyChatLogButtonOffenderOnly.setId("");
        copyModeratorEventsButton.setText("Moderator Events n/a");
        copyModeratorEventsButton.setId("");
        resetCopyAllForAi();
        copyGameIdButton.setText("Game ID n/a");
        copyGameIdButton.setId("");
        startReplayButton.setText("Replay n/a");
        startReplayButton.setId("");
        Text messageTextNoGame = new Text("No Game ID was reported.");
        chatLogTextFlow.getChildren().clear();
        chatLogTextFlow.getChildren().add(messageTextNoGame);
        moderatorEventTextFlow.getChildren().clear();
        moderatorEventTextFlow.getChildren().add(messageTextNoGame);
    }

    private void initializeUserTableView() {
        ViewHelper.buildUserTableView(platformService, reportedPlayerTableView, accountPlayersOfCurrentlySelectedReport, null,
                playerFX -> ViewHelper.loadForceRenameDialog(uiService, playerFX), false, fafApiCommunicationService, userService, uiService, null);
        TableColumn<PlayerFX, String> roleColumn = new TableColumn<>("Role");
        roleColumn.setId("Role");
        roleColumn.setCellValueFactory(param -> new SimpleStringProperty(getReportAccountRoleText(param.getValue())));
        roleColumn.setCellFactory(param -> new TableCell<>() {
            @Override
            protected void updateItem(String roleText, boolean empty) {
                super.updateItem(roleText, empty);
                if (empty || roleText == null || getTableRow() == null) {
                    setText(null);
                    setStyle("");
                    return;
                }

                setText(roleText);
                setStyle(getReportAccountRoleTextStyle(getReportAccountRole(getTableRow().getItem())));
            }
        });
        roleColumn.setPrefWidth(130);
        reportedPlayerTableView.getColumns().addFirst(roleColumn);
        reportedPlayerTableView.getColumns().add(createReportAccountBanColumn());
        reportedPlayerTableView.getColumns().add(createReportAccountRecentBansColumn());
        // Same analysis as in User Management, with its featured mod and day range, for the clicked account
        javafx.scene.control.MenuItem openGameAnalysisMenuItem = new javafx.scene.control.MenuItem("Open Game Analysis");
        openGameAnalysisMenuItem.setOnAction(event -> userManagementController.openGameAnalysis(
                reportedPlayerTableView.getSelectionModel().getSelectedItem()));
        ContextMenu reportedPlayerMenu = reportedPlayerTableView.getContextMenu();
        reportedPlayerMenu.getItems().addFirst(openGameAnalysisMenuItem);
        // Two accounts of the report's game, e.g. the offender and a suspected second account (Ctrl+click)
        reportedPlayerTableView.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        javafx.scene.control.MenuItem openPairCompareMenuItem = new javafx.scene.control.MenuItem("Open Pair Compare");
        openPairCompareMenuItem.disableProperty().bind(
                Bindings.size(reportedPlayerTableView.getSelectionModel().getSelectedItems()).isNotEqualTo(2));
        openPairCompareMenuItem.setOnAction(event -> userManagementController.openPairCompare(
                List.copyOf(reportedPlayerTableView.getSelectionModel().getSelectedItems())));
        reportedPlayerMenu.getItems().add(1, openPairCompareMenuItem);
        // Checked on open: the User Management view may load after this one
        reportedPlayerMenu.addEventHandler(javafx.stage.WindowEvent.WINDOW_SHOWING, event ->
                openGameAnalysisMenuItem.setDisable(reportedPlayerTableView.getSelectionModel().getSelectedItem() == null
                        || userManagementController.isGameAnalysisBusy()));
        reportedPlayerTableView.getSelectionModel().selectedItemProperty().addListener(
                (observable, oldValue, newValue) -> autoSearchReportedAccountInUserManagement(newValue));
        Platform.runLater(() -> {
            loadColumnLayout(reportTableView, localPreferences);
            loadSplitPanePositions(root, localPreferences);
        });
    }

    private TableColumn<PlayerFX, PlayerFX> createReportAccountBanColumn() {
        TableColumn<PlayerFX, PlayerFX> banColumn = new TableColumn<>("Ban");
        banColumn.setId("Ban");
        banColumn.setCellValueFactory(param -> new SimpleObjectProperty<>(param.getValue()));
        banColumn.setCellFactory(param -> new TableCell<>() {
            @Override
            protected void updateItem(PlayerFX item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    return;
                }

                Button button = new Button("Add ban");
                button.setStyle(getReportAccountRoleTextStyle(getReportAccountRole(item)));
                button.setOnAction(event -> addBan(item));
                setGraphic(button);
            }
        });
        return banColumn;
    }

    private TableColumn<PlayerFX, PlayerFX> createReportAccountRecentBansColumn() {
        TableColumn<PlayerFX, PlayerFX> bansColumn = new TableColumn<>("Recent Bans");
        bansColumn.setId("RecentBans");
        bansColumn.setMinWidth(130);
        bansColumn.setCellValueFactory(param -> new SimpleObjectProperty<>(param.getValue()));
        bansColumn.setCellFactory(param -> new TableCell<>() {
            @Override
            protected void updateItem(PlayerFX item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    return;
                }

                int banEventCount = item.getBans().size();
                Button button = new Button("Show (" + banEventCount + " events)");
                button.setMaxWidth(Double.MAX_VALUE);
                if ("Player".equals(getReportAccountRole(item))) {
                    // a player outside the report gets a dialog of their own bans only
                    button.setDisable(banEventCount == 0);
                    button.setOnAction(event -> showRecentBansOfPlayer(item));
                } else {
                    button.setDisable(countRecentBanEventsForSelectedReport() == 0);
                    button.setOnAction(event -> showRecentBansForSelectedReport());
                }
                setGraphic(button);
            }
        });
        return bansColumn;
    }

    private int countRecentBanEventsForSelectedReport() {
        return accountPlayersOfCurrentlySelectedReport.stream()
                .filter(player -> !"Player".equals(getReportAccountRole(player)))
                .map(PlayerFX::getBans)
                .filter(Objects::nonNull)
                .mapToInt(List::size)
                .sum();
    }

    private void showRecentBansForSelectedReport() {
        PlayerFX reporter = currentlySelectedItemNotNull == null ? null : currentlySelectedItemNotNull.getReporter();
        ObservableList<BanInfoFX> reporterBans = createSortedRecentBans(reporter == null ? List.of() : reporter.getBans());
        ObservableList<BanInfoFX> offenderBans = createSortedRecentBans(reportedPlayersOfCurrentlySelectedReport.stream()
                .map(PlayerFX::getBans)
                .filter(Objects::nonNull)
                .flatMap(Collection::stream)
                .toList());

        HBox content = new HBox(8,
                createRecentBansPane("Reporter", getPlayerRepresentationOrNA(reporter), Color.LIGHTBLUE, reporterBans),
                createRecentBansPane("Offender", getOffenderRecentBansTitle(), Color.LIGHTCORAL, offenderBans));
        showRecentBansDialog("Recent bans - selected report", content);
    }

    private void showRecentBansOfPlayer(PlayerFX player) {
        HBox content = new HBox(8, createRecentBansPane(getReportAccountRoleText(player),
                getPlayerRepresentationOrNA(player), Color.LIGHTGRAY, createSortedRecentBans(player.getBans())));
        showRecentBansDialog("Recent bans - " + getPlayerRepresentationOrNA(player), content);
    }

    private void showRecentBansDialog(String title, HBox content) {
        content.setPadding(new Insets(8));

        Stage dialog = new Stage();
        dialog.initModality(Modality.NONE);
        dialog.setTitle(title);
        LocalPreferences.TabReports tabReports = localPreferences.getTabReports();
        Scene scene = new Scene(content);
        applyCurrentTheme(scene);
        scene.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                dialog.close();
            }
        });
        dialog.setScene(scene);
        dialog.setMinWidth(RECENT_BANS_DIALOG_MIN_WIDTH);
        dialog.setMinHeight(RECENT_BANS_DIALOG_MIN_HEIGHT);
        dialog.setWidth(validSavedDialogSize(tabReports.getRecentBansDialogWidth(), RECENT_BANS_DIALOG_MIN_WIDTH)
                ? tabReports.getRecentBansDialogWidth()
                : RECENT_BANS_DIALOG_DEFAULT_WIDTH);
        dialog.setHeight(validSavedDialogSize(tabReports.getRecentBansDialogHeight(), RECENT_BANS_DIALOG_MIN_HEIGHT)
                ? tabReports.getRecentBansDialogHeight()
                : RECENT_BANS_DIALOG_DEFAULT_HEIGHT);
        restoreRecentBansDialogPosition(dialog, tabReports);
        dialog.setOnHidden(event -> saveRecentBansDialogBounds(dialog));
        dialog.show();
    }

    private static boolean validSavedDialogSize(double size, double minimum) {
        return Double.isFinite(size) && size >= minimum;
    }

    private static void restoreRecentBansDialogPosition(Stage dialog, LocalPreferences.TabReports tabReports) {
        if (Double.isFinite(tabReports.getRecentBansDialogX()) && tabReports.getRecentBansDialogX() >= 0) {
            dialog.setX(tabReports.getRecentBansDialogX());
        }
        if (Double.isFinite(tabReports.getRecentBansDialogY()) && tabReports.getRecentBansDialogY() >= 0) {
            dialog.setY(tabReports.getRecentBansDialogY());
        }
    }

    private void saveRecentBansDialogBounds(Stage dialog) {
        LocalPreferences.TabReports tabReports = localPreferences.getTabReports();
        tabReports.setRecentBansDialogX(dialog.getX());
        tabReports.setRecentBansDialogY(dialog.getY());
        tabReports.setRecentBansDialogWidth(dialog.getWidth());
        tabReports.setRecentBansDialogHeight(dialog.getHeight());
    }

    private void applyCurrentTheme(Scene scene) {
        String stylesheet = localPreferences.getTabSettings().isDarkModeCheckBox()
                ? "/style/main-dark.css"
                : "/style/main-light.css";
        Optional.ofNullable(getClass().getResource(stylesheet))
                .ifPresent(resource -> scene.getStylesheets().add(resource.toExternalForm()));
    }

    private ObservableList<BanInfoFX> createSortedRecentBans(Collection<BanInfoFX> bans) {
        return FXCollections.observableArrayList(bans.stream()
                .sorted(Comparator.comparing(BanInfoFX::getCreateTime,
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList());
    }

    private VBox createRecentBansPane(String prefixLabel, String name, Color color, ObservableList<BanInfoFX> bans) {
        TableView<BanInfoFX> tableView = new TableView<>();
        ViewHelper.buildBanTableView(tableView, bans, true, localPreferences, userService, uiService);
        tableView.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        configureRecentBansTableColumns(tableView);

        Color plainTextColor = localPreferences.getTabSettings().isDarkModeCheckBox() ? Color.LIGHTGRAY : Color.BLACK;
        Text prefixText = new Text(prefixLabel);
        prefixText.setFill(color);
        prefixText.setStyle("-fx-font-weight: bold;");
        Text nameText = new Text(name);
        nameText.setFill(color);
        nameText.setStyle("-fx-font-weight: bold;");
        TextFlow titleFlow = new TextFlow(
                prefixText,
                styledPlainText(" - ", plainTextColor),
                nameText,
                styledPlainText(" (" + bans.size() + " events)", plainTextColor));

        VBox pane = new VBox(6, titleFlow, tableView);
        pane.setPrefWidth(730);
        pane.setMinWidth(520);
        pane.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(pane, Priority.ALWAYS);
        VBox.setVgrow(tableView, Priority.ALWAYS);
        return pane;
    }

    private void configureRecentBansTableColumns(TableView<BanInfoFX> tableView) {
        tableView.getColumns().removeIf(column ->
                !List.of("ID", "Duration", "Reason").contains(column.getText()));
        TableColumn<BanInfoFX, String> expiredColumn = new TableColumn<>("Expired");
        expiredColumn.setCellValueFactory(cellData -> new SimpleStringProperty(
                formatRecentBanExpiredAgo(cellData.getValue())));
        tableView.getColumns().add(2, expiredColumn);

        setFixedRecentBansColumnWidth(tableView, "ID", 70);
        setFixedRecentBansColumnWidth(tableView, "Duration", 90);
        setFixedRecentBansColumnWidth(tableView, "Expired", 170);
        bindRecentBansReasonColumnWidth(tableView);
    }

    private void setFixedRecentBansColumnWidth(TableView<BanInfoFX> tableView, String columnText, double width) {
        tableView.getColumns().stream()
                .filter(column -> Objects.equals(column.getText(), columnText))
                .findFirst()
                .ifPresent(column -> {
                    column.setMinWidth(width);
                    column.setPrefWidth(width);
                    column.setMaxWidth(width);
                    column.setResizable(false);
                });
    }

    private void bindRecentBansReasonColumnWidth(TableView<BanInfoFX> tableView) {
        tableView.getColumns().stream()
                .filter(column -> Objects.equals(column.getText(), "Reason"))
                .findFirst()
                .ifPresent(column -> {
                    column.setMinWidth(260);
                    column.prefWidthProperty().bind(tableView.widthProperty()
                            .subtract(70)
                            .subtract(90)
                            .subtract(170)
                            .subtract(24));
                });
    }

    private String formatRecentBanExpiredAgo(BanInfoFX banInfo) {
        if (banInfo.getBanStatus() == BanStatus.DISABLED) {
            if (banInfo.getRevokeTime() == null) {
                return "disabled/revoked";
            }

            java.time.Duration revokedAgo = java.time.Duration.between(banInfo.getRevokeTime(), java.time.OffsetDateTime.now());
            return revokedAgo.isNegative()
                    ? "disabled/revoked"
                    : "disabled/revoked " + formatRecentBanRelativeDuration(revokedAgo) + " ago";
        }

        if (banInfo.getBanStatus() == BanStatus.BANNED) {
            if (banInfo.getDuration() == BanDurationType.PERMANENT) {
                return "active, permanent";
            }
            if (banInfo.getExpiresAt() == null) {
                return "active";
            }

            java.time.Duration remaining = java.time.Duration.between(java.time.OffsetDateTime.now(), banInfo.getExpiresAt());
            return remaining.isNegative()
                    ? "active"
                    : "active, " + formatRecentBanRelativeDuration(remaining) + " left";
        }

        if (banInfo.getExpiresAt() == null) {
            return "";
        }

        java.time.Duration delta = java.time.Duration.between(banInfo.getExpiresAt(), java.time.OffsetDateTime.now());
        if (delta.isNegative()) {
            return "";
        }

        return formatRecentBanRelativeDuration(delta) + " ago";
    }

    private String formatRecentBanRelativeDuration(java.time.Duration duration) {
        if (duration.toDays() == 0 && duration.toHoursPart() == 0 && duration.toMinutesPart() == 0) {
            return "now";
        }
        return ViewHelper.formatCompactDuration(duration);
    }

    private String getPlayerRepresentationOrNA(PlayerFX player) {
        return player == null ? "n/a" : player.getRepresentation();
    }

    private String getOffenderRecentBansTitle() {
        if (reportedPlayersOfCurrentlySelectedReport.isEmpty()) {
            return "n/a";
        }
        if (reportedPlayersOfCurrentlySelectedReport.size() == 1) {
            return reportedPlayersOfCurrentlySelectedReport.getFirst().getRepresentation();
        }
        return reportedPlayersOfCurrentlySelectedReport.size() + " offenders";
    }

    public void onSave() {
        saveColumnLayout(reportTableView, localPreferences);
        saveSplitPanePositions(root, localPreferences);
        Tab selectedSubTab = reportDetailsTabPane.getSelectionModel().getSelectedItem();
        if (selectedSubTab != null && selectedSubTab.getId() != null) {
            localPreferences.getTabReports().setSelectedSubTabId(selectedSubTab.getId());
        }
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

        localPreferences.getTabReports().setReportTableColumnWidthsTabReports(widths);
        localPreferences.getTabReports().setReportTableColumnOrderTabReports(order);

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

        Map<String, Double> widths = localPreferences.getTabReports().getReportTableColumnWidthsTabReports();
        List<String> order = localPreferences.getTabReports().getReportTableColumnOrderTabReports();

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
                column.setPrefWidth(width);
                log.debug("Set width for column {}: {}", column.getId(), width);
            } else {
                log.debug("Skipping column {}: no saved width", column.getId());
            }
        }

        log.debug("Finished loading column layout.");
    }



    private void setupReportSelectionListener() {
        reportTableView.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, newValue) -> {
            if (newValue == null) {
                currentlySelectedItemNotNull = null;
                resetButtonsToInvalidState();
                return;
            }
            try {
                updateReportDetails(newValue);
            } catch (Exception e) {
                log.debug("Exception for selected report: ", e);
                resetButtonsToInvalidState();
            }
        });
        // ctrl/shift-selecting more reports keeps the focused item, so the button label follows the whole selection
        reportTableView.getSelectionModel().getSelectedItems().addListener(
                (ListChangeListener<ModerationReportFX>) change -> refreshCopyAllForAiState());
    }

    private void updateReportDetails(ModerationReportFX newValue) {
        Collection<PlayerFX> reportedUsers = newValue.getReportedUsers() == null
                ? Collections.emptySet()
                : newValue.getReportedUsers();
        reportedPlayersOfCurrentlySelectedReport.setAll(reportedUsers);
        accountPlayersOfCurrentlySelectedReport.setAll(getReportAccountRows(newValue));
        currentlySelectedItemNotNull = newValue;
        loadOtherPlayersOfReportGame(newValue);
        // without auto-load nothing reloads the logs, so the previous report's parts must not stay copyable
        if (!Objects.equals(aiReportId, newValue.getId())) {
            resetCopyAllForAi();
        }

        copyReportIdButton.setText("Report ID: " + newValue.getId());
        copyReportIdButton.setId(newValue.getId());
        // the renamed-player hint belongs to the previous report's replay
        copyReporterIdButton.setTooltip(null);
        copyReportedUserIdButton.setTooltip(null);

        String reporterRepresentation = newValue.getReporter() == null
                ? "Reporter n/a"
                : newValue.getReporter().getRepresentation();
        copyReporterIdButton.setText(formatPlayerRoleButtonText("Reporter", reporterRepresentation));
        styleReportAccountButton(copyReporterIdButton, "Reporter");
        copyReporterIdButton.setId(newValue.getReporter() == null ? "" : reporterRepresentation);
        createReportForumReporterButton.setId(newValue.getReporter() == null ? "" : newValue.getReporter().getId());
        createReportForumReporterButton.setText("Search Forum Reporter:\n" + reporterRepresentation);
        styleReportAccountButton(createReportForumReporterButton, "Reporter");

        // Since ~2023, reports have only one offender; legacy reports may have several.
        for (PlayerFX offender : reportedPlayersOfCurrentlySelectedReport) {
            copyReportedUserIdButton.setId(offender.getRepresentation());
            copyReportedUserIdButton.setText(formatPlayerRoleButtonText("Offender", offender.getRepresentation()));
            styleReportAccountButton(copyReportedUserIdButton, "Offender");
            createReportForumOffenderButton.setId(offender.getId());
            createReportForumOffenderButton.setText("Search Forum Offender:\n" + offender.getRepresentation());
            styleReportAccountButton(createReportForumOffenderButton, "Offender");
        }
        if (reportedPlayersOfCurrentlySelectedReport.isEmpty()) {
            copyReportedUserIdButton.setId("");
            copyReportedUserIdButton.setText(formatPlayerRoleButtonText("Offender", "Reported User n/a"));
            styleReportAccountButton(copyReportedUserIdButton, "Offender");
            createReportForumOffenderButton.setId("");
            createReportForumOffenderButton.setText("Search Forum Offender:\nn/a");
            styleReportAccountButton(createReportForumOffenderButton, "Offender");
        }

        if (newValue.getGame() != null) {
            copyGameIdButton.setId(newValue.getGame().getId());
            copyGameIdButton.setText("Game ID: " + newValue.getGame().getId());

            startReplayButton.setId(newValue.getGame().getId());
            startReplayButton.setText("Start Replay: " + newValue.getGame().getId());

            if (localPreferences.getTabReports().isAutoLoadChatLogCheckBox()) {
                showChatLog(currentlySelectedItemNotNull);
            }
        } else {
            resetGameButtonsToInvalidState();
        }
    }

    private static List<PlayerFX> getReportAccountRows(ModerationReportFX report) {
        List<PlayerFX> accountRows = new ArrayList<>();
        if (report.getReporter() != null) {
            accountRows.add(report.getReporter());
        }
        if (report.getReportedUsers() != null) {
            accountRows.addAll(report.getReportedUsers());
        }
        return accountRows;
    }

    /** Adds the game's other players under the reporter and offender, so unreported players can be banned too. */
    private void loadOtherPlayersOfReportGame(ModerationReportFX report) {
        teamsOfCurrentlySelectedReportGame.clear();
        if (report.getGame() == null || report.getGame().getId() == null) {
            return;
        }
        String reportId = report.getId();
        String gameId = report.getGame().getId();
        BACKGROUND_EXECUTOR.submit(() -> {
            List<GamePlayerStatsFX> gamePlayers;
            try {
                gamePlayers = gamePlayerStatsMapper.map(userService.getGamePlayersWithBans(gameId));
            } catch (RuntimeException e) {
                log.warn("Could not load the players of game {} for report {}", gameId, reportId, e);
                return;
            }
            Platform.runLater(() -> {
                // a slow game load must not add its players to a report selected since
                if (currentlySelectedItemNotNull == null || !Objects.equals(currentlySelectedItemNotNull.getId(), reportId)) {
                    return;
                }
                teamsOfCurrentlySelectedReportGame.clear();
                for (GamePlayerStatsFX gamePlayer : gamePlayers) {
                    if (gamePlayer.getPlayer() != null && gamePlayer.getTeam() != null) {
                        teamsOfCurrentlySelectedReportGame.put(gamePlayer.getPlayer().getId(), gamePlayer.getTeam());
                    }
                }
                Set<String> listedPlayerIds = accountPlayersOfCurrentlySelectedReport.stream()
                        .map(PlayerFX::getId)
                        .collect(Collectors.toSet());
                accountPlayersOfCurrentlySelectedReport.addAll(otherPlayersByTeam(gamePlayers, listedPlayerIds));
                reportedPlayerTableView.refresh();
            });
        });
    }

    /** Human players not yet listed, by team and then name, each player once. */
    static List<PlayerFX> otherPlayersByTeam(List<GamePlayerStatsFX> gamePlayers, Set<String> listedPlayerIds) {
        Set<String> seenPlayerIds = new HashSet<>(listedPlayerIds);
        return gamePlayers.stream()
                .filter(gamePlayer -> !gamePlayer.isAi() && gamePlayer.getPlayer() != null)
                .sorted(Comparator.comparing(GamePlayerStatsFX::getTeam, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(gamePlayer -> Objects.toString(gamePlayer.getPlayer().getLogin(), ""),
                                String.CASE_INSENSITIVE_ORDER))
                .map(GamePlayerStatsFX::getPlayer)
                .filter(player -> seenPlayerIds.add(player.getId()))
                .toList();
    }

    private String getReportAccountRole(PlayerFX player) {
        if (player == null || currentlySelectedItemNotNull == null) {
            return "";
        }

        PlayerFX reporter = currentlySelectedItemNotNull.getReporter();
        if (reporter != null && Objects.equals(reporter.getId(), player.getId())) {
            return "Reporter";
        }
        if (reportedPlayersOfCurrentlySelectedReport.stream()
                .anyMatch(offender -> Objects.equals(offender.getId(), player.getId()))) {
            return "Offender";
        }

        return "Player";
    }

    /** The role, with the player's team once the game's players have loaded. */
    private String getReportAccountRoleText(PlayerFX player) {
        String role = getReportAccountRole(player);
        Byte team = player == null ? null : teamsOfCurrentlySelectedReportGame.get(player.getId());
        if (team == null) {
            return role;
        }
        return "Player".equals(role) ? "Team " + team : role + " (Team " + team + ")";
    }

    private String getReportAccountRoleTextStyle(String role) {
        return switch (role) {
            case "Reporter" -> REPORTER_TEXT_STYLE;
            case "Offender" -> OFFENDER_TEXT_STYLE;
            default -> "";
        };
    }

    private void autoSearchReportedAccountInUserManagement(PlayerFX player) {
        if (!autoSearchReportedAccountInUserManagementCheckBox.isSelected() || player == null) {
            return;
        }

        userManagementController.searchUserByLogin(player.getLogin());
    }

    public void loadCheckboxStates() {
        LocalPreferences.TabReports tabReports = localPreferences.getTabReports();

        showEnforceRatingCheckBox.setSelected(tabReports.isShowEnforceRatingCheckBox());
        showGameResultCheckBox.setSelected(tabReports.isShowGameResultCheckBox());
        showJsonStatsCheckBox.setSelected(tabReports.isShowJsonStatsCheckBox());
        showGameEndedCheckBox.setSelected(tabReports.isShowGameEndedCheckBox());
        showNotifyChatMessages.setSelected(tabReports.isShowNotifyChatMessages());
        autoLoadChatLogCheckBox.setSelected(tabReports.isAutoLoadChatLogCheckBox());
        showFocusArmyFromCheckBox.setSelected(tabReports.isShowFocusArmyFromCheckBox());
        pingOfTypeAlertFilterCheckBox.setSelected(tabReports.isPingOfTypeAlertFilterCheckBox());
        pingOfTypeMoveFilterCheckBox.setSelected(tabReports.isPingOfTypeMoveFilterCheckBox());
        pingOfTypeAttackFilterCheckBox.setSelected(tabReports.isPingOfTypeAttackFilterCheckBox());
        showSelfDestructionUnitsCheckBox.setSelected(tabReports.isShowSelfDestructionUnitsCheckBox());
        showTextMarkersCheckBox.setSelected(tabReports.isTextMarkerTypeFilterCheckBox());
        thresholdToShowSelfDestructionUnitsEventTextField.setText(tabReports.getThresholdToShowSelfDestructionUnitsEventTextField());
        fetchReportsOnStartupCheckBox.setSelected(tabReports.isFetchReportsOnStartupCheckBox());
        enableManualReplayLookupCheckBox.setSelected(tabReports.isEnableManualReplayLookupCheckBox());
        showOpenLogsInNotepadPlusPlusButtonCheckBox.setSelected(
                tabReports.isShowOpenLogsInNotepadPlusPlusButtonCheckBox());
        showReportPlayerRoleLabelsCheckBox.setSelected(tabReports.isShowReportPlayerRoleLabelsCheckBox());
        autoSearchReportedAccountInUserManagementCheckBox.setSelected(
                tabReports.isAutoSearchReportedAccountInUserManagementCheckBox());
    }

    @FXML
    public void initialize() {
        loadCheckboxStates();
        restoreAndTrackSelectedSubTab();
        setupReportSelectionListener();
        statusChoiceBox.setItems(FXCollections.observableArrayList(ChooseableStatus.values()));
        statusChoiceBox.getSelectionModel().select(ChooseableStatus.AWAITING_PROCESSING); // Set Default Selection
        editReportButton.disableProperty().bind(reportTableView.getSelectionModel().selectedItemProperty().isNull());
        ObservableList<ModerationReportFX> selectedReports = reportTableView.getSelectionModel().getSelectedItems();
        editReportButton.textProperty().bind(Bindings.createStringBinding(
                () -> selectedReports.size() > 1 ? "Edit (" + selectedReports.size() + ")" : "Edit", selectedReports));
        initializeItemMapAndListeners();
        initializeReportTableView();
        initializeReportStats();
        initializeMostReportedAccountsTable();
        initializeUserTableView();
        Text messageTextNoSelection = new Text("Please select a report to view details.");
        chatLogTextFlow.getChildren().clear();
        chatLogTextFlow.getChildren().add(messageTextNoSelection);
        bindUIElementsToPreferences();
        addReportToolPreferenceListeners();
        refreshManualReplayLookupVisibility();
        refreshOpenLogsInNotepadPlusPlusVisibility();
        refreshCopyButtonVisibility();
        refreshReportPlayerRoleButtonText();

        if (fetchReportsOnStartupCheckBox.isSelected()) {
            onRefreshInitialReports();
        }

        reportedPlayerTableView.getColumns().forEach(column -> {
            if (column.getId() == null) {
                column.setId(column.getText().replaceAll("\\s+", "")); // e.g., "Last Login" -> "LastLogin"
            }
        });

        paintingTimeSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            long milliseconds = Math.round(newVal.doubleValue() * 1_000);
            replayTimeTextField.setText(formatReplayTime(java.time.Duration.ofMillis(milliseconds)));
            java.time.Duration limit = java.time.Duration.ofMillis(milliseconds);
            renderReplayMap(visiblePaintingStrokes(limit), limit);
            if (paintingOverviewStrokeCount(limit) != paintingOverviewStrokeCount) {
                renderPaintingOverview(limit);
            }
            synchronizeReplayTimeline(limit);
        });
        replayPlaybackTimeline = new Timeline(new KeyFrame(Duration.millis(100), event -> advanceReplayPlayback()));
        replayPlaybackTimeline.setCycleCount(Timeline.INDEFINITE);
        replayTimelineListView.setCellFactory(listView -> new ListCell<>() {
            private void updateSelectionStyle() {
                setStyle(isSelected()
                        ? "-fx-background-color: #465159; -fx-border-color: transparent transparent transparent #72818c; -fx-border-width: 0 0 0 2;"
                        : "-fx-background-color: transparent; -fx-border-color: transparent;");
            }

            @Override
            public void updateSelected(boolean selected) {
                super.updateSelected(selected);
                updateSelectionStyle();
            }

            @Override
            protected void updateItem(ReplayTimelineEntry entry, boolean empty) {
                super.updateItem(entry, empty);
                updateSelectionStyle();
                if (empty || entry == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                Label time = new Label(formatReplayTime(entry.time()));
                time.setMinWidth(54);
                Label category = new Label(entry.category());
                category.setMinWidth(110);
                Label player = new Label(entry.playerName());
                player.setMinWidth(120);
                player.setStyle("-fx-text-fill: " + colorCss(currentReplayPlayerColors
                        .getOrDefault(entry.playerName(), Color.WHITE)) + ";");
                Label details = new Label(entry.details());
                details.setWrapText(true);
                HBox.setHgrow(details, Priority.ALWAYS);
                setText(null);
                setGraphic(new HBox(8, time, category, player, details));
            }
        });
        replayTimelineListView.getSelectionModel().selectedItemProperty().addListener((obs, oldEntry, entry) -> {
            if (entry != null && !synchronizingReplayTimelineSelection) {
                selectingReplayTimelineFromUser = true;
                try {
                    currentReplayTimelineIndex = replayTimelineListView.getSelectionModel().getSelectedIndex();
                    paintingTimeSlider.setValue(entry.time().toMillis() / 1_000d);
                    replayEventDetailLabel.setText(entry.mapMarker() == null
                            ? "Current event: " + formatReplayTimelineEntry(entry)
                            : "Current event: " + formatReplayTimelineEntry(entry) + " — map marker shown.");
                } finally {
                    selectingReplayTimelineFromUser = false;
                }
            }
        });
        replayDetailListView.setCellFactory(listView -> new ListCell<>() {
            @Override
            protected void updateItem(ReplayDetailEntry entry, boolean empty) {
                super.updateItem(entry, empty);
                if (empty || entry == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                Label time = new Label(formatReplayTime(entry.time()));
                time.setMinWidth(54);
                Label category = new Label(entry.category());
                category.setMinWidth(104);
                Label player = new Label(entry.playerName());
                player.setMinWidth(120);
                player.setStyle("-fx-text-fill: " + colorCss(currentReplayPlayerColors
                        .getOrDefault(entry.playerName(), Color.WHITE)) + ";");
                Label details = new Label(entry.details());
                details.setWrapText(true);
                HBox.setHgrow(details, Priority.ALWAYS);
                setText(null);
                setGraphic(new HBox(8, time, category, player, details));
            }
        });
        replayDetailListView.getSelectionModel().selectedItemProperty().addListener((obs, oldEntry, entry) -> {
            if (entry != null) {
                paintingTimeSlider.setValue(entry.time().toMillis() / 1_000d);
            }
        });
        replayDetailPlayerFilterComboBox.valueProperty().addListener((obs, oldValue, newValue) -> applyReplayDetailFilters());
        replayDetailEventFilterComboBox.valueProperty().addListener((obs, oldValue, newValue) -> applyReplayDetailFilters());
        replayDetailSearchTextField.textProperty().addListener((obs, oldValue, newValue) -> applyReplayDetailFilters());
    }

    private void addReportToolPreferenceListeners() {
        enableManualReplayLookupCheckBox.selectedProperty().addListener((obs, oldValue, newValue) ->
                refreshManualReplayLookupVisibility());
        showOpenLogsInNotepadPlusPlusButtonCheckBox.selectedProperty().addListener((obs, oldValue, newValue) ->
                refreshOpenLogsInNotepadPlusPlusVisibility());
        for (CheckBox checkBox : List.of(showCopyChatLogButtonCheckBox, showCopyChatOffenderButtonCheckBox,
                showCopyModeratorEventsButtonCheckBox, showCopyAllForAiButtonCheckBox)) {
            checkBox.selectedProperty().addListener((obs, oldValue, newValue) -> refreshCopyButtonVisibility());
        }
        showReportPlayerRoleLabelsCheckBox.selectedProperty().addListener((obs, oldValue, newValue) ->
                refreshReportPlayerRoleButtonText());
    }

    private void initializeItemMapAndListeners() {
        itemMap = FXCollections.observableHashMap();
        itemList = FXCollections.observableArrayList();

        MapChangeListener<Integer, ModerationReportFX> listener = entry -> {
            if (entry.wasRemoved()) {
                itemList.remove(entry.getValueRemoved());
            } else if (entry.wasAdded()) {
                itemList.add(entry.getValueAdded());
            }
        };
        itemMap.addListener(listener);
    }

    private void initializeReportStats() {
        if (reportStatsGrid == null) {
            return;
        }
        reportStatsGrid.getColumnConstraints().setAll(new ColumnConstraints(), new ColumnConstraints());
        reportStatsGrid.getColumnConstraints().get(0).setHgrow(Priority.ALWAYS);
        reportStatsGrid.getColumnConstraints().get(1).setHalignment(javafx.geometry.HPos.RIGHT);
        javafx.collections.ListChangeListener<ModerationReportFX> changed = change -> scheduleReportStatsUpdate();
        itemList.addListener(changed);
        filteredItemList.addListener(changed);
        scheduleReportStatsUpdate();
    }

    private void scheduleReportStatsUpdate() {
        if (reportStatsUpdatePending.compareAndSet(false, true)) {
            Platform.runLater(() -> {
                reportStatsUpdatePending.set(false);
                updateReportStats();
            });
        }
    }

    private void updateReportStats() {
        List<ModerationReportFX> loaded = List.copyOf(itemList);
        List<ModerationReportFX> shown = List.copyOf(filteredItemList);
        Map<ModerationReportStatus, Long> byStatus = loaded.stream()
                .filter(report -> report.getReportStatus() != null)
                .collect(Collectors.groupingBy(ModerationReportFX::getReportStatus, Collectors.counting()));
        java.time.OffsetDateTime now = java.time.OffsetDateTime.now();
        long lastDay = loaded.stream().filter(report -> createdAfter(report, now.minusDays(1))).count();
        long lastWeek = loaded.stream().filter(report -> createdAfter(report, now.minusDays(7))).count();

        reportStatsGrid.getChildren().clear();
        int row = 0;
        row = addStatRow(row, "Loaded", loaded.size());
        row = addStatRow(row, "Shown", shown.size());
        row = addStatGap(row);
        for (ModerationReportStatus status : ModerationReportStatus.values()) {
            row = addStatRow(row, statusLabel(status), byStatus.getOrDefault(status, 0L));
        }
        row = addStatGap(row);
        row = addStatRow(row, "Last 24 h", lastDay);
        row = addStatRow(row, "Last 7 days", lastWeek);
        addStatRow(row, "Last 30 days", loaded.stream().filter(report -> createdAfter(report, now.minusDays(30))).count());
    }

    private static boolean createdAfter(ModerationReportFX report, java.time.OffsetDateTime since) {
        return report.getCreateTime() != null && report.getCreateTime().isAfter(since);
    }

    private static String statusLabel(ModerationReportStatus status) {
        String name = status.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private int addStatRow(int row, String name, long value) {
        reportStatsGrid.addRow(row, new Label(name + ":"), new Label(String.valueOf(value)));
        return row + 1;
    }

    /** An empty row between groups, so related counts read as one block. */
    private int addStatGap(int row) {
        Region gap = new Region();
        gap.setMinHeight(4);
        reportStatsGrid.add(gap, 0, row);
        return row + 1;
    }

    private void initializeReportTableView() {
        filteredItemList = new FilteredList<>(itemList);
        renewFilter();
        SortedList<ModerationReportFX> sortedItemList = new SortedList<>(filteredItemList);
        sortedItemList.comparatorProperty().bind(reportTableView.comparatorProperty());
        ViewHelper.buildModerationReportTableView(reportTableView, sortedItemList, this::showChatLog, userService, uiService, localPreferences);
        refreshReportTableRoleHeaderColors();
        statusChoiceBox.getSelectionModel().selectedItemProperty().addListener(observable -> renewFilter());
        PauseTransition typingPause = new PauseTransition(Duration.millis(200));
        typingPause.setOnFinished(event -> renewFilter());
        playerNameFilterTextField.textProperty().addListener(observable -> typingPause.playFromStart());
    }

    private void refreshReportTableRoleHeaderColors() {
        colorReportTableColumnHeader("reporterColumn", "Reporter");
        colorReportTableColumnHeader("reportedUsersColumn", "Offender");
    }

    private void colorReportTableColumnHeader(String columnId, String role) {
        reportTableView.getColumns().stream()
                .filter(column -> Objects.equals(column.getId(), columnId))
                .findFirst()
                .ifPresent(column -> {
                    Label label = new Label(role);
                    label.setStyle(getReportAccountRoleTextStyle(role));
                    column.setText("");
                    column.setGraphic(label);
                });
    }

    public static void setSysClipboardText(String writeMe) {
        Clipboard clipboard = Clipboard.getSystemClipboard();
        ClipboardContent content = new ClipboardContent();
        content.putString(writeMe);
        clipboard.setContent(content);
    }

    private void addBan(PlayerFX accountFX) {
        BanInfoController banInfoController = uiService.loadFxml("ui/banInfo.fxml");
        BanInfoFX ban = new BanInfoFX();
        ban.setPlayer(accountFX);
        banInfoController.setBanInfo(ban);
        // Dont refresh reports, when ban was applied
        //banInfoController.addPostedListener(banInfoFX -> onRefreshInitialReports());
        Stage banInfoDialog = new Stage();
        banInfoDialog.setTitle("Apply new ban");
        banInfoDialog.setScene(new Scene(banInfoController.getRoot()));
        banInfoController.preSetReportId(currentlySelectedItemNotNull.getId());
        banInfoDialog.showAndWait();
    }

    private final Object reportLock = new Object();
    private boolean isFetchingReport = false;

    private void renewFilter() {
        Platform.runLater(() -> {
            log.debug("Updating filtered item list in UI thread...");
            // Read the inputs once here: the predicate runs for every loaded report.
            String filterText = playerNameFilterTextField.getText().toLowerCase();
            Optional<String> reportIdFilter = extractReportId(filterText);
            ChooseableStatus selectedItem = statusChoiceBox.getSelectionModel().getSelectedItem();
            filteredItemList.setPredicate(moderationReportFx -> {
                if (reportIdFilter.isPresent()) {
                    if (!moderationReportFx.getId().toLowerCase().contains(reportIdFilter.get())) {
                        return false;
                    }
                } else if (!Strings.isNullOrEmpty(filterText)) {
                    if (moderationReportFx.getReportedUsers().stream()
                            .map(accountFX -> accountFX.getLogin().toLowerCase())
                            .noneMatch(login -> login.contains(filterText)) &&
                            !moderationReportFx.getReporter().getLogin().toLowerCase().contains(filterText)) {
                        return false;
                    }
                }

                if (selectedItem == ChooseableStatus.AWAITING_PROCESSING) {
                    ModerationReportStatus status = moderationReportFx.getReportStatus();
                    return status == ModerationReportStatus.AWAITING || status == ModerationReportStatus.PROCESSING;
                }

                return selectedItem.toString().equals("ALL") ||
                        moderationReportFx.getReportStatus() == selectedItem.getModerationReportStatus();
            });
        });
    }

    private static final Pattern REPORT_ID_FILTER_PATTERN = Pattern.compile("rid(\\w+)");

    private Optional<String> extractReportId(String filterText) {
        // Extract report ID from a text if it starts with "rid" for searching
        Matcher matcher = REPORT_ID_FILTER_PATTERN.matcher(filterText);
        if (matcher.find()) {
            return Optional.of(matcher.group(1));
        }
        return Optional.empty();
    }

    @Getter
    @Setter
    private AtomicInteger totalReportsLoaded = new AtomicInteger(0); // Needed for number in window title
    @Getter
    private final AtomicInteger activeApiRequests = new AtomicInteger(0);

    private static final int ALL_REPORTS_PAGE_SIZE = 1_000;
    /** Kept low on purpose: the API server is shared with every player. */
    private static final int ALL_REPORTS_PARALLEL_REQUESTS = 6;
    /** After this long a refresh loads everything again, to also notice deleted reports and changed player data. */
    private static final java.time.Duration FULL_REPORT_LOAD_INTERVAL = java.time.Duration.ofMinutes(30);
    /** When all reports were last loaded completely. FX thread only. */
    private Instant lastFullReportLoad;
    /** From when on the next refresh asks for changes, by the server's clock. FX thread only. */
    private Instant reportChangesNeededSince;

    public void onRefreshInitialReports() {
        synchronized (reportLock) {
            if (isFetchingReport) {
                log.debug("Reports are already being fetched.");
                return;
            }
            isFetchingReport = true;
        }

        activeApiRequests.incrementAndGet();
        long refresh = ++reportRefreshGeneration;
        boolean fullLoadIsRecent = lastFullReportLoad != null
                && java.time.Duration.between(lastFullReportLoad, Instant.now()).compareTo(FULL_REPORT_LOAD_INTERVAL) < 0;
        if (fullLoadIsRecent && reportChangesNeededSince != null) {
            loadChangedReports(refresh, reportChangesNeededSince);
        } else {
            loadAllReports(refresh);
        }
    }

    /** Fetches only what changed since the last load. If that fails, everything is loaded instead. */
    private void loadChangedReports(long refresh, Instant since) {
        setReportStatsTitle("Stats (loading changes…)");
        moderationReportService.getReportsChangedSince(since, ALL_REPORTS_PAGE_SIZE)
                // one after the other: every request clears the cache the mappers share
                .thenCompose(changedReports -> banService.getBansChangedSince(since).thenAcceptAsync(changedBans -> {
                    List<ModerationReportFX> reports = ReportListUpdate.merge(cachedReports, changedReports);
                    ReportListUpdate.applyBans(reports, changedBans);
                    ReportListUpdate.changesNeededSince(changedReports).ifPresent(next -> reportChangesNeededSince = next);
                    showAllReports(reports);
                    // ban colors are only painted when a cell gets a new value
                    reportTableView.refresh();
                }, Platform::runLater))
                .whenComplete((result, throwable) -> {
                    if (throwable == null) {
                        finishReportRequest();
                    } else {
                        log.warn("Loading the changed reports failed, loading all reports instead", throwable);
                        Platform.runLater(() -> loadAllReports(refresh));
                    }
                });
    }

    /** Shows the complete list in the table and everything derived from it, keeping the selected report. */
    private void showAllReports(List<ModerationReportFX> allReports) {
        ModerationReportFX previousSelection = reportTableView.getSelectionModel().getSelectedItem();
        String previousSelectionId = previousSelection != null ? previousSelection.getId() : null;

        itemList.clear();
        itemList.addAll(allReports);

        cachedReports.setAll(allReports);
        processStatisticsModerator(allReports);
        showInTableRepeatedOffenders(allReports);
        totalReportsLoaded.set(allReports.size());
        setReportStatsTitle("Stats (all loaded)");
        log.debug("All reports loaded. Total count: {}", allReports.size());

        if (previousSelectionId != null) {
            allReports.stream()
                    .filter(r -> previousSelectionId.equals(r.getId()))
                    .findFirst()
                    .ifPresent(r -> Platform.runLater(() -> {
                        reportTableView.getSelectionModel().select(r);
                        reportTableView.scrollTo(r);
                    }));
        }
    }

    private void loadAllReports(long refresh) {
        int initialPageSize = Integer.parseInt(localPreferences.getTabReports().getInitialReportsLoadingTextField());
        setReportStatsTitle("Stats (loading…)");

        // Step 1: Load initial reports quickly
        moderationReportService.getPageOfReports(1, initialPageSize).thenAccept(reportFxes -> {
            Platform.runLater(() -> {
                if (refresh != reportRefreshGeneration) {
                    return;
                }
                setReportStatsTitle("Stats (partial: first " + reportFxes.size() + ", loading rest…)");
                itemList.setAll(reportFxes);
                showInTableRepeatedOffenders(reportFxes);
                totalReportsLoaded.set(reportFxes.size());
            });

            // Step 2: Load all reports in background
            moderationReportService.getAllReportsPaged(ALL_REPORTS_PAGE_SIZE, ALL_REPORTS_PARALLEL_REQUESTS,
                            loaded -> showReportLoadProgress(refresh, loaded))
                    .thenAccept(allReports -> Platform.runLater(() -> {
                        if (refresh != reportRefreshGeneration) {
                            return;
                        }
                        lastFullReportLoad = Instant.now();
                        reportChangesNeededSince = ReportListUpdate.changesNeededSince(allReports).orElse(null);
                        showAllReports(allReports);
                    }))
                    .exceptionally(throwable -> {
                        log.error("Error loading all reports", throwable);
                        Platform.runLater(() -> {
                            if (refresh == reportRefreshGeneration) {
                                setReportStatsTitle("Stats (partial: loading the rest failed)");
                            }
                        });
                        return null;
                    })
                    .whenComplete((result, throwable) -> finishReportRequest());

        }).exceptionally(throwable -> {
            log.error("Error loading initial reports", throwable);
            Platform.runLater(() -> {
                if (refresh == reportRefreshGeneration) {
                    setReportStatsTitle("Stats (loading failed)");
                }
            });
            // The full load never started, so release the refresh here or Refresh stays blocked.
            finishReportRequest();
            return null;
        });
    }

    private void showReportLoadProgress(long refresh, int loaded) {
        Platform.runLater(() -> {
            if (refresh == reportRefreshGeneration) {
                setReportStatsTitle("Stats (partial: " + loaded + " fetched, loading rest…)");
            }
        });
    }

    private void finishReportRequest() {
        if (activeApiRequests.decrementAndGet() == 0) {
            synchronized (reportLock) {
                isFetchingReport = false;
            }
        }
    }

    /** Bumped per refresh; results of an older refresh do not touch the table or title. FX thread only. */
    private long reportRefreshGeneration;

    private void setReportStatsTitle(String title) {
        if (reportStatsTitleLabel != null) {
            reportStatsTitleLabel.setText(title);
        }
    }

    private final ObservableList<ModerationReportFX> cachedReports = FXCollections.observableArrayList();

    public ObservableList<ModerationReportFX> getAllCachedReports() {
        return cachedReports;
    }

    public void onEdit() {
        ObservableList<ModerationReportFX> selectedItems = reportTableView.getSelectionModel().getSelectedItems();

        if (selectedItems.isEmpty()) {
            return;
        }

        // Snapshot before any dialogs — showAndWait() pumps the event loop and a
        // background refresh could clear itemList and reset the selection mid-wait.
        List<ModerationReportFX> snapshot = new ArrayList<>(selectedItems);

        if (snapshot.size() > 5) {
            if (!showConfirmationDialog(snapshot.size())) {
                return;
            }
        }

        openEditDialog(snapshot);
    }

    private boolean showConfirmationDialog(int numberOfReports) {
        Alert confirmationDialog = new Alert(Alert.AlertType.CONFIRMATION);
        confirmationDialog.setTitle("Confirm Bulk Action");
        confirmationDialog.setHeaderText("Apply Changes to Multiple Reports");
        confirmationDialog.setContentText(String.format(
                "You are about to apply changes to %d reports. Are you really sure you want to proceed?",
                numberOfReports));

        ButtonType confirmButtonType = new ButtonType("Confirm", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelButtonType = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);
        confirmationDialog.getButtonTypes().setAll(confirmButtonType, cancelButtonType);

        // Get the buttons
        Button confirmButton = (Button) confirmationDialog.getDialogPane().lookupButton(confirmButtonType);
        Button cancelButton = (Button) confirmationDialog.getDialogPane().lookupButton(cancelButtonType);

        // Style cancel button as red
        cancelButton.setStyle("-fx-background-color: #d9534f; -fx-text-fill: white;");

        // Countdown for confirm button
        final int[] secondsLeft = {3};
        confirmButton.setDisable(true);
        confirmButton.setText("Confirm (" + secondsLeft[0] + ")");
        confirmButton.setStyle("-fx-background-color: lightgray; -fx-text-fill: black;");

        Timeline countdown = new Timeline(new KeyFrame(Duration.seconds(1), event -> {
            secondsLeft[0]--;
            if (secondsLeft[0] > 0) {
                confirmButton.setText("Confirm (" + secondsLeft[0] + ")");
            } else {
                confirmButton.setText("Confirm");
                confirmButton.setDisable(false);
                // Change color to green
                confirmButton.setStyle("-fx-background-color: #5cb85c; -fx-text-fill: white;");
            }
        }));
        countdown.setCycleCount(3);
        countdown.play();

        Optional<ButtonType> result = confirmationDialog.showAndWait();
        return result.isPresent() && result.get() == confirmButtonType;
    }

    private void openEditDialog(List<ModerationReportFX> selectedItems) {
        try {
            EditModerationReportController editModerationReportController = uiService.loadFxml("ui/edit_moderation_report.fxml");
            editModerationReportController.setSelectedReports(selectedItems);

            Stage editDialog = new Stage();
            int numberOfReports = selectedItems.size();
            String title = "Edit Selected Reports (" + numberOfReports + " Report" + (numberOfReports > 1 ? "s" : "") + ")";
            editDialog.setTitle(title);
            editDialog.setScene(new Scene(editModerationReportController.getRoot()));
            editDialog.showAndWait();

        } catch (Exception e) {
            log.error("Error while editing reports", e);
        }
    }

    private void restoreAndTrackSelectedSubTab() {
        String savedTabId = localPreferences.getTabReports().getSelectedSubTabId();
        reportDetailsTabPane.getTabs().stream()
                .filter(tab -> Objects.equals(tab.getId(), savedTabId))
                .findFirst()
                .ifPresent(tab -> reportDetailsTabPane.getSelectionModel().select(tab));
        reportDetailsTabPane.getSelectionModel().selectedItemProperty().addListener((observable, oldTab, newTab) -> {
            if (newTab != null && newTab.getId() != null) {
                localPreferences.getTabReports().setSelectedSubTabId(newTab.getId());
            }
        });
    }

    @Getter
    private enum ModeratorActivityPeriod {
        LAST_WEEK(7),
        LAST_MONTH(30);

        private final int days;

        ModeratorActivityPeriod(int days) {
            this.days = days;
        }
    }

    @Getter
    private enum ChooseableStatus {
        ALL(null),
        AWAITING(ModerationReportStatus.AWAITING),
        PROCESSING(ModerationReportStatus.PROCESSING),
        COMPLETED(ModerationReportStatus.COMPLETED),
        DISCARDED(ModerationReportStatus.DISCARDED),
        AWAITING_PROCESSING(null);// Combine AWAITING and PROCESSING

        private final ModerationReportStatus moderationReportStatus;

        ChooseableStatus(ModerationReportStatus moderationReportStatus) {
            this.moderationReportStatus = moderationReportStatus;
        }

    }

    private volatile boolean isTaskRunning = false;
    private ModerationReportFX pendingChatLogReport;

    @SneakyThrows
    private synchronized void showChatLog(ModerationReportFX report) {
        if (report == null || report.getGame() == null) {
            return;
        }
        String reportId = report.getId();
        String gameId = report.getGame().getId();
        Platform.runLater(() -> {
            if (isSelectedReportGame(reportId, gameId)) {
                markReplayOutputLoading(gameId);
            }
        });
        if (isTaskRunning) {
            pendingChatLogReport = report;
            log.debug("Queued replay {} while another replay is loading", report.getGame().getId());
            return;
        }

        isTaskRunning = true;
        pendingChatLogReport = null;
        Platform.runLater(() -> {
            if (isSelectedReportGame(reportId, gameId)) {
                clearReplayMapTimeline();
                replayVaultGameId = gameId;
            }
        });

        Task<Void> task = new Task<>() {
            @Override
            protected Void call() {
                Path tempFilePath = null;
                try {
                    GameFX game = report.getGame();
                    String header = formatChatHeader(report, game);
                    tempFilePath = createTempFile(game);

                    if (tempFilePath == null) {
                        updateUIUnavailable(reportId, gameId, header,
                                "An error occurred while creating a temporary file.");
                        return null;
                    }

                    HttpResponse<Path> response = downloadReplay(game, tempFilePath);

                    if (response == null || response.statusCode() == 404) {
                        updateUIUnavailable(reportId, gameId, header, """
                                Server Status Code 404 - Replay not available.
                                Please note that new replays may take some time to become accessible when they got immediately reported after a game.
                                Additionally, legacy replays are hosted on a separate server, which may occasionally experience issues requiring a restart.""");
                    } else {
                        try {
                            processAndDisplayReplay(reportId, gameId, header, tempFilePath,
                                    gamingModeratorPrompt(report), game, report);
                        } catch (Exception e) {
                            log.error("An error occurred while processing and displaying the replay", e);
                        }
                    }
                } finally {
                    deleteTempFile(tempFilePath);
                    schedulePendingChatLogLoad();
                }
                return null;
            }
        };
        BACKGROUND_EXECUTOR.submit(task);
    }

    private void markReplayOutputLoading(String gameId) {
        copyChatLogButton.setText("Loading Chat Log");
        copyChatLogButton.setId("");
        copyChatLogButtonOffenderOnly.setText("Loading Chat Offender");
        copyChatLogButtonOffenderOnly.setId("");
        copyModeratorEventsButton.setText("Loading Moderator Events");
        copyModeratorEventsButton.setId("");
        resetCopyAllForAi();
        if (!copyAllForAiOfReportsRunning && selectedReportsForAi().size() <= 1) {
            copyAllForAiButton.setText("Loading All for AI");
        }
        openLogsInNotepadPlusPlusButton.setDisable(true);
        chatLogTextFlow.getChildren().setAll(new Text("Loading Replay ID " + gameId + "..."));
        moderatorEventTextFlow.getChildren().setAll(new Text("Loading Replay ID " + gameId + "..."));
    }

    private void schedulePendingChatLogLoad() {
        ModerationReportFX nextReport;
        synchronized (this) {
            isTaskRunning = false;
            nextReport = pendingChatLogReport;
            pendingChatLogReport = null;
        }
        if (nextReport != null) {
            Platform.runLater(() -> {
                GameFX nextGame = nextReport.getGame();
                if (nextGame != null && isSelectedReportGame(nextReport.getId(), nextGame.getId())) {
                    showChatLog(nextReport);
                }
            });
        }
    }

    private boolean isSelectedReportGame(String reportId, String gameId) {
        ModerationReportFX selected = currentlySelectedItemNotNull;
        return selected != null && selected.getGame() != null
                && Objects.equals(reportId, selected.getId())
                && Objects.equals(gameId, selected.getGame().getId());
    }

    private void showModeratorEvent(String reportId, String gameId, List<ModeratorEvent> moderatorEvents,
                                    Map<Integer, PlayerInfo> playerInfoMap, String reporterName, String offenderName,
                                    List<ReplayPausePointService.TimelineEvent> chatEvents) {
        List<FormattedModeratorEvent> formattedEvents = formatModeratorEvents(moderatorEvents, playerInfoMap);

        String moderatorEventsLog = formattedEvents.stream()
                .map(event -> String.format("%s from %s : %s",
                        formatChatMessageTime(event.timeMillis()), event.source(), event.message()))
                .collect(Collectors.joining("\n"));
        List<ReplayPausePointService.TimelineEvent> timeline = Stream.concat(
                        formattedEvents.stream()
                                .filter(event -> event.timeMillis() >= 0)
                                .map(event -> new ReplayPausePointService.TimelineEvent(
                                        (int) (event.timeMillis() / 1000), event.source(), event.message(),
                                        timelineRole(event.source(), reporterName, offenderName))),
                        chatEvents.stream())
                .sorted(Comparator.comparingInt(ReplayPausePointService.TimelineEvent::seconds))
                .toList();

        Platform.runLater(() -> {
            if (!isSelectedReportGame(reportId, gameId)) {
                return;
            }
            replayTimeline = new ReplayTimeline(reportId, gameId, timeline, reporterName, offenderName);
            copyModeratorEventsButton.setId(moderatorEventsLog);
            copyModeratorEventsButton.setText("Copy Moderator Events");
            claimCopyAllForAi(reportId);
            aiModeratorEvents = moderatorEventsLog;
            refreshCopyAllForAiState();
            refreshOpenLogsInNotepadPlusPlusVisibility();
            moderatorEventTextFlow.getChildren().clear();
            updateModeratorEventToColorTextFlow(moderatorEventTextFlow, moderatorEventsLog,
                    reporterName, offenderName);
        });
    }

    private record FormattedModeratorEvent(long timeMillis, String source, String message) {
    }

    private static final Pattern SELF_DESTRUCTED_PATTERN = Pattern.compile("Self-destructed (\\d+) units");
    private static final Pattern FOCUS_ARMY_CON_EXECUTE_PATTERN =
            Pattern.compile("focus army from (\\d+) to (\\d+) via ConExecute");
    private static final Pattern FOCUS_ARMY_PATTERN = Pattern.compile("focus army from (\\d+) to (\\d+)");

    /** The replay's moderator events with the Reports-settings filters applied and army numbers named. */
    private List<FormattedModeratorEvent> formatModeratorEvents(List<ModeratorEvent> moderatorEvents,
                                                                 Map<Integer, PlayerInfo> playerInfoMap) {
        LocalPreferences.TabReports settings = localPreferences.getTabReports();

        boolean enforceRating = settings.isShowEnforceRatingCheckBox();
        boolean gameEnded = settings.isShowGameEndedCheckBox();
        boolean gameResult = settings.isShowGameResultCheckBox();
        boolean jsonStats = settings.isShowJsonStatsCheckBox();
        boolean pingOfTypeMoveFilter = settings.isPingOfTypeMoveFilterCheckBox();
        boolean pingOfTypeAttackFilter = settings.isPingOfTypeAttackFilterCheckBox();
        boolean pingOfTypeAlertFilter = settings.isPingOfTypeAlertFilterCheckBox();
        boolean selfDestructionFilter = settings.isShowSelfDestructionUnitsCheckBox();
        boolean focusArmyFromFilter = settings.isShowFocusArmyFromCheckBox();
        boolean textMarkerTypeFilter = settings.isTextMarkerTypeFilterCheckBox();
        int thresholdRaw;
        try {
            thresholdRaw = Integer.parseInt(settings.getThresholdToShowSelfDestructionUnitsEventTextField());
        } catch (NumberFormatException e) {
            thresholdRaw = Integer.MAX_VALUE;
        }
        final int thresholdToShowSelfDestructionUnitsEvent = thresholdRaw;

        return moderatorEvents.stream()
                .filter(event -> {
                    String message = event.message();
                    boolean filterOut = false;

                    if (!enforceRating && message.contains("command 'EnforceRating' and data")) filterOut = true;
                    if (!gameEnded && message.contains("command 'GameEnded' and data")) filterOut = true;
                    if (!gameResult && message.contains("command 'GameResult' and data")) filterOut = true;
                    if (!jsonStats && message.contains("command 'JsonStats' and data")) filterOut = true;
                    if (!pingOfTypeMoveFilter && message.contains("Created a ping of type 'Move'")) filterOut = true;
                    if (!pingOfTypeAttackFilter && message.contains("Created a ping of type 'Attack'"))
                        filterOut = true;
                    if (!pingOfTypeAlertFilter && message.contains("Created a ping of type 'Alert'")) filterOut = true;
                    if (!focusArmyFromFilter && message.contains("focus army from")) filterOut = true;
                    if (!textMarkerTypeFilter && message.contains("Created a marker with the text")) filterOut = true;

                    if (message.contains("Self-destructed")) {
                        if (!selfDestructionFilter) {
                            filterOut = true;
                        } else {
                            Matcher matcher = SELF_DESTRUCTED_PATTERN.matcher(message);
                            if (matcher.find()) {
                                int unitsDestroyed = Integer.parseInt(matcher.group(1));
                                if (unitsDestroyed < thresholdToShowSelfDestructionUnitsEvent) {
                                    filterOut = true;
                                }
                            }
                        }
                    }

                    return !filterOut;
                })
                .map(event -> {
                    long timeMillis = event.time().toMillis();
                    String commandSource = Objects.toString(event.playerNameFromCommandSource(), "System");

                    String formattedMessage = event.message();
                    if (formattedMessage.contains("focus army from")) {
                        if (formattedMessage.contains("via ConExecute")) {
                            Matcher matcher = FOCUS_ARMY_CON_EXECUTE_PATTERN.matcher(formattedMessage);
                            if (matcher.find()) {
                                int fromArmy = Integer.parseInt(matcher.group(1));
                                int toArmy = Integer.parseInt(matcher.group(2));
                                String fromPlayer = playerInfoMap.getOrDefault(fromArmy, new PlayerInfo(-1, "Unknown Player")).getPlayerName();
                                String toPlayer = playerInfoMap.getOrDefault(toArmy, new PlayerInfo(-1, "Unknown Player")).getPlayerName();

                                if (fromPlayer == null) return null;

                                formattedMessage = String.format(
                                        "focus army from %d (%s) to %d (%s) via ConExecute",
                                        fromArmy, fromPlayer, toArmy, toPlayer
                                );
                            }
                        } else {
                            Matcher matcher = FOCUS_ARMY_PATTERN.matcher(formattedMessage);
                            if (matcher.find()) {
                                int fromArmy = Integer.parseInt(matcher.group(1));
                                int toArmy = Integer.parseInt(matcher.group(2));
                                String fromPlayer = playerInfoMap.getOrDefault(fromArmy, new PlayerInfo(-1, "Unknown Player")).getPlayerName();
                                String toPlayer = playerInfoMap.getOrDefault(toArmy, new PlayerInfo(-1, "Unknown Player")).getPlayerName();

                                if ("null".equals(fromPlayer)) return null;

                                formattedMessage = String.format(
                                        "focus army from %d (%s) to %d (%s)",
                                        fromArmy, fromPlayer, toArmy, toPlayer
                                );
                            }
                        }
                    }

                    return new FormattedModeratorEvent(timeMillis, commandSource, formattedMessage);
                })
                .filter(Objects::nonNull)
                .toList();
    }

    /** Army number (1-based) to the player in it, as moderator events refer to armies. */
    private static Map<Integer, PlayerInfo> playerInfoMapOf(ReplayDataParser replayDataParser) {
        return replayDataParser.getArmies().entrySet().stream()
                .filter(entry -> entry.getValue().containsKey("PlayerName"))
                .collect(Collectors.toMap(
                        entry -> entry.getKey() + 1,
                        entry -> new PlayerInfo(entry.getKey() + 1, (String) entry.getValue().get("PlayerName"))
                ));
    }

    /**
     * The moderator events last shown for a report's game, handed to the replay so they can be listed in-game,
     * and the reporter's and offender's names as the replay knows them, to show and focus them in-game.
     */
    private record ReplayTimeline(String reportId, String gameId, List<ReplayPausePointService.TimelineEvent> events,
                                  String reporterReplayName, String offenderReplayName) {
    }

    /** User id to the name the player had in this game, from the replay's army options. */
    static Map<String, String> replayNamesByOwnerId(Map<Integer, Map<String, Object>> armies) {
        Map<String, String> names = new HashMap<>();
        if (armies == null) {
            return names;
        }
        for (Map<String, Object> army : armies.values()) {
            Object ownerId = army.get("OwnerID");
            if (ownerId != null && army.get("PlayerName") instanceof String name && !name.isBlank()) {
                String id = ownerId instanceof Number number ? String.valueOf(number.longValue()) : ownerId.toString().trim();
                names.put(id, name);
            }
        }
        return names;
    }

    /** The name {@code player} had in the replay, or {@code currentName} when the replay does not list them. */
    static String replayNameOf(PlayerFX player, Map<String, String> replayNamesByUserId, String currentName) {
        if (player == null || player.getId() == null) {
            return currentName;
        }
        return replayNamesByUserId.getOrDefault(player.getId(), currentName);
    }

    private static final String NOT_IN_TEAMS = "does not exist in any of the team names.";
    private static final String RENAMED_SINCE_GAME = "[i] Renamed since this game:";
    private static final long PREVIOUS_NAMES_TIMEOUT_SECONDS = 5;

    /** Loaded again when the login differs, because a rename adds a previous name. */
    private record PreviousNames(String login, List<String> names) {
    }

    private final Map<String, PreviousNames> previousNamesByUserId = new java.util.concurrent.ConcurrentHashMap<>();

    /** Tells which name the account had in the replay, when it was another one than now. */
    static Optional<String> renamedInfo(String role, PlayerFX player, Map<String, String> replayNamesByUserId) {
        String login = String.valueOf(player.getLogin());
        String replayName = replayNameOf(player, replayNamesByUserId, login);
        return replayName.equalsIgnoreCase(login) ? Optional.empty()
                : Optional.of(String.format("%s %s '%s' played as '%s' (same account id).",
                        RENAMED_SINCE_GAME, role, login, replayName));
    }

    /**
     * What to know about the reporter's name in this game; empty when they played under their current name.
     * The account id decides. Only without a player of that id are names compared, and then never with
     * a name that belongs to another known account, since a given up name can be taken by someone else.
     *
     * @param previousNames asked only when needed; empty when the names could not be loaded
     */
    static Optional<String> reporterNameInfo(PlayerFX reporter, Map<String, String> replayNamesByUserId,
                                             Set<String> teamNames, Set<String> chatNames,
                                             java.util.function.Supplier<Optional<List<String>>> previousNames) {
        String login = String.valueOf(reporter.getLogin());
        if (reporter.getId() != null && replayNamesByUserId.containsKey(reporter.getId())) {
            return renamedInfo("Reporter", reporter, replayNamesByUserId);
        }
        if (teamNames.contains(login)) {
            return Optional.empty();
        }

        String warning = String.format("[!] Reporter '%s' %s ", login, NOT_IN_TEAMS);
        if (chatNames.contains(login)) {
            return Optional.of(warning + "The name wrote in chat, probably as an observer.");
        }
        Optional<List<String>> loadedNames = previousNames.get();
        if (loadedNames.isEmpty()) {
            return Optional.of(warning + "Previous names could not be checked.");
        }
        List<String> names = loadedNames.get().stream().filter(name -> !name.equalsIgnoreCase(login)).toList();
        if (names.isEmpty()) {
            return Optional.of(warning + "No previous names on record.");
        }

        Set<String> unidentifiedNames = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        unidentifiedNames.addAll(teamNames);
        unidentifiedNames.addAll(chatNames);
        replayNamesByUserId.values().forEach(unidentifiedNames::remove);
        return Optional.of(warning + names.stream()
                .filter(unidentifiedNames::contains)
                .findFirst()
                .map(name -> "Their previous name '" + name + "' is in this game"
                        + (teamNames.stream().anyMatch(name::equalsIgnoreCase) ? "." : "'s chat, probably as an observer."))
                .orElseGet(() -> "Previous names: " + String.join(", ", names)
                        + " - none used by this account in this game."));
    }

    /** Empty when loading fails or takes too long: the chat log must not wait for the API request budget. */
    private Optional<List<String>> previousNamesOf(PlayerFX player) {
        String userId = player.getId();
        if (userId == null) {
            return Optional.empty();
        }
        String login = String.valueOf(player.getLogin());
        PreviousNames cached = previousNamesByUserId.get(userId);
        if (cached != null && cached.login().equals(login)) {
            return Optional.of(cached.names());
        }
        try {
            return Optional.of(CompletableFuture.supplyAsync(() -> {
                List<String> names = userService.findPreviousNames(userId);
                previousNamesByUserId.put(userId, new PreviousNames(login, names));
                return names;
            }, BACKGROUND_EXECUTOR).get(PREVIOUS_NAMES_TIMEOUT_SECONDS, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            log.warn("Could not load previous names of player {}", userId, e);
            return Optional.empty();
        }
    }

    /** Adds the old name to the player's button when they played this game under another name. */
    private void showReplayNameHint(Button button, String role, PlayerFX player, String currentName, String replayName) {
        if (player == null || replayName == null || replayName.isBlank() || replayName.equalsIgnoreCase(currentName)) {
            return;
        }
        button.setText(formatPlayerRoleButtonText(role, player.getRepresentation()) + "\nin replay: " + replayName);
        button.setTooltip(new Tooltip("Renamed since this game: the replay, chat log and events show \""
                + replayName + "\", now \"" + currentName + "\"."));
    }

    private static ReplayPausePointService.Role timelineRole(String source, String reporterName, String offenderName) {
        if (source == null || "System".equals(source)) {
            return ReplayPausePointService.Role.SYSTEM;
        }
        if (offenderName != null && source.equalsIgnoreCase(offenderName)) {
            return ReplayPausePointService.Role.OFFENDER;
        }
        if (reporterName != null && source.equalsIgnoreCase(reporterName)) {
            return ReplayPausePointService.Role.REPORTER;
        }
        return ReplayPausePointService.Role.OTHER;
    }

    private String formatChatMessageTime(long timeMillis) {
        if (timeMillis >= 0) {
            return DurationFormatUtils.formatDuration(timeMillis, "HH:mm:ss");
        } else {
            return "N/A"; // replay data contains negative timestamps for whatever reason
        }
    }

    private String formatChatHeader(ModerationReportFX report, GameFX game) {
        return formatChatHeader(List.of(report), game);
    }

    /** The chat-log header; several reports about one game are listed as "Report IDs 1, 2". */
    private String formatChatHeader(List<ModerationReportFX> reports, GameFX game) {
        String reportIds = reports.stream().map(ModerationReportFX::getId).collect(Collectors.joining(", "));
        String validity = game.getValidity() != null ? game.getValidity().name() : "UNKNOWN";
        OffsetDateTime playedAt = game.getStartTime() != null ? game.getStartTime() : game.getEndTime();
        return format("CHAT LOG -- {0} {1} -- Replay ID {2} -- Title \"{3}\" -- Rank Status: {4} -- Played: {5}\n\n",
                reports.size() > 1 ? "Report IDs" : "Report ID", reportIds, game.getId(), game.getName(), validity, formatGameAge(playedAt, OffsetDateTime.now()));
    }

    private Path createTempFile(GameFX game) {
        try {
            return replayStorageService.createTemporaryReplayFile("analysis-" + game.getId() + "-");
        } catch (IOException e) {
            log.error("An error occurred while creating a temporary file.", e);
            return null;
        }
    }

    private HttpResponse<Path> downloadReplay(GameFX game, Path tempFilePath) {
        try {
            FafApiCommunicationService.checkRateLimit();

            String replayUrl = game.getReplayUrl(replayDownLoadFormat);
            log.debug("Downloading replay from {} to {}", replayUrl, tempFilePath);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(replayUrl))
                    .build();

            return httpClient.send(request, HttpResponse.BodyHandlers.ofFile(tempFilePath));
        } catch (Exception e) {
            log.error("An error occurred while downloading the replay.", e);
            return null;
        }
    }

    private void updateUIUnavailable(String reportId, String gameId, String header, String message) {
        Platform.runLater(() -> {
            if (!isSelectedReportGame(reportId, gameId)) {
                return;
            }
            startReplayButton.setText("Replay n/a");
            copyChatLogButton.setText("Chat Log n/a");
            copyChatLogButton.setId("");
            copyChatLogButtonOffenderOnly.setText("Chat Offender n/a");
            copyChatLogButtonOffenderOnly.setId("");
            copyModeratorEventsButton.setText("Moderator Events n/a");
            copyModeratorEventsButton.setId("");
            resetCopyAllForAi();
            chatLogTextFlow.getChildren().clear();
            Text headerText = new Text(header);
            Text messageText = new Text(message);
            chatLogTextFlow.getChildren().addAll(headerText, messageText);
        });
    }

    @Setter
    @Getter
    private static Map<Integer, PlayerInfo> playerInfoMap;

    private void processAndDisplayReplay(String reportId, String gameId, String header, Path tempFilePath,
                                         String promptAI, GameFX game, ModerationReportFX report) {
        try {
            try (ReplayStorageService.PreparedReplay preparedReplay = replayStorageService.prepareReplayForParsing(tempFilePath)) {
                ReplayDataParser replayDataParser = new ReplayDataParser(preparedReplay.path(), objectMapper);
                String chatLog = generateChatLog(replayDataParser);

                StringBuilder chatLogFiltered = new StringBuilder();
                StringBuilder chatLogFilteredOffenderOnly = new StringBuilder();
                String reportedUser = report.getReportedUsers().stream()
                        .findFirst()
                        .map(PlayerFX::getRepresentation)
                        .map(ModerationReportController::extractName)
                        .orElse("");
                String reporterName = report.getReporter() == null
                        ? ""
                        : extractName(report.getReporter().getRepresentation());

                chatLogFiltered.append(header);

                String metadataInfo = generateMetadataInfo(replayDataParser, report);
                chatLogFiltered.append(metadataInfo);

                String filteredChatLog = filterAndAppendChatLog(chatLog);
                chatLogFiltered.append(filteredChatLog);

                Map<Integer, PlayerInfo> playerInfoMap = playerInfoMapOf(replayDataParser);

                // Players may have renamed since the game: the replay only knows the name they played under,
                // so match them by user id and use that name for everything read from the replay.
                Map<String, String> replayNamesByUserId = replayNamesByOwnerId(replayDataParser.getArmies());
                PlayerFX offender = report.getReportedUsers().stream().findFirst().orElse(null);
                String replayOffenderName = replayNameOf(offender, replayNamesByUserId, reportedUser);
                String replayReporterName = replayNameOf(report.getReporter(), replayNamesByUserId, reporterName);

                List<ModeratorEvent> moderatorEvents = replayDataParser.getModeratorEvents();
                Map<java.time.Duration, List<ModeratorEvent>> textMarkerEvents = textMarkerEventsByTime(moderatorEvents);
                // chat joins the in-game event list, so the player filter there shows what a player said too
                List<ReplayPausePointService.TimelineEvent> chatEvents = replayDataParser.getChatMessages().stream()
                        .filter(message -> !isDuplicateTextMarkerChatMessage(message, textMarkerEvents))
                        .filter(message -> message.getTime() != null && message.getTime().toMillis() >= 0)
                        .map(message -> new ReplayPausePointService.TimelineEvent(
                                (int) (message.getTime().toMillis() / 1000), message.getSender(),
                                "to " + message.getReceiver() + ": " + message.getMessage(),
                                timelineRole(message.getSender(), replayReporterName, replayOffenderName),
                                ReplayPausePointService.Kind.CHAT))
                        .toList();
                showModeratorEvent(reportId, gameId, moderatorEvents, playerInfoMap, replayReporterName, replayOffenderName,
                        chatEvents);

                List<PaintingBrushStroke> paintingStrokes = extractPaintingStrokes(replayDataParser);
                ReplayTimelineData replayTimelineData = extractReplayTimeline(replayDataParser);
                List<ReplayDetailEntry> replayDetailEntries = extractReplayDetailEntries(replayDataParser);
                String chatLogWithoutPrompt = chatLogFiltered.toString();
                chatLogFiltered.append("\n").append(promptAI);

                for (String line : filteredChatLog.split("\n")) {
                    if (line.contains(replayOffenderName)) {
                        chatLogFilteredOffenderOnly.append(line).append("\n");
                    }
                }

                chatLogFilteredOffenderOnly.append("\n\n").append(promptAI);

                Platform.runLater(() -> {
                    if (!isSelectedReportGame(reportId, gameId)) {
                        return;
                    }
                    copyChatLogButton.setId(chatLogFiltered.toString());
                    copyChatLogButton.setText("Copy Chat Log");
                    claimCopyAllForAi(reportId);
                    aiChatLog = chatLogWithoutPrompt;
                    refreshCopyAllForAiState();
                    refreshOpenLogsInNotepadPlusPlusVisibility();

                    copyChatLogButtonOffenderOnly.setText("Copy Chat Offender");
                    copyChatLogButtonOffenderOnly.setId(chatLogFilteredOffenderOnly.toString());

                    updateChatLogToColorTextFlow(chatLogTextFlow, String.valueOf(chatLogFiltered),
                            replayReporterName, replayOffenderName);
                    showReplayNameHint(copyReporterIdButton, "Reporter", report.getReporter(), reporterName, replayReporterName);
                    showReplayNameHint(copyReportedUserIdButton, "Offender", offender, reportedUser, replayOffenderName);
                });

                // Preview generation can take minutes; release the chat-log queue while it runs.
                CompletableFuture.supplyAsync(() -> loadMapPreview(game, replayDataParser), BACKGROUND_EXECUTOR)
                        .thenAccept(mapPreview -> Platform.runLater(() -> {
                    if (!isSelectedReportGame(reportId, gameId)) {
                        return;
                    }
                    currentPaintingStrokes = paintingStrokes;
                    currentReplayMapMarkers = replayTimelineData.mapMarkers();
                    currentReplayTimeline = replayTimelineData.timelineEntries();
                    renderReplayDetailEntries(replayDetailEntries);
                    stopReplayPlayback();
                    currentReplayPlayerColors = extractReplayPlayerColors(replayDataParser);
                    currentReplayMapColors = replayMapColors(currentReplayPlayerColors, currentPaintingStrokes,
                            currentReplayMapMarkers);
                    currentReplayPlayerFactions = extractReplayPlayerFactions(replayDataParser, replayTimelineData);
                    replayMapPreview = mapPreview.image();
                    replayMapWidth = mapPreview.width();
                    replayMapHeight = mapPreview.height();
                    renderReplayPlayerLegend(extractReplayPlayers(replayDataParser, replayTimelineData.mapMarkers(),
                            currentReplayPlayerColors));
                    if (replayMapWidth > 0 && replayMapHeight > 0) {
                        paintingMinX = 0;
                        paintingMaxX = replayMapWidth;
                        paintingMinZ = 0;
                        paintingMaxZ = replayMapHeight;
                    } else {
                        paintingMinX = Float.MAX_VALUE; paintingMaxX = -Float.MAX_VALUE;
                        paintingMinZ = Float.MAX_VALUE; paintingMaxZ = -Float.MAX_VALUE;
                        for (PaintingBrushStroke s : paintingStrokes) {
                            for (float[] pt : s.points()) {
                                if (pt[0] < paintingMinX) paintingMinX = pt[0];
                                if (pt[0] > paintingMaxX) paintingMaxX = pt[0];
                                if (pt[1] < paintingMinZ) paintingMinZ = pt[1];
                                if (pt[1] > paintingMaxZ) paintingMaxZ = pt[1];
                            }
                        }
                        for (ReplayMapMarker marker : currentReplayMapMarkers) {
                            paintingMinX = Math.min(paintingMinX, marker.x());
                            paintingMaxX = Math.max(paintingMaxX, marker.x());
                            paintingMinZ = Math.min(paintingMinZ, marker.z());
                            paintingMaxZ = Math.max(paintingMaxZ, marker.z());
                        }
                    }
                    long maxSec = Math.max(
                            currentReplayTimeline.stream().mapToLong(entry -> entry.time().getSeconds()).max().orElse(0),
                            Math.max(
                                    paintingStrokes.stream().mapToLong(stroke -> stroke.time().getSeconds()).max().orElse(0),
                                    currentReplayMapMarkers.stream().mapToLong(marker -> marker.time().getSeconds()).max().orElse(0)
                            )
                    );
                    paintingTimeSlider.setMin(0);
                    paintingTimeSlider.setMax(Math.max(maxSec, 1));
                    paintingTimeSlider.setValue(0);
                    renderReplayMap(visiblePaintingStrokes(java.time.Duration.ZERO), java.time.Duration.ZERO);
                    renderPaintingOverview(java.time.Duration.ZERO);
                    renderReplayTimeline();
                })).exceptionally(error -> {
                    log.warn("Could not load map preview for replay {}", gameId, error);
                    return null;
                });
            }
        } catch (Exception e) {
            log.error("An error occurred while parsing replay data.", e);
        }
    }

    static String extractName(String fullNameWithId) {
        if (fullNameWithId == null) {
            return "";
        }

        String name = fullNameWithId.trim();
        int rolePrefixEnd = name.lastIndexOf('\n');
        if (rolePrefixEnd >= 0) {
            name = name.substring(rolePrefixEnd + 1).trim();
        }

        if (name.contains("[")) {
            return name.split("\\[")[0].trim();
        }
        return name;
    }

    private void addColoredTextForPointOfInterest(String line, TextFlow textFlow) {
        textFlow.getChildren().add(styledText(line, Color.ORANGE));
    }

    List<String> keywordsPointOfInterestReplay = List.of(
            "Desynced Replay at Game Time:",
            NOT_IN_TEAMS,
            RENAMED_SINCE_GAME,
            "Non-Default Common Army:",
            "Cheats Enabled:"
    );

    // Matches: #N [mm:ss] or [HH:mm:ss] sender → receiver: message
    private static final Pattern CHAT_LINE_PATTERN =
            Pattern.compile("^(#\\d+) (\\[[^\\]]+\\]) (.+?) → (.+?): (.*)$");
    private static final Pattern MODERATOR_EVENT_LINE_PATTERN =
            Pattern.compile("^(\\S+) from (.+?)\\s*:\\s*(.*)$");

    public void updateChatLogToColorTextFlow(TextFlow textFlow, String filteredLog, String reporterName, String offenderName) {
        if (textFlow == null) {
            log.debug("TextFlow is not initialized in updateChatLogToColorTextFlow");
            return;
        }

        textFlow.getChildren().clear();
        String[] lines = filteredLog.split("\n");

        // First pass: compute column widths from chat lines
        int maxLineNumLen  = 2;
        int maxSenderLen   = 1;
        int maxReceiverLen = 1;
        for (String line : lines) {
            Matcher m = CHAT_LINE_PATTERN.matcher(line);
            if (m.matches()) {
                maxLineNumLen  = Math.max(maxLineNumLen,  m.group(1).length());
                maxSenderLen   = Math.max(maxSenderLen,   m.group(3).length());
                maxReceiverLen = Math.max(maxReceiverLen, m.group(4).length());
            }
        }
        final int lineNumW   = maxLineNumLen;
        final int senderW    = maxSenderLen;
        final int receiverW  = maxReceiverLen;

        // Second pass: render
        for (String line : lines) {
            if (line == null || line.trim().isEmpty()) {
                textFlow.getChildren().add(newline());
                continue;
            }
            if (line.contains("boundsType=LOGICAL")) {
                continue;
            }

            boolean isPoi = false;
            for (String keyword : keywordsPointOfInterestReplay) {
                if (line.contains(keyword)) {
                    addColoredTextForPointOfInterest(line, textFlow);
                    textFlow.getChildren().add(newline());
                    isPoi = true;
                    break;
                }
            }
            if (isPoi) continue;

            Matcher m = CHAT_LINE_PATTERN.matcher(line);
            if (m.matches()) {
                String rawSender   = m.group(3);
                String rawReceiver = m.group(4);

                String lineNumPad  = String.format("%-" + lineNumW  + "s", m.group(1));
                String senderPad   = String.format("%-" + senderW   + "s", rawSender);
                String receiverPad = String.format("%-" + receiverW + "s", rawReceiver);

                Color senderColor;
                Color messageColor;
                if (!offenderName.isEmpty() && rawSender.equals(offenderName)) {
                    senderColor = Color.LIGHTCORAL;
                    messageColor = Color.LIGHTCORAL;
                } else if (!reporterName.isEmpty() && rawSender.equals(reporterName)) {
                    senderColor = Color.LIGHTBLUE;
                    messageColor = Color.LIGHTBLUE;
                } else {
                    senderColor = Color.LIGHTYELLOW;
                    messageColor = Color.WHITE;
                }

                List<Text> lineNodes = List.of(
                        styledText(lineNumPad + " ", Color.DIMGRAY),
                        styledText(m.group(2) + "  ", Color.GRAY),
                        styledText(senderPad + "  ", senderColor),
                        styledText(receiverPad + "  ", Color.DIMGRAY),
                        styledText(m.group(5), messageColor));
                linkToReplay(lineNodes, m.group(2).replace("[", "").replace("]", "").strip(), rawSender.strip());
                textFlow.getChildren().addAll(lineNodes);
                textFlow.getChildren().add(newline());
            } else {
                appendHighlightedLine(textFlow, line, offenderName, reporterName);
                textFlow.getChildren().add(newline());
            }
        }
    }

    /**
     * Makes a chat or moderator-event line start the replay at its time, from the view of the player who caused
     * it: double-click, or right-click for the menu. The pause lands "Pause earlier by (s)" before the line.
     */
    private void linkToReplay(List<Text> lineNodes, String time, String player) {
        if (player == null || player.isBlank() || IncidentTimecodeParser.parse(time).isEmpty()) {
            return; // "N/A" or a line at 0:00 has no moment to jump to
        }
        String label = "Start Replay at " + time + " from " + player + "'s view";
        for (Text node : lineNodes) {
            node.setCursor(javafx.scene.Cursor.HAND);
            node.setOnMouseClicked(event -> {
                if (event.getButton() == javafx.scene.input.MouseButton.PRIMARY && event.getClickCount() == 2) {
                    startReplayAt(time, player);
                }
            });
            node.setOnContextMenuRequested(event -> {
                javafx.scene.control.MenuItem start = new javafx.scene.control.MenuItem(label);
                start.setOnAction(action -> startReplayAt(time, player));
                new javafx.scene.control.ContextMenu(start).show(node, event.getScreenX(), event.getScreenY());
                event.consume();
            });
        }
    }

    /** Starts the shown replay paused shortly before {@code time}, watching from {@code player}'s army. */
    private void startReplayAt(String time, String player) {
        ReplayTimeline timeline = replayTimeline;
        String gameId = timeline != null ? timeline.gameId() : startReplayButton.getId();
        if (gameId == null || gameId.isBlank()) {
            return;
        }
        if (!offerModInstallOnce()) {
            return; // cancelled: the replay is not started
        }
        boolean timelineMatches = timeline != null && Objects.equals(timeline.gameId(), gameId);
        replayLauncher.downloadAndOpen(gameId, time,
                timelineMatches ? timeline.events() : List.of(), player,
                timelineMatches ? timeline.reporterReplayName() : null,
                timelineMatches ? timeline.offenderReplayName() : null,
                true);
    }

    private void appendHighlightedLine(TextFlow textFlow, String line, String offenderName, String reporterName) {
        record Span(int start, int end, Color color) {}
        List<Span> spans = new ArrayList<>();

        for (String name : new String[]{offenderName, reporterName}) {
            if (name == null || name.isEmpty()) continue;
            Color color = name.equals(offenderName) ? Color.LIGHTCORAL : Color.LIGHTBLUE;
            int idx = 0;
            while ((idx = line.indexOf(name, idx)) != -1) {
                spans.add(new Span(idx, idx + name.length(), color));
                idx += name.length();
            }
        }

        if (spans.isEmpty()) {
            textFlow.getChildren().add(styledText(line, Color.WHITE));
            return;
        }

        spans.sort(Comparator.comparingInt(Span::start));

        int pos = 0;
        for (Span span : spans) {
            if (span.start() < pos) continue; // skip overlaps
            if (span.start() > pos) {
                textFlow.getChildren().add(styledText(line.substring(pos, span.start()), Color.WHITE));
            }
            textFlow.getChildren().add(styledText(line.substring(span.start(), span.end()), span.color()));
            pos = span.end();
        }
        if (pos < line.length()) {
            textFlow.getChildren().add(styledText(line.substring(pos), Color.WHITE));
        }
    }

    private static Text styledPlainText(String content, Color color) {
        Text t = new Text(content);
        t.setFill(color);
        return t;
    }

    private static Text styledText(String content, Color color) {
        Text t = new Text(content);
        t.setFill(color);
        t.setFont(monospaceFont());
        return t;
    }

    private static Text newline() {
        Text t = new Text("\n");
        t.setFont(monospaceFont());
        return t;
    }

    private static Font monospaceFont() {
        return Font.font("Courier New", 12);
    }

    private void deleteTempFile(Path tempFilePath) {
        if (tempFilePath != null) {
            try {
                Files.delete(tempFilePath);
            } catch (IOException e) {
                log.error("An error occurred while deleting the temporary file.", e);
            }
        }
    }

    public void updateModeratorEventToColorTextFlow(TextFlow textFlow, String moderatorEvents, String reporterName, String offenderName) {
        if (textFlow == null) {
            return;
        }

        textFlow.getChildren().clear();
        String[] events = moderatorEvents.split("\n");

        int visibleEventCount = (int) Arrays.stream(events)
                .filter(event -> event != null && !event.trim().isEmpty())
                .count();
        int rowNumberW = Math.max(2, ("#" + visibleEventCount).length());
        int maxTimeLen = 10;
        int maxNameLen = 1;
        for (String event : events) {
            Matcher matcher = MODERATOR_EVENT_LINE_PATTERN.matcher(event);
            if (matcher.matches()) {
                maxTimeLen = Math.max(maxTimeLen, bracketedTime(matcher.group(1)).length());
                maxNameLen = Math.max(maxNameLen, matcher.group(2).trim().length());
            }
        }
        final int rowW = rowNumberW;
        final int timeW = maxTimeLen;
        final int nameW = maxNameLen;

        int rowNumber = 1;
        for (String event : events) {
            if (event == null || event.trim().isEmpty()) {
                textFlow.getChildren().add(newline());
                continue;
            }

            String rowNumberPad = String.format("%-" + rowW + "s", "#" + rowNumber++);

            Matcher matcher = MODERATOR_EVENT_LINE_PATTERN.matcher(event);
            if (matcher.matches()) {
                String timestamp = String.format("%-" + timeW + "s", bracketedTime(matcher.group(1)));
                String name = matcher.group(2).trim();
                String paddedName = String.format("%-" + nameW + "s", name);
                String eventMessage = matcher.group(3).trim();

                Color nameColor;
                if (name.equalsIgnoreCase(reporterName)) {
                    nameColor = Color.LIGHTBLUE;
                } else if (name.equalsIgnoreCase(offenderName)) {
                    nameColor = Color.LIGHTCORAL;
                } else {
                    nameColor = Color.LIGHTYELLOW;
                }

                List<Text> lineNodes = List.of(
                        styledText(rowNumberPad + " ", Color.DIMGRAY),
                        styledText(timestamp + "  ", Color.GRAY),
                        styledText(paddedName + "  ", nameColor),
                        styledText(eventMessage, Color.WHITE));
                linkToReplay(lineNodes, matcher.group(1).strip(), name);
                textFlow.getChildren().addAll(lineNodes);
                textFlow.getChildren().add(newline());
            } else {
                textFlow.getChildren().add(styledText(rowNumberPad + " ", Color.DIMGRAY));
                appendHighlightedLine(textFlow, event, offenderName, reporterName);
                textFlow.getChildren().add(newline());
            }
        }
    }

    private static String bracketedTime(String timestamp) {
        return "[" + timestamp + "]";
    }

    // -------------------------------------------------------------------------
    // Painting brush stroke visualization
    // -------------------------------------------------------------------------

    private record PaintingBrushStroke(
            java.time.Duration time, String playerName, String adapterIdentifier, int shareId, List<float[]> points) {}

    private enum ReplayMapMarkerType { START_POSITION, ATTACK_ORDER, PING }

    private record ReplayMapMarker(java.time.Duration time, ReplayMapMarkerType type, String playerName, float x, float z,
                                   String label) {}

    private record ReplayTimelineEntry(java.time.Duration time, String category, String playerName, String details,
                                       ReplayMapMarker mapMarker) {}

    private record ReplayPlayerEntry(String name, boolean startRecorded, Color color, String team) {}

    private record ReplayTimelineData(List<ReplayMapMarker> mapMarkers, List<ReplayTimelineEntry> timelineEntries) {}

    private record ReplayDetailEntry(java.time.Duration time, String category, String playerName, String details) {}

    private enum ReplayFaction {
        UEF("U", Color.rgb(41, 121, 255)),
        AEON("A", Color.rgb(118, 214, 72)),
        CYBRAN("C", Color.rgb(230, 57, 53)),
        SERAPHIM("S", Color.rgb(255, 196, 0)),
        NOMADS("N", Color.rgb(255, 140, 40)),
        UNKNOWN("?", Color.LIGHTGRAY);

        private final String glyph;
        private final Color color;

        ReplayFaction(String glyph, Color color) {
            this.glyph = glyph;
            this.color = color;
        }

        /** Lobby faction index as stored in the replay's army options (1 = UEF ... 5 = Nomads). */
        static ReplayFaction fromLobbyIndex(Object value) {
            if (!(value instanceof Number number)) {
                return UNKNOWN;
            }
            return switch (number.intValue()) {
                case 1 -> UEF;
                case 2 -> AEON;
                case 3 -> CYBRAN;
                case 4 -> SERAPHIM;
                case 5 -> NOMADS;
                default -> UNKNOWN;
            };
        }

        /** Commander blueprints: uel/ual/url/xsl/xnl0001. */
        static ReplayFaction fromBlueprint(String blueprintId) {
            String id = blueprintId == null ? "" : blueprintId.toLowerCase(Locale.ROOT);
            int slash = id.lastIndexOf('/');
            id = slash >= 0 ? id.substring(slash + 1) : id;
            if (id.startsWith("ue")) return UEF;
            if (id.startsWith("ua")) return AEON;
            if (id.startsWith("ur")) return CYBRAN;
            if (id.startsWith("xs")) return SERAPHIM;
            if (id.startsWith("xn")) return NOMADS;
            return UNKNOWN;
        }
    }

    private record ReplayMapPreview(Image image, float width, float height) {
        private static ReplayMapPreview unavailable() {
            return new ReplayMapPreview(null, 0, 0);
        }
    }

    public static String formatGameAge(OffsetDateTime playedAt, OffsetDateTime now) {
        if (playedAt == null) {
            return "time unavailable";
        }

        long minutes = Math.max(0, java.time.Duration.between(playedAt, now).toMinutes());
        if (minutes < 1) {
            return "just now";
        }
        if (minutes < 60) {
            return minutes + "m ago";
        }
        long hours = minutes / 60;
        if (hours < 24) {
            return hours + "h ago";
        }
        long days = hours / 24;
        if (days < 14) {
            return days + "d ago";
        }
        if (days < 60) {
            return days / 7 + "w ago";
        }
        if (days < 730) {
            return days / 30 + "mo ago";
        }
        return days / 365 + "y ago";
    }

    private record MapDimensions(float width, float height) {}

    private static final Color[] PAINTING_PLAYER_COLORS = {
        Color.CORNFLOWERBLUE, Color.TOMATO,       Color.LIMEGREEN,    Color.GOLD,
        Color.ORANGE,         Color.MEDIUMPURPLE,  Color.CYAN,         Color.HOTPINK,
        Color.WHITE,          Color.SPRINGGREEN,   Color.DEEPSKYBLUE,  Color.CRIMSON,
        Color.ORCHID,         Color.TURQUOISE,     Color.YELLOWGREEN,  Color.KHAKI
    };

    private List<PaintingBrushStroke> extractPaintingStrokes(ReplayDataParser parser) {
        int tick = 0;
        int commandSource = -1;
        List<PaintingBrushStroke> strokes = new ArrayList<>();
        Map<Integer, Map<String, Object>> armies = parser.getArmies();

        for (Event event : parser.getEvents()) {
            switch (event) {
                case Event.Advance(int n) -> tick += n;
                case Event.SetCommandSource(int p) -> commandSource = p;
                case Event.LuaSimCallback(String func, LuaData.Table params, Event.CommandUnits cu)
                        when func.equals("SharePaintingBrushStroke") -> {

                    LuaData.Table shareable = params.getTable("ShareablePainting");
                    if (shareable == null) break;

                    String adapterId = shareable.getString("PaintingAdapterIdentifier");
                    LuaData.Table samples = shareable.getTable("Samples");
                    Integer shareId = shareable.getInteger("ShareId");
                    String peerName = shareable.getString("PeerName");

                    // Samples are interleaved triplets: x1,y1,z1, x2,y2,z2, ...
                    List<float[]> points = new ArrayList<>();
                    if (samples != null) {
                        int count = samples.value().size();
                        for (int i = 1; i + 2 <= count; i += 3) {
                            Float x = floatByLuaIndex(samples, i);
                            Float z = floatByLuaIndex(samples, i + 2);
                            if (x != null && z != null) points.add(new float[]{x, z});
                        }
                    }

                    String playerName = "Unknown";
                    if (peerName != null && !peerName.isEmpty()) {
                        playerName = peerName;
                    } else {
                        Map<String, Object> army = armies.get(commandSource);
                        if (army != null && army.get("PlayerName") instanceof String s) playerName = s;
                    }

                    strokes.add(new PaintingBrushStroke(
                            java.time.Duration.ofSeconds(tick / 10L),
                            playerName,
                            adapterId != null ? adapterId : "default",
                            shareId != null ? shareId : 0,
                            points
                    ));
                }
                default -> {}
            }
        }
        return strokes;
    }

    private ReplayTimelineData extractReplayTimeline(ReplayDataParser parser) {
        int tick = 0;
        int commandSource = -1;
        Map<Integer, Map<String, Object>> armies = parser.getArmies();
        Set<Integer> commanderStartRecorded = new HashSet<>();
        // source index -> {sumX, sumZ, count} of early build orders, used to estimate spawns
        Map<Integer, float[]> earlyBuildOrders = new LinkedHashMap<>();
        List<ReplayMapMarker> mapMarkers = new ArrayList<>();
        List<ReplayTimelineEntry> timelineEntries = new ArrayList<>();

        for (Event event : parser.getEvents()) {
            if (event instanceof Event.Advance advance) {
                tick += advance.ticksToAdvance();
                continue;
            }
            if (event instanceof Event.SetCommandSource source) {
                commandSource = source.playerIndex();
                continue;
            }

            java.time.Duration time = java.time.Duration.ofSeconds(tick / 10L);
            String playerName = playerNameForArmy(armies, commandSource);
            recordEarlyBuildOrder(earlyBuildOrders, event, tick, commandSource);
            if (event instanceof Event.CommandSourceTerminated) {
                timelineEntries.add(new ReplayTimelineEntry(time, "Player left", playerName, "Command source terminated", null));
            } else if (event instanceof Event.CreateUnit createdUnit
                    && createdUnit.playerIndex() >= 0
                    && time.compareTo(java.time.Duration.ofMinutes(1)) <= 0
                    && commanderStartRecorded.add(createdUnit.playerIndex())) {
                String commanderPlayer = playerNameForArmy(armies, createdUnit.playerIndex());
                mapMarkers.add(new ReplayMapMarker(time, ReplayMapMarkerType.START_POSITION, commanderPlayer,
                        createdUnit.px(), createdUnit.pz(), "Start position — " + commanderPlayer));
                timelineEntries.add(new ReplayTimelineEntry(time, "Start position", commanderPlayer,
                        "Initial unit created: " + createdUnit.blueprintId(), mapMarkers.getLast()));
            } else if (event instanceof Event.IssueCommand issueCommand
                    && isAttackCommand(issueCommand.commandData().commandType())
                    && issueCommand.commandData().commandTarget() instanceof Event.CommandTarget.Position target) {
                mapMarkers.add(new ReplayMapMarker(time, ReplayMapMarkerType.ATTACK_ORDER, playerName,
                        target.px(), target.pz(), "Attack order — " + playerName));
                timelineEntries.add(new ReplayTimelineEntry(time, "Attack order", playerName,
                        "Attack target marked on map", mapMarkers.getLast()));
            } else if (event instanceof Event.LuaSimCallback callback
                    && "SpawnPing".equals(callback.func())
                    && callback.parametersLua() instanceof LuaData.Table parameters) {
                ReplayMapMarker pingMarker = extractPingMarker(time, playerName, parameters);
                if (pingMarker != null) {
                    mapMarkers.add(pingMarker);
                    timelineEntries.add(new ReplayTimelineEntry(time,
                            parameters.getBool("Marker") == Boolean.TRUE ? "Text marker" : "Ping",
                            playerName, pingMarker.label(), pingMarker));
                }
            }
        }

        for (ModeratorEvent event : parser.getModeratorEvents()) {
            if (isMapPingEvent(event.message())) {
                continue;
            }
            String category = event.message().contains("Created a ping of type 'Attack'") ? "Attack ping"
                    : event.message().contains("Created a marker with the text") ? "Text marker"
                    : "Moderator event";
            timelineEntries.add(new ReplayTimelineEntry(event.time(), category,
                    event.playerNameFromCommandSource() == null ? "Unknown" : event.playerNameFromCommandSource(),
                    event.message(), null));
        }
        Map<java.time.Duration, List<ModeratorEvent>> textMarkerEvents = textMarkerEventsByTime(parser.getModeratorEvents());
        for (ChatMessage message : parser.getChatMessages()) {
            if (isDuplicateTextMarkerChatMessage(message, textMarkerEvents)) {
                continue;
            }
            if (!localPreferences.getTabReports().isShowNotifyChatMessages()
                    && isNotifyChatMessage(message.getMessage())) {
                continue;
            }
            timelineEntries.add(new ReplayTimelineEntry(message.getTime(), "Chat", message.getSender(), message.getMessage(), null));
        }

        timelineEntries.sort(Comparator.comparing(ReplayTimelineEntry::time));
        earlyBuildOrders.forEach((source, sum) -> {
            if (commanderStartRecorded.contains(source)) {
                return;
            }
            String player = playerNameForArmy(armies, source);
            mapMarkers.add(new ReplayMapMarker(java.time.Duration.ZERO, ReplayMapMarkerType.START_POSITION, player,
                    sum[0] / sum[2], sum[1] / sum[2], "Estimated start position — " + player));
        });
        return new ReplayTimelineData(mapMarkers, timelineEntries);
    }

    private List<ReplayDetailEntry> extractReplayDetailEntries(ReplayDataParser parser) {
        final int maximumEntries = 25_000;
        int tick = 0;
        int commandSource = -1;
        List<ReplayDetailEntry> entries = new ArrayList<>();
        Map<Integer, Map<String, Object>> armies = parser.getArmies();
        for (Event event : parser.getEvents()) {
            if (event instanceof Event.Advance advance) {
                tick += advance.ticksToAdvance();
                continue;
            }
            if (event instanceof Event.SetCommandSource source) {
                commandSource = source.playerIndex();
                continue;
            }
            if (entries.size() >= maximumEntries) {
                break;
            }
            java.time.Duration time = java.time.Duration.ofSeconds(tick / 10L);
            String playerName = playerNameForArmy(armies, commandSource);
            if (event instanceof Event.IssueCommand command) {
                entries.add(new ReplayDetailEntry(time, "Command", playerName,
                        command.commandData().commandType() + " — " + command.commandUnits().count() + " selected; "
                                + describeCommandTarget(command.commandData().commandTarget())));
            } else if (event instanceof Event.IssueFactoryCommand command) {
                entries.add(new ReplayDetailEntry(time, "Factory command", playerName,
                        command.commandData().commandType() + " — " + command.commandUnits().count() + " selected; "
                                + describeCommandTarget(command.commandData().commandTarget())));
            } else if (event instanceof Event.CreateUnit unit) {
                entries.add(new ReplayDetailEntry(time, "Unit created", playerNameForArmy(armies, unit.playerIndex()),
                        shortBlueprintName(unit.blueprintId()) + " at " + formatReplayPosition(unit.px(), unit.pz())));
            } else if (event instanceof Event.DestroyEntity destroyed) {
                entries.add(new ReplayDetailEntry(time, "Entity destroyed", playerName,
                        "Entity " + destroyed.entityId()));
            } else if (event instanceof Event.WarpEntity warped) {
                entries.add(new ReplayDetailEntry(time, "Entity warped", playerName,
                        "Entity " + warped.entityId() + " to " + formatReplayPosition(warped.px(), warped.pz())));
            } else if (event instanceof Event.CommandSourceTerminated) {
                entries.add(new ReplayDetailEntry(time, "Player left", playerName, "Command source terminated"));
            } else if (event instanceof Event.RequestPause) {
                entries.add(new ReplayDetailEntry(time, "Pause", playerName, "Pause requested"));
            } else if (event instanceof Event.RequestResume) {
                entries.add(new ReplayDetailEntry(time, "Resume", playerName, "Resume requested"));
            } else if (event instanceof Event.EndGame) {
                entries.add(new ReplayDetailEntry(time, "Game ended", playerName, "End game event"));
            }
        }
        return entries;
    }

    private static String describeCommandTarget(Event.CommandTarget target) {
        if (target instanceof Event.CommandTarget.Position position) {
            return "target " + formatReplayPosition(position.px(), position.pz());
        }
        if (target instanceof Event.CommandTarget.Entity entity) {
            return "target entity " + entity.unitId();
        }
        return "no explicit target";
    }

    private static String formatReplayPosition(float x, float z) {
        return String.format(Locale.ROOT, "(%.0f, %.0f)", x, z);
    }

    private static String shortBlueprintName(String blueprintId) {
        if (blueprintId == null || blueprintId.isBlank()) {
            return "Unknown blueprint";
        }
        int separator = Math.max(blueprintId.lastIndexOf('/'), blueprintId.lastIndexOf('\\'));
        return separator >= 0 ? blueprintId.substring(separator + 1) : blueprintId;
    }

    private static final int SPAWN_ESTIMATE_MAX_TICK = 1200;
    private static final int SPAWN_ESTIMATE_SAMPLES = 5;

    /**
     * Replays do not store spawn coordinates. Like Jip's Vault, estimate them from the centroid of each
     * player's first construction orders in the first two minutes, which cluster around the commander.
     */
    private static void recordEarlyBuildOrder(Map<Integer, float[]> sums, Event event, int tick, int source) {
        if (tick > SPAWN_ESTIMATE_MAX_TICK || source < 0) {
            return;
        }
        Event.CommandData data = event instanceof Event.IssueCommand command ? command.commandData()
                : event instanceof Event.IssueFactoryCommand command ? command.commandData()
                : null;
        if (data == null || !isConstructionCommand(data.commandType())
                || !(data.commandTarget() instanceof Event.CommandTarget.Position target)) {
            return;
        }
        float[] sum = sums.computeIfAbsent(source, ignored -> new float[3]);
        if (sum[2] < SPAWN_ESTIMATE_SAMPLES) {
            sum[0] += target.px();
            sum[1] += target.pz();
            sum[2]++;
        }
    }

    private static boolean isConstructionCommand(EventCommandType commandType) {
        return commandType == EventCommandType.BUILD_FACTORY || commandType == EventCommandType.BUILD_MOBILE
                || commandType == EventCommandType.UPGRADE || commandType == EventCommandType.BUILD_SILO_TACTICAL
                || commandType == EventCommandType.BUILD_SILO_NUKE;
    }

    private static boolean isAttackCommand(EventCommandType commandType) {
        return commandType == EventCommandType.ATTACK || commandType == EventCommandType.FORM_ATTACK;
    }

    private static boolean isCommanderBlueprint(String blueprintId) {
        if (blueprintId == null) return false;
        String normalized = blueprintId.toLowerCase(Locale.ROOT);
        return normalized.contains("uel0001") || normalized.contains("ual0001") || normalized.contains("url0001")
                || normalized.contains("xsl0001") || normalized.contains("xnl0001");
    }

    /** The events that placed a text marker, by game time, for {@link #isDuplicateTextMarkerChatMessage}. */
    static Map<java.time.Duration, List<ModeratorEvent>> textMarkerEventsByTime(List<ModeratorEvent> moderatorEvents) {
        return moderatorEvents.stream()
                .filter(event -> event.message() != null && event.message().contains("Created a marker with the text"))
                .collect(Collectors.groupingBy(ModeratorEvent::time));
    }

    static boolean isDuplicateTextMarkerChatMessage(ChatMessage chatMessage,
                                                    Map<java.time.Duration, List<ModeratorEvent>> textMarkerEventsByTime) {
        return textMarkerEventsByTime.getOrDefault(chatMessage.getTime(), List.of()).stream()
                .anyMatch(event -> event.playerNameFromCommandSource() == null
                        || chatMessage.getSender() == null
                        || event.playerNameFromCommandSource().equalsIgnoreCase(chatMessage.getSender()));
    }

    private ReplayMapMarker extractPingMarker(java.time.Duration time, String playerName, LuaData.Table parameters) {
        LuaData.Table location = parameters.getTable("Location");
        if (location == null) {
            return null;
        }
        Float x = floatByLuaIndex(location, 1);
        Float z = floatByLuaIndex(location, 3);
        if (x == null || z == null) {
            return null;
        }
        boolean textMarker = parameters.getBool("Marker") == Boolean.TRUE;
        String type = textMarker ? parameters.getString("Name") : parameters.getString("Type");
        String label = (textMarker ? "Text marker" : "Ping") + (type == null ? "" : ": " + type)
                + " — " + playerName;
        return new ReplayMapMarker(time, ReplayMapMarkerType.PING, playerName, x, z, label);
    }

    private static boolean isMapPingEvent(String message) {
        return message != null && (message.contains("Created a ping of type")
                || message.contains("Created a marker with the text"));
    }

    private static List<ReplayPlayerEntry> extractReplayPlayers(ReplayDataParser parser, List<ReplayMapMarker> markers,
                                                                 Map<String, Color> playerColors) {
        Set<String> playersWithRecordedStart = markers.stream()
                .filter(marker -> marker.type() == ReplayMapMarkerType.START_POSITION)
                .map(ReplayMapMarker::playerName)
                .collect(Collectors.toSet());
        List<Integer> rawTeams = parser.getArmies().values().stream()
                .map(army -> army.get("Team"))
                .filter(Number.class::isInstance)
                .map(Number.class::cast)
                .map(Number::intValue)
                .filter(team -> team >= 0)
                .distinct()
                .sorted()
                .toList();
        Map<Integer, String> displayTeams = new LinkedHashMap<>();
        for (int index = 0; index < rawTeams.size(); index++) {
            displayTeams.put(rawTeams.get(index), "Team " + (index + 1));
        }
        return parser.getArmies().values().stream()
                .filter(army -> army.get("PlayerName") instanceof String player && !"civilian".equalsIgnoreCase(player))
                .sorted(Comparator.<Map<String, Object>, String>comparing(army -> teamForArmy(army, displayTeams))
                        .thenComparing(army -> (String) army.get("PlayerName"), String.CASE_INSENSITIVE_ORDER))
                .map(army -> {
                    String player = (String) army.get("PlayerName");
                    return new ReplayPlayerEntry(player, playersWithRecordedStart.contains(player),
                            playerColors.getOrDefault(player, Color.WHITE), teamForArmy(army, displayTeams));
                })
                .collect(Collectors.toList());
    }

    private static String teamForArmy(Map<String, Object> army, Map<Integer, String> displayTeams) {
        Object team = army.get("Team");
        if (team instanceof Number number && number.intValue() >= 0) {
            return displayTeams.getOrDefault(number.intValue(), "Team " + number.intValue());
        }
        if (team instanceof String name && !name.isBlank()) {
            return name;
        }
        return "Spectator";
    }

    private static Map<String, Color> extractReplayPlayerColors(ReplayDataParser parser) {
        Map<String, Color> colors = new LinkedHashMap<>();
        parser.getArmies().values().stream()
                .map(army -> army.get("PlayerName"))
                .filter(String.class::isInstance)
                .map(String.class::cast)
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .forEach(player -> colors.computeIfAbsent(player,
                        ignored -> PAINTING_PLAYER_COLORS[colors.size() % PAINTING_PLAYER_COLORS.length]));
        return colors;
    }

    private static Map<String, ReplayFaction> extractReplayPlayerFactions(ReplayDataParser parser,
                                                                          ReplayTimelineData timelineData) {
        Map<String, ReplayFaction> factions = new HashMap<>();
        parser.getArmies().values().forEach(army -> {
            if (army.get("PlayerName") instanceof String name) {
                ReplayFaction faction = ReplayFaction.fromLobbyIndex(army.get("Faction"));
                if (faction != ReplayFaction.UNKNOWN) {
                    factions.put(name, faction);
                }
            }
        });
        // Random faction picks are only resolved in-game, so fall back to the spawned commander blueprint.
        timelineData.timelineEntries().stream()
                .filter(entry -> "Start position".equals(entry.category()))
                .forEach(entry -> factions.merge(entry.playerName(),
                        ReplayFaction.fromBlueprint(entry.details().replace("Initial unit created: ", "")),
                        (lobby, commander) -> commander == ReplayFaction.UNKNOWN ? lobby : commander));
        return factions;
    }

    private void drawStartPositionBadge(GraphicsContext gc, double x, double y, String playerName, Color playerColor) {
        ReplayFaction faction = currentReplayPlayerFactions.getOrDefault(playerName, ReplayFaction.UNKNOWN);
        double radius = 13;
        gc.setFill(Color.rgb(0, 0, 0, 0.35));
        gc.fillOval(x - radius - 1, y - radius + 2, radius * 2 + 2, radius * 2 + 2);
        gc.setFill(Color.rgb(24, 26, 30));
        gc.fillOval(x - radius, y - radius, radius * 2, radius * 2);
        gc.setStroke(playerColor);
        gc.setLineWidth(3);
        gc.strokeOval(x - radius, y - radius, radius * 2, radius * 2);

        gc.setFill(faction.color);
        gc.setFont(javafx.scene.text.Font.font("System", javafx.scene.text.FontWeight.BOLD, 14));
        gc.setTextAlign(javafx.scene.text.TextAlignment.CENTER);
        gc.setTextBaseline(javafx.geometry.VPos.CENTER);
        gc.fillText(faction.glyph, x, y + 1);

        gc.setFont(javafx.scene.text.Font.font("System", javafx.scene.text.FontWeight.BOLD, 11));
        gc.setTextBaseline(javafx.geometry.VPos.TOP);
        gc.setFill(Color.rgb(0, 0, 0, 0.8));
        gc.fillText(playerName, x + 1, y + radius + 4);
        gc.setFill(Color.WHITE);
        gc.fillText(playerName, x, y + radius + 3);
        gc.setTextAlign(javafx.scene.text.TextAlignment.LEFT);
        gc.setTextBaseline(javafx.geometry.VPos.BASELINE);
    }

    private void renderReplayPlayerLegend(List<ReplayPlayerEntry> players) {
        List<javafx.scene.Node> legendRows = new ArrayList<>();
        players.stream().collect(Collectors.groupingBy(ReplayPlayerEntry::team, LinkedHashMap::new, Collectors.toList()))
                .forEach((team, teammates) -> {
                    Label teamLabel = new Label(team);
                    teamLabel.setStyle("-fx-font-weight: bold;");
                    legendRows.add(teamLabel);
                    teammates.forEach(player -> {
                        Circle color = new Circle(6, player.color());
                        Label text = new Label(player.name());
                        text.setStyle("-fx-text-fill: " + colorCss(player.color()) + ";");
                        text.setWrapText(true);
                        text.setMaxWidth(Double.MAX_VALUE);
                        HBox row = new HBox(7, color, text);
                        HBox.setHgrow(text, Priority.ALWAYS);
                        legendRows.add(row);
                    });
                });
        replayPlayersLegend.getChildren().setAll(legendRows);
    }

    private ReplayMapPreview loadMapPreview(GameFX game, ReplayDataParser replayDataParser) {
        MapVersionFX mapVersion = game == null ? null : game.getMapVersion();
        if (mapVersion != null && mapVersion.getThumbnailUrlLarge() != null) {
            Image preview = new Image(mapVersion.getThumbnailUrlLarge().toExternalForm(), true);
            preview.progressProperty().addListener((observable, oldProgress, progress) -> {
                if (progress.doubleValue() >= 1 && !preview.isError()) {
                    Platform.runLater(() -> {
                        java.time.Duration currentTime = java.time.Duration.ofMillis(
                                Math.round(paintingTimeSlider.getValue() * 1_000));
                        renderReplayMap(visiblePaintingStrokes(currentTime), currentTime);
                    });
                }
            });
            return new ReplayMapPreview(preview, mapVersion.getWidth(), mapVersion.getHeight());
        }

        Optional<Path> installedMapDirectory = resolveInstalledReplayMapDirectory(replayDataParser.getMap());
        if (installedMapDirectory.isPresent()) {
            return loadInstalledMapPreview(installedMapDirectory.get(), replayDataParser.getMap());
        }
        return generateNeroxisMapPreview(replayDataParser.getMap()).orElseGet(() -> {
            log.info("No local map directory or generator preview available for replay map '{}'", replayDataParser.getMap());
            return ReplayMapPreview.unavailable();
        });
    }

    private ReplayMapPreview loadInstalledMapPreview(Path installedMapDirectory, String replayMap) {
        try {
            MapDimensions dimensions = readMapDimensions(installedMapDirectory);
            Optional<Path> existingPreview = findInstalledMapPreview(installedMapDirectory);
            if (existingPreview.isPresent()) {
                return new ReplayMapPreview(new Image(existingPreview.get().toUri().toString(), false),
                        dimensions.width(), dimensions.height());
            }
            BufferedImage preview = PreviewGenerator.generatePreview(installedMapDirectory, 1024, 1024);
            return new ReplayMapPreview(SwingFXUtils.toFXImage(preview, null), dimensions.width(), dimensions.height());
        } catch (IOException | RuntimeException e) {
            log.warn("Could not render installed replay map '{}' from {}", replayMap, installedMapDirectory, e);
            return ReplayMapPreview.unavailable();
        }
    }

    private Optional<ReplayMapPreview> generateNeroxisMapPreview(String replayMap) {
        Optional<String> mapName = generatedMapName(replayMap);
        if (mapName.isEmpty()) {
            return Optional.empty();
        }
        Optional<Path> generatorJar = resolveNeroxisGeneratorJar(mapName.get());
        Optional<Path> javaExecutable = resolveFafJavaExecutable();
        if (generatorJar.isEmpty() || javaExecutable.isEmpty()) {
            log.warn("Cannot generate replay map '{}': map generator could not be found or downloaded, or no Java runtime is available", mapName.get());
            return Optional.empty();
        }

        Path cacheDirectory = ApplicationPaths.resolveConfigurationDirectory().resolve("generated-map-previews");
        Path cachedPreview = cacheDirectory.resolve(mapName.get() + "_preview.png");
        Path cachedDimensions = cacheDirectory.resolve(mapName.get() + ".dimensions");
        try {
            Files.createDirectories(cacheDirectory);
            if (Files.isRegularFile(cachedPreview) && Files.isRegularFile(cachedDimensions)) {
                MapDimensions dimensions = readCachedMapDimensions(cachedDimensions);
                return Optional.of(new ReplayMapPreview(new Image(cachedPreview.toUri().toString(), false),
                        dimensions.width(), dimensions.height()));
            }

            Path generationDirectory = Files.createTempDirectory(cacheDirectory, "neroxis-");
            try {
                Process process = new ProcessBuilder(javaExecutable.get().toString(), "-jar", generatorJar.get().toString(),
                        "--map-name", mapName.get(), "--out-path", generationDirectory.toString())
                        .redirectErrorStream(true)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .start();
                if (!process.waitFor(2, TimeUnit.MINUTES)) {
                    process.destroyForcibly();
                    log.warn("Timed out generating replay map '{}'", mapName.get());
                    return Optional.empty();
                }
                if (process.exitValue() != 0) {
                    log.warn("Map generator exited with {} for replay map '{}'", process.exitValue(), mapName.get());
                    return Optional.empty();
                }

                Path generatedMapDirectory = generationDirectory.resolve(mapName.get());
                Path generatedPreview = findInstalledMapPreview(generatedMapDirectory)
                        .orElseThrow(() -> new FileNotFoundException("Generated map preview is missing"));
                MapDimensions dimensions = readMapDimensions(generatedMapDirectory);
                Files.copy(generatedPreview, cachedPreview, StandardCopyOption.REPLACE_EXISTING);
                Files.writeString(cachedDimensions, dimensions.width() + "," + dimensions.height(), StandardCharsets.UTF_8);
                return Optional.of(new ReplayMapPreview(new Image(cachedPreview.toUri().toString(), false),
                        dimensions.width(), dimensions.height()));
            } finally {
                deleteGeneratedMapDirectory(generationDirectory);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Could not generate preview for replay map '{}'", mapName.get(), e);
            return Optional.empty();
        } catch (IOException e) {
            log.warn("Could not generate preview for replay map '{}'", mapName.get(), e);
            return Optional.empty();
        }
    }

    private Optional<String> generatedMapName(String replayMap) {
        if (replayMap == null) {
            return Optional.empty();
        }
        Matcher matcher = Pattern.compile("(?i)/maps/(neroxis_map_generator_[^/]+)/").matcher(replayMap.replace('\\', '/'));
        return matcher.find() ? Optional.of(matcher.group(1)) : Optional.empty();
    }

    private static final Pattern NEROXIS_VERSION_PATTERN = Pattern.compile("[0-9]+([.][0-9]+){1,3}");
    private static final String NEROXIS_RELEASE_URL =
            "https://github.com/FAForever/Neroxis-Map-Generator/releases/download/%s/NeroxisGen_%s.jar";
    private static final Object NEROXIS_DOWNLOAD_LOCK = new Object();

    private Optional<Path> resolveNeroxisGeneratorJar(String mapName) {
        String[] segments = mapName.split("_");
        if (segments.length < 4 || !NEROXIS_VERSION_PATTERN.matcher(segments[3]).matches()) {
            return Optional.empty();
        }
        String version = segments[3];
        String programData = System.getenv("ProgramData");
        if (programData != null && !programData.isBlank()) {
            Path generator = Path.of(programData, "FAForever", "map_generator", "MapGenerator_" + version + ".jar");
            if (Files.isRegularFile(generator)) {
                return Optional.of(generator);
            }
        }
        return downloadNeroxisGeneratorJar(version);
    }

    /** Fallback when the FAF client has not installed this generator version: fetch it once from the official release. */
    private Optional<Path> downloadNeroxisGeneratorJar(String version) {
        Path directory = ApplicationPaths.resolveConfigurationDirectory().resolve("map-generator");
        Path jar = directory.resolve("NeroxisGen_" + version + ".jar");
        synchronized (NEROXIS_DOWNLOAD_LOCK) {
            if (Files.isRegularFile(jar)) {
                return Optional.of(jar);
            }
            Path partial = directory.resolve("NeroxisGen_" + version + ".jar.part");
            try {
                Files.createDirectories(directory);
                log.info("Downloading map generator {} for replay map preview", version);
                HttpClient client = HttpClient.newBuilder()
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .connectTimeout(java.time.Duration.ofSeconds(15))
                        .build();
                HttpRequest request = HttpRequest.newBuilder(URI.create(String.format(NEROXIS_RELEASE_URL, version, version)))
                        .timeout(java.time.Duration.ofMinutes(3))
                        .GET()
                        .build();
                HttpResponse<Path> response = client.send(request, HttpResponse.BodyHandlers.ofFile(partial));
                if (response.statusCode() != 200 || Files.size(partial) == 0) {
                    log.warn("Could not download map generator {}: HTTP {}", version, response.statusCode());
                    Files.deleteIfExists(partial);
                    return Optional.empty();
                }
                Files.move(partial, jar, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                return Optional.of(jar);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("Interrupted while downloading map generator {}", version, e);
            } catch (IOException e) {
                log.warn("Could not download map generator {}", version, e);
            }
            try {
                Files.deleteIfExists(partial);
            } catch (IOException ignored) {
                // best effort
            }
            return Optional.empty();
        }
    }

    private Optional<Path> resolveFafJavaExecutable() {
        String programFiles = System.getenv("ProgramFiles");
        if (programFiles == null || programFiles.isBlank()) {
            return currentJavaExecutable();
        }
        Path javaExecutable = Path.of(programFiles, "FAF Client", "jre", "bin", "java.exe");
        if (Files.isRegularFile(javaExecutable)) {
            return Optional.of(javaExecutable);
        }
        return currentJavaExecutable();
    }

    private static Optional<Path> currentJavaExecutable() {
        return ProcessHandle.current().info().command().map(Path::of).filter(Files::isRegularFile);
    }

    private MapDimensions readCachedMapDimensions(Path dimensionsFile) throws IOException {
        String[] values = Files.readString(dimensionsFile, StandardCharsets.UTF_8).split(",");
        if (values.length != 2) {
            throw new IOException("Invalid cached map dimensions");
        }
        return new MapDimensions(Float.parseFloat(values[0]), Float.parseFloat(values[1]));
    }

    private void deleteGeneratedMapDirectory(Path generationDirectory) {
        try (var paths = Files.walk(generationDirectory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    log.debug("Could not remove temporary map-generation file {}", path, e);
                }
            });
        } catch (IOException e) {
            log.debug("Could not remove temporary map-generation directory {}", generationDirectory, e);
        }
    }

    private Optional<Path> resolveInstalledReplayMapDirectory(String replayMap) {
        if (replayMap == null || replayMap.isBlank()) {
            return Optional.empty();
        }
        String normalizedMap = replayMap.replace('\\', '/').toLowerCase(Locale.ROOT);
        List<String> pathParts = Arrays.stream(normalizedMap.split("/"))
                .filter(part -> !part.isBlank() && !part.endsWith(".scmap"))
                .toList();
        for (Path mapsDirectory : localFafMapsDirectories()) {
            for (String pathPart : pathParts) {
                Path candidate = mapsDirectory.resolve(pathPart);
                if (containsScmap(candidate)) {
                    return Optional.of(candidate);
                }
            }
            try (var directories = Files.list(mapsDirectory)) {
                Optional<Path> matchingDirectory = directories
                        .filter(Files::isDirectory)
                        .filter(directory -> normalizedMap.contains("/" + directory.getFileName().toString().toLowerCase(Locale.ROOT) + "/"))
                        .filter(this::containsScmap)
                        .findFirst();
                if (matchingDirectory.isPresent()) {
                    return matchingDirectory;
                }
            } catch (IOException e) {
                log.debug("Could not inspect FAF maps directory {}", mapsDirectory, e);
            }
        }
        return Optional.empty();
    }

    private List<Path> localFafMapsDirectories() {
        List<Path> directories = new ArrayList<>();
        String oneDrive = System.getenv("OneDrive");
        if (oneDrive != null && !oneDrive.isBlank()) {
            directories.add(Path.of(oneDrive, "Documents", "My Games", "Gas Powered Games",
                    "Supreme Commander Forged Alliance", "maps"));
        }
        directories.add(Path.of(System.getProperty("user.home"), "Documents", "My Games", "Gas Powered Games",
                "Supreme Commander Forged Alliance", "maps"));
        return directories.stream().filter(Files::isDirectory).distinct().toList();
    }

    private boolean containsScmap(Path directory) {
        if (!Files.isDirectory(directory)) {
            return false;
        }
        try (var files = Files.list(directory)) {
            return files.anyMatch(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".scmap"));
        } catch (IOException e) {
            return false;
        }
    }

    private Optional<Path> findInstalledMapPreview(Path mapDirectory) throws IOException {
        try (var files = Files.list(mapDirectory)) {
            return files
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith("_preview.png"))
                    .findFirst();
        }
    }

    private MapDimensions readMapDimensions(Path mapDirectory) throws IOException {
        Path scmapFile;
        try (var files = Files.list(mapDirectory)) {
            scmapFile = files
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".scmap"))
                    .findFirst()
                    .orElseThrow(() -> new FileNotFoundException("No .scmap file in " + mapDirectory));
        }
        try (DataInputStream input = new DataInputStream(Files.newInputStream(scmapFile))) {
            input.skipNBytes(16);
            float width = Float.intBitsToFloat(Integer.reverseBytes(input.readInt()));
            float height = Float.intBitsToFloat(Integer.reverseBytes(input.readInt()));
            return new MapDimensions(width, height);
        }
    }

    private static String playerNameForArmy(Map<Integer, Map<String, Object>> armies, int armyIndex) {
        Map<String, Object> army = armies.get(armyIndex);
        if (army != null && army.get("PlayerName") instanceof String playerName) {
            return playerName;
        }
        return armies.values().stream()
                .filter(candidate -> candidate.get("ArmyIndex") instanceof Number index
                        && (index.intValue() == armyIndex || index.intValue() - 1 == armyIndex))
                .map(candidate -> candidate.get("PlayerName"))
                .filter(String.class::isInstance)
                .map(String.class::cast)
                .findFirst()
                .orElse("Unknown");
    }

    /** LoadUtils stores numeric Lua keys as String.valueOf(float), e.g. "1.0", "2.0". */
    private Float floatByLuaIndex(LuaData.Table table, int index) {
        Float v = table.getFloat(String.valueOf((float) index));
        if (v != null) return v;
        return table.getFloat(String.valueOf(index));
    }

    /** One color per name, from all strokes and markers, so colors stay stable while the time changes. */
    private static Map<String, Color> replayMapColors(Map<String, Color> playerColors,
                                                      List<PaintingBrushStroke> strokes,
                                                      List<ReplayMapMarker> markers) {
        Map<String, Color> colors = new LinkedHashMap<>(playerColors);
        Stream.concat(strokes.stream().map(PaintingBrushStroke::playerName),
                        markers.stream().map(ReplayMapMarker::playerName))
                .forEach(player -> colors.computeIfAbsent(player,
                        ignored -> PAINTING_PLAYER_COLORS[colors.size() % PAINTING_PLAYER_COLORS.length]));
        return colors;
    }

    private void renderReplayMap(List<PaintingBrushStroke> strokes, java.time.Duration limit) {
        GraphicsContext gc = paintingCanvas.getGraphicsContext2D();
        double w = paintingCanvas.getWidth();
        double h = paintingCanvas.getHeight();

        // Use globally-computed bounds so scale stays stable when filtering by time
        float range = Math.max(Math.max(paintingMaxX - paintingMinX, paintingMaxZ - paintingMinZ), 1f);
        double padding = 24;
        double scale = (Math.min(w, h) - 2 * padding) / range;

        // Generated previews contain transparent margins. Paint an opaque base on every frame so a
        // previous replay can never show through a later replay's preview.
        gc.setFill(Color.rgb(42, 48, 54));
        gc.fillRect(0, 0, w, h);
        if (replayMapPreview != null && !replayMapPreview.isError() && replayMapPreview.getProgress() >= 1) {
            if (replayMapWidth > 0 && replayMapHeight > 0) {
                gc.drawImage(replayMapPreview,
                        padding - paintingMinX * scale, padding - paintingMinZ * scale,
                        replayMapWidth * scale, replayMapHeight * scale);
            } else {
                gc.drawImage(replayMapPreview, 0, 0, w, h);
            }
        } else {
            gc.setFill(Color.LIGHTGRAY);
            gc.setFont(javafx.scene.text.Font.font(15));
            gc.fillText("Map preview unavailable", 24, h / 2 - 10);
            gc.setFont(javafx.scene.text.Font.font(12));
            gc.fillText("The map is not installed locally, so its exact generated terrain cannot be rendered.",
                    24, h / 2 + 14);
        }

        if (currentPaintingStrokes.isEmpty() && currentReplayMapMarkers.isEmpty()) {
            gc.setFill(Color.GRAY);
            gc.setFont(javafx.scene.text.Font.font(14));
            gc.fillText("No replay map coordinates found in this replay.", 20, h / 2);
            return;
        }

        // Draw the visible (filtered) strokes
        gc.setLineWidth(2.0);
        gc.setLineCap(StrokeLineCap.ROUND);
        gc.setLineJoin(StrokeLineJoin.ROUND);
        for (PaintingBrushStroke stroke : strokes) {
            List<float[]> pts = stroke.points();
            if (pts.isEmpty()) continue;
            Color c = currentReplayMapColors.getOrDefault(stroke.playerName(), Color.WHITE);
            if (pts.size() == 1) {
                gc.setFill(c);
                double cx = padding + (pts.get(0)[0] - paintingMinX) * scale;
                double cy = padding + (pts.get(0)[1] - paintingMinZ) * scale;
                gc.fillOval(cx - 3, cy - 3, 6, 6);
                continue;
            }
            gc.setStroke(c);
            gc.beginPath();
            gc.moveTo(padding + (pts.get(0)[0] - paintingMinX) * scale,
                      padding + (pts.get(0)[1] - paintingMinZ) * scale);
            for (int i = 1; i < pts.size(); i++) {
                gc.lineTo(padding + (pts.get(i)[0] - paintingMinX) * scale,
                          padding + (pts.get(i)[1] - paintingMinZ) * scale);
            }
            gc.stroke();
        }

        long markerFadeMillis = replayMarkerFadeMillis();
        for (ReplayMapMarker marker : currentReplayMapMarkers) {
            boolean visible = marker.type() == ReplayMapMarkerType.START_POSITION
                    || Math.abs(marker.time().minus(limit).toMillis()) <= markerFadeMillis;
            if (!visible) continue;
            double x = padding + (marker.x() - paintingMinX) * scale;
            double y = padding + (marker.z() - paintingMinZ) * scale;
            if (marker.type() == ReplayMapMarkerType.START_POSITION) {
                drawStartPositionBadge(gc, x, y, marker.playerName(),
                        currentReplayMapColors.getOrDefault(marker.playerName(), Color.WHITE));
            } else {
                Color markerColor = marker.type() == ReplayMapMarkerType.PING ? Color.GOLD : Color.ORANGERED;
                gc.setStroke(markerColor);
                gc.setLineWidth(2.5);
                gc.strokeOval(x - 8, y - 8, 16, 16);
                gc.strokeLine(x - 12, y, x + 12, y);
                gc.strokeLine(x, y - 12, x, y + 12);
                gc.setFill(Color.WHITE);
                gc.setFont(javafx.scene.text.Font.font(12));
                gc.fillText(marker.label(), x + 10, y - 10);
            }
        }
    }

    private long paintingOverviewStrokeCount(java.time.Duration limit) {
        return currentPaintingStrokes.stream().filter(stroke -> stroke.time().compareTo(limit) <= 0).count();
    }

    private void renderPaintingOverview(java.time.Duration limit) {
        paintingOverviewStrokeCount = paintingOverviewStrokeCount(limit);
        GraphicsContext gc = paintingOverviewCanvas.getGraphicsContext2D();
        double width = paintingOverviewCanvas.getWidth();
        double height = paintingOverviewCanvas.getHeight();
        double padding = 24;

        gc.setFill(Color.rgb(12, 14, 16));
        gc.fillRect(0, 0, width, height);
        gc.setStroke(Color.rgb(90, 98, 104));
        gc.setLineWidth(2);
        gc.strokeRect(padding, padding, width - 2 * padding, height - 2 * padding);

        if (currentPaintingStrokes.isEmpty()) {
            gc.setFill(Color.LIGHTGRAY);
            gc.setFont(javafx.scene.text.Font.font(14));
            gc.fillText("No painting strokes found in this replay.", 38, height / 2);
            return;
        }

        float range = Math.max(Math.max(paintingMaxX - paintingMinX, paintingMaxZ - paintingMinZ), 1f);
        double scale = (Math.min(width, height) - 2 * padding) / range;

        gc.setLineWidth(2);
        gc.setLineCap(StrokeLineCap.ROUND);
        gc.setLineJoin(StrokeLineJoin.ROUND);
        for (PaintingBrushStroke stroke : currentPaintingStrokes) {
            if (stroke.time().compareTo(limit) > 0) {
                continue;
            }
            List<float[]> points = stroke.points();
            if (points.isEmpty()) {
                continue;
            }
            Color color = currentReplayMapColors.getOrDefault(stroke.playerName(), Color.WHITE);
            double startX = padding + (points.getFirst()[0] - paintingMinX) * scale;
            double startY = padding + (points.getFirst()[1] - paintingMinZ) * scale;
            if (points.size() == 1) {
                gc.setFill(color);
                gc.fillOval(startX - 3, startY - 3, 6, 6);
                continue;
            }
            gc.setStroke(color);
            gc.beginPath();
            gc.moveTo(startX, startY);
            for (int index = 1; index < points.size(); index++) {
                gc.lineTo(padding + (points.get(index)[0] - paintingMinX) * scale,
                        padding + (points.get(index)[1] - paintingMinZ) * scale);
            }
            gc.stroke();
        }
    }

    private void clearReplayMapTimeline() {
        stopReplayPlayback();
        currentPaintingStrokes = List.of();
        currentReplayMapMarkers = List.of();
        currentReplayTimeline = List.of();
        currentReplayPlayerColors = Map.of();
        currentReplayMapColors = Map.of();
        currentReplayPlayerFactions = Map.of();
        replayMapPreview = null;
        replayMapWidth = 0;
        replayMapHeight = 0;
        replayPlayersLegend.getChildren().clear();
        replayTimelineListView.getItems().clear();
        currentReplayDetailEntries = List.of();
        replayDetailListView.getItems().clear();
        replayDetailPlayerFilterComboBox.setItems(FXCollections.observableArrayList(REPLAY_DETAIL_FILTER_ALL));
        replayDetailPlayerFilterComboBox.setValue(REPLAY_DETAIL_FILTER_ALL);
        replayDetailEventFilterComboBox.setItems(FXCollections.observableArrayList(REPLAY_DETAIL_FILTER_ALL));
        replayDetailEventFilterComboBox.setValue(REPLAY_DETAIL_FILTER_ALL);
        replayDetailSummaryLabel.setText("Load a replay to inspect recorded commands and unit events.");
        paintingTimeSlider.setMin(0);
        paintingTimeSlider.setMax(1);
        paintingTimeSlider.setValue(0);
        renderReplayMap(List.of(), java.time.Duration.ZERO);
        renderPaintingOverview(java.time.Duration.ZERO);
    }

    private static String colorCss(Color color) {
        return String.format("#%02X%02X%02X", Math.round(color.getRed() * 255), Math.round(color.getGreen() * 255),
                Math.round(color.getBlue() * 255));
    }

    private void renderReplayTimeline() {
        replayTimelineListView.setItems(FXCollections.observableArrayList(currentReplayTimeline));
        currentReplayTimelineIndex = -1;
        synchronizeReplayTimeline(java.time.Duration.ofMillis(Math.round(paintingTimeSlider.getValue() * 1_000)));
    }

    private void renderReplayDetailEntries(List<ReplayDetailEntry> entries) {
        currentReplayDetailEntries = List.copyOf(entries);
        String previousPlayer = replayDetailPlayerFilterComboBox.getValue();
        String previousEvent = replayDetailEventFilterComboBox.getValue();
        List<String> players = new ArrayList<>();
        players.add(REPLAY_DETAIL_FILTER_ALL);
        entries.stream().map(ReplayDetailEntry::playerName).filter(Objects::nonNull).distinct().sorted().forEach(players::add);
        List<String> events = new ArrayList<>();
        events.add(REPLAY_DETAIL_FILTER_ALL);
        entries.stream().map(ModerationReportController::replayDetailEventType).distinct().sorted().forEach(events::add);
        replayDetailPlayerFilterComboBox.setItems(FXCollections.observableArrayList(players));
        replayDetailPlayerFilterComboBox.setValue(players.contains(previousPlayer) ? previousPlayer : REPLAY_DETAIL_FILTER_ALL);
        replayDetailEventFilterComboBox.setItems(FXCollections.observableArrayList(events));
        replayDetailEventFilterComboBox.setValue(events.contains(previousEvent) ? previousEvent : REPLAY_DETAIL_FILTER_ALL);
        applyReplayDetailFilters();
    }

    /** Command rows are grouped by their command type (e.g. RECLAIM), all other rows by their category. */
    private static String replayDetailEventType(ReplayDetailEntry entry) {
        if (entry.category().endsWith("ommand") && entry.details() != null) {
            int separator = entry.details().indexOf(" — ");
            if (separator > 0) {
                return entry.details().substring(0, separator);
            }
        }
        return entry.category();
    }

    private void applyReplayDetailFilters() {
        if (replayDetailPlayerFilterComboBox == null) {
            return;
        }
        String player = replayDetailPlayerFilterComboBox.getValue();
        String event = replayDetailEventFilterComboBox.getValue();
        String search = Optional.ofNullable(replayDetailSearchTextField.getText()).orElse("").trim().toLowerCase(Locale.ROOT);
        List<ReplayDetailEntry> filtered = currentReplayDetailEntries.stream()
                .filter(entry -> player == null || REPLAY_DETAIL_FILTER_ALL.equals(player) || player.equals(entry.playerName()))
                .filter(entry -> event == null || REPLAY_DETAIL_FILTER_ALL.equals(event) || event.equals(replayDetailEventType(entry)))
                .filter(entry -> search.isEmpty()
                        || (entry.category() + " " + entry.playerName() + " " + entry.details()).toLowerCase(Locale.ROOT).contains(search))
                .toList();
        replayDetailListView.setItems(FXCollections.observableArrayList(filtered));
        String count = filtered.size() == currentReplayDetailEntries.size()
                ? String.valueOf(filtered.size())
                : filtered.size() + " of " + currentReplayDetailEntries.size();
        replayDetailSummaryLabel.setText(count + " recorded command and lifecycle event(s). "
                + "These are replay events, not continuous mouse or unit movement.");
    }

    @FXML
    public void openReplayVaultInBrowser() {
        if (replayVaultGameId == null || replayVaultGameId.isBlank()) {
            return;
        }
        try {
            Desktop.getDesktop().browse(URI.create(REPLAY_VAULT_URL + replayVaultGameId));
        } catch (Exception e) {
            log.warn("Could not open Replay Vault in browser", e);
            replayDetailSummaryLabel.setText("Could not open the browser: " + e.getMessage());
        }
    }

    @FXML
    public void clearReplayDetailFilters() {
        replayDetailPlayerFilterComboBox.setValue(REPLAY_DETAIL_FILTER_ALL);
        replayDetailEventFilterComboBox.setValue(REPLAY_DETAIL_FILTER_ALL);
        replayDetailSearchTextField.clear();
    }

    private void synchronizeReplayTimeline(java.time.Duration currentTime) {
        if (selectingReplayTimelineFromUser) {
            return;
        }
        int matchingIndex = -1;
        for (int index = 0; index < currentReplayTimeline.size(); index++) {
            if (currentReplayTimeline.get(index).time().compareTo(currentTime) <= 0) {
                matchingIndex = index;
            } else {
                break;
            }
        }
        if (matchingIndex == currentReplayTimelineIndex) {
            return;
        }
        currentReplayTimelineIndex = matchingIndex;
        synchronizingReplayTimelineSelection = true;
        try {
            if (matchingIndex < 0) {
                replayTimelineListView.getSelectionModel().clearSelection();
                replayTimelineListView.scrollTo(0);
                replayEventDetailLabel.setText("No recorded event yet at " + formatDurationHMS(currentTime.getSeconds()) + ".");
            } else {
                ReplayTimelineEntry entry = currentReplayTimeline.get(matchingIndex);
                replayTimelineListView.getSelectionModel().select(matchingIndex);
                // Keep the current event near the top. Scrolling directly to a row can
                // bottom-align short lists and leave most of the timeline visibly empty.
                replayTimelineListView.scrollTo(Math.max(0, matchingIndex - 5));
                replayEventDetailLabel.setText(entry.mapMarker() == null
                        ? "Current event: " + formatReplayTimelineEntry(entry)
                        : "Current event: " + formatReplayTimelineEntry(entry) + " — map marker shown.");
            }
        } finally {
            synchronizingReplayTimelineSelection = false;
        }
    }

    private static String formatReplayTimelineEntry(ReplayTimelineEntry entry) {
        return String.format("%s | %s | %s | %s", formatReplayTime(entry.time()),
                entry.category(), entry.playerName(), entry.details());
    }

    private static String formatReplayTime(java.time.Duration time) {
        long totalSeconds = time.getSeconds();
        return totalSeconds >= 3_600 ? formatDurationHMS(totalSeconds)
                : String.format("%02d:%02d", totalSeconds / 60, totalSeconds % 60);
    }

    @FXML
    public void onReplayTimeEntered() {
        String value = replayTimeTextField.getText();
        try {
            String[] parts = value.trim().split(":");
            long seconds = parts.length == 3
                    ? Long.parseLong(parts[0]) * 3600 + Long.parseLong(parts[1]) * 60 + Long.parseLong(parts[2])
                    : parts.length == 2 ? Long.parseLong(parts[0]) * 60 + Long.parseLong(parts[1])
                    : Long.parseLong(parts[0]);
            paintingTimeSlider.setValue(Math.max(paintingTimeSlider.getMin(),
                    Math.min(paintingTimeSlider.getMax(), seconds)));
        } catch (NumberFormatException ignored) {
            replayTimeTextField.setText(formatReplayTime(java.time.Duration.ofMillis(
                    Math.round(paintingTimeSlider.getValue() * 1_000))));
        }
    }

    @FXML
    public void onToggleReplayPlayback() {
        if (replayPlaybackTimeline.getStatus() == Animation.Status.RUNNING) {
            stopReplayPlayback();
        } else {
            replayPlaybackTimeline.play();
            replayPlayPauseButton.setText("Pause");
        }
    }

    private void advanceReplayPlayback() {
        double nextTime = paintingTimeSlider.getValue() + replayPlaybackSpeed() / 10d;
        if (nextTime >= paintingTimeSlider.getMax()) {
            paintingTimeSlider.setValue(paintingTimeSlider.getMax());
            stopReplayPlayback();
            return;
        }
        paintingTimeSlider.setValue(nextTime);
    }

    private void stopReplayPlayback() {
        if (replayPlaybackTimeline != null) {
            replayPlaybackTimeline.stop();
        }
        if (replayPlayPauseButton != null) {
            replayPlayPauseButton.setText("Play");
        }
    }

    private List<PaintingBrushStroke> visiblePaintingStrokes(java.time.Duration limit) {
        long earliestVisibleTime = limit.toMillis() - replayDrawingFadeMillis();
        return currentPaintingStrokes.stream()
                .filter(stroke -> stroke.time().toMillis() >= earliestVisibleTime
                        && stroke.time().compareTo(limit) <= 0)
                .collect(Collectors.toList());
    }

    private long replayDrawingFadeMillis() {
        return replayFadeSeconds(replayDrawingFadeSecondsTextField, 10) * 1_000L;
    }

    private long replayMarkerFadeMillis() {
        return replayFadeSeconds(replayMarkerFadeSecondsTextField, 10) * 1_000L;
    }

    private static long replayFadeSeconds(TextField field, long fallback) {
        try {
            return Math.max(0, Long.parseLong(field.getText().trim()));
        } catch (NumberFormatException | NullPointerException ignored) {
            return fallback;
        }
    }

    private double replayPlaybackSpeed() {
        try {
            return Math.max(0.01, Double.parseDouble(replayPlaybackSpeedTextField.getText().trim()));
        } catch (NumberFormatException ignored) {
            return 1;
        }
    }

    private static String formatDurationHMS(long totalSeconds) {
        long hh = totalSeconds / 3600;
        long mm = (totalSeconds % 3600) / 60;
        long ss = totalSeconds % 60;
        return String.format("%02d:%02d:%02d", hh, mm, ss);
    }

    private String generateChatLog(ReplayDataParser replayDataParser) {
        Map<java.time.Duration, List<ModeratorEvent>> textMarkerEvents = textMarkerEventsByTime(replayDataParser.getModeratorEvents());
        return replayDataParser.getChatMessages().stream()
                .filter(message -> !isDuplicateTextMarkerChatMessage(message, textMarkerEvents))
                .map(this::formatChatMessage)
                .collect(Collectors.joining("\n"));
    }

    private String formatChatMessage(ChatMessage message) {
        long timeMillis = message.getTime().toMillis();
        String formattedTime;
        if (timeMillis < 0) {
            formattedTime = "N/A";
        } else if (timeMillis < 3_600_000) {
            formattedTime = DurationFormatUtils.formatDuration(timeMillis, "mm:ss");
        } else {
            formattedTime = DurationFormatUtils.formatDuration(timeMillis, "HH:mm:ss");
        }

        return format("[{0}] {1} → {2}: {3}",
                formattedTime, message.getSender(), message.getReceiver(), message.getMessage());
    }

    private static String getValueForKey(List<GameOption> gameOptions, String key) {
        for (GameOption option : gameOptions) {
            if (option.getKey().equals(key)) {
                return (String) option.getValue();
            }
        }
        return "Not Found";
    }

    public String formatTicksToTime(int ticks) {
        // Convert ticks to total seconds (1 tick = 0.1 second)
        int totalSeconds = ticks / 10;

        int hours = totalSeconds / 3600;
        int minutes = (totalSeconds % 3600) / 60;
        int seconds = totalSeconds % 60;

        return String.format("%02d:%02d:%02d", hours, minutes, seconds);
    }

    @Getter
    @Setter
    public static class PlayerInfo {
        private Integer index;
        private String playerName;

        public PlayerInfo(Integer index, String playerName) {
            this.index = index;
            this.playerName = playerName;
        }

        @Override
        public String toString() {
            return "PlayerInfo{index=" + index + ", playerName='" + playerName + "'}";
        }
    }

    public List<String> processReplayForQuitEventsPlayers(List<Event> events, Map<Integer, Map<String, Object>> armies) {
        int ticks = 0;
        int playerIndexFromArmiesMap = -1;

        Map<Integer, PlayerInfo> playerInfoMap = armies.entrySet().stream()
                .filter(entry -> entry.getValue().containsKey("PlayerName"))
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        entry -> new PlayerInfo(entry.getKey(), (String) entry.getValue().get("PlayerName"))
                ));

        List<String> playerQuitEventMessages = new ArrayList<>();

        for (Event event : events) {
            if (event instanceof Event.CommandSourceTerminated) {
                PlayerInfo playerInfo = playerInfoMap.getOrDefault(playerIndexFromArmiesMap, new PlayerInfo(-1, "Unknown Player"));
                String playerName = playerInfo.getPlayerName();

                String message = String.format(
                        "%s quit event: %s",
                        formatTicksToTime(ticks), playerName
                );
                playerQuitEventMessages.add(message);
            } else if (event instanceof Event.SetCommandSource(int playerIndex)) {
                playerIndexFromArmiesMap = playerIndex;
            } else if (event instanceof Event.Advance(int ticksToAdvance)) {
                ticks += ticksToAdvance;
            }
        }

        return playerQuitEventMessages;
    }

    public record DesyncResult(boolean desync, int tick) {}

    public DesyncResult checkReplayEventsForDesync(List<Event> events) {
        String previousChecksum = null;
        int previousTick = -1;

        for (Event event : events) {
            if (event instanceof Event.VerifyChecksum(String hash, int tick)) {

                if (tick == previousTick && !Objects.equals(previousChecksum, hash)) {
                    log.warn("Replay desynced at game time {}: expected checksum {}, got {}",
                            formatTicksToTime(tick), previousChecksum, hash);
                    return new DesyncResult(true, previousTick);
                }

                previousChecksum = hash;
                previousTick = tick;
            }
        }

        return new DesyncResult(false, -1);
    }

    private String generateMetadataInfo(ReplayDataParser replayDataParser, ModerationReportFX moderationReport) {
        ReplayMetadata metadata = replayDataParser.getMetadata();
        List<GameOption> gameOptions = replayDataParser.getGameOptions();
        Map<String, Map<String, ?>> mods = replayDataParser.getMods();
        List<Event> events = replayDataParser.getEvents();
        Map<Integer, Map<String, Object>> armies = replayDataParser.getArmies();

        List<String> playerQuitGameMessages = processReplayForQuitEventsPlayers(events, armies);
        DesyncResult desyncResult = checkReplayEventsForDesync(events);

        String commonArmy = getValueForKey(gameOptions, COMMON_ARMY_KEY);
        String cheatsEnabled = getValueForKey(gameOptions, CHEATS_ENABLED_KEY);
        String victoryCondition = getValueForKey(gameOptions, VICTORY_KEY);
        String shareCondition = getValueForKey(gameOptions, SHARE_KEY);

        double launchedAt = metadata.getLaunchedAt();
        double gameEnd = metadata.getGameEnd();
        double totalTime = gameEnd - launchedAt;
        String formattedTotalTime = formatGameTotalTime(totalTime);

        StringBuilder report = new StringBuilder();

        for (String message : playerQuitGameMessages) {
            report.append(message).append("\n");
        }

        if (Boolean.parseBoolean(cheatsEnabled)) {
            report.append("[!] Cheats Enabled: ").append(cheatsEnabled).append("\n");
        }

        if (desyncResult.desync()) {
            report.append("[!] Desynced Replay at Game Time: ")
                    .append(formatTicksToTime(desyncResult.tick())).append("\n");
        }

        if (!commonArmy.equalsIgnoreCase(OFF_STRING) && !commonArmy.equalsIgnoreCase("Not Found")) {
            report.append("[!] Non-Default Common Army: ").append(commonArmy).append("\n");
        }

        Map<String, String> replayNamesByUserId = replayNamesByOwnerId(armies);
        PlayerFX reporter = moderationReport.getReporter();
        if (reporter != null) {
            Set<String> teamNames = metadata.getTeams().values().stream()
                    .flatMap(List::stream)
                    .collect(Collectors.toSet());
            Set<String> chatNames = replayDataParser.getChatMessages().stream()
                    .map(ChatMessage::getSender)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            reporterNameInfo(reporter, replayNamesByUserId, teamNames, chatNames, () -> previousNamesOf(reporter))
                    .ifPresent(line -> report.append(line).append("\n"));
        }
        for (PlayerFX offender : moderationReport.getReportedUsers()) {
            renamedInfo("Offender", offender, replayNamesByUserId)
                    .ifPresent(line -> report.append(line).append("\n"));
        }

        report.append("\nHost: ").append(metadata.getHost()).append("\n")
                .append("Victory Condition: ").append(DEMORALIZATION.equalsIgnoreCase(String.valueOf(victoryCondition)) ? ASSASSINATION : victoryCondition).append("\n")
                .append("Share Condition: ").append(shareCondition).append("\n")
                .append("Number of Players: ").append(metadata.getNumPlayers()).append("\n")
                .append("Teams:\n").append(formatTeams(metadata.getTeams())).append("\n")
                .append("Map Name: ").append(metadata.getMapname()).append("\n")
                .append("Game Total Time: ").append(formattedTotalTime).append("\n\n");

        return report.toString();
    }

    private String formatTeams(Map<String, List<String>> teams) {
        StringBuilder formattedTeams = new StringBuilder();
        teams.forEach((teamNumber, players) -> {
            formattedTeams.append("Team ").append(teamNumber).append(": ").append(String.join(", ", players)).append("\n");
        });
        return formattedTeams.toString();
    }

    private String formatGameTotalTime(double totalTime) {
        int totalSeconds = (int) totalTime;
        int hours = totalSeconds / 3600;
        int remainder = totalSeconds % 3600;
        int minutes = remainder / 60;
        int seconds = remainder % 60;

        return String.format("%02d:%02d:%02d", hours, minutes, seconds);
    }

    private String filterAndAppendChatLog(String chatLog) throws IOException {
        StringBuilder filteredChatLog = new StringBuilder();
        BufferedReader bufReader = new BufferedReader(new StringReader(chatLog));

        String chatLine;
        int lineNum = 0;

        while ((chatLine = bufReader.readLine()) != null) {
            if (!localPreferences.getTabReports().isShowNotifyChatMessages() && isNotifyChatMessage(chatLine)) {
                continue;
            }
            lineNum++;
            filteredChatLog.append("#").append(lineNum).append(" ").append(chatLine).append("\n");
        }

        return filteredChatLog.toString();
    }

    private static final Pattern NOTIFY_CHAT_MESSAGE_PATTERN = Pattern.compile(
            "(?i)(?:can you )?give me (?:some )?(?:mass|energy)|give me one engineer|"
                    + "(?:→|to) notify:|(?:→|to) allies: sent (?:mass|energy)|sent (?:mass|energy) [0-9]|"
                    + "starting tech [123].*(?:upgrade|cancelled)|t[123] done!");

    private static boolean isNotifyChatMessage(String message) {
        if (message == null) {
            return false;
        }
        return NOTIFY_CHAT_MESSAGE_PATTERN.matcher(message).find();
    }

    public void onCreateReportForumReporterButton() throws IOException {
        openForumSearch(createReportForumReporterButton.getId());
    }

    public void onCreateReportForumOffenderButton() throws IOException {
        openForumSearch(createReportForumOffenderButton.getId());
    }

    private void openForumSearch(String userId) throws IOException {
        if (userId == null || userId.isBlank()) {
            return;
        }

        String url = "https://forum.faforever.com/search?term=" + userId +
                "&in=titlesposts&matchWords=all&sortBy=relevance&sortDirection=desc&showAs=posts";

        String browser = String.valueOf(localPreferences.getUi().getBrowserComboBox());

        if ("selectBrowser".equalsIgnoreCase(browser)) {
            browser = ViewHelper.promptForBrowserSelection(localPreferences);
            if (browser == null) {
                return;
            }
        }

        // Use Desktop.browse() when available to avoid command injection risks
        try {
            if (!GraphicsEnvironment.isHeadless() && Desktop.isDesktopSupported()
                    && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
            } else {
                // Fallback to ProcessBuilder with strict validation for Windows-specific browser launch
                List<String> allowedBrowsers = Arrays.asList("chrome", "firefox", "Microsoft Edge", "edge", "msedge", "iexplore");
                String lowerBrowser = browser.toLowerCase();

                boolean isAllowed = allowedBrowsers.stream().anyMatch(allowed -> lowerBrowser.contains(allowed.toLowerCase()));

                if (!isAllowed) {
                    log.warn("Browser not in allow-list: {}", browser);
                    throw new SecurityException("Browser not permitted: " + browser);
                }

                ProcessBuilder pb;
                if ("Microsoft Edge".equalsIgnoreCase(browser)) {
                    pb = new ProcessBuilder("cmd", "/c", "start", "microsoft-edge:" + url);
                } else {
                    pb = new ProcessBuilder("cmd", "/c", "start", browser, url);
                }
                pb.start();
            }
        } catch (Exception e) {
            log.error("Failed to open forum URL in browser", e);
            throw new IOException("Failed to open forum URL", e);
        }
    }

    private record DateRange(OffsetDateTime start, OffsetDateTime end) {
    }

    private DateRange getDateRange(String period) {
        LocalDate now = LocalDate.now();
        OffsetDateTime start;
        OffsetDateTime end;

        switch (period) {
            case "THIS_WEEK" -> {
                start = now.with(DayOfWeek.MONDAY).atStartOfDay().atOffset(ZoneOffset.UTC);
                end = now.with(DayOfWeek.SUNDAY).atTime(23, 59, 59).atOffset(ZoneOffset.UTC);
            }
            case "LAST_WEEK" -> {
                start = now.minusWeeks(1).with(DayOfWeek.MONDAY).atStartOfDay().atOffset(ZoneOffset.UTC);
                end = now.minusWeeks(1).with(DayOfWeek.SUNDAY).atTime(23, 59, 59).atOffset(ZoneOffset.UTC);
            }
            case "THIS_MONTH" -> {
                start = now.withDayOfMonth(1).atStartOfDay().atOffset(ZoneOffset.UTC);
                end = now.withDayOfMonth(now.lengthOfMonth()).atTime(23, 59, 59).atOffset(ZoneOffset.UTC);
            }
            case "LAST_MONTH" -> {
                LocalDate lastMonth = now.minusMonths(1);
                start = lastMonth.withDayOfMonth(1).atStartOfDay().atOffset(ZoneOffset.UTC);
                end = lastMonth.withDayOfMonth(lastMonth.lengthOfMonth()).atTime(23, 59, 59).atOffset(ZoneOffset.UTC);
            }
            default -> throw new IllegalArgumentException("Invalid period: " + period);
        }
        return new DateRange(start, end);
    }

    private void updateModeratorStatistics() {
        log.trace("Updating moderator statistics...");
        DateRange lastWeek = getDateRange("LAST_WEEK");
        DateRange thisWeek = getDateRange("THIS_WEEK");
        DateRange lastMonth = getDateRange("LAST_MONTH");
        DateRange thisMonth = getDateRange("THIS_MONTH");

        List<ModeratorActivity> lastWeekActivity = getModeratorActivityForDateRange(lastWeek.start(), lastWeek.end());
        List<ModeratorActivity> thisWeekActivity = getModeratorActivityForDateRange(thisWeek.start(), thisWeek.end());
        List<ModeratorActivity> lastMonthActivity = getModeratorActivityForDateRange(lastMonth.start(), lastMonth.end());
        List<ModeratorActivity> thisMonthActivity = getModeratorActivityForDateRange(thisMonth.start(), thisMonth.end());

        updateText(moderatorStatisticsLastWeekText, "Last Week", lastWeekActivity);
        updateText(moderatorStatisticsThisWeekText, "This Week", thisWeekActivity);
        updateText(moderatorStatisticsLastMonthText, "Last Month", lastMonthActivity);
        updateText(moderatorStatisticsThisMonthText, "This Month", thisMonthActivity);
    }

    private void updateText(Text textPane, String period, List<ModeratorActivity> activities) {
        log.trace("Updating {} moderator statistics...", period);
        textPane.setText(ModeratorStatisticsFormatter.formatStatistics(period, activities));
    }

    private List<ModeratorActivity> getModeratorActivityForDateRange(OffsetDateTime start, OffsetDateTime end) {
        Map<String, Long> completedReports = cachedReports.stream()
                .filter(report -> report.getUpdateTime() != null &&
                        report.getUpdateTime().isAfter(start) &&
                        report.getUpdateTime().isBefore(end) &&
                        report.getReportStatus() == ModerationReportStatus.COMPLETED &&
                        report.getLastModerator() != null)
                .collect(Collectors.groupingBy(
                        report -> report.getLastModerator().getRepresentation(),
                        Collectors.counting()
                ));

        Map<String, Long> discardedReports = cachedReports.stream()
                .filter(report -> report.getUpdateTime() != null &&
                        report.getUpdateTime().isAfter(start) &&
                        report.getUpdateTime().isBefore(end) &&
                        report.getReportStatus() == ModerationReportStatus.DISCARDED &&
                        report.getLastModerator() != null)
                .collect(Collectors.groupingBy(
                        report -> report.getLastModerator().getRepresentation(),
                        Collectors.counting()
                ));

        Set<String> allModerators = new HashSet<>();
        allModerators.addAll(completedReports.keySet());
        allModerators.addAll(discardedReports.keySet());

        return allModerators.stream()
                .map(moderator -> new ModeratorStatisticsFormatter.ModeratorActivity(
                        moderator,
                        completedReports.getOrDefault(moderator, 0L),
                        discardedReports.getOrDefault(moderator, 0L)
                ))
                .collect(Collectors.toList());
    }

    @FXML
    private void updateModeratorQuotas() {
        DateRange lastWeek = getDateRange("LAST_WEEK");
        DateRange thisWeek = getDateRange("THIS_WEEK");
        String quotaInput = quotaUserInputTextField.getText();
        int quota;
        try {
            quota = Integer.parseInt(quotaInput);
        } catch (NumberFormatException e) {
            quotaResultModeratorsText.setText("Please enter a valid number for the quota.");
            return;
        }

        List<ModeratorActivity> lastWeekActivity = getModeratorActivityForDateRange(lastWeek.start(), lastWeek.end());
        List<ModeratorActivity> thisWeekActivity = getModeratorActivityForDateRange(thisWeek.start(), thisWeek.end());

        quotaResultModeratorsText.setText(ModeratorStatisticsFormatter.formatQuotas(lastWeekActivity, thisWeekActivity, quota));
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

    public void refreshManualReplayLookupVisibility() {
        boolean visible = localPreferences.getTabReports().isEnableManualReplayLookupCheckBox();
        manualReplayLookupInfoText.setVisible(visible);
        manualReplayLookupInfoText.setManaged(visible);
        getModeratorEventsForReplayIdTextField.setVisible(visible);
        getModeratorEventsForReplayIdTextField.setManaged(visible);
        getModeratorEventsReplayIdButton.setVisible(visible);
        getModeratorEventsReplayIdButton.setManaged(visible);
    }

    private void refreshCopyButtonVisibility() {
        LocalPreferences.TabReports tabReports = localPreferences.getTabReports();
        showNode(copyChatLogButton, tabReports.isShowCopyChatLogButtonCheckBox());
        showNode(copyChatLogButtonOffenderOnly, tabReports.isShowCopyChatOffenderButtonCheckBox());
        showNode(copyModeratorEventsButton, tabReports.isShowCopyModeratorEventsButtonCheckBox());
        showNode(copyAllForAiButton, tabReports.isShowCopyAllForAiButtonCheckBox());
    }

    private static void showNode(javafx.scene.Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private void refreshOpenLogsInNotepadPlusPlusVisibility() {
        boolean visible = localPreferences.getTabReports().isShowOpenLogsInNotepadPlusPlusButtonCheckBox();
        openLogsInNotepadPlusPlusButton.setVisible(visible);
        openLogsInNotepadPlusPlusButton.setManaged(visible);
        openLogsInNotepadPlusPlusButton.setDisable(
                copyChatLogButton.getId() == null || copyChatLogButton.getId().isBlank()
                        || copyModeratorEventsButton.getId() == null || copyModeratorEventsButton.getId().isBlank());
    }

    public void refreshReportPlayerRoleButtonText() {
        if (currentlySelectedItemNotNull == null) {
            copyReporterIdButton.setText(formatPlayerRoleButtonText("Reporter", "Reporter n/a"));
            styleReportAccountButton(copyReporterIdButton, "Reporter");
            copyReportedUserIdButton.setText(formatPlayerRoleButtonText("Offender", "Reported User n/a"));
            styleReportAccountButton(copyReportedUserIdButton, "Offender");
            refreshReportForumSearchRoleButtonStyles();
            return;
        }

        String reporterRepresentation = currentlySelectedItemNotNull.getReporter() == null
                ? "Reporter n/a"
                : currentlySelectedItemNotNull.getReporter().getRepresentation();
        copyReporterIdButton.setText(formatPlayerRoleButtonText("Reporter", reporterRepresentation));
        styleReportAccountButton(copyReporterIdButton, "Reporter");

        Collection<PlayerFX> reportedUsers = currentlySelectedItemNotNull.getReportedUsers();
        if (reportedUsers == null || reportedUsers.isEmpty()) {
            copyReportedUserIdButton.setText(formatPlayerRoleButtonText("Offender", "Reported User n/a"));
            styleReportAccountButton(copyReportedUserIdButton, "Offender");
        } else {
            for (PlayerFX offender : reportedUsers) {
                copyReportedUserIdButton.setText(formatPlayerRoleButtonText("Offender", offender.getRepresentation()));
                styleReportAccountButton(copyReportedUserIdButton, "Offender");
            }
        }
        refreshReportForumSearchRoleButtonStyles();
    }

    public void selectReportSettingsTab() {
        reportDetailsTabPane.getSelectionModel().select(reportSettingsTab);
    }

    private void refreshReportForumSearchRoleButtonStyles() {
        styleReportAccountButton(createReportForumReporterButton, "Reporter");
        styleReportAccountButton(createReportForumOffenderButton, "Offender");
    }

    private void styleReportAccountButton(Button button, String role) {
        button.setGraphic(null);
        button.setContentDisplay(ContentDisplay.TEXT_ONLY);
        button.setStyle(getReportAccountRoleTextStyle(role));
    }

    private String formatPlayerRoleButtonText(String role, String playerText) {
        if (!localPreferences.getTabReports().isShowReportPlayerRoleLabelsCheckBox()) {
            return playerText;
        }

        return role + ":\n" + playerText;
    }

    public static void saveSplitPanePositions(SplitPane splitPane, LocalPreferences localPreferences) {
        if (splitPane == null || localPreferences == null) return;

        List<Double> positions = splitPane.getDividers().stream()
                .map(SplitPane.Divider::getPosition)
                .collect(Collectors.toList());

        localPreferences.getTabReports().setRootSplitPaneDividerPositionsTabReports(positions);
        log.debug("Saved SplitPane positions: {}", positions);
    }

    public static void loadSplitPanePositions(SplitPane splitPane, LocalPreferences localPreferences) {
        if (splitPane == null || localPreferences == null) return;

        List<Double> positions = localPreferences.getTabReports().getRootSplitPaneDividerPositionsTabReports();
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

}
