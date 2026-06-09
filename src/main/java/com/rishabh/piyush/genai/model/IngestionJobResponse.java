package com.rishabh.piyush.genai.model;

import java.time.Instant;

public record IngestionJobResponse(
        String jobId,
        String fileName,
        IngestionMode mode,
        IngestionStatus status,
        int totalChunks,
        int embeddedChunks,
        int storedChunks,
        String message,
        Instant createdAt,
        Instant startedAt,
        Instant updatedAt,
        Instant completedAt,
        long extractionMillis,
        long chunkingMillis,
        long embeddingMillis,
        long qdrantWriteMillis,
        long totalMillis) {
}
