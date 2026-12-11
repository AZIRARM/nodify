package com.itexpert.content.core.helpers;

import com.itexpert.content.core.handlers.ContentNodeHandler;
import com.itexpert.content.core.mappers.NodeMapper;
import com.itexpert.content.core.repositories.ContentNodeRepository;
import com.itexpert.content.core.repositories.NodeRepository;
import com.itexpert.content.lib.enums.StatusEnum;
import com.itexpert.content.lib.models.ContentNode;
import com.itexpert.content.lib.models.Node;
import lombok.AllArgsConstructor;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.Objects;

@Component
@AllArgsConstructor
public class StatusHelper {
    private final NodeRepository nodeRepository;
    private final NodeMapper nodeMapper;
    private final ContentNodeHandler contentNodeHandler;
    private final ContentNodeRepository contentNodeRepository;

    public Mono<Node> setPublicationStatus(Node node) {
        return this.nodeRepository.findByCodeAndStatus(node.getCode(), StatusEnum.PUBLISHED.name())
                .map(entity -> {
                    if (Objects.equals(entity.getModificationDate(), node.getModificationDate())) {
                        node.setPublicationStatus(StatusEnum.PUBLISHED.name());
                    } else {
                        node.setPublicationStatus(StatusEnum.SNAPSHOT.name());
                    }
                    return node;
                })
                .flatMap(model -> {
                    // If the node itself is up-to-date, also check that its contents and
                    // children (recursively) are published consistently; otherwise force SNAPSHOT
                    if (StatusEnum.PUBLISHED.name().equals(model.getPublicationStatus())) {
                        return this.isNodeFullyPublished(model)
                                .map(fullyPublished -> {
                                    if (!fullyPublished) {
                                        model.setPublicationStatus(StatusEnum.SNAPSHOT.name());
                                    }
                                    return model;
                                });
                    }
                    return Mono.just(model);
                })
                .switchIfEmpty(Mono.just(node))
                .map(model -> {
                    if (ObjectUtils.isEmpty(model.getPublicationStatus())) {
                        model.setPublicationStatus(StatusEnum.NEW.name());
                    }
                    return model;
                });
    }
    /**
     * Recursively checks that the node, its contents, its children and the children's
     * contents are all in a consistent "published" state.
     */
    private Mono<Boolean> isNodeFullyPublished(Node node) {
        return isNodeItselfPublished(node)
                .flatMap(selfPublished -> {
                    if (!selfPublished) {
                        return Mono.just(false);
                    }
                    return areContentsPublished(node.getCode())
                            .flatMap(contentsPublished -> {
                                if (!contentsPublished) {
                                    return Mono.just(false);
                                }
                                return areChildrenFullyPublished(node.getCode());
                            });
                });
    }

    /**
     * Checks that the current node has a PUBLISHED version matching the current SNAPSHOT
     * version (same modificationDate), which is the current "published" criterion.
     */
    private Mono<Boolean> isNodeItselfPublished(Node node) {
        return this.nodeRepository.findByCodeAndStatus(node.getCode(), StatusEnum.PUBLISHED.name())
                .map(publishedEntity -> Objects.equals(publishedEntity.getModificationDate(), node.getModificationDate()))
                .defaultIfEmpty(false);
    }

    /**
     * Checks that every SNAPSHOT ContentNode of the node has a matching PUBLISHED version
     * with the same modificationDate.
     */
    private Mono<Boolean> areContentsPublished(String nodeCode) {
        return this.contentNodeHandler.findAllByNodeCodeAndStatus(nodeCode, StatusEnum.SNAPSHOT.name())
                .concatMap(snapshotContent ->
                        this.contentNodeHandler.findAllByNodeCodeAndStatus(nodeCode, StatusEnum.PUBLISHED.name())
                                .filter(published -> published.getCode().equals(snapshotContent.getCode()))
                                .filter(published -> Objects.equals(
                                        published.getModificationDate(),
                                        snapshotContent.getModificationDate()))
                                .hasElements()
                )
                .collectList()
                .map(results -> results.stream().allMatch(Boolean::booleanValue));
    }

    /**
     * Recursively checks that all SNAPSHOT children are fully published.
     */
    private Mono<Boolean> areChildrenFullyPublished(String parentCode) {
        return this.nodeRepository.findChildrenByCodeAndStatus(parentCode, StatusEnum.SNAPSHOT.name())
                .map(this.nodeMapper::fromEntity)
                .concatMap(this::isNodeFullyPublished)
                .collectList()
                .map(results -> results.stream().allMatch(Boolean::booleanValue));
    }

    public Mono<ContentNode> setPublicationStatus(ContentNode contentNode) {
        return this.contentNodeRepository.findByCodeAndStatus(contentNode.getCode(), StatusEnum.PUBLISHED.name())
                .map(entity -> {
                    if (Objects.equals(entity.getModificationDate(), contentNode.getModificationDate())) {
                        contentNode.setPublicationStatus(StatusEnum.PUBLISHED.name());
                    } else {
                        contentNode.setPublicationStatus(StatusEnum.SNAPSHOT.name());
                    }
                    return contentNode;
                })
                .switchIfEmpty(Mono.just(contentNode))
                .map(model -> {
                    if (ObjectUtils.isEmpty(model.getPublicationStatus())) {
                        model.setPublicationStatus(StatusEnum.NEW.name());
                    }
                    return model;
                });
    }

}
