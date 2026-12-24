package com.itexpert.content.core.handlers;

import com.itexpert.content.core.helpers.WebhookHelper;
import com.itexpert.content.core.mappers.ContentNodeMapper;
import com.itexpert.content.core.mappers.DataMapper;
import com.itexpert.content.core.repositories.ContentNodeRepository;
import com.itexpert.content.core.repositories.DataRepository;
import com.itexpert.content.lib.enums.StatusEnum;
import com.itexpert.content.lib.entities.ContentNode;
import com.itexpert.content.lib.models.Data;
import com.itexpert.content.lib.models.WebhookConfiguration;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Slf4j
@AllArgsConstructor
@Service
public class DataHandler {
    private final DataRepository dataRepository;
    private final DataMapper dataMapper;
    private final WebhookHelper webhookHelper;
    private final ContentNodeRepository contentNodeRepository;
    private final ContentNodeMapper contentNodeMapper;

    public Flux<Data> findByContentCode(String code, Integer currentPage, Integer limit) {
        return dataRepository.findByContentNodeCode(code, PageRequest.of(currentPage, limit, Sort.by(Sort.Order.by("creationDate")).descending())).map(dataMapper::fromEntity
        );
    }

    public Mono<Data> findByKey(String key) {
        return dataRepository.findByKey(key).map(dataMapper::fromEntity);
    }

    public Mono<Data> save(Data data) {
        if (ObjectUtils.isEmpty(data.getId())) {
            data.setId(UUID.randomUUID());
            data.setCreationDate(Instant.now().toEpochMilli());
            data.setModificationDate(data.getCreationDate());
        } else {
            data.setModificationDate(Instant.now().toEpochMilli());
        }

        if (ObjectUtils.isEmpty(data.getKey())) {
            data.setKey(UUID.randomUUID().toString());
        }

        return dataRepository.save(dataMapper.fromModel(data))
                .map(dataMapper::fromEntity)
                .flatMap(savedData -> this.triggerDataWebhooks(contentNodeRepository.findByCodeAndStatus(savedData.getContentNodeCode(), StatusEnum.PUBLISHED.name()), data)
                        .thenReturn(savedData));
    }


    private Mono<Void> triggerDataWebhooks(Mono<ContentNode> model, Data savedData) {
        if (model == null || savedData == null || ObjectUtils.isEmpty(savedData.getContentNodeCode())) {
            return Mono.empty();
        }

        return model.flatMap(content -> {
            List<WebhookConfiguration> webhooks = ObjectUtils.isNotEmpty(content.getWebhooks())
                    ? content.getWebhooks()
                    : List.of();

            return Flux.fromIterable(webhooks)
                    .filter(WebhookConfiguration::watchData)
                    .concatMap(wh -> this.webhookHelper.sendSingleWebhook(contentNodeMapper.fromEntity(content), wh)
                            .onErrorResume(ex -> Mono.empty()))
                    .then();
        });
    }

    public Mono<Boolean> deleteAllByContentNodeCode(String contentNodeCode) {
        return dataRepository.deleteAllByContentNodeCode(contentNodeCode);
    }

    public Mono<Boolean> delete(UUID uuid) {
        return dataRepository.deleteById(uuid).then(Mono.fromCallable(() -> true));
    }

    public Mono<Long> countByContentNodeCode(String code) {
        return this.dataRepository.countByContentNodeCode(code);
    }
}

