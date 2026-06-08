package com.rishabh.piyush.genai.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentIngestionService {

    // Spring AI automatically injects the Qdrant VectorStore implementation
    // backed by the Ollama Embedding Model based on our properties.
    private final VectorStore vectorStore;

    @Value("${app.ingestion.chunk.size:500}")
    private int chunkSize;

    @Value("${app.ingestion.chunk.overlap:50}")
    private int chunkOverlap;

    /**
     * Parses a PDF, chunks the text contextually, and persists the resulting
     * vectors to the Qdrant database using local Ollama embeddings.
     */
    @Async
    public void processAndStorePdf(byte[] fileContent, String originalFilename) {
        log.info("Initiating RAG ingestion pipeline for: {}", originalFilename);
            // 1. EXTRACT: Wrap the byte array in a Spring Resource for Apache Tika
            var resource = new ByteArrayResource(fileContent) {
                @Override
                public String getFilename() {
                    return originalFilename;
                }
            };

            var documentReader = new TikaDocumentReader(resource);
            List<Document> rawDocuments = documentReader.read();
            log.debug("Extracted {} base document(s) from PDF.", rawDocuments.size());

            // 2. TRANSFORM: Chunk the text using TokenTextSplitter
            // Note: Spring AI's TokenTextSplitter manages size limits natively.
            // We inject the chunk size and ensure chunk consistency.
            var textSplitter = TokenTextSplitter.builder()
                    .withChunkSize(chunkSize)
                    .withMinChunkSizeChars(chunkSize)
                    .withMinChunkLengthToEmbed(10)
                    .withMaxNumChunks(10000)
                    .withKeepSeparator(true)
                    .build();

            // Custom logic is often layered here if you need strict LangChain-style sliding window overlaps,
            // but apply() natively handles the token constraint boundaries.
            List<Document> chunkedDocuments = textSplitter.apply(rawDocuments);
            log.info("Transformed PDF into {} distinct chunks.", chunkedDocuments.size());

            // 3. LOAD: Persist vectors to Qdrant
            // This abstraction automatically routes the text to Ollama (nomic-embed-text)
            // to generate the float arrays, and stores them + metadata into Qdrant.
            vectorStore .add(chunkedDocuments);

            log.info("Successfully embedded and synchronized '{}' to Qdrant vector store.", originalFilename);
    }
}
