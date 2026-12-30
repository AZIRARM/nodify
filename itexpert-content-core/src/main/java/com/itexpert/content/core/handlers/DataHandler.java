package com.itexpert.content.core.handlers;

import com.itexpert.content.core.helpers.WebhookHelper;
import com.itexpert.content.core.mappers.ContentNodeMapper;
import com.itexpert.content.core.mappers.DataMapper;
import com.itexpert.content.core.repositories.ContentNodeRepository;
import com.itexpert.content.core.repositories.DataRepository;
import com.itexpert.content.lib.enums.StatusEnum;
import com.itexpert.content.lib.models.Data;
import com.itexpert.content.lib.models.WebhookConfiguration;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpMethod;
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

    public Mono<Long> countByContentNodeCode(String code) {
        return this.dataRepository.countByContentNodeCode(code);
    }

    public Mono<Data> save(Data data) {
        boolean isCreate = ObjectUtils.isEmpty(data.getId());
        HttpMethod expectedMethod = isCreate ? HttpMethod.POST : HttpMethod.PUT;

        if (isCreate) {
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
                .flatMap(savedData -> triggerDataWebhooks(savedData, expectedMethod)
                        .thenReturn(savedData));
    }

    public Mono<Boolean> deleteAllByContentNodeCode(String contentNodeCode) {
        return dataRepository.deleteAllByContentNodeCode(contentNodeCode)
                .flatMap(deleted -> {
                    if (!Boolean.TRUE.equals(deleted) || ObjectUtils.isEmpty(contentNodeCode)) {
                        return Mono.just(Boolean.TRUE.equals(deleted));
                    }
                    Data marker = new Data();
                    marker.setContentNodeCode(contentNodeCode);
                    return triggerDataWebhooks(marker, HttpMethod.DELETE)
                            .thenReturn(true);
                });
    }

    public Mono<Boolean> delete(UUID uuid) {
        return dataRepository.findById(uuid)
                .flatMap(entity -> {
                    Data model = dataMapper.fromEntity(entity);
                    return dataRepository.deleteById(uuid)
                            .then(triggerDataWebhooks(model, HttpMethod.DELETE))
                            .thenReturn(true);
                })
                .defaultIfEmpty(false);
    }

    private Mono<Void> triggerDataWebhooks(Data data, HttpMethod expectedMethod) {

        if (data == null || expectedMethod == null) {
            return Mono.empty();
        }

        String contentNodeCode = data.getContentNodeCode();

        if (ObjectUtils.isEmpty(contentNodeCode)) {
            return Mono.empty();
        }

        return contentNodeRepository.findByCodeAndStatus(contentNodeCode, StatusEnum.PUBLISHED.name())
                .flatMap(content -> {
                    List<WebhookConfiguration> webhooks = ObjectUtils.isNotEmpty(content.getWebhooks())
                            ? content.getWebhooks()
                            : List.of();

                    return Flux.fromIterable(webhooks)
                            .filter(wh -> wh != null
                                    && Boolean.TRUE.equals(wh.watchData())
                                    && expectedMethod.name().equalsIgnoreCase(wh.normalizedMethod()))
                            .concatMap(wh -> webhookHelper.sendDataWebhook(data, this.contentNodeMapper.fromEntity(content), wh)
                                    .onErrorResume(ex -> {
                                        log.warn(
                                                "Data webhook failed method={} code={}: {}",
                                                expectedMethod,
                                                contentNodeCode,
                                                ex.getMessage()
                                        );
                                        return Mono.empty();
                                    }))
                            .then();
                });
    }

}

