package com.itexpert.content.core.helpers;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.itexpert.content.core.handlers.NotificationHandler;
import com.itexpert.content.lib.models.ContentNode;
import com.itexpert.content.lib.enums.NotificationEnum;
import com.itexpert.content.lib.models.WebhookConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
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
                                    "Webhook execution failed name={} appName={} url={} method={} contentConfigurationCode={} sourceContentCode={}: {}",
                                    wh.name(),
                                    wh.appName(),
                                    wh.url(),
                                    wh.normalizedMethod(),
                                    resolveContentConfigurationCode(model, wh),
                                    model.getCode(),
                                    ex.getMessage()
                            );
                            return Mono.empty();
                        })
                )
                .then(Mono.just(model));
    }

    private String resolveContentConfigurationCode(ContentNode sourceModel, WebhookConfiguration wh) {
        if (wh.contentCode() != null && !wh.contentCode().isBlank()) {
            return wh.contentCode().trim();
        }
        return sourceModel.getCode();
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
        payload.put("contentConfigurationCode", resolveContentConfigurationCode(sourceModel, wh));
        return payload;
    }

    public Mono<Void> sendSingleWebhook(ContentNode sourceModel, WebhookConfiguration wh) {
        HttpMethod httpMethod;
        try {
            httpMethod = HttpMethod.valueOf(wh.normalizedMethod());
        } catch (IllegalArgumentException ex) {
            return Mono.error(new IllegalArgumentException("Invalid HTTP method: " + wh.normalizedMethod(), ex));
        }

        Map<String, Object> payload = buildPayload(sourceModel, wh);

        WebClient.RequestBodySpec requestSpec = webClient
                .method(httpMethod)
                .uri(wh.url())
                .contentType(MediaType.APPLICATION_JSON);

        if (wh.secret() != null && !wh.secret().isBlank()) {
            requestSpec = requestSpec.header(HttpHeaders.AUTHORIZATION, "Bearer " + wh.secret());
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
                    return notify(sourceModel, wh, payload);
                })
                .then();
    }

    private Mono<?> notify(ContentNode sourceModel, WebhookConfiguration wh, Object payload) {
        String serializedPayload = serializePayload(payload);
        String webhookName = (wh.name() != null && !wh.name().isBlank()) ? wh.name() : "webhook";
        String description = String.format(
                "[%s] %s %s (source=%s) -> sent: %s",
                webhookName,
                wh.normalizedMethod(),
                wh.url(),
                sourceModel.getCode(),
                serializedPayload
        );

        log.debug("Creating notification for webhook name={} sourceContentCode={}", webhookName, sourceModel.getCode());

        return notificationService.create(
                NotificationEnum.WEBHOOK,
                description,
                null,
                "CONTENT_NODE",
                sourceModel.getCode(),
                null,
                true
        );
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