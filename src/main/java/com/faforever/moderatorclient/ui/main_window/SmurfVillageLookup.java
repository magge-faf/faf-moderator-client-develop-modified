package com.faforever.moderatorclient.ui.main_window;

import com.faforever.moderatorclient.api.FafApiCommunicationService;
import com.faforever.moderatorclient.api.domain.UserService;
import com.faforever.moderatorclient.config.ApplicationPaths;
import com.faforever.moderatorclient.ui.ViewHelper;
import com.faforever.moderatorclient.ui.domain.PlayerFX;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientResponseException;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Smurf Village: finds accounts sharing a hardware id or the IP with a checked account and follows them
 * recursively. Holds the state of a run (values already checked, pause, stop and cancel, the threshold
 * prompt gate, the auto-continue list) and reaches the user tab only through {@link View}, so it has no
 * JavaFX dependency. Single lookups, bulk checks and the recent-accounts check all run through here.
 */
@Slf4j
final class SmurfVillageLookup {

    /** What the lookup needs from the screen. Every method may be called from a lookup worker thread. */
    interface View {
        void appendLog(String text);

        void showProcessingPlayer(String playerId);

        void showProcessingItem(String text);

        /** The checked account or a related account, to list in the user table. */
        void addAccount(PlayerFX player);

        /** Asks how to handle a value with more than {@code threshold} related accounts; blocks until answered. */
        ThresholdChoice askThreshold(String displayName, String value, int threshold) throws InterruptedException;

        /** Shows all accounts {@code loader} finds for one value; blocks until the window is closed. */
        void showRelatedAccounts(Supplier<List<PlayerFX>> loader, String displayName, String value,
                                 AtomicInteger loadedCount) throws InterruptedException;

        /** @return whether the value is on the exclusion list now; false if saving failed */
        boolean saveExcludedItem(Map<String, Object> excludedItem);

        /** The lookup was cancelled while paused and runs again; the pause control should show "Pause". */
        void pauseCleared();
    }

    /** How a bulk run ended, for its summary line. */
    record BulkResult(boolean cancelled, boolean refreshSaveFailed) {
    }

    enum ThresholdChoice {
        EXCLUDE,
        CONTINUE,
        CONTINUE_ALWAYS,
        SHOW_ACCOUNTS,
        CANCEL
    }

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    /** Separates property and value in an auto-continue key; cannot occur in either. */
    private static final char AUTO_CONTINUE_KEY_SEPARATOR = '\u0000';

    private final UserService userService;
    private final View view;
    private final File excludedItemsFile;
    /** Also the lock for its writes: one file shared by every lookup in the client. */
    private final File autoContinueThresholdFile;

    private final Set<String> checkedAccounts = ConcurrentHashMap.newKeySet();
    /**
     * Values claimed in this run, per attribute: the claim completes with true once the value was queried, and
     * is removed and completes with false when its query failed or was cancelled, so another account can query
     * it. A worker never waits on a claim while it holds an unsettled claim itself, so workers cannot deadlock.
     */
    private final Map<SmurfLookupAttribute, Map<String, CompletableFuture<Boolean>>> valueClaims =
            new EnumMap<>(SmurfLookupAttribute.class);
    /** One run at a time: a second run would reset the first one's checked values and stop state. */
    private final java.util.concurrent.atomic.AtomicBoolean runActive = new java.util.concurrent.atomic.AtomicBoolean();
    private final Set<String> autoContinueThresholdKeys = ConcurrentHashMap.newKeySet();
    /** Collects one account's log on its worker thread, so parallel lookups print whole blocks. */
    private final ThreadLocal<StringBuilder> logBuffer = new ThreadLocal<>();

    private final Object pauseLock = new Object();
    private final Object thresholdPromptLock = new Object();
    private volatile boolean paused;
    private volatile boolean cancelRequested;
    private volatile boolean thresholdPromptOpen;
    /** The "[cancelled]" notice was shown for the current run; parallel workers do not each repeat it. */
    private final java.util.concurrent.atomic.AtomicBoolean cancelNoticeShown = new java.util.concurrent.atomic.AtomicBoolean();
    private volatile SmurfLookupSettings settings = SmurfLookupSettings.defaults();
    private volatile int workerCount = 1;

    SmurfVillageLookup(UserService userService, View view) {
        this(userService, view, ApplicationPaths.resolveConfigurationDirectory());
    }

    /** @param configurationDirectory where excluded_items.json and the auto-continue list are kept */
    SmurfVillageLookup(UserService userService, View view, Path configurationDirectory) {
        this.userService = userService;
        this.view = view;
        this.excludedItemsFile = configurationDirectory.resolve("excluded_items.json").toFile();
        this.autoContinueThresholdFile = configurationDirectory.resolve("auto_continue_threshold_values.json").toFile();
        for (SmurfLookupAttribute attribute : SmurfLookupAttribute.values()) {
            valueClaims.put(attribute, new ConcurrentHashMap<>());
        }
        loadAutoContinueThresholdValues();
    }

    // --- run control -------------------------------------------------------------------------------------

    /** Settings and worker count for the next run. */
    void configure(SmurfLookupSettings settings, int workerCount) {
        this.settings = settings;
        this.workerCount = Math.max(1, workerCount);
    }

    /** Forgets the accounts and values checked so far and lifts a pause. */
    void reset() {
        checkedAccounts.clear();
        valueClaims.values().forEach(claims -> {
            // Nothing should wait on these between runs; complete them anyway so no waiter can hang.
            claims.values().forEach(claim -> claim.complete(false));
            claims.clear();
        });
        paused = false;
    }

    /**
     * Starts a run and clears the previous run's stop and cancel; call {@link #endRun()} when it is over.
     *
     * @return false if a run is still active; then nothing changes and the caller must not start
     */
    boolean tryBeginRun() {
        if (!runActive.compareAndSet(false, true)) {
            return false;
        }
        cancelRequested = false;
        cancelNoticeShown.set(false);
        return true;
    }

    void endRun() {
        runActive.set(false);
    }

    /** @return whether the lookup is paused now */
    boolean togglePause() {
        boolean nowPaused;
        synchronized (pauseLock) {
            paused = !paused;
            nowPaused = paused;
            if (!paused) {
                pauseLock.notifyAll();
            }
        }
        // Straight to the log, once: a worker's own log only appears when its account is done.
        view.appendLog(nowPaused
                ? "\n[paused] Requests already sent finish; the rest waits for Resume.\n"
                : "\n[resumed]\n");
        return nowPaused;
    }

    /**
     * Ends the run: workers waiting for a pause, a threshold prompt or the API request budget wake up and send
     * nothing more. Requests already sent are not interrupted and complete.
     */
    void stop() {
        requestStop();
    }

    /** "Cancel Process" in the threshold prompt: ends the run like {@link #stop()}. */
    private void cancelFromPrompt() {
        if (requestStop()) {
            view.pauseCleared();
        }
    }

    /** @return whether the run was paused */
    private boolean requestStop() {
        boolean wasPaused;
        synchronized (pauseLock) {
            wasPaused = paused;
            paused = false;
            cancelRequested = true;
            pauseLock.notifyAll();
        }
        synchronized (thresholdPromptLock) {
            thresholdPromptLock.notifyAll();
        }
        FafApiCommunicationService.wakeRequestBudgetWaiters();
        return wasPaused;
    }

    boolean isCancelRequested() {
        return cancelRequested;
    }

    /** Whether {@code throwable} only reports that the user stopped the lookup. */
    boolean isUserCancellation(Throwable throwable) {
        if (!cancelRequested && !Thread.currentThread().isInterrupted()) return false;
        for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
            if (cause instanceof InterruptedException) return true;
        }
        return Thread.currentThread().isInterrupted() || cancelRequested;
    }

    // --- lookups -----------------------------------------------------------------------------------------

    /**
     * Checks one account and, unless only the first layer is wanted, every related account it leads to.
     *
     * @param knownPlayer the account if the caller already holds it with its hardware ids, so it is not
     *                    fetched again; {@code null} to fetch it
     */
    void lookup(String playerId, PlayerFX knownPlayer) {
        runStoppable(() -> {
            String lookupOutput = captureOutput(() -> lookupAccount(playerId, knownPlayer));
            if (!lookupOutput.isEmpty()) {
                output(lookupOutput);
            }
        });
    }

    /** Runs {@code action} with its API requests refused once the run is stopped, even while they wait for the budget. */
    private void runStoppable(Runnable action) {
        FafApiCommunicationService.runCancellable(() -> cancelRequested, action);
    }

    /**
     * Checks {@code userIds} with the configured number of users in flight at once. Every API call still goes
     * through the client-wide request limit, so more workers only keep that budget busy instead of idling on
     * one response at a time. Each user's log is buffered on its worker thread and appended as one block, the
     * already-checked values are shared so a value is queried once per run, and threshold prompts are shown
     * one at a time while the other workers wait.
     *
     * @param saveToSmurfManagement also refresh each user's entry in smurf_management.json (one write at the end)
     * @param progress              receives the progress text in order, on the worker threads
     */
    BulkResult runBulk(Set<String> userIds, boolean saveToSmurfManagement, AtomicInteger processedCount,
                       Consumer<String> progress, BooleanSupplier taskCancelled) throws InterruptedException {
        Map<String, PlayerFX> accounts = new LinkedHashMap<>();
        userIds.forEach(userId -> accounts.put(userId, null));
        return runBulk(accounts, saveToSmurfManagement, processedCount, progress, taskCancelled, ignored -> {});
    }

    /**
     * Like {@link #runBulk(Set, boolean, AtomicInteger, Consumer, BooleanSupplier)} for accounts the caller may
     * already hold (map values; {@code null} to fetch the account).
     *
     * @param onChecked called on the worker thread after each account was checked, with its map entry
     */
    BulkResult runBulk(Map<String, PlayerFX> accounts, boolean saveToSmurfManagement, AtomicInteger processedCount,
                       Consumer<String> progress, BooleanSupplier taskCancelled,
                       Consumer<Map.Entry<String, PlayerFX>> onChecked) throws InterruptedException {
        int total = accounts.size();
        int workers = Math.max(1, Math.min(workerCount, total));
        Map<String, PlayerFX> refreshedPlayers = new ConcurrentHashMap<>();
        Object progressLock = new Object();
        boolean refreshSaveFailed = false;
        progress.accept("Processing " + total + " users with " + workers + " worker(s)...");

        AtomicInteger threadNumber = new AtomicInteger();
        ExecutorService executor = Executors.newFixedThreadPool(workers, runnable -> {
            Thread thread = new Thread(runnable, "bulk-smurf-lookup-" + threadNumber.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
        try {
            for (Map.Entry<String, PlayerFX> account : accounts.entrySet()) {
                String userId = account.getKey();
                executor.execute(() -> {
                    if (taskCancelled.getAsBoolean() || cancelRequested) {
                        return;
                    }
                    try {
                        runStoppable(() -> {
                            if (saveToSmurfManagement && waitUntilLookupMayContinue()) {
                                PlayerFX playerFX = findFullAccount(userId);
                                if (playerFX != null) {
                                    refreshedPlayers.put(userId, playerFX);
                                }
                            }
                            lookup(userId, account.getValue());
                        });
                        onChecked.accept(account);
                    } catch (RuntimeException e) {
                        if (!isUserCancellation(e)) {
                            log.error("Error processing user ID {}", userId, e);
                        }
                    }
                    // Count and publish together, so a slower worker cannot show an older count after a newer one.
                    synchronized (progressLock) {
                        int processed = processedCount.incrementAndGet();
                        progress.accept(processed + "/" + total + " users processed (" + workers + " worker(s))...");
                    }
                });
            }
            executor.shutdown();
            while (!executor.awaitTermination(200, TimeUnit.MILLISECONDS)) {
                if (taskCancelled.getAsBoolean() && !cancelRequested) {
                    // Workers are not interrupted: queued ones return at once, waiting ones wake and send
                    // nothing, and a request already on the wire still completes.
                    requestStop();
                }
            }
        } finally {
            executor.shutdownNow();
            if (!refreshedPlayers.isEmpty()) {
                refreshSaveFailed = !ViewHelper.refreshExistingPlayers(refreshedPlayers,
                        SmurfManagementController.SMURF_MANAGEMENT_USERS_JSON_PATH, "Updated by Run Smurf Management");
            }
        }
        return new BulkResult(cancelRequested, refreshSaveFailed);
    }

    private void lookupAccount(String playerId, PlayerFX knownPlayer) {
        if (cancelRequested) {
            showCancelNotice();
            return;
        }

        output(String.format("\n== Checking PlayerID: %s ==", playerId));
        view.showProcessingPlayer(playerId);

        SmurfLookupSettings currentSettings = settings;
        if (!checkedAccounts.add(playerId)) {
            if (!currentSettings.suppressCleanOutput()) {
                output("\n[skip] already checked account: " + playerId);
            }
            return;
        }

        List<PlayerFX> userFoundList;
        if (knownPlayer != null && playerId.equals(knownPlayer.getId())) {
            userFoundList = List.of(knownPlayer);
        } else {
            if (!waitUntilLookupMayContinue()) {
                showCancelNotice();
                return;
            }
            userFoundList = userService.findUsersForSmurfLookup("id", List.of(playerId), Integer.MAX_VALUE);
        }
        PlayerFX currentPlayer = userFoundList.isEmpty() ? null : userFoundList.getFirst();

        // Load excluded items once for the entire attribute scan
        List<Map<String, Object>> excludedItems = loadExcludedItems();

        Map<SmurfLookupAttribute, Set<String>> candidates = new EnumMap<>(SmurfLookupAttribute.class);
        for (SmurfLookupAttribute attribute : SmurfLookupAttribute.values()) {
            if (!attribute.isEnabled(currentSettings)) {
                continue;
            }
            Set<String> values = new LinkedHashSet<>();
            userFoundList.forEach(user -> values.addAll(attribute.values(user)));
            if (!values.isEmpty()) {
                candidates.put(attribute, values);
            }
        }

        // Related accounts as returned by the attribute lookups; they already carry their hardware ids,
        // so the recursive check below does not fetch them again.
        Map<String, PlayerFX> relatedAccounts = new LinkedHashMap<>();

        // Values another worker was querying are taken over if that query fails, so none is lost.
        Map<SmurfLookupAttribute, Set<String>> pendingElsewhere =
                lookupUnclaimedValues(candidates, relatedAccounts, currentPlayer, excludedItems);
        while (!pendingElsewhere.isEmpty() && !cancelRequested && awaitClaims(pendingElsewhere)) {
            pendingElsewhere = lookupUnclaimedValues(pendingElsewhere, relatedAccounts, currentPlayer, excludedItems);
        }

        if (cancelRequested) {
            showCancelNotice();
            return;
        }

        if (!relatedAccounts.isEmpty()) {
            output("\n" + playerId + " → related: " + new ArrayList<>(relatedAccounts.keySet()) + "\n");
        } else if (!currentSettings.suppressCleanOutput()) {
            output("\n→ no related accounts\n");
        }

        if (currentSettings.catchFirstLayerOnly()) {
            log.trace("Smurf tracing is disabled.");
            return;
        }

        for (Map.Entry<String, PlayerFX> related : relatedAccounts.entrySet()) {
            if (cancelRequested) {
                showCancelNotice();
                return;
            }
            lookupAccount(related.getKey(), related.getValue());
        }
    }

    /**
     * Claims and queries the {@code candidates} no other account has claimed yet, then settles those claims.
     *
     * @return the candidates another account is querying right now; wait for them with {@link #awaitClaims}
     */
    private Map<SmurfLookupAttribute, Set<String>> lookupUnclaimedValues(
            Map<SmurfLookupAttribute, Set<String>> candidates, Map<String, PlayerFX> relatedAccounts,
            PlayerFX currentPlayer, List<Map<String, Object>> excludedItems) {
        Map<SmurfLookupAttribute, Set<String>> valuesByAttribute = new EnumMap<>(SmurfLookupAttribute.class);
        Map<SmurfLookupAttribute, Set<String>> pendingElsewhere = new EnumMap<>(SmurfLookupAttribute.class);
        Set<SmurfLookupAttribute> completedAttributes = EnumSet.noneOf(SmurfLookupAttribute.class);
        try {
            candidates.forEach((attribute, values) -> {
                Set<String> pending = new LinkedHashSet<>();
                Set<String> toProcess = filterLookupValues(values, attribute, excludedItems, pending);
                if (!toProcess.isEmpty()) {
                    valuesByAttribute.put(attribute, toProcess);
                }
                if (!pending.isEmpty()) {
                    pendingElsewhere.put(attribute, pending);
                }
            });
            if (!cancelRequested) {
                lookupAttributes(valuesByAttribute, relatedAccounts, currentPlayer, excludedItems, completedAttributes);
            }
        } finally {
            // Settle every claim taken above before this worker waits on anyone else's.
            valuesByAttribute.forEach((attribute, values) ->
                    settleClaims(attribute, values, completedAttributes.contains(attribute)));
        }
        return pendingElsewhere;
    }

    /** Completes this worker's claims: kept when queried, handed back when the query failed or was cancelled. */
    private void settleClaims(SmurfLookupAttribute attribute, Set<String> values, boolean queried) {
        Map<String, CompletableFuture<Boolean>> claims = valueClaims.get(attribute);
        for (String value : values) {
            CompletableFuture<Boolean> claim = claims.get(value);
            if (claim == null) continue;
            if (!queried) {
                claims.remove(value, claim);
            }
            claim.complete(queried);
        }
    }

    /** Waits until other accounts' claims on {@code values} are settled; false if interrupted. */
    private boolean awaitClaims(Map<SmurfLookupAttribute, Set<String>> values) {
        try {
            for (Map.Entry<SmurfLookupAttribute, Set<String>> entry : values.entrySet()) {
                Map<String, CompletableFuture<Boolean>> claims = valueClaims.get(entry.getKey());
                for (String value : entry.getValue()) {
                    CompletableFuture<Boolean> claim = claims.get(value);
                    if (claim != null) {
                        claim.get();
                    }
                }
            }
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (java.util.concurrent.ExecutionException e) {
            return true; // claims are only completed normally
        }
    }

    /**
     * Claims the values not yet claimed in this run, dropping values already queried and values on the exclusion
     * list (logging the excluded ones).
     *
     * @param pendingElsewhere receives values another account claimed but has not finished querying
     */
    private Set<String> filterLookupValues(Set<String> items, SmurfLookupAttribute attribute,
                                           List<Map<String, Object>> excludedItems, Set<String> pendingElsewhere) {
        Map<String, CompletableFuture<Boolean>> claims = valueClaims.get(attribute);
        Set<String> toProcess = new LinkedHashSet<>();
        for (String item : items) {
            if (item == null || item.isBlank()) continue;
            CompletableFuture<Boolean> claim = new CompletableFuture<>();
            CompletableFuture<Boolean> existing;
            // A claim handed back (false) between the lookup and the check is gone from the map: claim again.
            while ((existing = claims.putIfAbsent(item, claim)) != null && Boolean.FALSE.equals(existing.getNow(null))) {
                claims.remove(item, existing);
            }
            if (existing != null) {
                if (existing.isDone()) {
                    log.debug("Ignoring duplicate: {} [{}] already processed.", attribute.type(), item);
                } else {
                    pendingElsewhere.add(item);
                }
                continue;
            }
            boolean excluded = excludedItems.stream().anyMatch(excludedItem -> {
                Object excludedValue = excludedItem.get(attribute.property());
                return excludedValue != null && item.equals(String.valueOf(excludedValue));
            });
            if (excluded) {
                claim.complete(true); // settled: no account queries it in this run
                if (!settings.suppressExcludedItems()) {
                    output(String.format("\n[excluded] [%s] = [%s] (in excluded_items.json, skipping)",
                            attribute.displayName(), item));
                }
            } else {
                toProcess.add(item);
            }
        }
        return toProcess;
    }

    /**
     * Looks up all attributes of one account. With more than one attribute left this is a single request that
     * ORs them, instead of one request per attribute; the matches are then grouped back per attribute from the
     * returned accounts' own hardware ids, so the output and the per-attribute threshold handling stay the same.
     * Falls back to one request per attribute when the combined result may be incomplete (probe cap reached, an
     * account that matches no queried value, or the server rejecting the combined query).
     */
    private void lookupAttributes(Map<SmurfLookupAttribute, Set<String>> valuesByAttribute,
                                  Map<String, PlayerFX> relatedAccounts, PlayerFX currentPlayer,
                                  List<Map<String, Object>> excludedItems, Set<SmurfLookupAttribute> completed) {
        if (valuesByAttribute.isEmpty() || cancelRequested) return;
        if (valuesByAttribute.size() == 1) {
            Map.Entry<SmurfLookupAttribute, Set<String>> only = valuesByAttribute.entrySet().iterator().next();
            lookupAttributeValues(only.getValue(), only.getKey(), relatedAccounts, currentPlayer, excludedItems, completed);
            return;
        }

        int valueCount = valuesByAttribute.values().stream().mapToInt(Set::size).sum();
        view.showProcessingItem(valuesByAttribute.size() + " attributes: [" + valueCount + " value(s)]");
        if (!waitUntilLookupMayContinue()) {
            return;
        }

        int probeLimit = probeLimit(currentPlayer);
        int cap = probeLimit == Integer.MAX_VALUE
                ? Integer.MAX_VALUE
                : (int) Math.min((long) probeLimit * valuesByAttribute.size(), Integer.MAX_VALUE - 1L);
        Map<String, Set<String>> valuesByProperty = new LinkedHashMap<>();
        valuesByAttribute.forEach((attribute, values) -> valuesByProperty.put(attribute.property(), values));
        List<PlayerFX> users;
        try {
            users = userService.findUsersForSmurfLookupAnyOf(valuesByProperty, cap);
        } catch (RestClientResponseException e) {
            log.debug("Combined smurf lookup failed ({}), using one request per attribute", e.getStatusCode());
            users = null;
        } catch (RuntimeException e) {
            if (isUserCancellation(e)) return;
            throw e;
        }

        String currentPlayerId = currentPlayer != null ? currentPlayer.getId() : null;
        Map<SmurfLookupAttribute, List<PlayerFX>> matchesByAttribute = users == null || users.size() >= cap
                ? null
                : SmurfVillageMatching.groupByMatchedAttribute(users, valuesByAttribute, currentPlayerId);
        if (matchesByAttribute == null) {
            if (users != null) {
                log.debug("Combined smurf lookup may be incomplete, using one request per attribute");
            }
            for (Map.Entry<SmurfLookupAttribute, Set<String>> entry : valuesByAttribute.entrySet()) {
                if (cancelRequested) return;
                lookupAttributeValues(entry.getValue(), entry.getKey(), relatedAccounts, currentPlayer, excludedItems,
                        completed);
            }
            return;
        }

        for (Map.Entry<SmurfLookupAttribute, Set<String>> entry : valuesByAttribute.entrySet()) {
            if (cancelRequested) return;
            if (reportAttributeMatches(entry.getValue(), entry.getKey(), matchesByAttribute.get(entry.getKey()),
                    relatedAccounts, currentPlayer, excludedItems)) {
                completed.add(entry.getKey());
            }
        }
    }

    /** One attribute in one request, then reported. */
    private void lookupAttributeValues(Set<String> toProcess, SmurfLookupAttribute attribute,
                                       Map<String, PlayerFX> relatedAccounts, PlayerFX currentPlayer,
                                       List<Map<String, Object>> excludedItems, Set<SmurfLookupAttribute> completed) {
        if (toProcess.isEmpty() || cancelRequested) return;

        view.showProcessingItem(attribute.type() + ": [" + toProcess.size() + " value(s)]");
        if (!waitUntilLookupMayContinue()) {
            return;
        }

        List<PlayerFX> users;
        try {
            users = userService.findUsersForSmurfLookup(attribute.property(), toProcess, probeLimit(currentPlayer));
        } catch (HttpClientErrorException e) {
            output(String.format("\n[error] fetching users for [%s] batch: %s\n", attribute.displayName(), e.getMessage()));
            return;
        } catch (RuntimeException e) {
            if (isUserCancellation(e)) return;
            throw e;
        }

        if (reportAttributeMatches(toProcess, attribute, users, relatedAccounts, currentPlayer, excludedItems)) {
            completed.add(attribute);
        }
    }

    /**
     * Prints the accounts {@code users} found for one attribute's values and queues them for the related-account
     * check. Over the threshold, each value is looked up on its own so it can be excluded, continued or cancelled.
     *
     * @return whether every value was handled; false if the run was cancelled part way
     */
    private boolean reportAttributeMatches(Set<String> toProcess, SmurfLookupAttribute attribute, List<PlayerFX> users,
                                        Map<String, PlayerFX> relatedAccounts, PlayerFX currentPlayer,
                                        List<Map<String, Object>> excludedItems) {
        SmurfLookupSettings currentSettings = settings;
        String displayName = attribute.displayName();
        if (currentSettings.promptOnThreshold() && users.size() > currentSettings.threshold()) {
            // Batch exceeded threshold — fall back to per-value so each hot value
            // can be individually excluded, continued, or used to cancel.
            output(String.format("\n[%s] batch exceeded threshold (%d) - switching to per-value for exclusion control",
                    displayName, currentSettings.threshold()));
            for (String value : toProcess) {
                if (cancelRequested) return false;
                lookupSingleValue(value, attribute, relatedAccounts, currentPlayer, excludedItems);
            }
            return !cancelRequested;
        }

        boolean showMatchedValues = toProcess.size() > 1;
        List<PlayerFX> otherAccounts = SmurfVillageMatching.otherAccounts(users, idOf(currentPlayer));
        Set<String> headerValues = toProcess;
        if (currentSettings.suppressNoMatches() && showMatchedValues) {
            // Only the values that lead to another account; the rest would be "(no matches)" lines.
            headerValues = new LinkedHashSet<>();
            for (PlayerFX user : otherAccounts) {
                headerValues.addAll(SmurfVillageMatching.matchingValues(user, attribute, toProcess));
            }
        }
        reportAccounts(SmurfVillageMatching.lookupHeader(displayName, headerValues),
                otherAccounts, currentPlayer, relatedAccounts,
                user -> {
                    if (!showMatchedValues) return null;
                    List<String> matchedValues = SmurfVillageMatching.matchingValues(user, attribute, toProcess);
                    return matchedValues.isEmpty()
                            ? null
                            : String.format("\n      shared %s: %s", displayName, String.join(" | ", matchedValues));
                });
        return true;
    }

    /** One value of an attribute whose batch went over the threshold, with the threshold prompt. */
    private void lookupSingleValue(String value, SmurfLookupAttribute attribute, Map<String, PlayerFX> relatedAccounts,
                                   PlayerFX currentPlayer, List<Map<String, Object>> excludedItems) {
        if (cancelRequested) return;
        String property = attribute.property();
        String displayName = attribute.displayName();

        view.showProcessingItem(displayName + ": [" + value + "]");
        if (!waitUntilLookupMayContinue()) {
            return;
        }

        List<PlayerFX> foundUsers;
        try {
            foundUsers = userService.findUsersForSmurfLookup(property, List.of(value), probeLimit(currentPlayer));
        } catch (HttpClientErrorException e) {
            output(String.format("\n[error] fetching users for [%s] = [%s]: %s\n", displayName, value, e.getMessage()));
            return;
        } catch (RuntimeException e) {
            if (isUserCancellation(e)) return;
            throw e;
        }

        String currentPlayerId = idOf(currentPlayer);
        List<PlayerFX> otherAccounts = SmurfVillageMatching.otherAccounts(foundUsers, currentPlayerId);

        SmurfLookupSettings currentSettings = settings;
        if (currentSettings.promptOnThreshold() && otherAccounts.size() > currentSettings.threshold()) {
            ThresholdChoice choice = isAutoContinueThreshold(property, value)
                    ? ThresholdChoice.CONTINUE
                    : resolveThresholdChoice(value, attribute, otherAccounts.size(), currentPlayerId);
            switch (choice) {
                case CANCEL -> {
                    cancelFromPrompt();
                    return;
                }
                case EXCLUDE -> {
                    Map<String, Object> newExcluded = new LinkedHashMap<>();
                    newExcluded.put(property, value);
                    newExcluded.put("AddedOn", LocalDateTime.now().toString());
                    newExcluded.put("comment", String.format(
                            "Excluded by user prompt: more than %d related accounts found for [%s = %s]",
                            currentSettings.threshold(), property, value));
                    excludedItems.add(newExcluded);
                    if (view.saveExcludedItem(newExcluded)) {
                        output(String.format("\n[excluded] [%s] = [%s] (added to exclusion list)", displayName, value));
                    } else {
                        output(String.format("\n[excluded] [%s] = [%s] (skipped; saving it to the exclusion list failed)",
                                displayName, value));
                    }
                    return;
                }
                case CONTINUE_ALWAYS -> {
                    saveAutoContinueThresholdValue(property, value);
                    otherAccounts = SmurfVillageMatching.otherAccounts(loadAllAccountsForValue(property, value), currentPlayerId);
                }
                default -> otherAccounts = SmurfVillageMatching.otherAccounts(loadAllAccountsForValue(property, value), currentPlayerId);
            }
        }

        reportAccounts(String.format("\n[%s]  %s", displayName, value), otherAccounts, currentPlayer, relatedAccounts,
                user -> null);
    }

    /**
     * Prints one block of related accounts under {@code headerLine}, adds them to the user table and queues
     * them for the related-account check.
     *
     * @param extraLine an optional second line per account, e.g. the shared values; may return {@code null}
     */
    private void reportAccounts(String headerLine, List<PlayerFX> otherAccounts, PlayerFX currentPlayer,
                                Map<String, PlayerFX> relatedAccounts,
                                java.util.function.Function<PlayerFX, String> extraLine) {
        boolean onlyShowActive = settings.onlyShowActive();
        StringBuilder localLog = new StringBuilder();
        boolean headerEmitted = false;
        if (!onlyShowActive) {
            localLog.append(headerLine);
            headerEmitted = true;
        }

        if (otherAccounts.isEmpty()) {
            if (onlyShowActive || settings.suppressNoMatches()) {
                return;
            }
            localLog.append("\n(no matches)");
        } else {
            if (currentPlayer != null) view.addAccount(currentPlayer);
            List<String> activeLines = new ArrayList<>();
            for (PlayerFX user : otherAccounts) {
                if (onlyShowActive && SmurfVillageMatching.isBanned(user)) continue;
                activeLines.add(SmurfVillageMatching.accountLine(user));
                String extra = extraLine.apply(user);
                if (extra != null) {
                    activeLines.add(extra);
                }
                view.addAccount(user);
                relatedAccounts.putIfAbsent(user.getId(), user);
            }
            if (!activeLines.isEmpty()) {
                if (onlyShowActive && !headerEmitted) localLog.append(headerLine);
                activeLines.forEach(localLog::append);
            }
        }

        if (!localLog.isEmpty()) output(localLog.toString());
    }

    private List<PlayerFX> loadAllAccountsForValue(String property, String value) {
        return userService.findUsersForSmurfLookup(property, value, Integer.MAX_VALUE, workerCount, ignored -> {});
    }

    private int probeLimit(PlayerFX currentPlayer) {
        SmurfLookupSettings currentSettings = settings;
        return currentSettings.promptOnThreshold()
                ? SmurfVillageMatching.thresholdProbeLimit(currentSettings.threshold(), currentPlayer != null)
                : Integer.MAX_VALUE;
    }

    private static String idOf(PlayerFX player) {
        return player != null ? player.getId() : null;
    }

    /** The account with everything the user tab shows, for the smurf_management.json refresh. */
    private PlayerFX findFullAccount(String userId) {
        try {
            List<PlayerFX> results = userService.findUsersByAttribute("id", userId);
            return results.isEmpty() ? null : results.getFirst();
        } catch (Exception e) {
            if (!isUserCancellation(e)) {
                log.error("Error finding user ID {}", userId, e);
            }
            return null;
        }
    }

    // --- pause and threshold prompt gate -----------------------------------------------------------------

    /** Waits while the lookup is paused or another worker's threshold prompt is open; false once cancelled. */
    private boolean waitUntilLookupMayContinue() {
        try {
            synchronized (pauseLock) {
                while (paused) {
                    pauseLock.wait();
                }
            }

            synchronized (thresholdPromptLock) {
                while (thresholdPromptOpen && !cancelRequested) {
                    thresholdPromptLock.wait();
                }
            }

            return !cancelRequested;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** Asks the user about a value over the threshold; only one prompt is open at a time. */
    private ThresholdChoice resolveThresholdChoice(String value, SmurfLookupAttribute attribute, int probedCount,
                                                   String currentPlayerId) {
        try {
            synchronized (thresholdPromptLock) {
                while (thresholdPromptOpen && !cancelRequested) {
                    thresholdPromptLock.wait();
                }
                if (cancelRequested) {
                    return ThresholdChoice.CANCEL;
                }
                thresholdPromptOpen = true;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ThresholdChoice.CANCEL;
        }

        try {
            while (!cancelRequested) {
                ThresholdChoice choice = view.askThreshold(attribute.displayName(), value, settings.threshold());
                if (choice != ThresholdChoice.SHOW_ACCOUNTS) {
                    return choice;
                }
                AtomicInteger loadedCount = new AtomicInteger(probedCount);
                view.showRelatedAccounts(
                        () -> SmurfVillageMatching.otherAccounts(
                                userService.findUsersByAttribute(attribute.property(), value, Integer.MAX_VALUE,
                                        workerCount, loadedCount::set),
                                currentPlayerId),
                        attribute.displayName(), value, loadedCount);
            }
            return ThresholdChoice.CANCEL;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ThresholdChoice.CANCEL;
        } finally {
            synchronized (thresholdPromptLock) {
                thresholdPromptOpen = false;
                thresholdPromptLock.notifyAll();
            }
        }
    }

    // --- log output --------------------------------------------------------------------------------------

    /** Shows that the run was cancelled, once per run and right away rather than in a worker's buffered log. */
    private void showCancelNotice() {
        if (cancelNoticeShown.compareAndSet(false, true)) {
            view.appendLog("\n[cancelled] Lookup stopped; nothing more is sent.\n");
        }
    }

    private void output(String text) {
        StringBuilder buffer = logBuffer.get();
        if (buffer != null) {
            buffer.append(text);
        } else {
            view.appendLog(text);
        }
    }

    /** Runs {@code lookupAction} with its log collected, and returns the log; nested calls share the outer buffer. */
    private String captureOutput(Runnable lookupAction) {
        if (logBuffer.get() != null) {
            lookupAction.run();
            return "";
        }

        StringBuilder buffer = new StringBuilder();
        logBuffer.set(buffer);
        try {
            lookupAction.run();
        } catch (RuntimeException e) {
            if (isUserCancellation(e)) {
                showCancelNotice();
            } else {
                log.error("Error while capturing lookup output", e);
            }
        } finally {
            logBuffer.remove();
        }
        return buffer.toString();
    }

    // --- stored lists ------------------------------------------------------------------------------------

    private List<Map<String, Object>> loadExcludedItems() {
        try {
            if (excludedItemsFile.exists() && excludedItemsFile.length() > 0) {
                Map<String, List<Map<String, Object>>> rootData = OBJECT_MAPPER.readValue(excludedItemsFile,
                        new TypeReference<Map<String, List<Map<String, Object>>>>() {});
                return new ArrayList<>(rootData.getOrDefault("excluded_items", List.of()));
            }
            log.debug("Excluded items file is empty or missing: {}", excludedItemsFile.getAbsolutePath());
        } catch (IOException e) {
            log.error("Failed to load excluded items: {}", e.getMessage());
        }
        return new ArrayList<>();
    }

    private static String autoContinueThresholdKey(String property, String value) {
        return property + AUTO_CONTINUE_KEY_SEPARATOR + value;
    }

    private boolean isAutoContinueThreshold(String property, String value) {
        return autoContinueThresholdKeys.contains(autoContinueThresholdKey(property, value));
    }

    private void loadAutoContinueThresholdValues() {
        try {
            if (autoContinueThresholdFile.exists() && autoContinueThresholdFile.length() > 0) {
                List<Map<String, String>> entries = OBJECT_MAPPER.readValue(autoContinueThresholdFile,
                        new TypeReference<List<Map<String, String>>>() {});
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
            synchronized (autoContinueThresholdFile) {
                try {
                    List<Map<String, String>> entries = new ArrayList<>();
                    for (String key : autoContinueThresholdKeys) {
                        int separatorIndex = key.indexOf(AUTO_CONTINUE_KEY_SEPARATOR);
                        Map<String, String> entry = new LinkedHashMap<>();
                        entry.put("property", key.substring(0, separatorIndex));
                        entry.put("value", key.substring(separatorIndex + 1));
                        entries.add(entry);
                    }
                    autoContinueThresholdFile.getParentFile().mkdirs();
                    OBJECT_MAPPER.writeValue(autoContinueThresholdFile, entries);
                } catch (IOException e) {
                    log.error("Failed to save auto-continue threshold values", e);
                }
            }
        });
    }
}
