package com.rishabh.piyush.genai.service;

public class IngestionQueueFullException extends RuntimeException {

    public IngestionQueueFullException(String message) {
        super(message);
    }
}
