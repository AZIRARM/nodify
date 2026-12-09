package com.itexpert.content.core.helpers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.itexpert.content.core.handlers.NotificationHandler;
import com.itexpert.content.lib.enums.NotificationEnum;
import com.itexpert.content.lib.models.ContentNode;
import com.itexpert.content.lib.models.Notification;
import com.itexpert.content.lib.models.WebhookConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WebhookHelperTest {

    private WebClient webClient;
    private WebClient.RequestBodyUriSpec requestBodyUriSpec;
    private WebClient.RequestBodySpec requestBodySpec;
    @SuppressWarnings("rawtypes")
    private WebClient.RequestHeadersSpec requestHeadersSpec;
    private WebClient.ResponseSpec responseSpec;
    private NotificationHandler notificationService;
    private ObjectMapper objectMapper;
    private WebhookHelper webhookHelper;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        webClient = mock(WebClient.class);
        requestBodyUriSpec = mock(WebClient.RequestBodyUriSpec.class);
        requestBodySpec = mock(WebClient.RequestBodySpec.class);
        requestHeadersSpec = mock(WebClient.RequestHeadersSpec.class);
        responseSpec = mock(WebClient.ResponseSpec.class);
        notificationService = mock(NotificationHandler.class);
        objectMapper = new ObjectMapper();

        webhookHelper = new WebhookHelper(webClient, notificationService, objectMapper);

        when(webClient.method(any(HttpMethod.class))).thenReturn(requestBodyUriSpec);
        when(requestBodyUriSpec.uri(any(String.class))).thenReturn(requestBodySpec);
        when(requestBodySpec.contentType(any(MediaType.class))).thenReturn(requestBodySpec);
        when(requestBodySpec.header(any(String.class), any(String.class))).thenReturn(requestBodySpec);
        when(requestBodySpec.bodyValue(any())).thenReturn(requestHeadersSpec);
        when(requestHeadersSpec.retrieve()).thenReturn(responseSpec);
        when(responseSpec.toBodilessEntity()).thenReturn(Mono.just(ResponseEntity.ok().build()));

        Notification notification = Notification.builder()
                .id(UUID.randomUUID())
                .type("CONTENT_NODE")
                .build();
        when(notificationService.create(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Mono.just(notification));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> capturePayload() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(requestBodySpec).bodyValue(captor.capture());
        return (Map<String, Object>) captor.getValue();
    }

    @Test
    void executeWebhooks_shouldReturnEmpty_whenModelIsNull() {
        StepVerifier.create(webhookHelper.executeWebhooks(null))
                .verifyComplete();

        verify(webClient, never()).method(any());
        verify(notificationService, never()).create(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void executeWebhooks_shouldReturnModel_whenWebhooksListIsEmpty() {
        ContentNode model = new ContentNode();
        model.setCode("PAGE-HOME");
        model.setWebhooks(List.of());

        StepVerifier.create(webhookHelper.executeWebhooks(model))
                .assertNext(res -> assertEquals("PAGE-HOME", res.getCode()))
                .verifyComplete();

        verify(webClient, never()).method(any());
        verify(notificationService, never()).create(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void sendSingleWebhook_shouldSendPayloadWithConfiguredContentCodeAndAppNameAndBearerHeader() {
        ContentNode source = new ContentNode();
        source.setCode("ARTICLE-1");

        WebhookConfiguration wh = new WebhookConfiguration(
                "ssg-build",
                "https://hooks.example.org/ssg",
                "secret-token-123",
                "post",
                "SSG-CONFIG-1",
                "nodify-ssg"
        );

        StepVerifier.create(webhookHelper.sendSingleWebhook(source, wh))
                .verifyComplete();

        verify(webClient).method(HttpMethod.POST);
        verify(requestBodyUriSpec).uri("https://hooks.example.org/ssg");
        verify(requestBodySpec).header(HttpHeaders.AUTHORIZATION, "Bearer secret-token-123");

        Map<String, Object> sentPayload = capturePayload();
        assertEquals("nodify-ssg", sentPayload.get("appName"));
        assertEquals("SSG-CONFIG-1", sentPayload.get("contentConfigurationCode"));
        assertNotNull(sentPayload.get("date"));
        assertFalse(sentPayload.get("date").toString().isBlank());

        ArgumentCaptor<String> descCaptor = ArgumentCaptor.forClass(String.class);
        verify(notificationService, times(1)).create(
                eq(NotificationEnum.WEBHOOK),
                descCaptor.capture(),
                eq(null),
                eq("CONTENT_NODE"),
                eq("ARTICLE-1"),
                eq(null),
                eq(true)
        );
        assertTrue(descCaptor.getValue().contains("ssg-build"));
        assertTrue(descCaptor.getValue().contains("SSG-CONFIG-1"));
        assertTrue(descCaptor.getValue().contains("nodify-ssg"));
    }

    @Test
    void sendSingleWebhook_shouldFallbackToSourceCodeWhenContentCodeBlankAndOmitAuthWhenSecretBlank() {
        ContentNode source = new ContentNode();
        source.setCode("NEWS-42");

        WebhookConfiguration wh = new WebhookConfiguration(
                "newsletter-hook",
                "https://hooks.example.org/newsletter",
                "  ",
                null,
                "",
                "nodify-newsletter"
        );

        StepVerifier.create(webhookHelper.sendSingleWebhook(source, wh))
                .verifyComplete();

        verify(webClient).method(HttpMethod.POST);
        verify(requestBodySpec, never()).header(eq(HttpHeaders.AUTHORIZATION), any());

        Map<String, Object> sentPayload = capturePayload();
        assertEquals("nodify-newsletter", sentPayload.get("appName"));
        assertEquals("NEWS-42", sentPayload.get("contentConfigurationCode"));
    }

    @Test
    void sendSingleWebhook_shouldError_whenHttpMethodIsInvalid() {
        ContentNode source = new ContentNode();
        source.setCode("DOC-1");

        WebhookConfiguration wh = mock(WebhookConfiguration.class);
        when(wh.normalizedMethod()).thenReturn(null);
        when(wh.url()).thenReturn("https://hooks.example.org/bad");

        StepVerifier.create(webhookHelper.sendSingleWebhook(source, wh))
                .expectError(IllegalArgumentException.class)
                .verify();

        verify(notificationService, never()).create(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void executeWebhooks_shouldContinueRemainingWebhooksAndReturnModel_whenOneFails() {
        ContentNode source = new ContentNode();
        source.setCode("PAGE-MULTI");

        WebhookConfiguration failingWh = new WebhookConfiguration(
                "failing-hook",
                "https://hooks.example.org/fail",
                null,
                "POST",
                "CFG-FAIL",
                "app-fail"
        );
        WebhookConfiguration succeedingWh = new WebhookConfiguration(
                "ok-hook",
                "https://hooks.example.org/ok",
                null,
                "PUT",
                "CFG-OK",
                "app-ok"
        );
        source.setWebhooks(List.of(failingWh, succeedingWh));

        when(responseSpec.toBodilessEntity())
                .thenReturn(Mono.error(new RuntimeException("Connection refused")))
                .thenReturn(Mono.just(ResponseEntity.ok().build()));

        StepVerifier.create(webhookHelper.executeWebhooks(source))
                .assertNext(res -> assertEquals("PAGE-MULTI", res.getCode()))
                .verifyComplete();

        verify(notificationService, times(1)).create(
                eq(NotificationEnum.WEBHOOK),
                any(),
                any(),
                eq("CONTENT_NODE"),
                eq("PAGE-MULTI"),
                any(),
                eq(true)
        );
    }
}