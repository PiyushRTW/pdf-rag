package com.rishabh.piyush.genai.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Setter
@Getter
@ConfigurationProperties(prefix = "app.ingestion")
public class IngestionProperties {

    private int chunkSize = 500;

    private int chunkOverlap = 50;

    private int maxChunks = 10000;

    private int embeddingBatchSize = 32;

    private int embeddingConcurrency = 1;

    private int qdrantBatchSize = 128;

    private int qdrantWriteConcurrency = 4;

    private int queueCapacity = 20;

    private int workerConcurrency = 2;

    private long bulkIndexingThreshold = 0;

    private long bulkRestoreIndexingThreshold = 20000;

}
