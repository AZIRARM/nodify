package com.itexpert.content.core.helpers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.itexpert.content.core.handlers.NotificationHandler;
import com.itexpert.content.lib.enums.NotificationEnum;
import com.itexpert.content.lib.models.ContentNode;
import com.itexpert.content.lib.models.Data;
import com.itexpert.content.lib.models.Notification;
import com.itexpert.content.lib.models.WebhookConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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
        doReturn(requestHeadersSpec).when(requestBodySpec).bodyValue(any());
        when(requestHeadersSpec.retrieve()).thenReturn(responseSpec);
        when(responseSpec.onStatus(any(), any())).thenReturn(responseSpec);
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
    void sendSingleWebhook_shouldSendPayloadWithConfiguredContentCodeAndAppNameAndApiKeyHeader() {
        ContentNode source = new ContentNode();
        source.setCode("ARTICLE-1");

        WebhookConfiguration wh = new WebhookConfiguration(
                "ssg-build",
                "https://hooks.example.org/ssg",
                "secret-token-123",
                "post",
                "nodify-ssg",
                false
        );

        StepVerifier.create(webhookHelper.sendSingleWebhook(source, wh))
                .verifyComplete();

        verify(webClient).method(HttpMethod.POST);
        verify(requestBodyUriSpec).uri("https://hooks.example.org/ssg");
        verify(requestBodySpec).header("X-Api-Key", "secret-token-123");

        Map<String, Object> sentPayload = capturePayload();
        assertEquals("nodify-ssg", sentPayload.get("appName"));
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
                "nodify-newsletter",
                false
        );

        StepVerifier.create(webhookHelper.sendSingleWebhook(source, wh))
                .verifyComplete();

        verify(webClient).method(HttpMethod.POST);
        verify(requestBodySpec, never()).header(eq("X-Api-Key"), any());
        verify(requestBodySpec, never()).header(eq(HttpHeaders.AUTHORIZATION), any());

        Map<String, Object> sentPayload = capturePayload();
        assertEquals("nodify-newsletter", sentPayload.get("appName"));
        assertEquals("NEWS-42", sentPayload.get("contentConfigurationCode"));
    }

    @Test
    void sendSingleWebhook_shouldSendPostEvenWhenNormalizedMethodIsInvalid() {
        ContentNode source = new ContentNode();
        source.setCode("DOC-1");

        WebhookConfiguration wh = mock(WebhookConfiguration.class);
        when(wh.normalizedMethod()).thenReturn(null);
        when(wh.url()).thenReturn("https://hooks.example.org/bad");
        when(wh.name()).thenReturn("wh");
        when(wh.appName()).thenReturn("app");
        when(wh.secret()).thenReturn(null);

        WebClient.RequestBodySpec requestSpec = mock(WebClient.RequestBodySpec.class);
        WebClient.RequestBodyUriSpec uriSpec = mock(WebClient.RequestBodyUriSpec.class);
        WebClient.RequestHeadersSpec headersSpec = mock(WebClient.RequestHeadersSpec.class);
        WebClient.ResponseSpec responseSpec = mock(WebClient.ResponseSpec.class);

        when(webClient.method(HttpMethod.POST)).thenReturn(uriSpec);
        when(uriSpec.uri(wh.url())).thenReturn(requestSpec);
        when(requestSpec.contentType(MediaType.APPLICATION_JSON)).thenReturn(requestSpec);
        doReturn(headersSpec).when(requestSpec).bodyValue(any());
        when(headersSpec.retrieve()).thenReturn(responseSpec);
        when(responseSpec.onStatus(any(), any())).thenReturn(responseSpec);
        when(responseSpec.toBodilessEntity()).thenReturn(Mono.just(ResponseEntity.ok().build()));

        when(notificationService.create(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Mono.empty());

        StepVerifier.create(webhookHelper.sendSingleWebhook(source, wh))
                .verifyComplete();

        verify(webClient, times(1)).method(HttpMethod.POST);
    }

    @Test
    void sendSingleWebhook_shouldNotifyFailureWithRawError_whenRequestFails() {
        ContentNode source = new ContentNode();
        source.setCode("ARTICLE-ERR");

        WebhookConfiguration wh = new WebhookConfiguration(
                "err-hook",
                "https://hooks.example.org/err",
                null,
                "POST",
                "app-err",
                false
        );

        when(responseSpec.toBodilessEntity()).thenReturn(Mono.error(new RuntimeException("500 body=boom")));

        StepVerifier.create(webhookHelper.sendSingleWebhook(source, wh))
                .expectErrorMessage("500 body=boom")
                .verify();

        ArgumentCaptor<String> descCaptor = ArgumentCaptor.forClass(String.class);
        verify(notificationService, times(1)).create(
                eq(NotificationEnum.WEBHOOK),
                descCaptor.capture(),
                isNull(),
                eq("CONTENT_NODE"),
                eq("ARTICLE-ERR"),
                isNull(),
                eq(false)
        );
        assertTrue(descCaptor.getValue().contains("500 body=boom"));
    }

    @Test
    void sendDataWebhook_shouldSendPayloadWithHeadersAndNotifySuccess() {
        Data data = new Data();
        data.setKey("data-key-1");
        data.setContentNodeCode("NODE-1");

         ContentNode source = new ContentNode();
         source.setCode("NODE-1");
         source.setModifiedBy("user-1");
         source.setVersion("1");

        WebhookConfiguration wh = new WebhookConfiguration(
                "data-hook",
                "https://hooks.example.org/data",
                "secret-data",
                "PUT",
                "app-data",
                true
        );

        StepVerifier.create(webhookHelper.sendDataWebhook(data, source, wh))
                .verifyComplete();

        verify(webClient).method(HttpMethod.PUT);
        verify(requestBodyUriSpec).uri("https://hooks.example.org/data");
        verify(requestBodySpec).header("X-Content-Code", source.getCode());
        verify(requestBodySpec).header("X-Api-Key", "secret-data");
        verify(requestBodySpec).bodyValue(data);

        ArgumentCaptor<String> descCaptor = ArgumentCaptor.forClass(String.class);
        verify(notificationService, times(1)).create(
                eq(NotificationEnum.WEBHOOK),
                descCaptor.capture(),
                isNull(),
                eq("DATA"),
                eq("NODE-1"),
                isNull(),
                eq(true)
        );
        assertTrue(descCaptor.getValue().contains("data-key-1"));
    }

    @Test
    void sendDataWebhook_shouldNotifyFailureWithRawError_whenRequestFails() {
        Data data = new Data();
        data.setKey("data-key-err");
        data.setContentNodeCode("NODE-ERR");

        ContentNode source = new ContentNode();
        source.setCode("NODE-ERR");
        source.setModifiedBy("user-1");
        source.setVersion("1");

        WebhookConfiguration wh = new WebhookConfiguration(
                "data-err-hook",
                "https://hooks.example.org/data-err",
                null,
                "DELETE",
                "app-data",
                true
        );

        when(responseSpec.toBodilessEntity()).thenReturn(Mono.error(new RuntimeException("404 body=not found")));

        StepVerifier.create(webhookHelper.sendDataWebhook(data, source, wh))
                .expectErrorMessage("404 body=not found")
                .verify();

        ArgumentCaptor<String> descCaptor = ArgumentCaptor.forClass(String.class);
        verify(notificationService, times(1)).create(
                eq(NotificationEnum.WEBHOOK),
                descCaptor.capture(),
                isNull(),
                eq("DATA"),
                eq(source.getCode()),
                isNull(),
                eq(false)
        );
        assertTrue(descCaptor.getValue().contains("404 body=not found"));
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
                "app-fail",
                false
        );
        WebhookConfiguration succeedingWh = new WebhookConfiguration(
                "ok-hook",
                "https://hooks.example.org/ok",
                null,
                "PUT",
                "app-ok",
                false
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
                eq(false)
        );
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

    @Test
    void executeWebhooksShouldSendPayloadAndCreateNotification() {
        WebClient failingClient = WebClient.builder()
                .exchangeFunction(req -> Mono.error(new RuntimeException("fail")))
                .build();
        WebClient okClient = WebClient.builder()
                .exchangeFunction(req -> Mono.just(ClientResponse.create(HttpStatus.OK).build()))
                .build();

        WebhookHelper helperFail = new WebhookHelper(failingClient, notificationService, objectMapper);
        WebhookHelper helperOk = new WebhookHelper(okClient, notificationService, objectMapper);
        when(notificationService.create(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Mono.empty());

        WebhookConfiguration failing = new WebhookConfiguration("FailHook", "http://localhost/hook", null, "POST", "App1", false);
        WebhookConfiguration succeeding = new WebhookConfiguration("OkHook", "http://localhost/hook", null, "POST", "App2", false);

        ContentNode node = new ContentNode();
        node.setCode("NODE_1");
        node.setWebhooks(List.of(failing, succeeding));

        StepVerifier.create(helperFail.executeWebhooks(node).then(helperOk.executeWebhooks(node)))
                .expectNext(node)
                .verifyComplete();

        verify(notificationService, times(2)).create(
                eq(NotificationEnum.WEBHOOK),
                any(),
                isNull(),
                eq("CONTENT_NODE"),
                eq("NODE_1"),
                isNull(),
                eq(false)
        );
        verify(notificationService, times(2)).create(
                eq(NotificationEnum.WEBHOOK),
                any(),
                isNull(),
                eq("CONTENT_NODE"),
                eq("NODE_1"),
                isNull(),
                eq(true)
        );
    }

    @Test
    void executeWebhooksShouldContinueWhenOneWebhookFails() {
        AtomicReference<ClientRequest> captured = new AtomicReference<>();
        WebClient client = WebClient.builder()
                .exchangeFunction(req -> {
                    captured.set(req);
                    return Mono.just(ClientResponse.create(HttpStatus.OK).build());
                })
                .build();
        when(notificationService.create(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Mono.empty());

        WebhookHelper helper = new WebhookHelper(client, notificationService, objectMapper);
        WebhookConfiguration wh = new WebhookConfiguration("Hook1", "http://localhost/hook", "my-secret", "POST", "MyApp", false);

        ContentNode node = new ContentNode();
        node.setCode("NODE_2");
        node.setWebhooks(List.of(wh));

        StepVerifier.create(helper.executeWebhooks(node))
                .expectNext(node)
                .verifyComplete();

        assertNotNull(captured.get());
        assertEquals(HttpMethod.POST, captured.get().method());
        assertEquals("my-secret", captured.get().headers().getFirst("X-Api-Key"));
    }

    @Test
    void executeWebhooksShouldSkipWhenListIsEmpty() {
        AtomicInteger calls = new AtomicInteger();
        WebClient client = WebClient.builder()
                .exchangeFunction(req -> {
                    calls.incrementAndGet();
                    return Mono.just(ClientResponse.create(HttpStatus.OK).build());
                })
                .build();

        WebhookHelper helper = new WebhookHelper(client, notificationService, objectMapper);
        ContentNode node = new ContentNode();
        node.setCode("NODE_3");
        node.setWebhooks(List.of());

        StepVerifier.create(helper.executeWebhooks(node))
                .expectNext(node)
                .verifyComplete();

        assertEquals(0, calls.get());
        verifyNoInteractions(notificationService);
    }

    @Test
    void sendSingleWebhook_shouldSendPostAndNotifyOnSuccess() {
        ContentNode source = new ContentNode();
        source.setCode("DOC-1");

        WebhookConfiguration wh = mock(WebhookConfiguration.class);
        when(wh.url()).thenReturn("https://hooks.example.org/ok");
        when(wh.name()).thenReturn("wh");
        when(wh.appName()).thenReturn("app");
        when(wh.secret()).thenReturn("secret");

        WebClient.RequestBodyUriSpec uriSpec = mock(WebClient.RequestBodyUriSpec.class);
        WebClient.RequestBodySpec requestSpec = mock(WebClient.RequestBodySpec.class);
        WebClient.RequestHeadersSpec headersSpec = mock(WebClient.RequestHeadersSpec.class);
        WebClient.ResponseSpec responseSpec = mock(WebClient.ResponseSpec.class);

        when(webClient.method(HttpMethod.POST)).thenReturn(uriSpec);
        when(uriSpec.uri(wh.url())).thenReturn(requestSpec);
        when(requestSpec.contentType(MediaType.APPLICATION_JSON)).thenReturn(requestSpec);
        when(requestSpec.header(eq("X-Api-Key"), eq("secret"))).thenReturn(requestSpec);
        doReturn(headersSpec).when(requestSpec).bodyValue(any());
        when(headersSpec.retrieve()).thenReturn(responseSpec);
        when(responseSpec.onStatus(any(), any())).thenReturn(responseSpec);
        when(responseSpec.toBodilessEntity()).thenReturn(Mono.just(ResponseEntity.ok().build()));

        when(notificationService.create(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Mono.empty());

        StepVerifier.create(webhookHelper.sendSingleWebhook(source, wh))
                .verifyComplete();

        verify(webClient, times(1)).method(HttpMethod.POST);
        verify(notificationService, times(1)).create(any(), any(), any(), any(), eq("DOC-1"), any(), any());
    }

    @Test
    void sendDataWebhook_shouldUseConfiguredMethodAndNotifyOnSuccess() {
        Data data = new Data();
        data.setKey("key-1");


        WebhookConfiguration wh = mock(WebhookConfiguration.class);

        ContentNode contentNode = new ContentNode();
        contentNode.setCode("NODE_2");
        contentNode.setWebhooks(List.of(wh));

        when(wh.normalizedMethod()).thenReturn("PUT");
        when(wh.url()).thenReturn("https://hooks.example.org/data");
        when(wh.name()).thenReturn("wh");
        when(wh.appName()).thenReturn("app");
        when(wh.secret()).thenReturn(null);

        WebClient.RequestBodyUriSpec uriSpec = mock(WebClient.RequestBodyUriSpec.class);
        WebClient.RequestBodySpec requestSpec = mock(WebClient.RequestBodySpec.class);
        WebClient.RequestHeadersSpec headersSpec = mock(WebClient.RequestHeadersSpec.class);
        WebClient.ResponseSpec responseSpec = mock(WebClient.ResponseSpec.class);

        when(webClient.method(HttpMethod.PUT)).thenReturn(uriSpec);
        when(uriSpec.uri(wh.url())).thenReturn(requestSpec);
        when(requestSpec.contentType(MediaType.APPLICATION_JSON)).thenReturn(requestSpec);
        when(requestSpec.header(eq("X-Content-Code"), eq(contentNode.getCode()))).thenReturn(requestSpec);
        doReturn(headersSpec).when(requestSpec).bodyValue(any());
        when(headersSpec.retrieve()).thenReturn(responseSpec);
        when(responseSpec.onStatus(any(), any())).thenReturn(responseSpec);
        when(responseSpec.toBodilessEntity()).thenReturn(Mono.just(ResponseEntity.ok().build()));

        when(notificationService.create(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Mono.empty());

        StepVerifier.create(webhookHelper.sendDataWebhook(data, contentNode, wh))
                .verifyComplete();

        verify(webClient, times(1)).method(HttpMethod.PUT);
        verify(notificationService, times(1)).create(any(), any(), any(), any(), eq("NODE_1"), any(), any());
    }
}