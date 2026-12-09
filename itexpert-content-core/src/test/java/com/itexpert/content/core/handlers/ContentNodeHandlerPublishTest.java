package com.itexpert.content.core.handlers;

import com.itexpert.content.core.helpers.ContentHelper;
import com.itexpert.content.core.helpers.ContentNodeSlugHelper;
import com.itexpert.content.core.helpers.WebhookHelper;
import com.itexpert.content.core.mappers.ContentNodeMapper;
import com.itexpert.content.core.repositories.ContentNodeRepository;
import com.itexpert.content.core.repositories.NodeRepository;
import com.itexpert.content.lib.enums.StatusEnum;
import com.itexpert.content.lib.models.ContentNode;
import com.itexpert.content.lib.models.Notification;
import com.itexpert.content.lib.models.UserPost;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ContentNodeHandlerPublishTest {

    private ContentNodeRepository contentNodeRepository;
    private ContentNodeMapper contentNodeMapper;
    private NodeRepository nodeRepository;
    private UserHandler userHandler;
    private NotificationHandler notificationHandler;
    private DataHandler dataHandler;
    private ContentHelper contentHelper;
    private ContentNodeSlugHelper contentNodeSlugHelper;
    private WebhookHelper webhookHelper;
    private ContentNodeHandler contentNodeHandler;

    @BeforeEach
    void setup() {
        contentNodeRepository = mock(ContentNodeRepository.class);
        contentNodeMapper = Mappers.getMapper(ContentNodeMapper.class);
        nodeRepository = mock(NodeRepository.class);
        userHandler = mock(UserHandler.class);
        notificationHandler = mock(NotificationHandler.class);
        dataHandler = mock(DataHandler.class);
        contentHelper = mock(ContentHelper.class);
        contentNodeSlugHelper = mock(ContentNodeSlugHelper.class);
        webhookHelper = mock(WebhookHelper.class);

        contentNodeHandler = new ContentNodeHandler(
                contentNodeRepository,
                contentNodeMapper,
                nodeRepository,
                userHandler,
                notificationHandler,
                dataHandler,
                contentHelper,
                contentNodeSlugHelper,
                webhookHelper
        );

        Notification notification = Notification.builder()
                .id(UUID.randomUUID())
                .user("Admin")
                .type("CONTENT_NODE")
                .build();

        when(userHandler.findById(any())).thenReturn(Mono.just(mock(UserPost.class)));
        when(contentNodeRepository.findByCodeAndStatus(any(), any())).thenReturn(Mono.empty());
        when(contentNodeRepository.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(notificationHandler.create(any(), any(), any(), any(), any(), any(), any())).thenReturn(Mono.just(notification));
        when(webhookHelper.executeWebhooks(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
    }

    private ContentNode buildNode(UUID id, String code, String version, StatusEnum status) {
        ContentNode node = new ContentNode();
        node.setId(id);
        node.setCode(code);
        node.setVersion(version);
        node.setStatus(status);
        return node;
    }

    private com.itexpert.content.lib.entities.ContentNode toEntity(ContentNode model) {
        return contentNodeMapper.fromModel(model);
    }

    @Test
    void publish_shouldCallCreateFirstPublication_whenNoPublishedNodeExists() {
        UUID contentNodeId = UUID.randomUUID();
        ContentNode snapshotModel = buildNode(contentNodeId, "NEW-NODE-CODE", "0", StatusEnum.SNAPSHOT);
        var snapshotEntity = toEntity(snapshotModel);

        when(contentNodeRepository.findById(contentNodeId)).thenReturn(Mono.just(snapshotEntity));
        when(contentNodeRepository.findByIdAndStatus(contentNodeId, StatusEnum.SNAPSHOT)).thenReturn(Mono.just(snapshotEntity));
        when(contentNodeRepository.findByCodeAndStatus(snapshotModel.getCode(), StatusEnum.PUBLISHED.name())).thenReturn(Mono.empty());
        when(contentNodeRepository.findByCodeAndStatus(snapshotModel.getCode(), StatusEnum.SNAPSHOT.name())).thenReturn(Mono.just(snapshotEntity));

        StepVerifier.create(contentNodeHandler.publish(snapshotModel.getCode(), true, "Admin"))
                .assertNext(result -> {
                    assertEquals(StatusEnum.PUBLISHED, result.getStatus());
                    assertEquals(snapshotModel.getId(), result.getId());
                })
                .verifyComplete();

        verify(contentNodeRepository, times(2)).save(any());
        verify(notificationHandler, times(1)).create(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void publish_shouldArchiveExistingPublished_whenExistingPublishedContent() {
        UUID snapshotContentId = UUID.randomUUID();
        ContentNode snapshotModel = buildNode(snapshotContentId, "CONTENT-CODE", "1", StatusEnum.SNAPSHOT);
        var snapshotEntity = toEntity(snapshotModel);

        UUID publishedContentId = UUID.randomUUID();
        ContentNode publishedModel = buildNode(publishedContentId, "CONTENT-CODE", "0", StatusEnum.PUBLISHED);
        var publishedEntity = toEntity(publishedModel);

        when(contentNodeRepository.findById(snapshotContentId)).thenReturn(Mono.just(snapshotEntity));
        when(contentNodeRepository.findByCodeAndStatus(snapshotModel.getCode(), StatusEnum.PUBLISHED.name()))
                .thenReturn(Mono.just(publishedEntity));
        when(contentNodeRepository.findByCodeAndStatus(snapshotModel.getCode(), StatusEnum.SNAPSHOT.name()))
                .thenReturn(Mono.just(snapshotEntity));

        StepVerifier.create(contentNodeHandler.publish(snapshotModel.getCode(), true, "Admin"))
                .assertNext(result -> {
                    assertEquals(StatusEnum.PUBLISHED, result.getStatus());
                    assertEquals(snapshotModel.getId(), result.getId());
                })
                .verifyComplete();

        verify(contentNodeRepository, times(3)).save(any());
        verify(notificationHandler, times(1)).create(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void publish_shouldExecuteWebhooksOnPublishedContent() {
        UUID contentNodeId = UUID.randomUUID();
        ContentNode snapshotModel = buildNode(contentNodeId, "WEBHOOK-NODE-CODE", "0", StatusEnum.SNAPSHOT);
        var snapshotEntity = toEntity(snapshotModel);

        when(contentNodeRepository.findById(contentNodeId)).thenReturn(Mono.just(snapshotEntity));
        when(contentNodeRepository.findByIdAndStatus(contentNodeId, StatusEnum.SNAPSHOT)).thenReturn(Mono.just(snapshotEntity));
        when(contentNodeRepository.findByCodeAndStatus(snapshotModel.getCode(), StatusEnum.PUBLISHED.name())).thenReturn(Mono.empty());
        when(contentNodeRepository.findByCodeAndStatus(snapshotModel.getCode(), StatusEnum.SNAPSHOT.name())).thenReturn(Mono.just(snapshotEntity));

        StepVerifier.create(contentNodeHandler.publish(snapshotModel.getCode(), true, "Admin"))
                .assertNext(result -> assertEquals(StatusEnum.PUBLISHED, result.getStatus()))
                .verifyComplete();

        verify(webhookHelper, times(1)).executeWebhooks(any());
    }

    @Test
    void publish_shouldThrowIllegalStateException_whenSnapshotNotFound() {
        StepVerifier.create(contentNodeHandler.publish("UNKNOWN-CODE", true, "Admin"))
                .expectErrorMatches(ex -> ex instanceof IllegalStateException
                        && "No SNAPSHOT to publish for content UNKNOWN-CODE".equals(ex.getMessage()))
                .verify();

        verify(contentNodeRepository, never()).save(any());
        verify(webhookHelper, never()).executeWebhooks(any());
    }

    @Test
    void publish_shouldCompletePublication_whenWebhookHelperReturnsNode() {
        UUID contentNodeId = UUID.randomUUID();
        ContentNode snapshotModel = buildNode(contentNodeId, "RESILIENT-NODE-CODE", "0", StatusEnum.SNAPSHOT);
        var snapshotEntity = toEntity(snapshotModel);

        when(contentNodeRepository.findById(contentNodeId)).thenReturn(Mono.just(snapshotEntity));
        when(contentNodeRepository.findByIdAndStatus(contentNodeId, StatusEnum.SNAPSHOT)).thenReturn(Mono.just(snapshotEntity));
        when(contentNodeRepository.findByCodeAndStatus(snapshotModel.getCode(), StatusEnum.PUBLISHED.name())).thenReturn(Mono.empty());
        when(contentNodeRepository.findByCodeAndStatus(snapshotModel.getCode(), StatusEnum.SNAPSHOT.name())).thenReturn(Mono.just(snapshotEntity));

        StepVerifier.create(contentNodeHandler.publish(snapshotModel.getCode(), true, "Admin"))
                .assertNext(result -> assertEquals(StatusEnum.PUBLISHED, result.getStatus()))
                .verifyComplete();

        verify(notificationHandler, times(1)).create(any(), any(), any(), any(), any(), any(), any());
    }
}