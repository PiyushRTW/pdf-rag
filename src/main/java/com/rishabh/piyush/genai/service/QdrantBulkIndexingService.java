package com.rishabh.piyush.genai.service;

import com.rishabh.piyush.genai.config.IngestionProperties;
import com.rishabh.piyush.genai.model.IngestionMode;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.grpc.Collections.OptimizersConfigDiff;
import io.qdrant.client.grpc.Collections.UpdateCollection;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.vectorstore.qdrant.autoconfigure.QdrantVectorStoreProperties;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.locks.ReentrantLock;

@Slf4j
@Component
@RequiredArgsConstructor
public class QdrantBulkIndexingService {

    private final QdrantClient qdrantClient;

    private final QdrantVectorStoreProperties qdrantProperties;

    private final IngestionProperties ingestionProperties;

    private final ReentrantLock bulkModeLock = new ReentrantLock();

    public BulkIndexingLease begin(IngestionMode mode) {
        if (mode != IngestionMode.BULK) {
            return BulkIndexingLease.noop();
        }

        this.bulkModeLock.lock();
        long restoreThreshold = currentIndexingThreshold();
        updateIndexingThreshold(this.ingestionProperties.getBulkIndexingThreshold());
        log.info("Qdrant bulk mode enabled for collection '{}'. Indexing threshold changed from {} to {}.",
                this.qdrantProperties.getCollectionName(), restoreThreshold, this.ingestionProperties.getBulkIndexingThreshold());
        return new BulkIndexingLease(() -> {
            try {
                updateIndexingThreshold(restoreThreshold);
                log.info("Qdrant bulk mode disabled for collection '{}'. Indexing threshold restored to {}.",
                        this.qdrantProperties.getCollectionName(), restoreThreshold);
            }
            finally {
                this.bulkModeLock.unlock();
            }
        });
    }

    private long currentIndexingThreshold() {
        try {
            var collectionInfo = this.qdrantClient
                    .getCollectionInfoAsync(this.qdrantProperties.getCollectionName())
                    .get();
            if (collectionInfo.hasConfig()
                    && collectionInfo.getConfig().hasOptimizerConfig()
                    && collectionInfo.getConfig().getOptimizerConfig().hasIndexingThreshold()) {
                return collectionInfo.getConfig().getOptimizerConfig().getIndexingThreshold();
            }
            return this.ingestionProperties.getBulkRestoreIndexingThreshold();
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while reading Qdrant collection configuration", e);
        }
        catch (ExecutionException e) {
            throw new IllegalStateException("Failed to read Qdrant collection configuration", e.getCause());
        }
    }

    private void updateIndexingThreshold(long indexingThreshold) {
        var optimizersConfig = OptimizersConfigDiff.newBuilder()
                .setIndexingThreshold(indexingThreshold)
                .build();
        var updateCollection = UpdateCollection.newBuilder()
                .setCollectionName(this.qdrantProperties.getCollectionName())
                .setOptimizersConfig(optimizersConfig)
                .build();
        try {
            this.qdrantClient.updateCollectionAsync(updateCollection).get();
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while updating Qdrant collection configuration", e);
        }
        catch (ExecutionException e) {
            throw new IllegalStateException("Failed to update Qdrant collection configuration", e.getCause());
        }
    }

    public static final class BulkIndexingLease implements AutoCloseable {

        private static final BulkIndexingLease NOOP = new BulkIndexingLease(() -> {
        });

        private final Runnable closeAction;

        private BulkIndexingLease(Runnable closeAction) {
            this.closeAction = closeAction;
        }

        static BulkIndexingLease noop() {
            return NOOP;
        }

        @Override
        public void close() {
            this.closeAction.run();
        }
    }
}
