package com.rishabh.piyush.genai.service;

import com.rishabh.piyush.genai.model.IngestionJobResponse;
import com.rishabh.piyush.genai.model.IngestionMode;
import com.rishabh.piyush.genai.model.IngestionStatus;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

final class IngestionJob {

    private final String jobId;

    private final String fileName;

    private final IngestionMode mode;

    private final Instant createdAt;

    private volatile Instant startedAt;

    private volatile Instant updatedAt;

    private volatile Instant completedAt;

    private final AtomicReference<IngestionStatus> status = new AtomicReference<>(IngestionStatus.QUEUED);

    private final AtomicReference<String> message = new AtomicReference<>("Queued for ingestion.");

    private final AtomicInteger totalChunks = new AtomicInteger();

    private final AtomicInteger embeddedChunks = new AtomicInteger();

    private final AtomicInteger storedChunks = new AtomicInteger();

    private final AtomicLong extractionMillis = new AtomicLong();

    private final AtomicLong chunkingMillis = new AtomicLong();

    private final AtomicLong embeddingMillis = new AtomicLong();

    private final AtomicLong qdrantWriteMillis = new AtomicLong();

    private IngestionJob(String fileName, IngestionMode mode) {
        this.jobId = UUID.randomUUID().toString();
        this.fileName = fileName;
        this.mode = mode;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    static IngestionJob create(String fileName, IngestionMode mode) {
        return new IngestionJob(fileName, mode);
    }

    String jobId() {
        return jobId;
    }

    String fileName() {
        return fileName;
    }

    IngestionMode mode() {
        return mode;
    }

    void started() {
        this.startedAt = Instant.now();
        this.updatedAt = this.startedAt;
    }

    void mark(IngestionStatus status, String message) {
        this.status.set(status);
        this.message.set(message);
        this.updatedAt = Instant.now();
    }

    void setTotalChunks(int totalChunks) {
        this.totalChunks.set(totalChunks);
        this.updatedAt = Instant.now();
    }

    void addEmbeddedChunks(int count) {
        this.embeddedChunks.addAndGet(count);
        this.updatedAt = Instant.now();
    }

    void addStoredChunks(int count) {
        this.storedChunks.addAndGet(count);
        this.updatedAt = Instant.now();
    }

    void addExtractionMillis(long millis) {
        this.extractionMillis.addAndGet(millis);
    }

    void addChunkingMillis(long millis) {
        this.chunkingMillis.addAndGet(millis);
    }

    void addEmbeddingMillis(long millis) {
        this.embeddingMillis.addAndGet(millis);
    }

    void addQdrantWriteMillis(long millis) {
        this.qdrantWriteMillis.addAndGet(millis);
    }

    void completed() {
        this.completedAt = Instant.now();
        mark(IngestionStatus.COMPLETED, "Ingestion completed.");
    }

    void failed(Throwable throwable) {
        this.completedAt = Instant.now();
        mark(IngestionStatus.FAILED, throwable.getMessage());
    }

    IngestionJobResponse snapshot() {
        Instant end = this.completedAt != null ? this.completedAt : Instant.now();
        long totalMillis = this.startedAt == null ? 0 : Duration.between(this.startedAt, end).toMillis();
        return new IngestionJobResponse(
                jobId,
                fileName,
                mode,
                status.get(),
                totalChunks.get(),
                embeddedChunks.get(),
                storedChunks.get(),
                message.get(),
                createdAt,
                startedAt,
                updatedAt,
                completedAt,
                extractionMillis.get(),
                chunkingMillis.get(),
                embeddingMillis.get(),
                qdrantWriteMillis.get(),
                totalMillis);
    }
}
