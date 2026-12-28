package com.itexpert.content.core.handlers;

import com.itexpert.content.core.helpers.WebhookHelper;
import com.itexpert.content.core.mappers.ContentNodeMapper;
import com.itexpert.content.core.mappers.DataMapper;
import com.itexpert.content.core.repositories.ContentNodeRepository;
import com.itexpert.content.core.repositories.DataRepository;
import com.itexpert.content.lib.entities.ContentNode;
import com.itexpert.content.lib.enums.StatusEnum;
import com.itexpert.content.lib.models.Data;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DataHandlerTest {

    @Mock
    private DataRepository dataRepository;

    @Mock
    private DataMapper dataMapper;

    @Mock
    private WebhookHelper webhookHelper;

    @Mock
    private ContentNodeRepository contentNodeRepository;

    @Mock
    private ContentNodeMapper contentNodeMapper;

    private DataHandler dataHandler;

    @BeforeEach
    void setUp() {
        dataHandler = new DataHandler(dataRepository, dataMapper, webhookHelper, contentNodeRepository, contentNodeMapper);
    }

    @Test
    void findByContentCodeShouldReturnMappedDatas() {
        com.itexpert.content.lib.entities.Data entity = new com.itexpert.content.lib.entities.Data();
        Data model = new Data();
        when(dataRepository.findByContentNodeCode(eq("NODE_1"), any(PageRequest.class)))
                .thenReturn(Flux.just(entity));
        when(dataMapper.fromEntity(entity)).thenReturn(model);

        StepVerifier.create(dataHandler.findByContentCode("NODE_1", 0, 10))
                .expectNext(model)
                .verifyComplete();

        ArgumentCaptor<PageRequest> pageableCaptor = ArgumentCaptor.forClass(PageRequest.class);
        verify(dataRepository).findByContentNodeCode(eq("NODE_1"), pageableCaptor.capture());
        assertEquals(0, pageableCaptor.getValue().getPageNumber());
        assertEquals(10, pageableCaptor.getValue().getPageSize());
        assertEquals(Sort.Direction.DESC, pageableCaptor.getValue().getSort().getOrderFor("creationDate").getDirection());
    }

    @Test
    void findByKeyShouldReturnMappedData() {
        com.itexpert.content.lib.entities.Data entity = new com.itexpert.content.lib.entities.Data();
        Data model = new Data();
        when(dataRepository.findByKey("key-123")).thenReturn(Mono.just(entity));
        when(dataMapper.fromEntity(entity)).thenReturn(model);

        StepVerifier.create(dataHandler.findByKey("key-123"))
                .expectNext(model)
                .verifyComplete();
    }

    @Test
    void saveShouldGenerateIdKeyDatesAndTriggerDataWebhooksOnCreate() {
        Data input = new Data();
        input.setContentNodeCode("NODE_1");

        com.itexpert.content.lib.entities.Data mappedEntity = new com.itexpert.content.lib.entities.Data();
        com.itexpert.content.lib.entities.Data savedEntity = new com.itexpert.content.lib.entities.Data();
        Data savedModel = new Data();
        savedModel.setContentNodeCode("NODE_1");

        ContentNode node = new ContentNode();
        node.setCode("NODE_1");

        when(dataMapper.fromModel(input)).thenReturn(mappedEntity);
        when(dataRepository.save(mappedEntity)).thenReturn(Mono.just(savedEntity));
        when(dataMapper.fromEntity(savedEntity)).thenReturn(savedModel);
        when(contentNodeRepository.findByCodeAndStatus("NODE_1", StatusEnum.PUBLISHED.name()))
                .thenReturn(Mono.just(node));

        StepVerifier.create(dataHandler.save(input))
                .expectNext(savedModel)
                .verifyComplete();

        assertNotNull(input.getId());
        assertNotNull(input.getKey());
        assertNotNull(input.getCreationDate());
        assertEquals(input.getCreationDate(), input.getModificationDate());
    }

    @Test
    void saveShouldKeepExistingIdAndKeyAndUpdateModificationDateOnUpdate() {
        UUID existingId = UUID.randomUUID();
        long initialCreation = 1_700_000_000_000L;
        long initialMod = 1_700_000_000_000L;

        Data input = new Data();
        input.setId(existingId);
        input.setKey("existing-key");
        input.setContentNodeCode("NODE_2");
        input.setCreationDate(initialCreation);
        input.setModificationDate(initialMod);

        com.itexpert.content.lib.entities.Data mappedEntity = new com.itexpert.content.lib.entities.Data();
        com.itexpert.content.lib.entities.Data savedEntity = new com.itexpert.content.lib.entities.Data();
        Data savedModel = new Data();
        savedModel.setId(existingId);
        savedModel.setKey("existing-key");
        savedModel.setContentNodeCode("NODE_2");

        when(dataMapper.fromModel(input)).thenReturn(mappedEntity);
        when(dataRepository.save(mappedEntity)).thenReturn(Mono.just(savedEntity));
        when(dataMapper.fromEntity(savedEntity)).thenReturn(savedModel);
        when(contentNodeRepository.findByCodeAndStatus("NODE_2", StatusEnum.PUBLISHED.name()))
                .thenReturn(Mono.empty());

        StepVerifier.create(dataHandler.save(input))
                .expectNext(savedModel)
                .verifyComplete();

        assertEquals(existingId, input.getId());
        assertEquals("existing-key", input.getKey());
        assertEquals(initialCreation, input.getCreationDate());
        assertNotEquals(initialMod, input.getModificationDate());
    }

    @Test
    void deleteAllByContentNodeCodeShouldReturnBoolean() {
        when(dataRepository.deleteAllByContentNodeCode("NODE_1")).thenReturn(Mono.just(true));
        when(contentNodeRepository.findByCodeAndStatus("NODE_1", StatusEnum.PUBLISHED.name()))
                .thenReturn(Mono.empty());

        StepVerifier.create(dataHandler.deleteAllByContentNodeCode("NODE_1"))
                .expectNext(true)
                .verifyComplete();
    }

    @Test
    void deleteShouldReturnTrueWhenDeleted() {
        UUID id = UUID.randomUUID();
        com.itexpert.content.lib.entities.Data entity = new com.itexpert.content.lib.entities.Data();
        entity.setContentNodeCode("NODE_1");
        Data model = new Data();
        model.setContentNodeCode("NODE_1");

        when(dataRepository.findById(id)).thenReturn(Mono.just(entity));
        when(dataMapper.fromEntity(entity)).thenReturn(model);
        when(dataRepository.deleteById(id)).thenReturn(Mono.empty());
        when(contentNodeRepository.findByCodeAndStatus("NODE_1", StatusEnum.PUBLISHED.name()))
                .thenReturn(Mono.empty());

        StepVerifier.create(dataHandler.delete(id))
                .expectNext(true)
                .verifyComplete();
    }

    @Test
    void countByContentNodeCodeShouldReturnCount() {
        when(dataRepository.countByContentNodeCode("NODE_1")).thenReturn(Mono.just(5L));

        StepVerifier.create(dataHandler.countByContentNodeCode("NODE_1"))
                .expectNext(5L)
                .verifyComplete();
    }
}