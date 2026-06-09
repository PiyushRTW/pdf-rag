package com.rishabh.piyush.genai.service;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
public class EmbeddingBatchClient {

    private final EmbeddingModel embeddingModel;

    public List<EmbeddedChunk> embed(List<DocumentChunk> chunks) {
        List<String> texts = chunks.stream().map(DocumentChunk::text).toList();
        List<float[]> embeddings = this.embeddingModel.embed(texts);
        if (embeddings.size() != chunks.size()) {
            throw new IllegalStateException("Embedding count mismatch. Expected " + chunks.size()
                    + " but received " + embeddings.size());
        }

        List<EmbeddedChunk> embeddedChunks = new ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            embeddedChunks.add(new EmbeddedChunk(chunks.get(i), embeddings.get(i)));
        }
        return embeddedChunks;
    }
}
