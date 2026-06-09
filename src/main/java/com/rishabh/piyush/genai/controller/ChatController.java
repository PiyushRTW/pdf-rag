package com.rishabh.piyush.genai.controller;

import com.rishabh.piyush.genai.model.ChatRequest;
import com.rishabh.piyush.genai.model.ChatResponse;
import com.rishabh.piyush.genai.service.KnowledgeChatService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
public class ChatController {

    private final KnowledgeChatService chatService;

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ChatResponse> chat(@RequestBody ChatRequest request) {
        if (request == null || !StringUtils.hasText(request.message())) {
            return ResponseEntity.badRequest()
                    .body(new ChatResponse("Message must not be blank.", List.of()));
        }

        try {
            return ResponseEntity.ok(this.chatService.answer(request));
        }
        catch (Exception e) {
            log.error("Failed to answer chat request: {}", e.getMessage(), e);
            return ResponseEntity.internalServerError()
                    .body(new ChatResponse("Chat service is unavailable. Please verify Ollama and Qdrant are running.",
                            List.of()));
        }
    }
}
