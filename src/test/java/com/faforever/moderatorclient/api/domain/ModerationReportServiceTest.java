package com.faforever.moderatorclient.api.domain;

import com.faforever.commons.api.dto.BanInfo;
import com.faforever.commons.api.dto.Game;
import com.faforever.commons.api.dto.MapVersion;
import com.faforever.commons.api.dto.ModerationReport;
import com.faforever.commons.api.dto.Player;
import com.faforever.moderatorclient.api.FafApiCommunicationService;
import com.faforever.moderatorclient.mapstruct.ModerationReportMapper;
import com.faforever.moderatorclient.ui.domain.ModerationReportFX;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.util.ReflectionUtils;
import org.springframework.web.client.HttpClientErrorException;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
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
        servePages(page -> reports(95, page, 0));
        AtomicInteger highestProgress = new AtomicInteger();

        List<ModerationReportFX> result = instance.getAllReportsPaged(PAGE_SIZE, 4,
                loaded -> highestProgress.accumulateAndGet(loaded, Math::max)).join();

        assertEquals(idsDownFrom(95), ids(result));
        assertEquals(95, highestProgress.get());
        assertTrue(requests.get() <= 13, "at most one spare request per other worker, was " + requests.get());
    }

    @Test
    void stopsWhenTheLastPageIsExactlyFull() {
        servePages(page -> reports(40, page, 0));

        assertEquals(idsDownFrom(40), ids(instance.getAllReportsPaged(PAGE_SIZE, 4, loaded -> {}).join()));
    }

    @Test
    void dropsTheRepeatedRowWhenAReportArrivesDuringTheLoad() {
        // From page 2 on, the rows have moved down by one.
        servePages(page -> reports(35, page, page == 1 ? 0 : 1));

        assertEquals(idsDownFrom(35), ids(instance.getAllReportsPaged(PAGE_SIZE, 2, loaded -> {}).join()));
    }

    @Test
    void failsTheWholeLoadWhenOnePageFails() {
        servePages(page -> {
            if (page == 3) {
                throw new IllegalStateException("API down");
            }
            return reports(95, page, 0);
        });

        assertThrows(CompletionException.class,
                () -> instance.getAllReportsPaged(PAGE_SIZE, 4, loaded -> {}).join());
    }

    @Test
    void fetchesPagesSideBySide() {
        CountDownLatch allWorkersBusy = new CountDownLatch(4);
        servePages(page -> {
            allWorkersBusy.countDown();
            try {
                assertTrue(allWorkersBusy.await(5, TimeUnit.SECONDS), "requests were sent one after another");
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            return reports(35, page, 0);
        });

        assertEquals(35, instance.getAllReportsPaged(PAGE_SIZE, 4, loaded -> {}).join().size());
    }

    @Test
    void loadsFullReportsWhenTheServerRejectsTheReducedFields() {
        when(fafApi.getPageWithFields(eq(ModerationReport.class), any(), anyMap(), anyInt(), anyInt()))
                .thenThrow(HttpClientErrorException.create(HttpStatus.BAD_REQUEST, "", HttpHeaders.EMPTY, new byte[0], null));
        when(fafApi.getPage(eq(ModerationReport.class), any(), anyInt(), anyInt(), anyMap()))
                .thenAnswer(invocation -> reports(35, invocation.<Integer>getArgument(3), 0));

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
                    return pages.apply(invocation.<Integer>getArgument(4));
                });
    }

    /** Page {@code page} of the reports {@code total}..1, starting {@code shift} rows earlier. */
    private static List<ModerationReport> reports(int total, int page, int shift) {
        int newest = total - (page - 1) * PAGE_SIZE + shift;
        return IntStream.range(0, PAGE_SIZE)
                .map(row -> newest - row)
                .filter(id -> id >= 1)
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
