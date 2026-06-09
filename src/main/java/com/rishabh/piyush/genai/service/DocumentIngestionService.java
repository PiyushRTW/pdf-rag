package com.rishabh.piyush.genai.service;

import com.rishabh.piyush.genai.config.IngestionProperties;
import com.rishabh.piyush.genai.model.IngestionJobResponse;
import com.rishabh.piyush.genai.model.IngestionMode;
import com.rishabh.piyush.genai.model.IngestionStatus;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class DocumentIngestionService implements DisposableBean {

    private final IngestionProperties properties;

    private final DocumentChunker documentChunker;

    private final EmbeddingBatchClient embeddingBatchClient;

    private final QdrantPointWriter qdrantPointWriter;

    private final QdrantBulkIndexingService bulkIndexingService;

    private final Map<String, IngestionJob> jobs = new ConcurrentHashMap<>();

    private final ThreadPoolExecutor executor;

    private final Semaphore embeddingSemaphore;

    private final Semaphore qdrantWriteSemaphore;

    public DocumentIngestionService(
            IngestionProperties properties,
            DocumentChunker documentChunker,
            EmbeddingBatchClient embeddingBatchClient,
            QdrantPointWriter qdrantPointWriter,
            QdrantBulkIndexingService bulkIndexingService) {
        this.properties = properties;
        this.documentChunker = documentChunker;
        this.embeddingBatchClient = embeddingBatchClient;
        this.qdrantPointWriter = qdrantPointWriter;
        this.bulkIndexingService = bulkIndexingService;
        this.embeddingSemaphore = new Semaphore(Math.max(1, properties.getEmbeddingConcurrency()));
        this.qdrantWriteSemaphore = new Semaphore(Math.max(1, properties.getQdrantWriteConcurrency()));
        this.executor = new ThreadPoolExecutor(
                Math.max(1, properties.getWorkerConcurrency()),
                Math.max(1, properties.getWorkerConcurrency()),
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(Math.max(1, properties.getQueueCapacity())),
                Thread.ofVirtual().name("ingestion-job-", 0).factory(),
                new ThreadPoolExecutor.AbortPolicy());
    }

    /**
     * Accepts a PDF ingestion job and executes it on a bounded virtual-thread worker
     * pool. Embedding and Qdrant write stages are additionally protected by semaphores
     * because those external systems are the throughput bottlenecks.
     */
    public IngestionJobResponse submitPdf(byte[] fileContent, String originalFilename, IngestionMode mode) {
        IngestionJob job = IngestionJob.create(originalFilename, mode);
        this.jobs.put(job.jobId(), job);
        try {
            this.executor.execute(() -> processAndStorePdf(job, fileContent));
            return job.snapshot();
        }
        catch (RejectedExecutionException _) {
            this.jobs.remove(job.jobId());
            throw new IngestionQueueFullException("Ingestion queue is full. Please retry later.");
        }
    }

    public Optional<IngestionJobResponse> getJob(String jobId) {
        IngestionJob job = this.jobs.get(jobId);
        return job == null ? Optional.empty() : Optional.of(job.snapshot());
    }

    private void processAndStorePdf(IngestionJob job, byte[] fileContent) {
        job.started();
        Instant startedAt = Instant.now();
        log.info("Starting {} ingestion job {} for '{}'.", job.mode(), job.jobId(), job.fileName());

        try (var _ = this.bulkIndexingService.begin(job.mode())) {
            List<Document> rawDocuments = extract(job, fileContent);
            List<DocumentChunk> chunks = chunk(job, rawDocuments);
            embedAndWrite(job, chunks);
            job.completed();
            log.info("Completed ingestion job {} for '{}' in {} ms. chunks={}, embedded={}, stored={}",
                    job.jobId(), job.fileName(), Duration.between(startedAt, Instant.now()).toMillis(),
                    job.snapshot().totalChunks(), job.snapshot().embeddedChunks(), job.snapshot().storedChunks());
        }
        catch (Exception e) {
            job.failed(e);
            log.error("Failed ingestion job {} for '{}': {}", job.jobId(), job.fileName(), e.getMessage(), e);
        }
    }

    private List<Document> extract(IngestionJob job, byte[] fileContent) {
        job.mark(IngestionStatus.EXTRACTING, "Extracting text from PDF.");
        long startNanos = System.nanoTime();
        var resource = new ByteArrayResource(fileContent) {
            @Override
            public String getFilename() {
                return job.fileName();
            }
        };
        List<Document> rawDocuments = new TikaDocumentReader(resource).read();
        long elapsedMillis = elapsedMillis(startNanos);
        job.addExtractionMillis(elapsedMillis);
        log.info("Job {} extracted {} base document(s) in {} ms.", job.jobId(), rawDocuments.size(), elapsedMillis);
        return rawDocuments;
    }

    private List<DocumentChunk> chunk(IngestionJob job, List<Document> rawDocuments) {
        job.mark(IngestionStatus.CHUNKING, "Chunking extracted text.");
        long startNanos = System.nanoTime();
        List<DocumentChunk> chunks = this.documentChunker.chunk(rawDocuments, job.jobId(), job.fileName());
        long elapsedMillis = elapsedMillis(startNanos);
        job.addChunkingMillis(elapsedMillis);
        job.setTotalChunks(chunks.size());
        log.info("Job {} created {} chunk(s) in {} ms.", job.jobId(), chunks.size(), elapsedMillis);
        return chunks;
    }

    private void embedAndWrite(IngestionJob job, List<DocumentChunk> chunks) {
        if (chunks.isEmpty()) {
            return;
        }

        int qdrantBatchSize = Math.max(1, this.properties.getQdrantBatchSize());
        List<EmbeddedChunk> pendingWrites = new ArrayList<>(qdrantBatchSize);
        for (List<DocumentChunk> batch : partition(chunks, this.properties.getEmbeddingBatchSize())) {
            List<EmbeddedChunk> embeddedChunks = embedBatch(job, batch);
            pendingWrites.addAll(embeddedChunks);
            while (pendingWrites.size() >= qdrantBatchSize) {
                List<EmbeddedChunk> writeBatch = new ArrayList<>(pendingWrites.subList(0, qdrantBatchSize));
                pendingWrites.subList(0, qdrantBatchSize).clear();
                writeBatch(job, writeBatch);
            }
        }

        if (!pendingWrites.isEmpty()) {
            writeBatch(job, pendingWrites);
        }
    }

    private List<EmbeddedChunk> embedBatch(IngestionJob job, List<DocumentChunk> batch) {
        job.mark(IngestionStatus.EMBEDDING, "Embedding chunks " + job.snapshot().embeddedChunks()
                + "/" + job.snapshot().totalChunks() + ".");
        long startNanos = System.nanoTime();
        acquire(this.embeddingSemaphore, "embedding");
        try {
            List<EmbeddedChunk> embeddedChunks = this.embeddingBatchClient.embed(batch);
            long elapsedMillis = elapsedMillis(startNanos);
            job.addEmbeddingMillis(elapsedMillis);
            job.addEmbeddedChunks(embeddedChunks.size());
            log.debug("Job {} embedded {} chunk(s) in {} ms.", job.jobId(), embeddedChunks.size(), elapsedMillis);
            return embeddedChunks;
        }
        finally {
            this.embeddingSemaphore.release();
        }
    }

    private void writeBatch(IngestionJob job, List<EmbeddedChunk> batch) {
        job.mark(IngestionStatus.WRITING, "Writing vectors " + job.snapshot().storedChunks()
                + "/" + job.snapshot().totalChunks() + ".");
        long startNanos = System.nanoTime();
        acquire(this.qdrantWriteSemaphore, "qdrant-write");
        try {
            int stored = this.qdrantPointWriter.write(batch);
            long elapsedMillis = elapsedMillis(startNanos);
            job.addQdrantWriteMillis(elapsedMillis);
            job.addStoredChunks(stored);
            log.debug("Job {} wrote {} vector(s) to Qdrant in {} ms.", job.jobId(), stored, elapsedMillis);
        }
        finally {
            this.qdrantWriteSemaphore.release();
        }
    }

    private void acquire(Semaphore semaphore, String stage) {
        try {
            semaphore.acquire();
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for " + stage + " capacity", e);
        }
    }

    private List<List<DocumentChunk>> partition(List<DocumentChunk> chunks, int batchSize) {
        if (chunks.isEmpty()) {
            return Collections.emptyList();
        }
        int safeBatchSize = Math.max(1, batchSize);
        List<List<DocumentChunk>> partitions = new ArrayList<>();
        for (int start = 0; start < chunks.size(); start += safeBatchSize) {
            partitions.add(chunks.subList(start, Math.min(start + safeBatchSize, chunks.size())));
        }
        return partitions;
    }

    private long elapsedMillis(long startNanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
    }

    @Override
    public void destroy() {
        this.executor.shutdown();
    }
}
