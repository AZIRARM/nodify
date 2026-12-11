package com.itexpert.content.core.endpoints;

import com.google.gson.Gson;
import com.itexpert.content.core.handlers.ContentNodeHandler;
import com.itexpert.content.core.handlers.NodeHandler;
import com.itexpert.content.core.helpers.RenameContentNodeCodesHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.reactive.server.WebTestClient;

@ExtendWith(MockitoExtension.class)
public class ContentNodeEndPointTest {

        @Mock
        private ContentNodeHandler contentNodeHandler;

        @Mock
        private NodeHandler nodeHandler;

        @Mock
        private RenameContentNodeCodesHelper renameContentNodeCodesHelper;

        @InjectMocks
        private ContentNodeEndPoint contentNodeEndPoint;

        private WebTestClient webTestClient;
        private Gson gson;

        @BeforeEach
        public void setUp() {
                webTestClient = WebTestClient.bindToController(contentNodeEndPoint).build();
                gson = new Gson();
        }


}