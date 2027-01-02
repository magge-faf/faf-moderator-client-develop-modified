package com.faforever.moderatorclient.api;

import com.faforever.commons.api.dto.ApiException;
import com.faforever.commons.api.dto.MeResult;
import com.faforever.commons.api.elide.ElideEntity;
import com.faforever.commons.api.elide.ElideNavigator;
import com.faforever.commons.api.elide.ElideNavigatorOnCollection;
import com.faforever.commons.api.elide.ElideNavigatorOnId;
import com.faforever.commons.api.update.UpdateDto;
import com.faforever.moderatorclient.api.event.ApiAuthorizedEvent;
import com.faforever.moderatorclient.api.event.FafApiFailGetEvent;
import com.faforever.moderatorclient.api.event.FafApiFailModifyEvent;
import com.faforever.moderatorclient.api.event.HydraAuthorizedEvent;
import com.faforever.moderatorclient.config.EnvironmentProperties;
import com.faforever.moderatorclient.mapstruct.CycleAvoidingMappingContext;
import com.github.jasminb.jsonapi.JSONAPIDocument;
import com.github.jasminb.jsonapi.ResourceConverter;
import lombok.Getter;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.util.DefaultUriBuilderFactory;
import org.springframework.util.CollectionUtils;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestOperations;
import org.springframework.web.client.RestTemplate;

import java.io.InterruptedIOException;
import java.io.Serializable;
import java.nio.channels.ClosedByInterruptException;
import java.lang.reflect.Array;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CountDownLatch;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

@Service
@Slf4j
public class FafApiCommunicationService {
    private final ResourceConverter defaultResourceConverter;
    private final ResourceConverter updateResourceConverter;
    private final OAuthTokenInterceptor oAuthTokenInterceptor;
    private final HmacHeaderInterceptor hmacHeaderInterceptor;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final JsonApiMessageConverter jsonApiMessageConverter;
    private final JsonApiErrorHandler jsonApiErrorHandler;
    private final CycleAvoidingMappingContext cycleAvoidingMappingContext;
    private final ApiHistoryService apiHistoryService;
    private EnvironmentProperties environmentProperties;
    private final CountDownLatch authorizedLatch;
    @Getter
    private MeResult meResult;
    private RestTemplate restTemplate;
    private int maxRequests;

    public FafApiCommunicationService(
            @Qualifier("defaultResourceConverter") ResourceConverter defaultResourceConverter,
            @Qualifier("updateResourceConverter") ResourceConverter updateResourceConverter,
            OAuthTokenInterceptor oAuthTokenInterceptor,
            HmacHeaderInterceptor hmacHeaderInterceptor,
            ApplicationEventPublisher applicationEventPublisher,
            CycleAvoidingMappingContext cycleAvoidingMappingContext,
            JsonApiMessageConverter jsonApiMessageConverter,
            JsonApiErrorHandler jsonApiErrorHandler,
            EnvironmentProperties environmentProperties,
            ApiHistoryService apiHistoryService) {
        this.defaultResourceConverter = defaultResourceConverter;
        this.updateResourceConverter = updateResourceConverter;
        this.hmacHeaderInterceptor = hmacHeaderInterceptor;
        this.applicationEventPublisher = applicationEventPublisher;
        this.cycleAvoidingMappingContext = cycleAvoidingMappingContext;
        this.jsonApiMessageConverter = jsonApiMessageConverter;
        this.jsonApiErrorHandler = jsonApiErrorHandler;
        this.oAuthTokenInterceptor = oAuthTokenInterceptor;
        this.environmentProperties = environmentProperties;
        this.apiHistoryService = apiHistoryService;

        authorizedLatch = new CountDownLatch(1);
    }

    public RestOperations getRestTemplate() {
        return restTemplate;
    }

    public void initialize(EnvironmentProperties environmentProperties) {
        this.environmentProperties = environmentProperties;
        maxRequests = environmentProperties.getMaxRequestsToServerPerMinute();
        effectiveMaxRequestsPerMinute = maxRequests;
    }

    public boolean hasPermission(String... permissionTechnicalName) {
        if (meResult == null || meResult.getPermissions() == null) {
            return false;
        }

        return meResult.getPermissions().stream()
                .anyMatch(permission -> Arrays.asList(permissionTechnicalName).contains(permission));
    }

    @SneakyThrows
    @EventListener
    public void authorize(HydraAuthorizedEvent event) {
        meResult = null;

        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory();
        requestFactory.setReadTimeout(Duration.ofMinutes(5));

        restTemplate = new RestTemplate(requestFactory);
        restTemplate.getMessageConverters().add(0, jsonApiMessageConverter);
        restTemplate.setErrorHandler(jsonApiErrorHandler);
        restTemplate.setUriTemplateHandler(new DefaultUriBuilderFactory(environmentProperties.getBaseUrl()));
        restTemplate.setInterceptors(List.of(oAuthTokenInterceptor, hmacHeaderInterceptor,
                (request, body, execution) -> {
                    HttpHeaders headers = request.getHeaders();

                    List<String> contentTypes = headers.get(HttpHeaders.CONTENT_TYPE);
                    if (contentTypes != null && contentTypes.stream()
                            .anyMatch(MediaType.APPLICATION_JSON_VALUE::equalsIgnoreCase)) {
                        headers.setAccept(Collections.singletonList(MediaType.valueOf("application/vnd.api+json")));
                        if (request.getMethod() == HttpMethod.POST || request.getMethod() == HttpMethod.PATCH || request.getMethod() == HttpMethod.PUT) {
                            headers.setContentType(MediaType.APPLICATION_JSON);
                        }
                    }
                    return execution.execute(request, body);
                },
                (request, body, execution) -> {
                    long start = System.currentTimeMillis();
                    String method = request.getMethod().name();
                    java.net.URI uri = request.getURI();
                    String path = uri.getPath() + (uri.getQuery() != null ? "?" + uri.getQuery() : "");
                    try {
                        var response = execution.execute(request, body);
                        long duration = System.currentTimeMillis() - start;
                        apiHistoryService.record(method, path, response.getStatusCode().value(), duration, response.getStatusCode().is2xxSuccessful());
                        return response;
                    } catch (Exception e) {
                        long duration = System.currentTimeMillis() - start;
                        apiHistoryService.record(method, path, 0, duration, false);
                        throw e;
                    }
                }
        ));

        try {
            meResult = getOne("/me", MeResult.class);
        } catch (Exception e) {
            log.error("Fetching /me failed", e);
            return;
        }

        authorizedLatch.countDown();
        applicationEventPublisher.publishEvent(new ApiAuthorizedEvent());
    }

    private static final Deque<Long> requestTimestamps = new ConcurrentLinkedDeque<>();
    private static final long ONE_MINUTE_IN_MILLIS = 60_000;
    private static final int MAX_REQUESTS_PER_MINUTE = 90;
    private static volatile int effectiveMaxRequestsPerMinute = MAX_REQUESTS_PER_MINUTE;

    /** Set while a stoppable job runs on this thread: once it says so, no further request is let through. */
    private static final ThreadLocal<BooleanSupplier> requestCancellation = new ThreadLocal<>();

    /**
     * Runs {@code action} with every API request on this thread refused once {@code cancelled} returns true,
     * including a request still waiting for the budget (wake it with {@link #wakeRequestBudgetWaiters()}).
     * A refused request throws {@link CancellationException} before it is counted or sent.
     */
    public static void runCancellable(BooleanSupplier cancelled, Runnable action) {
        BooleanSupplier previous = requestCancellation.get();
        requestCancellation.set(cancelled);
        try {
            action.run();
        } finally {
            if (previous == null) {
                requestCancellation.remove();
            } else {
                requestCancellation.set(previous);
            }
        }
    }

    /** Wakes requests waiting for the budget, so the ones whose job was stopped end without being sent. */
    public static void wakeRequestBudgetWaiters() {
        synchronized (FafApiCommunicationService.class) {
            FafApiCommunicationService.class.notifyAll();
        }
    }

    private static void throwIfRequestCancelled() {
        BooleanSupplier cancelled = requestCancellation.get();
        if (cancelled != null && cancelled.getAsBoolean()) {
            throw new CancellationException("API request not sent: the job was stopped");
        }
    }

    public static synchronized void checkRateLimit() {
        throwIfRequestCancelled();
        long currentTime = System.currentTimeMillis();

        while (!requestTimestamps.isEmpty() && currentTime - requestTimestamps.peek() > ONE_MINUTE_IN_MILLIS) {
            requestTimestamps.poll();
        }

        // Wait in a loop until a slot is available. Using wait() releases the monitor while
        // sleeping so other threads can enter the method and check the limit concurrently.
        while (requestTimestamps.size() >= effectiveMaxRequestsPerMinute) {
            long waitTime = requestTimestamps.peek() + ONE_MINUTE_IN_MILLIS - currentTime;
            if (waitTime > 0) {
                try {
                    FafApiCommunicationService.class.wait(waitTime);
                } catch (InterruptedException e) {
                    // Do not let the request through uncounted: the caller was stopped while waiting.
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted while waiting for the API request budget", e);
                }
            }
            throwIfRequestCancelled();
            currentTime = System.currentTimeMillis();
            while (!requestTimestamps.isEmpty() && currentTime - requestTimestamps.peek() > ONE_MINUTE_IN_MILLIS) {
                requestTimestamps.poll();
            }
        }

        requestTimestamps.add(System.currentTimeMillis());
    }

    public static long getCooldownRemainingMillis() {
        long now = System.currentTimeMillis();
        if (requestTimestamps.size() < effectiveMaxRequestsPerMinute) {
            return 0;
        }
        return Math.max(0, (requestTimestamps.peek() + ONE_MINUTE_IN_MILLIS) - now);
    }

    public void forceRenameUserName(String userId, String newName) {
        checkRateLimit();
        // The RestTemplate encodes the variables; an already encoded URL would be encoded twice.
        String url = "/users/{userId}/forceChangeUsername?newUsername={newUsername}";
        try {
            restTemplate.exchange(url, HttpMethod.POST, null, Void.class, Map.of("userId", userId, "newUsername", newName));
        } catch (ApiException e) {
            // The API rejected the name: the rename dialog shows the reason, so no global error dialog.
            throw e;
        } catch (Throwable t) {
            applicationEventPublisher.publishEvent(new FafApiFailModifyEvent(t, Void.class,
                    "/users/" + userId + "/forceChangeUsername?newUsername=" + newName));
            throw t;
        }
    }

    @SneakyThrows
    public <T extends ElideEntity> T post(ElideNavigatorOnCollection<T> navigator, T object) {
        checkRateLimit();
        String url = navigator.build();
        HttpHeaders httpHeaders = new HttpHeaders();
        httpHeaders.setAccept(Collections.singletonList(MediaType.APPLICATION_JSON));
        httpHeaders.setContentType(MediaType.APPLICATION_JSON);

        try {
            JSONAPIDocument<T> data = new JSONAPIDocument<>(object);
            String dataString = new String(defaultResourceConverter.writeDocument(data));
            authorizedLatch.await();
            HttpEntity<String> httpEntity = new HttpEntity<>(dataString, httpHeaders);
            ResponseEntity<T> entity = restTemplate.exchange(url, HttpMethod.POST, httpEntity, navigator.getDtoClass());

            cycleAvoidingMappingContext.clearCache();

            return entity.getBody();
        } catch (Throwable t) {
            applicationEventPublisher.publishEvent(new FafApiFailModifyEvent(t, navigator.getDtoClass(), url));
            throw t;
        }
    }

    @SneakyThrows
    public <T extends ElideEntity> T patch(ElideNavigatorOnId<T> routeBuilder, UpdateDto<T> object) {
        checkRateLimit();
        cycleAvoidingMappingContext.clearCache();
        String url = routeBuilder.build();

        HttpHeaders httpHeaders = new HttpHeaders();
        httpHeaders.setAccept(Collections.singletonList(MediaType.APPLICATION_JSON));
        httpHeaders.setContentType(MediaType.APPLICATION_JSON);

        try {
            JSONAPIDocument<UpdateDto<T>> data = new JSONAPIDocument<>(object);
            String dataString = new String(updateResourceConverter.writeDocument(data));
            authorizedLatch.await();
            HttpEntity<String> httpEntity = new HttpEntity<>(dataString, httpHeaders);
            return restTemplate.exchange(url, HttpMethod.PATCH, httpEntity, routeBuilder.getDtoClass()).getBody();
        } catch (Throwable t) {
            applicationEventPublisher.publishEvent(new FafApiFailModifyEvent(t, routeBuilder.getDtoClass(), url));
            throw t;
        }
    }

    @SneakyThrows
    public <T extends ElideEntity> T patch(ElideNavigatorOnId<T> routeBuilder, T object) {
        checkRateLimit();
        cycleAvoidingMappingContext.clearCache();
        String url = routeBuilder.build();

        try {
            authorizedLatch.await();
            return restTemplate.patchForObject(url, object, routeBuilder.getDtoClass());
        } catch (Throwable t) {
            applicationEventPublisher.publishEvent(new FafApiFailModifyEvent(t, routeBuilder.getDtoClass(), url));
            throw t;
        }
    }

    public <T extends ElideEntity> void delete(T entity) {
        delete(ElideNavigator.of(entity));
    }

    @SneakyThrows
    public void delete(ElideNavigatorOnId<?> navigator) {
        checkRateLimit();
        String url = navigator.build();

        try {
            authorizedLatch.await();
            restTemplate.delete(url);
        } catch (Throwable t) {
            applicationEventPublisher.publishEvent(new FafApiFailModifyEvent(t, navigator.getDtoClass(), url));
            throw t;
        }
    }

    @SneakyThrows
    public <T extends ElideEntity> T getOne(ElideNavigatorOnId<T> navigator) {
        return getOne(navigator.build(), navigator.getDtoClass(), Collections.emptyMap());
    }

    @SneakyThrows
    public <T extends ElideEntity> T getOne(String endpointPath, Class<T> type) {
        return getOne(endpointPath, type, Collections.emptyMap());
    }

    @SneakyThrows
    public <T extends ElideEntity> T getOne(String endpointPath, Class<T> type, java.util.Map<String, Serializable> params) {
        checkRateLimit();
        cycleAvoidingMappingContext.clearCache();
        try {
            return restTemplate.getForObject(endpointPath, type, params);
        } catch (Throwable t) {
            applicationEventPublisher.publishEvent(new FafApiFailGetEvent(t, endpointPath, type));
            throw t;
        }
    }

    public <T extends ElideEntity> List<T> getFirstPageOnlyForFindUsersByAttribute(Class<T> clazz, ElideNavigatorOnCollection<T> routeBuilder, int pageSize) {
        // If the total number of results is lower than the max page size, no additional requests are made.
        routeBuilder.pageSize(pageSize).pageNumber(1);
        return getPage(clazz, routeBuilder, pageSize, 1, Collections.emptyMap());
    }

    @SneakyThrows
    public <T extends ElideEntity> List<T> getAll(Class<T> clazz, ElideNavigatorOnCollection<T> routeBuilder) {
        int page = 1;
        int pageSize = environmentProperties.getMaxPageSize();
        List<T> result = new LinkedList<>();

        List<T> current;
        do {
            current = getPage(clazz, routeBuilder, pageSize, page++, Collections.emptyMap());
            result.addAll(current);

            // Stop early if the returned page has fewer elements than the page size
            if (current.size() < pageSize) {
                break;
            }

        } while (!current.isEmpty());

        return result;
    }

    public <T extends ElideEntity> List<T> getAll(Class<T> clazz, ElideNavigatorOnCollection<T> routeBuilder, java.util.Map<String, Serializable> params) {
        return getMany(clazz, routeBuilder, environmentProperties.getMaxPageSize(), params);
    }

    @SneakyThrows
    public <T extends ElideEntity> List<T> getMany(
            Class<T> clazz,
            ElideNavigatorOnCollection<T> routeBuilder,
            int count,
            Map<String, Serializable> params) {

        List<T> result = new LinkedList<>();
        int page = 1;
        List<T> current;
        // One page size for every page: the server places page n at (n - 1) * size, so a smaller last page
        // would start inside rows already fetched. The surplus of the last page is truncated below.
        int pageSize = Math.min(environmentProperties.getMaxPageSize(), count);

        while (result.size() < count) {
            current = getPage(clazz, routeBuilder, pageSize, page++, params);
            result.addAll(current);

            // Stop early if fewer results than a full page were returned
            if (current.size() < pageSize) {
                break;
            }
        }

        // Truncate to requested count
        result = result.subList(0, Math.min(result.size(), count));

        return result;
    }

    public <T extends ElideEntity> List<T> getPage(Class<T> clazz, ElideNavigatorOnCollection<T> routeBuilder, int pageSize, int page, java.util.Map<String, Serializable> params) {
        java.util.Map<String, List<String>> multiValues = params.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> Collections.singletonList(String.valueOf(entry.getValue()))));

        return getPage(clazz, routeBuilder, pageSize, page, CollectionUtils.toMultiValueMap(multiValues));
    }

    public <T extends ElideEntity> List<T> getPage(Class<T> clazz, ElideNavigatorOnCollection<T> routeBuilder, int pageSize, int page, MultiValueMap<String, String> params) {
        return getPage(clazz, routeBuilder, pageSize, page, params, "");
    }

    /**
     * Like getPage, but the server sends only the given fields of each JSON:API type. Without this it also looks up
     * the ids of every relationship of every record, included or not. Once any type is listed, a type that is
     * missing here comes back without any fields. The server rejects unknown field names with a 400, which is
     * thrown without publishing a {@link FafApiFailGetEvent}.
     */
    public <T extends ElideEntity> List<T> getPageWithFields(Class<T> clazz, ElideNavigatorOnCollection<T> routeBuilder,
                                                             Map<String, List<String>> fieldsByType, int pageSize, int page) {
        String fieldsQuery = fieldsByType.entrySet().stream()
                .map(entry -> "&fields[" + entry.getKey() + "]=" + String.join(",", entry.getValue()))
                .collect(Collectors.joining());
        return getPage(clazz, routeBuilder, pageSize, page, CollectionUtils.toMultiValueMap(Map.of()), fieldsQuery);
    }

    @SuppressWarnings("unchecked")
    @SneakyThrows
    private <T extends ElideEntity> List<T> getPage(Class<T> clazz, ElideNavigatorOnCollection<T> routeBuilder, int pageSize, int page,
                                                    MultiValueMap<String, String> params, String extraQuery) {
        checkRateLimit();
        authorizedLatch.await();
        String route = routeBuilder
                .pageSize(pageSize)
                .pageNumber(page)
                .build() + extraQuery;
        cycleAvoidingMappingContext.clearCache();
        log.debug("Sending API request: {}", route);

        try {
            return (List<T>) restTemplate.getForObject(
                    route,
                    Array.newInstance(clazz, 0).getClass(),
                    params);
        } catch (RuntimeException t) {
            // A rejected field list is up to the caller, who can still ask for the full records.
            boolean fieldsRejected = !extraQuery.isEmpty() && t instanceof HttpClientErrorException.BadRequest;
            if (fieldsRejected || isInterruptedRequest(t)) {
                throw t;
            }
            log.error("API returned error on getPage for route ''{}''", route, t);
            applicationEventPublisher.publishEvent(new FafApiFailGetEvent(t, route, routeBuilder.getDtoClass()));
            throw t;
        }
    }

    @SuppressWarnings("unchecked")
    @SneakyThrows
    public <T extends ElideEntity> List<T> getPageForSmurfVillageLookup(Class<T> clazz,
                                                                        ElideNavigatorOnCollection<T> routeBuilder,
                                                                        int pageSize,
                                                                        int page,
                                                                        MultiValueMap<String, String> params) {
        checkRateLimit();
        authorizedLatch.await();

        // Build route without unnecessary includes
        String route = routeBuilder
                .addInclude("uniqueIdAssignments")
                .addInclude("uniqueIdAssignments.uniqueId")
                .addInclude("accountLinks")
                .pageSize(pageSize)
                .pageNumber(page)
                .build();

        cycleAvoidingMappingContext.clearCache();
        log.debug("Sending API request (Smurf Village Lookup): {}", route);

        try {
            return (List<T>) restTemplate.getForObject(
                    route,
                    Array.newInstance(clazz, 0).getClass(),
                    params);
        } catch (RuntimeException t) {
            if (isInterruptedRequest(t)) {
                throw t;
            }
            log.error("API returned error on Smurf Village Lookup for route '{}'", route, t);
            applicationEventPublisher.publishEvent(new FafApiFailGetEvent(t, route, routeBuilder.getDtoClass()));
            throw t;
        }
    }

    /**
     * Total number of records matching the route's filter, from Elide's {@code page[totals]} meta (one record is
     * fetched). Empty when the API does not report a total.
     */
    @SneakyThrows
    public <T extends ElideEntity> OptionalLong count(ElideNavigatorOnCollection<T> routeBuilder) {
        checkRateLimit();
        authorizedLatch.await();
        String route = routeBuilder.pageSize(1).pageNumber(1).build() + "&page[totals]";
        log.debug("Sending API count request: {}", route);
        HttpHeaders headers = new HttpHeaders();
        headers.setAccept(List.of(MediaType.parseMediaType("application/vnd.api+json")));
        ResponseEntity<String> response = restTemplate.exchange(route, HttpMethod.GET, new HttpEntity<>(headers),
                String.class, Collections.emptyMap());
        com.fasterxml.jackson.databind.JsonNode total;
        try {
            total = new com.fasterxml.jackson.databind.ObjectMapper()
                    .readTree(response.getBody()).path("meta").path("page").path("totalRecords");
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            log.warn("Could not parse API count response for route '{}'", route, e);
            return OptionalLong.empty();
        }
        return total.isNumber() ? OptionalLong.of(total.asLong()) : OptionalLong.empty();
    }

    private static boolean isInterruptedRequest(Throwable throwable) {
        for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
            if (cause instanceof InterruptedException
                    || cause instanceof InterruptedIOException
                    || cause instanceof ClosedByInterruptException) {
                return true;
            }
        }
        return false;
    }

    public static int getRequestsInLastMinute() {
        long currentTime = System.currentTimeMillis();
        requestTimestamps.removeIf(timestamp -> currentTime - timestamp > ONE_MINUTE_IN_MILLIS);
        return requestTimestamps.size();
    }

    public static double getRequestsPerSecondRolling(int windowInSeconds) {
        long currentTime = System.currentTimeMillis();
        long windowMillis = windowInSeconds * 1000L;
        long count = requestTimestamps.stream()
                .filter(timestamp -> currentTime - timestamp <= windowMillis)
                .count();
        return count / (double) windowInSeconds;
    }
}
