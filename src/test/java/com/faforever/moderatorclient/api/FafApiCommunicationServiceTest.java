package com.faforever.moderatorclient.api;

import com.faforever.commons.api.dto.ApiException;
import com.faforever.commons.api.dto.MeResult;
import com.faforever.commons.api.dto.MapVersion;
import com.faforever.commons.api.elide.ElideNavigator;
import com.faforever.commons.api.elide.ElideNavigatorOnCollection;
import com.faforever.moderatorclient.api.event.ApiAuthorizedEvent;
import com.faforever.moderatorclient.api.event.FafApiFailModifyEvent;
import com.faforever.moderatorclient.api.event.HydraAuthorizedEvent;
import com.faforever.moderatorclient.config.EnvironmentProperties;
import com.github.jasminb.jsonapi.ResourceConverter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.DefaultUriBuilderFactory;
import java.io.InterruptedIOException;
import java.nio.channels.ClosedByInterruptException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.util.MultiValueMap;

import java.lang.reflect.Field;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

class FafApiCommunicationServiceTest {

    @BeforeEach
    void clearRequestTimestamps() throws Exception {
        requestTimestamps().clear();
        effectiveMaxRequestsPerMinute().setInt(null, 90);
    }

    @Test
    void checkRateLimitRecordsRequestTimestamp() {
        FafApiCommunicationService.checkRateLimit();

        assertThat(FafApiCommunicationService.getRequestsInLastMinute(), is(1));
        assertThat(FafApiCommunicationService.getRequestsPerSecondRolling(10), is(0.1));
    }

    @Test
    void getCooldownRemainingMillisIsZeroBelowLimit() {
        FafApiCommunicationService.checkRateLimit();

        assertThat(FafApiCommunicationService.getCooldownRemainingMillis(), is(0L));
    }

    @Test
    void getRequestsInLastMinuteDropsExpiredTimestamps() throws Exception {
        requestTimestamps().add(System.currentTimeMillis() - 61_000);
        requestTimestamps().add(System.currentTimeMillis());

        assertThat(FafApiCommunicationService.getRequestsInLastMinute(), is(1));
    }

    @Test
    void getCooldownRemainingMillisReportsWaitTimeAtLimit() throws Exception {
        long now = System.currentTimeMillis();
        Deque<Long> timestamps = requestTimestamps();
        for (int i = 0; i < 90; i++) {
            timestamps.add(now);
        }

        assertThat(FafApiCommunicationService.getCooldownRemainingMillis(), greaterThanOrEqualTo(59_000L));
    }

    @Test
    void getCooldownRemainingMillisUsesEffectiveLimit() throws Exception {
        effectiveMaxRequestsPerMinute().setInt(null, 2);
        long now = System.currentTimeMillis();
        Deque<Long> timestamps = requestTimestamps();
        timestamps.add(now);
        timestamps.add(now);

        assertThat(FafApiCommunicationService.getCooldownRemainingMillis(), greaterThanOrEqualTo(59_000L));
    }

    @Test
    void getManyDoesNotRequestOrReturnMoreThanRequestedCount() {
        EnvironmentProperties environmentProperties = new EnvironmentProperties();
        environmentProperties.setMaxPageSize(10);
        RecordingFafApiCommunicationService service = new RecordingFafApiCommunicationService(environmentProperties);

        List<MapVersion> results = service.getMany(
                MapVersion.class,
                ElideNavigator.of(MapVersion.class).collection(),
                7,
                Collections.emptyMap());

        assertThat(results.size(), is(7));
        assertThat(service.requestedPageSizes, contains(7));
    }

    @Test
    void getManyKeepsOnePageSizeSoLaterPagesDoNotOverlap() {
        EnvironmentProperties environmentProperties = new EnvironmentProperties();
        environmentProperties.setMaxPageSize(10);
        RecordingFafApiCommunicationService service = new RecordingFafApiCommunicationService(environmentProperties);

        List<MapVersion> results = service.getMany(
                MapVersion.class,
                ElideNavigator.of(MapVersion.class).collection(),
                25,
                Collections.emptyMap());

        // The server places page n at (n - 1) * size; a smaller last page would start inside page 1 or 2.
        assertThat(results.size(), is(25));
        assertThat(service.requestedPageSizes, contains(10, 10, 10));
    }

    @Test
    void hasPermissionReturnsFalseWhenMeResultIsMissing() {
        FafApiCommunicationService service = new FafApiCommunicationService(null, null, null, null, null, null, null, null, new EnvironmentProperties(), null);

        assertFalse(service.hasPermission("ROLE_ADMIN"));
    }

    @Test
    void rejectedRenameReportsTheReasonWithoutGlobalErrorDialog() throws Exception {
        ApplicationEventPublisher eventPublisher = mock();
        FafApiCommunicationService service = renameServiceAnswering(eventPublisher, HttpStatus.UNPROCESSABLE_CONTENT,
                "{\"errors\":[{\"detail\":\"The entered username is invalid: bad name\"}]}");

        ApiException exception = assertThrows(ApiException.class, () -> service.forceRenameUserName("42", "bad name"));

        assertThat(exception.getMessage(), is("The entered username is invalid: bad name"));
        verify(eventPublisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void failedRenameStillPublishesTheFailure() throws Exception {
        ApplicationEventPublisher eventPublisher = mock();
        FafApiCommunicationService service = renameServiceAnswering(eventPublisher, HttpStatus.INTERNAL_SERVER_ERROR, "{}");

        assertThrows(HttpServerErrorException.class, () -> service.forceRenameUserName("42", "bad name"));

        verify(eventPublisher).publishEvent(any(FafApiFailModifyEvent.class));
    }

    private static FafApiCommunicationService renameServiceAnswering(
            ApplicationEventPublisher eventPublisher, HttpStatus status, String body) throws Exception {
        FafApiCommunicationService service = new FafApiCommunicationService(null, null, null, null, eventPublisher,
                mock(), null, null, new EnvironmentProperties(), null);
        RestTemplate restTemplate = new RestTemplate();
        restTemplate.setUriTemplateHandler(new DefaultUriBuilderFactory("https://example.test"));
        restTemplate.setErrorHandler(new JsonApiErrorHandler(new JsonApiMessageConverter(new ResourceConverter())));
        MockRestServiceServer.bindTo(restTemplate).build()
                .expect(requestTo("https://example.test/users/42/forceChangeUsername?newUsername=bad%20name"))
                .andRespond(withStatus(status).contentType(MediaType.APPLICATION_JSON).body(body));
        Field field = FafApiCommunicationService.class.getDeclaredField("restTemplate");
        field.setAccessible(true);
        field.set(service, restTemplate);
        return service;
    }

    @Test
    void hasPermissionReturnsFalseWhenPermissionsAreMissing() throws Exception {
        FafApiCommunicationService service = new FafApiCommunicationService(null, null, null, null, null, null, null, null, new EnvironmentProperties(), null);
        MeResult meResult = mock();
        when(meResult.getPermissions()).thenReturn(null);
        meResult().set(service, meResult);

        assertFalse(service.hasPermission("ROLE_ADMIN"));
    }

    @Test
    void authorizeDoesNotPublishAuthorizedEventOrOpenLatchWhenMeFails() throws Exception {
        EnvironmentProperties environmentProperties = new EnvironmentProperties();
        environmentProperties.setBaseUrl("https://example.test");
        ApplicationEventPublisher eventPublisher = mock();
        FafApiCommunicationService service = new FailingMeFafApiCommunicationService(environmentProperties, eventPublisher);

        service.authorize(new HydraAuthorizedEvent());

        verify(eventPublisher, never()).publishEvent(org.mockito.ArgumentMatchers.any(ApiAuthorizedEvent.class));
        assertThat(authorizedLatch(service).getCount(), is(1L));
    }

    @Test
    void getPagePropagatesFetchFailuresAfterPublishingEvent() throws Exception {
        ApplicationEventPublisher eventPublisher = mock();
        FafApiCommunicationService service = new FafApiCommunicationService(null, null, null, null, eventPublisher, mock(), null, null, new EnvironmentProperties(), null);
        authorizedLatch(service).countDown();

        assertThrows(NullPointerException.class, () -> service.getPage(
                MapVersion.class,
                ElideNavigator.of(MapVersion.class).collection(),
                10,
                1,
                Collections.emptyMap()));

        verify(eventPublisher).publishEvent(any(com.faforever.moderatorclient.api.event.FafApiFailGetEvent.class));
    }

    @Test
    void getPageForSmurfVillageLookupPropagatesFetchFailuresAfterPublishingEvent() throws Exception {
        ApplicationEventPublisher eventPublisher = mock();
        FafApiCommunicationService service = new FafApiCommunicationService(null, null, null, null, eventPublisher, mock(), null, null, new EnvironmentProperties(), null);
        authorizedLatch(service).countDown();

        assertThrows(NullPointerException.class, () -> service.getPageForSmurfVillageLookup(
                MapVersion.class,
                ElideNavigator.of(MapVersion.class).collection(),
                10,
                1,
                org.springframework.util.CollectionUtils.toMultiValueMap(Collections.emptyMap())));

        verify(eventPublisher).publishEvent(any(com.faforever.moderatorclient.api.event.FafApiFailGetEvent.class));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void interruptionCausesDoNotPublishFailureEvents(boolean smurfLookup) throws Exception {
        for (Throwable cause : List.of(new InterruptedException(), new InterruptedIOException(),
                new ClosedByInterruptException())) {
            ApplicationEventPublisher publisher = mock();
            RuntimeException failure = new RuntimeException(new RuntimeException(cause));
            FafApiCommunicationService service = failingRequestService(publisher, failure, false);

            assertSame(failure, assertThrows(RuntimeException.class, () -> fetchPage(service, smurfLookup)));

            verify(publisher, never()).publishEvent(any(com.faforever.moderatorclient.api.event.FafApiFailGetEvent.class));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void unrelatedFailureStillPublishesEventWhenThreadBecomesInterrupted(boolean smurfLookup) throws Exception {
        ApplicationEventPublisher publisher = mock();
        RuntimeException failure = new IllegalStateException("Unrelated request failure");
        FafApiCommunicationService service = failingRequestService(publisher, failure, true);
        try {
            assertSame(failure, assertThrows(RuntimeException.class, () -> fetchPage(service, smurfLookup)));
            assertTrue(Thread.currentThread().isInterrupted());
            verify(publisher).publishEvent(any(com.faforever.moderatorclient.api.event.FafApiFailGetEvent.class));
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void getPageWithFieldsAsksOnlyForTheGivenFields() throws Exception {
        FafApiCommunicationService service = failingRequestService(mock(), new IllegalStateException(), false);
        RestTemplate restTemplate = (RestTemplate) service.getRestTemplate();

        assertThrows(IllegalStateException.class, () -> service.getPageWithFields(MapVersion.class,
                ElideNavigator.of(MapVersion.class).collection(), Map.of("mapVersion", List.of("width", "height")), 10, 2));

        verify(restTemplate).getForObject(
                org.mockito.ArgumentMatchers.eq("/data/mapVersion?page[size]=10&page[number]=2&fields[mapVersion]=width,height"),
                any(Class.class), any(Map.class));
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 500})
    void onlyARejectedFieldListIsLeftToTheCaller(int status) throws Exception {
        ApplicationEventPublisher publisher = mock();
        RuntimeException failure = status == 400
                ? HttpClientErrorException.create(HttpStatus.BAD_REQUEST, "", HttpHeaders.EMPTY, new byte[0], null)
                : HttpServerErrorException.create(HttpStatus.INTERNAL_SERVER_ERROR, "", HttpHeaders.EMPTY, new byte[0], null);
        FafApiCommunicationService service = failingRequestService(publisher, failure, false);

        assertSame(failure, assertThrows(RuntimeException.class, () -> service.getPageWithFields(MapVersion.class,
                ElideNavigator.of(MapVersion.class).collection(), Map.of("mapVersion", List.of("width")), 10, 1)));
        verify(publisher, status == 400 ? never() : times(1))
                .publishEvent(any(com.faforever.moderatorclient.api.event.FafApiFailGetEvent.class));

        assertThrows(RuntimeException.class, () -> fetchPage(service, false));
        verify(publisher, times(status == 400 ? 1 : 2))
                .publishEvent(any(com.faforever.moderatorclient.api.event.FafApiFailGetEvent.class));
    }

    private FafApiCommunicationService failingRequestService(ApplicationEventPublisher publisher,
                                                              RuntimeException failure,
                                                              boolean interruptThread) throws Exception {
        FafApiCommunicationService service = new FafApiCommunicationService(null, null, null, null,
                publisher, mock(), null, null, new EnvironmentProperties(), null);
        authorizedLatch(service).countDown();
        RestTemplate restTemplate = mock();
        when(restTemplate.getForObject(any(String.class), any(Class.class), any(Map.class)))
                .thenAnswer(invocation -> {
                    if (interruptThread) Thread.currentThread().interrupt();
                    throw failure;
                });
        Field field = FafApiCommunicationService.class.getDeclaredField("restTemplate");
        field.setAccessible(true);
        field.set(service, restTemplate);
        return service;
    }

    private void fetchPage(FafApiCommunicationService service, boolean smurfLookup) {
        var route = ElideNavigator.of(MapVersion.class).collection();
        if (smurfLookup) {
            service.getPageForSmurfVillageLookup(MapVersion.class, route, 10, 1,
                    org.springframework.util.CollectionUtils.toMultiValueMap(Collections.emptyMap()));
        } else {
            service.getPage(MapVersion.class, route, 10, 1, Collections.emptyMap());
        }
    }

    @SuppressWarnings("unchecked")
    private Deque<Long> requestTimestamps() throws Exception {
        Field field = FafApiCommunicationService.class.getDeclaredField("requestTimestamps");
        field.setAccessible(true);
        return (Deque<Long>) field.get(null);
    }

    private Field effectiveMaxRequestsPerMinute() throws Exception {
        Field field = FafApiCommunicationService.class.getDeclaredField("effectiveMaxRequestsPerMinute");
        field.setAccessible(true);
        return field;
    }

    private Field meResult() throws Exception {
        Field field = FafApiCommunicationService.class.getDeclaredField("meResult");
        field.setAccessible(true);
        return field;
    }

    private CountDownLatch authorizedLatch(FafApiCommunicationService service) throws Exception {
        Field field = FafApiCommunicationService.class.getDeclaredField("authorizedLatch");
        field.setAccessible(true);
        return (CountDownLatch) field.get(service);
    }

    private static class RecordingFafApiCommunicationService extends FafApiCommunicationService {
        private final List<Integer> requestedPageSizes = new ArrayList<>();

        private RecordingFafApiCommunicationService(EnvironmentProperties environmentProperties) {
            super(null, null, null, null, null, null, null, null, environmentProperties, null);
        }

        @Override
        public <T extends com.faforever.commons.api.elide.ElideEntity> List<T> getPage(
                Class<T> clazz,
                ElideNavigatorOnCollection<T> routeBuilder,
                int pageSize,
                int page,
                Map<String, Serializable> params) {
            requestedPageSizes.add(pageSize);
            List<T> pageResults = new ArrayList<>();
            for (int i = 0; i < pageSize + 1; i++) {
                pageResults.add(clazz.cast(mock(clazz)));
            }
            return pageResults;
        }

        @Override
        public <T extends com.faforever.commons.api.elide.ElideEntity> List<T> getPage(
                Class<T> clazz,
                ElideNavigatorOnCollection<T> routeBuilder,
                int pageSize,
                int page,
                MultiValueMap<String, String> params) {
            throw new UnsupportedOperationException("This overload is not used by getMany(Map params)");
        }
    }

    private static class FailingMeFafApiCommunicationService extends FafApiCommunicationService {
        private FailingMeFafApiCommunicationService(EnvironmentProperties environmentProperties, ApplicationEventPublisher eventPublisher) {
            super(null, null, mock(OAuthTokenInterceptor.class), mock(HmacHeaderInterceptor.class), eventPublisher, mock(), mock(JsonApiMessageConverter.class), mock(JsonApiErrorHandler.class), environmentProperties, mock());
        }

        @Override
        public <T extends com.faforever.commons.api.elide.ElideEntity> T getOne(String endpointPath, Class<T> type) {
            throw new RuntimeException("me failed");
        }
    }
}
