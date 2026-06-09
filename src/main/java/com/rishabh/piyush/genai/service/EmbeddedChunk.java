package com.rishabh.piyush.genai.service;

public record EmbeddedChunk(DocumentChunk chunk, float[] embedding) {
}
