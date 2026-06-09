package com.rishabh.piyush.genai.service;

import com.rishabh.piyush.genai.model.ChatRequest;
import com.rishabh.piyush.genai.model.ChatResponse;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class KnowledgeChatServiceTest {

    @Test
    void answerReturnsUnknownWhenNoContextIsRetrieved() {
        VectorStore vectorStore = mock(VectorStore.class);
        ChatClient chatClient = mock(ChatClient.class);
        ChatClient.Builder chatClientBuilder = mock(ChatClient.Builder.class);
        when(chatClientBuilder.build()).thenReturn(chatClient);
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

        KnowledgeChatService service = new KnowledgeChatService(vectorStore, chatClientBuilder);

        ChatResponse response = service.answer(new ChatRequest("What is the refund policy?", null));

        assertThat(response.answer()).isEqualTo("I don't know from the uploaded documents.");
        assertThat(response.sources()).isEmpty();
        verifyNoInteractions(chatClient);
    }

    @Test
    void answerUsesRetrievedContextAndReturnsSources() {
        VectorStore vectorStore = mock(VectorStore.class);
        ChatClient chatClient = mock(ChatClient.class);
        ChatClient.Builder chatClientBuilder = mock(ChatClient.Builder.class);
        ChatClient.ChatClientRequestSpec requestSpec = mock(ChatClient.ChatClientRequestSpec.class);
        ChatClient.CallResponseSpec responseSpec = mock(ChatClient.CallResponseSpec.class);

        when(chatClientBuilder.build()).thenReturn(chatClient);
        when(chatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.system(anyString())).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.call()).thenReturn(responseSpec);
        when(responseSpec.content()).thenReturn("Refund requests must be submitted within 30 days.");

        Document document = Document.builder()
                .id("00000000-0000-0000-0000-000000000001")
                .text("Refund requests must be submitted within 30 days of purchase.")
                .metadata(Map.of(
                        "source_file_name", "policy.pdf",
                        "job_id", "job-123",
                        "chunk_index", 7))
                .score(0.91)
                .build();
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(document));

        KnowledgeChatService service = new KnowledgeChatService(vectorStore, chatClientBuilder);

        ChatResponse response = service.answer(new ChatRequest("What is the refund policy?", 50));

        assertThat(response.answer()).isEqualTo("Refund requests must be submitted within 30 days.");
        assertThat(response.sources()).singleElement().satisfies(source -> {
            assertThat(source.sourceFileName()).isEqualTo("policy.pdf");
            assertThat(source.jobId()).isEqualTo("job-123");
            assertThat(source.chunkIndex()).isEqualTo(7);
            assertThat(source.score()).isEqualTo(0.91);
        });

        ArgumentCaptor<SearchRequest> searchRequest = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(searchRequest.capture());
        assertThat(searchRequest.getValue().getTopK()).isEqualTo(10);
    }
}
