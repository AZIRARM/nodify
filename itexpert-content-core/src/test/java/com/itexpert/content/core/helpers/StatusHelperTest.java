package com.itexpert.content.core.helpers;

import com.itexpert.content.core.handlers.ContentNodeHandler;
import com.itexpert.content.core.mappers.NodeMapper;
import com.itexpert.content.core.repositories.ContentNodeRepository;
import com.itexpert.content.core.repositories.NodeRepository;
import com.itexpert.content.lib.enums.StatusEnum;
import com.itexpert.content.lib.models.ContentNode;
import com.itexpert.content.lib.models.Node;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StatusHelperTest {

    @Mock
    private NodeRepository nodeRepository;

    @Mock
    private NodeMapper nodeMapper;

    @Mock
    private ContentNodeHandler contentNodeHandler;

    @Mock
    private ContentNodeRepository contentNodeRepository;

    @InjectMocks
    private StatusHelper statusHelper;

    private Node node;
    private ContentNode contentNode;

    @BeforeEach
    void setUp() {
        node = new Node();
        node.setId(UUID.randomUUID());
        node.setCode("NODE-TEST-1");
        node.setStatus(StatusEnum.SNAPSHOT);
        node.setCreationDate(1000L);
        node.setModificationDate(2000L);

        contentNode = new ContentNode();
        contentNode.setId(UUID.randomUUID());
        contentNode.setCode("CONTENT-1");
        contentNode.setCreationDate(1000L);
        contentNode.setModificationDate(2000L);
    }

    // ---------------------------------------------------------------------
    // setPublicationStatus(Node)
    // ---------------------------------------------------------------------

    @Test
    @DisplayName("Node: no PUBLISHED version found -> NEW when publicationStatus is empty")
    void setPublicationStatus_node_noPublishedVersion_returnsNew() {
        when(nodeRepository.findByCodeAndStatus(node.getCode(), StatusEnum.PUBLISHED.name()))
                .thenReturn(Mono.empty());

        Mono<Node> result = statusHelper.setPublicationStatus(node);

        StepVerifier.create(result)
                .assertNext(n -> assertThat(n.getPublicationStatus()).isEqualTo(StatusEnum.NEW.name()))
                .verifyComplete();
    }

    @Test
    @DisplayName("Node: no PUBLISHED version found -> keeps existing publicationStatus")
    void setPublicationStatus_node_noPublishedVersion_keepsExistingStatus() {
        node.setPublicationStatus(StatusEnum.SNAPSHOT.name());

        when(nodeRepository.findByCodeAndStatus(node.getCode(), StatusEnum.PUBLISHED.name()))
                .thenReturn(Mono.empty());

        StepVerifier.create(statusHelper.setPublicationStatus(node))
                .assertNext(n -> assertThat(n.getPublicationStatus()).isEqualTo(StatusEnum.SNAPSHOT.name()))
                .verifyComplete();
    }

    @Test
    @DisplayName("Node: PUBLISHED version with same modificationDate, no content, no child -> PUBLISHED")
    void setPublicationStatus_node_publishedSameDateNoDescendant_returnsPublished() {
        when(nodeRepository.findByCodeAndStatus(node.getCode(), StatusEnum.PUBLISHED.name()))
                .thenReturn(Mono.just(toEntity(node)));

        when(contentNodeHandler.findAllByNodeCodeAndStatus(node.getCode(), StatusEnum.SNAPSHOT.name()))
                .thenReturn(Flux.empty());
        when(nodeRepository.findChildrenByCodeAndStatus(node.getCode(), StatusEnum.SNAPSHOT.name()))
                .thenReturn(Flux.empty());

        StepVerifier.create(statusHelper.setPublicationStatus(node))
                .assertNext(n -> assertThat(n.getPublicationStatus()).isEqualTo(StatusEnum.PUBLISHED.name()))
                .verifyComplete();
    }

    @Test
    @DisplayName("Node: PUBLISHED version with different modificationDate -> SNAPSHOT")
    void setPublicationStatus_node_publishedDifferentDate_returnsSnapshot() {
        var publishedEntity = toEntity(node);
        publishedEntity.setModificationDate(999L); // differs from node.modificationDate

        when(nodeRepository.findByCodeAndStatus(node.getCode(), StatusEnum.PUBLISHED.name()))
                .thenReturn(Mono.just(publishedEntity));

        StepVerifier.create(statusHelper.setPublicationStatus(node))
                .assertNext(n -> assertThat(n.getPublicationStatus()).isEqualTo(StatusEnum.SNAPSHOT.name()))
                .verifyComplete();

        // No subtree check is performed when the node itself is outdated
        verify(contentNodeHandler, never())
                .findAllByNodeCodeAndStatus(anyString(), anyString());
    }

    @Test
    @DisplayName("Node: published but a content is outdated -> SNAPSHOT")
    void setPublicationStatus_node_publishedButContentOutdated_returnsSnapshot() {
        ContentNode publishedContent = new ContentNode();
        publishedContent.setCode(contentNode.getCode());
        publishedContent.setModificationDate(999L); // differs from snapshot content

        when(nodeRepository.findByCodeAndStatus(node.getCode(), StatusEnum.PUBLISHED.name()))
                .thenReturn(Mono.just(toEntity(node)));
        when(contentNodeHandler.findAllByNodeCodeAndStatus(node.getCode(), StatusEnum.SNAPSHOT.name()))
                .thenReturn(Flux.just(contentNode));
        when(contentNodeHandler.findAllByNodeCodeAndStatus(node.getCode(), StatusEnum.PUBLISHED.name()))
                .thenReturn(Flux.just(publishedContent));

        StepVerifier.create(statusHelper.setPublicationStatus(node))
                .assertNext(n -> assertThat(n.getPublicationStatus()).isEqualTo(StatusEnum.SNAPSHOT.name()))
                .verifyComplete();
    }

    @Test
    @DisplayName("Node: published, content OK, but child outdated -> SNAPSHOT")
    void setPublicationStatus_node_publishedButChildOutdated_returnsSnapshot() {
        Node child = new Node();
        child.setCode("NODE-CHILD-1");
        child.setStatus(StatusEnum.SNAPSHOT);
        child.setCreationDate(1000L);
        child.setModificationDate(2000L);

        var publishedChild = toEntity(child);
        publishedChild.setModificationDate(999L); // differs -> child not published

        when(nodeRepository.findByCodeAndStatus(node.getCode(), StatusEnum.PUBLISHED.name()))
                .thenReturn(Mono.just(toEntity(node)));
        when(contentNodeHandler.findAllByNodeCodeAndStatus(node.getCode(), StatusEnum.SNAPSHOT.name()))
                .thenReturn(Flux.empty());
        when(nodeRepository.findChildrenByCodeAndStatus(node.getCode(), StatusEnum.SNAPSHOT.name()))
                .thenReturn(Flux.just(toEntity(child)));
        when(nodeMapper.fromEntity(any())).thenAnswer(inv -> {
            com.itexpert.content.lib.entities.Node e = inv.getArgument(0);
            Node n = new Node();
            n.setCode(e.getCode());
            n.setStatus(e.getStatus());
            n.setCreationDate(e.getCreationDate());
            n.setModificationDate(e.getModificationDate());
            return n;
        });
        when(nodeRepository.findByCodeAndStatus(child.getCode(), StatusEnum.PUBLISHED.name()))
                .thenReturn(Mono.just(publishedChild));

        StepVerifier.create(statusHelper.setPublicationStatus(node))
                .assertNext(n -> assertThat(n.getPublicationStatus()).isEqualTo(StatusEnum.SNAPSHOT.name()))
                .verifyComplete();
    }

    @Test
    @DisplayName("Node: published, content and child OK -> PUBLISHED")
    void setPublicationStatus_node_publishedWithChildrenAndContentsAllOk_returnsPublished() {
        Node child = new Node();
        child.setCode("NODE-CHILD-1");
        child.setStatus(StatusEnum.SNAPSHOT);
        child.setCreationDate(1000L);
        child.setModificationDate(2000L);

        when(nodeRepository.findByCodeAndStatus(node.getCode(), StatusEnum.PUBLISHED.name()))
                .thenReturn(Mono.just(toEntity(node)));
        when(contentNodeHandler.findAllByNodeCodeAndStatus(node.getCode(), StatusEnum.SNAPSHOT.name()))
                .thenReturn(Flux.empty());
        when(nodeRepository.findChildrenByCodeAndStatus(node.getCode(), StatusEnum.SNAPSHOT.name()))
                .thenReturn(Flux.just(toEntity(child)));
        when(nodeMapper.fromEntity(any())).thenAnswer(inv -> {
            com.itexpert.content.lib.entities.Node e = inv.getArgument(0);
            Node n = new Node();
            n.setCode(e.getCode());
            n.setStatus(e.getStatus());
            n.setCreationDate(e.getCreationDate());
            n.setModificationDate(e.getModificationDate());
            return n;
        });
        when(nodeRepository.findByCodeAndStatus(child.getCode(), StatusEnum.PUBLISHED.name()))
                .thenReturn(Mono.just(toEntity(child)));
        when(contentNodeHandler.findAllByNodeCodeAndStatus(child.getCode(), StatusEnum.SNAPSHOT.name()))
                .thenReturn(Flux.empty());
        when(nodeRepository.findChildrenByCodeAndStatus(child.getCode(), StatusEnum.SNAPSHOT.name()))
                .thenReturn(Flux.empty());

        StepVerifier.create(statusHelper.setPublicationStatus(node))
                .assertNext(n -> assertThat(n.getPublicationStatus()).isEqualTo(StatusEnum.PUBLISHED.name()))
                .verifyComplete();
    }

    // ---------------------------------------------------------------------
    // setPublicationStatus(ContentNode)
    // ---------------------------------------------------------------------

    @Test
    @DisplayName("ContentNode: no PUBLISHED version -> NEW when publicationStatus is empty")
    void setPublicationStatus_contentNode_noPublishedVersion_returnsNew() {
        when(contentNodeRepository.findByCodeAndStatus(contentNode.getCode(), StatusEnum.PUBLISHED.name()))
                .thenReturn(Mono.empty());

        StepVerifier.create(statusHelper.setPublicationStatus(contentNode))
                .assertNext(c -> assertThat(c.getPublicationStatus()).isEqualTo(StatusEnum.NEW.name()))
                .verifyComplete();
    }

    @Test
    @DisplayName("ContentNode: PUBLISHED version with same modificationDate -> PUBLISHED")
    void setPublicationStatus_contentNode_publishedSameDate_returnsPublished() {
        com.itexpert.content.lib.entities.ContentNode published = new com.itexpert.content.lib.entities.ContentNode();
        published.setCode(contentNode.getCode());
        published.setModificationDate(contentNode.getModificationDate());

        when(contentNodeRepository.findByCodeAndStatus(contentNode.getCode(), StatusEnum.PUBLISHED.name()))
                .thenReturn(Mono.just(published));

        StepVerifier.create(statusHelper.setPublicationStatus(contentNode))
                .assertNext(c -> assertThat(c.getPublicationStatus()).isEqualTo(StatusEnum.PUBLISHED.name()))
                .verifyComplete();
    }

    @Test
    @DisplayName("ContentNode: PUBLISHED version with different modificationDate -> SNAPSHOT")
    void setPublicationStatus_contentNode_publishedDifferentDate_returnsSnapshot() {
        com.itexpert.content.lib.entities.ContentNode published = new com.itexpert.content.lib.entities.ContentNode();
        published.setCode(contentNode.getCode());
        published.setModificationDate(999L);

        when(contentNodeRepository.findByCodeAndStatus(contentNode.getCode(), StatusEnum.PUBLISHED.name()))
                .thenReturn(Mono.just(published));

        StepVerifier.create(statusHelper.setPublicationStatus(contentNode))
                .assertNext(c -> assertThat(c.getPublicationStatus()).isEqualTo(StatusEnum.SNAPSHOT.name()))
                .verifyComplete();
    }

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    /**
     * Builds a minimal entity instance mirroring the given model.
     * Adjust the class name / setters to match your actual entity.
     */
    private com.itexpert.content.lib.entities.Node toEntity(Node model) {
        com.itexpert.content.lib.entities.Node entity = new com.itexpert.content.lib.entities.Node();
        entity.setId(model.getId());
        entity.setCode(model.getCode());
        entity.setStatus(model.getStatus());
        entity.setCreationDate(model.getCreationDate());
        entity.setModificationDate(model.getModificationDate());
        return entity;
    }
}