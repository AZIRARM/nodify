package com.itexpert.content.core.helpers;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.itexpert.content.core.handlers.NotificationHandler;
import com.itexpert.content.lib.enums.NotificationEnum;
import com.itexpert.content.lib.models.ContentNode;
import com.itexpert.content.lib.models.Data;
import com.itexpert.content.lib.models.WebhookConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class WebhookHelper {

    private static final Logger log = LoggerFactory.getLogger(WebhookHelper.class);

    private final WebClient webClient;
    private final NotificationHandler notificationService;
    private final ObjectMapper objectMapper;

    public WebhookHelper(WebClient webClient,
                         NotificationHandler notificationService,
                         ObjectMapper objectMapper) {
        this.webClient = webClient;
        this.notificationService = notificationService;
        this.objectMapper = objectMapper;
    }

    public Mono<ContentNode> executeWebhooks(ContentNode model) {
        if (model == null || model.getWebhooks() == null || model.getWebhooks().isEmpty()) {
            return Mono.justOrEmpty(model);
        }

        log.info("Executing {} webhook(s) for sourceContentCode={}", model.getWebhooks().size(), model.getCode());

        return Flux.<WebhookConfiguration>fromIterable(model.getWebhooks())
                .filter(wh -> wh != null && wh.url() != null && !wh.url().isBlank())
                .flatMap(wh -> sendSingleWebhook(model, wh)
                        .onErrorResume(ex -> {
                            log.warn(
                                    "Webhook execution failed name={} appName={} url={} method={} contentConfigurationCode={} : {}",
                                    wh.name(),
                                    wh.appName(),
                                    wh.url(),
                                    wh.normalizedMethod(),
                                    model.getCode(),
                                    ex.getMessage()
                            );
                            return Mono.empty();
                        })
                )
                .then(Mono.just(model));
    }

    private String resolveAppName(WebhookConfiguration wh) {
        if (wh.appName() != null && !wh.appName().isBlank()) {
            return wh.appName().trim();
        }
        return "";
    }

    private Map<String, Object> buildPayload(ContentNode sourceModel, WebhookConfiguration wh) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("appName", resolveAppName(wh));
        payload.put("date", Instant.now().toString());
        payload.put("contentConfigurationCode", sourceModel.getCode());
        return payload;
    }

    public Mono<Void> sendSingleWebhook(ContentNode sourceModel, WebhookConfiguration wh) {
        HttpMethod httpMethod = HttpMethod.POST;

        Map<String, Object> payload = buildPayload(sourceModel, wh);

        WebClient.RequestBodySpec requestSpec = webClient
                .method(httpMethod)
                .uri(wh.url())
                .contentType(MediaType.APPLICATION_JSON);

        if (wh.secret() != null && !wh.secret().isBlank()) {
            requestSpec = requestSpec.header("X-Api-Key", wh.secret().trim());
        }

        log.info(
                "Sending webhook name={} appName={} method={} url={} payload={}",
                wh.name(),
                wh.appName(),
                httpMethod,
                wh.url(),
                payload
        );

        return requestSpec
                .bodyValue(payload)
                .retrieve()
                .onStatus(HttpStatusCode::isError, resp ->
                        resp.bodyToMono(String.class)
                                .defaultIfEmpty("")
                                .flatMap(body -> Mono.error(new RuntimeException(
                                        resp.statusCode() + " body=" + body))))
                .toBodilessEntity()
                .flatMap(response -> {
                    log.info(
                            "Webhook delivered name={} appName={} url={} status={} payload={}",
                            wh.name(),
                            wh.appName(),
                            wh.url(),
                            response.getStatusCode(),
                            payload
                    );
                    return notifyContent(sourceModel, wh, payload);
                })
                .onErrorResume(ex -> notifyContentFailure(sourceModel, wh, payload, ex.getMessage())
                        .then(Mono.error(ex)))
                .then();
    }

    public Mono<Void> sendDataWebhook(Data data, ContentNode content, WebhookConfiguration wh) {
        HttpMethod httpMethod;
        try {
            httpMethod = HttpMethod.valueOf(wh.normalizedMethod());
        } catch (IllegalArgumentException ex) {
            return notifyDataFailure(data, content, wh, null, ex.getMessage())
                    .then(Mono.error(new IllegalArgumentException("Invalid HTTP method: " + wh.normalizedMethod(), ex)));
        }

        Object payload = data != null ? data : Map.of();

        WebClient.RequestBodySpec requestSpec = webClient
                .method(httpMethod)
                .uri(wh.url())
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Content-Code", content.getCode() != null ? content.getCode() : "");

        if (wh.secret() != null && !wh.secret().isBlank()) {
            requestSpec = requestSpec.header("X-Api-Key", wh.secret().trim());
        }

        log.info(
                "Sending data webhook name={} appName={} method={} url={} contentCode={} payload={}",
                wh.name(),
                wh.appName(),
                httpMethod,
                wh.url(),
                content.getCode(),
                payload
        );

        return requestSpec
                .bodyValue(payload)
                .retrieve()
                .onStatus(HttpStatusCode::isError, resp ->
                        resp.bodyToMono(String.class)
                                .defaultIfEmpty("")
                                .flatMap(body -> Mono.error(new RuntimeException(
                                        resp.statusCode() + " body=" + body))))
                .toBodilessEntity()
                .flatMap(response -> {
                    log.info(
                            "Data webhook delivered name={} appName={} url={} contentCode={} status={}",
                            wh.name(),
                            wh.appName(),
                            wh.url(),
                            content.getCode(),
                            response.getStatusCode()
                    );
                    return notifyData(data, content, wh, payload);
                })
                .onErrorResume(ex -> notifyDataFailure(data, content, wh, payload, ex.getMessage())
                        .then(Mono.error(ex)))
                .then();
    }

    private Mono<?> notifyContent(ContentNode sourceModel, WebhookConfiguration wh, Object payload) {
        String serializedPayload = serializePayload(payload);
        String webhookName = (wh.name() != null && !wh.name().isBlank()) ? wh.name() : "webhook";
        String application = (wh.appName() != null && !wh.appName().isBlank()) ? wh.appName() : "xxx";
        String code = sourceModel != null ? sourceModel.getCode() : "";
        String description = String.format(
                "[%s] %s %s (source=%s), application: %s -> sent: %s",
                webhookName,
                wh.normalizedMethod(),
                wh.url(),
                code,
                application,
                serializedPayload
        );

        log.debug("Creating notification for webhook name={} sourceContentCode={}", webhookName, code);

        return notificationService.create(
                NotificationEnum.WEBHOOK,
                description,
                sourceModel.getModifiedBy(),
                "CONTENT_NODE",
                code,
                sourceModel.getVersion(),
                true
        );
    }

    private Mono<?> notifyContentFailure(ContentNode sourceModel, WebhookConfiguration wh, Object payload, String errorMessage) {
        String serializedPayload = serializePayload(payload);
        String webhookName = (wh != null && wh.name() != null && !wh.name().isBlank()) ? wh.name() : "webhook";
        String application = (wh.appName() != null && !wh.appName().isBlank()) ? wh.appName() : "xxx";
        String code = sourceModel != null ? sourceModel.getCode() : "";
        String method = wh != null ? wh.normalizedMethod() : "";
        String url = wh != null ? wh.url() : "";
        String description = String.format(
                "[%s] %s %s (source=%s), application: %s  -> failed: %s | payload: %s",
                webhookName,
                method,
                url,
                code,
                application,
                errorMessage,
                serializedPayload
        );

        return notificationService.create(
                NotificationEnum.WEBHOOK,
                description,
                sourceModel.getModifiedBy(),
                "CONTENT_NODE",
                code,
                sourceModel.getVersion(),
                false
        ).onErrorResume(e -> Mono.empty());
    }

    private Mono<?> notifyData(Data data, ContentNode content, WebhookConfiguration wh, Object payload) {
        String serializedPayload = serializePayload(payload);
        String webhookName = (wh.name() != null && !wh.name().isBlank()) ? wh.name() : "webhook";
        String application = (wh.appName() != null && !wh.appName().isBlank()) ? wh.appName() : "xxx";
        String safeContentCode = content.getCode() != null ? content.getCode() : "";
        String dataKey = (data != null && data.getKey() != null) ? data.getKey() : "";
        String description = String.format(
                "[%s] %s %s (content=%s, dataKey=%s), application: %s-> sent: %s",
                webhookName,
                wh.normalizedMethod(),
                wh.url(),
                safeContentCode,
                dataKey,
                application,
                serializedPayload
        );

        log.debug(
                "Creating notification for data webhook name={} contentCode={} dataKey={}",
                webhookName,
                safeContentCode,
                dataKey
        );

        return notificationService.create(
                NotificationEnum.WEBHOOK,
                description,
                content.getModifiedBy(),
                "DATA",
                safeContentCode,
                content.getVersion(),
                true
        );
    }

    private Mono<?> notifyDataFailure(Data data, ContentNode content, WebhookConfiguration wh, Object payload, String errorMessage) {
        String serializedPayload = serializePayload(payload);
        String webhookName = (wh != null && wh.name() != null && !wh.name().isBlank()) ? wh.name() : "webhook";
        String application = (wh.appName() != null && !wh.appName().isBlank()) ? wh.appName() : "xxx";
        String safeContentCode = content.getCode() != null ? content.getCode() : "";
        String dataKey = (data != null && data.getKey() != null) ? data.getKey() : "";
        String method = wh != null ? wh.normalizedMethod() : "";
        String url = wh != null ? wh.url() : "";
        String description = String.format(
                "[%s] %s %s (content=%s, dataKey=%s), application: %s -> failed: %s | payload: %s",
                webhookName,
                method,
                url,
                safeContentCode,
                dataKey,
                application,
                errorMessage,
                serializedPayload
        );

        return notificationService.create(
                NotificationEnum.WEBHOOK,
                description,
                content.getModifiedBy(),
                "DATA",
                safeContentCode,
                content.getVersion(),
                false
        ).onErrorResume(e -> Mono.empty());
    }

    private String serializePayload(Object payload) {
        if (payload == null) {
            return "null";
        }
        if (payload instanceof String str) {
            return str;
        }
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            log.warn("Failed to serialize webhook payload for notification: {}", ex.getMessage());
            return String.valueOf(payload);
        }
    }
}