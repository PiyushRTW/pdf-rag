package com.rishabh.piyush.genai.model;

public enum IngestionStatus {
    QUEUED,
    EXTRACTING,
    CHUNKING,
    EMBEDDING,
    WRITING,
    COMPLETED,
    FAILED,
    REJECTED
}
