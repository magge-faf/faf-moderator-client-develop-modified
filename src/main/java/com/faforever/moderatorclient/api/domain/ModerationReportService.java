package com.faforever.moderatorclient.api.domain;


import com.faforever.commons.api.dto.ModerationReport;
import com.faforever.commons.api.elide.ElideNavigator;
import com.faforever.commons.api.elide.ElideNavigatorOnCollection;
import com.faforever.moderatorclient.api.FafApiCommunicationService;
import com.faforever.moderatorclient.mapstruct.ModerationReportMapper;
import com.faforever.moderatorclient.ui.domain.ModerationReportFX;
import com.google.common.collect.ImmutableMap;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;

@Service
@Slf4j
public class ModerationReportService {

	/**
	 * What the client uses of a report. Everything else is left out because the server would look it up for every
	 * record, such as all players of each game or all other reports of each player. Names must exist on the server.
	 */
	static final Map<String, List<String>> REPORT_FIELDS = Map.of(
			"moderationReport", List.of("createTime", "updateTime", "reportDescription", "reportStatus",
					"gameIncidentTimecode", "moderatorNotice", "moderatorPrivateNote",
					"reporter", "game", "lastModerator", "reportedUsers"),
			"player", List.of("createTime", "updateTime", "login", "email", "userAgent", "recentIpAddress", "lastLogin", "bans"),
			"banInfo", List.of("createTime", "updateTime", "reason", "expiresAt", "level",
					"revokeReason", "revokeTime", "author", "revokeAuthor"),
			"game", List.of("name", "startTime", "endTime", "validity", "mapVersion"),
			"mapVersion", List.of("width", "height", "thumbnailUrlLarge")
	);

	/** Set once the server rejected {@link #REPORT_FIELDS}: slower full requests are better than no reports. */
	private volatile boolean reportFieldsRejected;

	private final ModerationReportMapper moderationReportMapper;
	private final FafApiCommunicationService fafApi;

	public ModerationReportService(ModerationReportMapper moderationReportMapper, FafApiCommunicationService fafApi) {
		this.moderationReportMapper = moderationReportMapper;
		this.fafApi = fafApi;
	}

	public void patchReport(ModerationReport dto) {
		fafApi.patch(ElideNavigator.of(ModerationReport.class).id(dto.getId()), dto);
	}

	/**
	 * Loads every report, newest first. The server resolves the players, game and bans of each report one by one,
	 * so a single huge page is slow; several workers fetching smaller pages side by side share that work.
	 * Any failed page fails the whole load, so an incomplete list is never returned as complete.
	 *
	 * @param loadedCountConsumer receives the growing number of reports fetched so far, one call at a time, from
	 *                            worker threads; not called any more once the load has failed
	 */
	public CompletableFuture<List<ModerationReportFX>> getAllReportsPaged(int pageSize, int parallelism, IntConsumer loadedCountConsumer) {
		return CompletableFuture.supplyAsync(() -> {
			long start = System.nanoTime();
			Map<Integer, List<ModerationReport>> pages = fetchAllPages(pageSize, parallelism, loadedCountConsumer);

			List<ModerationReportFX> reports = pages.values().stream()
					.flatMap(List::stream)
					.map(moderationReportMapper::map)
					.collect(Collectors.toList());
			Collections.reverse(reports);
			log.info("Loaded {} reports with {} requests in {} ms", reports.size(), pages.size(),
					TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
			return reports;
		});
	}

	/**
	 * Every page by its number, oldest report first. Each worker takes the next page as soon as it is free, until
	 * one page is not full. The order matters: a report created during the load is added at the end, while newest
	 * first it would move all rows down, and pages read at different times could repeat or miss a report.
	 */
	private Map<Integer, List<ModerationReport>> fetchAllPages(int pageSize, int parallelism, IntConsumer loadedCountConsumer) {
		Map<Integer, List<ModerationReport>> pages = new ConcurrentSkipListMap<>();
		AtomicInteger nextPage = new AtomicInteger(1);
		AtomicBoolean finished = new AtomicBoolean();
		LoadProgress progress = new LoadProgress(loadedCountConsumer);
		CompletableFuture<Void> result = new CompletableFuture<>();
		ExecutorService executor = Executors.newFixedThreadPool(parallelism, runnable -> {
			Thread thread = new Thread(runnable, "report-page-loader");
			thread.setDaemon(true);
			return thread;
		});

		try {
			List<CompletableFuture<Void>> workers = new ArrayList<>();
			for (int i = 0; i < parallelism; i++) {
				workers.add(CompletableFuture.runAsync(() -> {
					try {
						while (!finished.get()) {
							int page = nextPage.getAndIncrement();
							List<ModerationReport> reports = fetchPage(page, pageSize, true);
							pages.put(page, reports);
							if (reports.size() < pageSize) {
								finished.set(true);
							}
							progress.add(reports.size());
						}
					} catch (Throwable e) {
						// The load has failed: do not spend further requests on it, nor wait for those still running.
						finished.set(true);
						progress.stop();
						result.completeExceptionally(e);
					}
				}, executor));
			}
			CompletableFuture.allOf(workers.toArray(CompletableFuture[]::new)).thenRun(() -> result.complete(null));
			result.join();
			return pages;
		} finally {
			executor.shutdown();
		}
	}

	/** Counts and reports under one lock, so the reported number never goes down. */
	private static class LoadProgress {
		private final IntConsumer consumer;
		private int loaded;
		private boolean stopped;

		private LoadProgress(IntConsumer consumer) {
			this.consumer = consumer;
		}

		private synchronized void add(int count) {
			if (!stopped) {
				loaded += count;
				consumer.accept(loaded);
			}
		}

		private synchronized void stop() {
			stopped = true;
		}
	}

	/** One page of reports, newest first. */
	public CompletableFuture<List<ModerationReportFX>> getPageOfReports(int page, int pageSize) {
		return CompletableFuture.supplyAsync(() -> fetchPage(page, pageSize, false).stream()
				.map(moderationReportMapper::map)
				.collect(Collectors.toList()));
	}

	/** Every report created or changed at or after the given time. */
	public CompletableFuture<List<ModerationReportFX>> getReportsChangedSince(Instant since, int pageSize) {
		return CompletableFuture.supplyAsync(() -> {
			long start = System.nanoTime();
			List<ModerationReport> changed = new ArrayList<>();
			List<ModerationReport> current;
			int page = 1;
			do {
				current = fetchPage(page++, pageSize, true, since);
				changed.addAll(current);
			} while (current.size() == pageSize);
			log.info("Loaded {} reports changed since {} in {} ms", changed.size(), since,
					TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
			return changed.stream().map(moderationReportMapper::map).collect(Collectors.toList());
		});
	}

	private List<ModerationReport> fetchPage(int page, int pageSize, boolean oldestFirst) {
		return fetchPage(page, pageSize, oldestFirst, null);
	}

	private List<ModerationReport> fetchPage(int page, int pageSize, boolean oldestFirst, @Nullable Instant changedSince) {
		if (!reportFieldsRejected) {
			try {
				return fafApi.getPageWithFields(ModerationReport.class, reportNavigator(oldestFirst, changedSince), REPORT_FIELDS, pageSize, page);
			} catch (HttpClientErrorException.BadRequest e) {
				log.warn("The API rejected the reduced report fields, loading full reports instead", e);
				reportFieldsRejected = true;
			}
		}
		return fafApi.getPage(ModerationReport.class, reportNavigator(oldestFirst, changedSince), pageSize, page, ImmutableMap.of());
	}

	private static ElideNavigatorOnCollection<ModerationReport> reportNavigator(boolean oldestFirst, @Nullable Instant changedSince) {
		ElideNavigatorOnCollection<ModerationReport> navigator = ElideNavigator.of(ModerationReport.class)
				.collection()
				.addInclude("reporter")
				.addInclude("reporter.bans")
				.addInclude("game")
				.addInclude("game.mapVersion")
				.addInclude("lastModerator")
				.addInclude("reportedUsers")
				.addInclude("reportedUsers.bans")
				.addSortingRule("id", oldestFirst);
		return changedSince == null ? navigator
				: navigator.setFilter(ElideNavigator.qBuilder().instant("updateTime").after(changedSince, false));
	}
}
