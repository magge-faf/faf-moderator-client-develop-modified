package com.faforever.moderatorclient.api.domain;

import com.faforever.commons.api.dto.BanInfo;
import com.faforever.commons.api.dto.Game;
import com.faforever.commons.api.dto.MapVersion;
import com.faforever.commons.api.dto.ModerationReport;
import com.faforever.commons.api.dto.Player;
import com.faforever.commons.api.elide.ElideNavigatorOnCollection;
import com.faforever.moderatorclient.api.FafApiCommunicationService;
import com.faforever.moderatorclient.mapstruct.ModerationReportMapper;
import com.faforever.moderatorclient.ui.domain.ModerationReportFX;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.util.ReflectionUtils;
import org.springframework.web.client.HttpClientErrorException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntFunction;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ModerationReportServiceTest {

    private static final int PAGE_SIZE = 10;

    private final ModerationReportMapper mapper = mock();
    private final FafApiCommunicationService fafApi = mock();
    private final AtomicInteger requests = new AtomicInteger();
    private final AtomicReference<String> lastRoute = new AtomicReference<>();
    private ModerationReportService instance;

    @BeforeEach
    void setUp() {
        instance = new ModerationReportService(mapper, fafApi);
        when(mapper.map(any(ModerationReport.class))).thenAnswer(invocation -> {
            ModerationReportFX report = new ModerationReportFX();
            report.setId(invocation.<ModerationReport>getArgument(0).getId());
            return report;
        });
    }

    @Test
    void returnsEveryReportOnceNewestFirst() {
        servePages(page -> reports(95, page));
        AtomicInteger highestProgress = new AtomicInteger();

        List<ModerationReportFX> result = instance.getAllReportsPaged(PAGE_SIZE, 4,
                loaded -> highestProgress.accumulateAndGet(loaded, Math::max)).join();

        assertEquals(idsDownFrom(95), ids(result));
        assertEquals(95, highestProgress.get());
        assertTrue(requests.get() <= 13, "at most one spare request per other worker, was " + requests.get());
    }

    @Test
    void stopsWhenTheLastPageIsExactlyFull() {
        servePages(page -> reports(40, page));

        assertEquals(idsDownFrom(40), ids(instance.getAllReportsPaged(PAGE_SIZE, 4, loaded -> {}).join()));
    }

    @Test
    void reportsArrivingDuringTheLoadNeitherRepeatNorHideOthers() {
        // Page 1 is answered last, after two more reports have arrived.
        CountDownLatch laterPagesRead = new CountDownLatch(3);
        servePages(page -> {
            if (page == 1) {
                await(laterPagesRead);
                return reports(37, page);
            }
            List<ModerationReport> reports = reports(35, page);
            laterPagesRead.countDown();
            return reports;
        });

        assertEquals(idsDownFrom(35), ids(instance.getAllReportsPaged(PAGE_SIZE, 4, loaded -> {}).join()));
    }

    @Test
    void readsAllReportsOldestFirstButTheQuickPageNewestFirst() {
        servePages(page -> reports(5, page));

        instance.getAllReportsPaged(PAGE_SIZE, 1, loaded -> {}).join();
        assertTrue(lastRoute.get().contains("sort=id"), lastRoute.get());
        instance.getPageOfReports(1, PAGE_SIZE).join();
        assertTrue(lastRoute.get().contains("sort=-id"), lastRoute.get());
    }

    @Test
    void loadsEveryPageOfTheChangedReportsOnly() {
        servePages(page -> reports(25, page));

        List<ModerationReportFX> changed = instance.getReportsChangedSince(Instant.parse("2026-12-20T10:00:00Z"), PAGE_SIZE).join();

        assertEquals(25, changed.size());
        assertEquals(3, requests.get());
        assertTrue(lastRoute.get().contains("updateTime") && lastRoute.get().contains("2026-12-20T10:00:00Z"), lastRoute.get());
    }

    @Test
    void reportedProgressNeverGoesDown() {
        servePages(page -> reports(500, page));
        List<Integer> progress = Collections.synchronizedList(new ArrayList<>());

        instance.getAllReportsPaged(PAGE_SIZE, 6, progress::add).join();

        assertEquals(progress.stream().sorted().toList(), progress);
        assertEquals(500, progress.getLast());
    }

    @Test
    void failsWithoutWaitingForPagesStillRunningAndStopsProgress() throws Exception {
        CountDownLatch slowPageStarted = new CountDownLatch(1);
        CountDownLatch releaseSlowPage = new CountDownLatch(1);
        CountDownLatch slowPageDone = new CountDownLatch(1);
        servePages(page -> {
            if (page == 1) {
                slowPageStarted.countDown();
                await(releaseSlowPage);
                slowPageDone.countDown();
                return reports(95, page);
            }
            await(slowPageStarted);
            throw new IllegalStateException("API down");
        });
        AtomicInteger progressCalls = new AtomicInteger();

        CompletableFuture<List<ModerationReportFX>> load =
                instance.getAllReportsPaged(PAGE_SIZE, 2, loaded -> progressCalls.incrementAndGet());
        try {
            assertThrows(ExecutionException.class, () -> load.get(5, TimeUnit.SECONDS));
        } finally {
            releaseSlowPage.countDown();
        }
        await(slowPageDone);
        Thread.sleep(100); // the slow worker would report its page right after this
        assertEquals(0, progressCalls.get());
    }

    @Test
    void failsTheWholeLoadWhenOnePageFails() {
        servePages(page -> {
            if (page == 3) {
                throw new IllegalStateException("API down");
            }
            return reports(95, page);
        });

        assertThrows(CompletionException.class,
                () -> instance.getAllReportsPaged(PAGE_SIZE, 4, loaded -> {}).join());
    }

    @Test
    void fetchesPagesSideBySide() {
        CountDownLatch allWorkersBusy = new CountDownLatch(4);
        servePages(page -> {
            allWorkersBusy.countDown();
            await(allWorkersBusy);
            return reports(35, page);
        });

        assertEquals(35, instance.getAllReportsPaged(PAGE_SIZE, 4, loaded -> {}).join().size());
    }

    @Test
    void loadsFullReportsWhenTheServerRejectsTheReducedFields() {
        when(fafApi.getPageWithFields(eq(ModerationReport.class), any(), anyMap(), anyInt(), anyInt()))
                .thenThrow(HttpClientErrorException.create(HttpStatus.BAD_REQUEST, "", HttpHeaders.EMPTY, new byte[0], null));
        when(fafApi.getPage(eq(ModerationReport.class), any(), anyInt(), anyInt(), anyMap()))
                .thenAnswer(invocation -> reports(35, invocation.<Integer>getArgument(3)));

        assertEquals(idsDownFrom(35), ids(instance.getAllReportsPaged(PAGE_SIZE, 2, loaded -> {}).join()));
    }

    @Test
    void requestedFieldsExistInTheDtos() {
        Map<String, Class<?>> dtos = Map.of("moderationReport", ModerationReport.class, "player", Player.class,
                "banInfo", BanInfo.class, "game", Game.class, "mapVersion", MapVersion.class);
        assertEquals(dtos.keySet(), ModerationReportService.REPORT_FIELDS.keySet());
        ModerationReportService.REPORT_FIELDS.forEach((type, fields) -> fields.forEach(field ->
                assertNotNull(ReflectionUtils.findField(dtos.get(type), field), type + "." + field)));
    }

    private void servePages(IntFunction<List<ModerationReport>> pages) {
        when(fafApi.getPageWithFields(eq(ModerationReport.class), any(), anyMap(), anyInt(), anyInt()))
                .thenAnswer(invocation -> {
                    requests.incrementAndGet();
                    lastRoute.set(invocation.<ElideNavigatorOnCollection<ModerationReport>>getArgument(1).build());
                    return pages.apply(invocation.<Integer>getArgument(4));
                });
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(5, TimeUnit.SECONDS), "timed out waiting for another request");
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Page {@code page} of the reports 1..{@code total}, oldest first. */
    private static List<ModerationReport> reports(int total, int page) {
        int oldest = (page - 1) * PAGE_SIZE + 1;
        return IntStream.range(oldest, oldest + PAGE_SIZE)
                .filter(id -> id <= total)
                .mapToObj(id -> {
                    ModerationReport report = new ModerationReport();
                    report.setId(String.valueOf(id));
                    return report;
                })
                .toList();
    }

    private static List<String> idsDownFrom(int total) {
        return IntStream.range(0, total).mapToObj(row -> String.valueOf(total - row)).toList();
    }

    private static List<String> ids(List<ModerationReportFX> reports) {
        return reports.stream().map(ModerationReportFX::getId).toList();
    }
}
