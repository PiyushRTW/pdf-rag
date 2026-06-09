package com.rishabh.piyush.genai.model;

import java.util.List;

public record ChatResponse(String answer, List<ChatSource> sources) {
}
