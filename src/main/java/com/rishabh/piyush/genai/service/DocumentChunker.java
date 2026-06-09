package com.rishabh.piyush.genai.service;

import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingType;
import com.knuddels.jtokkit.api.IntArrayList;
import com.rishabh.piyush.genai.config.IngestionProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
public class DocumentChunker {

    private static final int MIN_CHUNK_LENGTH_TO_EMBED = 10;

    private final IngestionProperties properties;

    private final Encoding encoding = Encodings.newLazyEncodingRegistry().getEncoding(EncodingType.CL100K_BASE);

    public List<DocumentChunk> chunk(List<Document> documents, String jobId, String fileName) {
        int chunkSize = Math.max(1, properties.getChunkSize());
        int overlap = Math.max(0, Math.min(properties.getChunkOverlap(), chunkSize - 1));
        int stride = Math.max(1, chunkSize - overlap);
        int maxChunks = Math.max(1, properties.getMaxChunks());

        List<DocumentChunk> chunks = new ArrayList<>();
        for (Document document : documents) {
            if (chunks.size() >= maxChunks) {
                break;
            }
            String text = document.getText();
            if (text == null || text.isBlank()) {
                continue;
            }

            List<Integer> tokens = this.encoding.encode(text).boxed();
            for (int start = 0; start < tokens.size() && chunks.size() < maxChunks; start += stride) {
                int end = Math.min(start + chunkSize, tokens.size());
                String chunkText = decode(tokens.subList(start, end)).trim();
                if (chunkText.length() >= MIN_CHUNK_LENGTH_TO_EMBED) {
                    chunks.add(new DocumentChunk(jobId, fileName, chunks.size(), chunkText));
                }
                if (end == tokens.size()) {
                    break;
                }
            }
        }
        return chunks;
    }

    private String decode(List<Integer> tokens) {
        var intArray = new IntArrayList(tokens.size());
        tokens.forEach(intArray::add);
        return this.encoding.decode(intArray);
    }
}
