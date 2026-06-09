package com.rishabh.piyush.genai.service;

import io.qdrant.client.PointIdFactory;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.ValueFactory;
import io.qdrant.client.VectorsFactory;
import io.qdrant.client.grpc.JsonWithInt.Value;
import io.qdrant.client.grpc.Points.PointStruct;
import io.qdrant.client.grpc.Points.UpdateStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.vectorstore.qdrant.autoconfigure.QdrantVectorStoreProperties;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;

@Component
@RequiredArgsConstructor
public class QdrantPointWriter {

    private final QdrantClient qdrantClient;

    private final QdrantVectorStoreProperties qdrantProperties;

    public int write(List<EmbeddedChunk> chunks) {
        if (chunks.isEmpty()) {
            return 0;
        }

        List<PointStruct> points = chunks.stream().map(this::toPoint).toList();
        try {
            var result = this.qdrantClient.upsertAsync(this.qdrantProperties.getCollectionName(), points).get();
            if (result.getStatus() != UpdateStatus.Completed && result.getStatus() != UpdateStatus.Acknowledged) {
                throw new IllegalStateException("Qdrant upsert returned status: " + result.getStatus());
            }
            return points.size();
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while writing vectors to Qdrant", e);
        }
        catch (ExecutionException e) {
            throw new IllegalStateException("Failed to write vectors to Qdrant", e.getCause());
        }
    }

    private PointStruct toPoint(EmbeddedChunk embeddedChunk) {
        DocumentChunk chunk = embeddedChunk.chunk();
        return PointStruct.newBuilder()
                .setId(PointIdFactory.id(pointId(chunk)))
                .setVectors(VectorsFactory.vectors(embeddedChunk.embedding()))
                .putAllPayload(payload(chunk))
                .build();
    }

    private UUID pointId(DocumentChunk chunk) {
        String seed = chunk.fileName() + ":" + chunk.index() + ":" + chunk.text();
        return UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8));
    }

    private Map<String, Value> payload(DocumentChunk chunk) {
        Map<String, Value> payload = new HashMap<>();
        payload.put(this.qdrantProperties.getContentFieldName(), ValueFactory.value(chunk.text()));
        payload.put("job_id", ValueFactory.value(chunk.jobId()));
        payload.put("source_file_name", ValueFactory.value(chunk.fileName()));
        payload.put("chunk_index", ValueFactory.value(chunk.index()));
        return payload;
    }
}
