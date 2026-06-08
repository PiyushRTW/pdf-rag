package com.rishabh.piyush.genai.controller;

import com.rishabh.piyush.genai.model.IngestionResponse;
import com.rishabh.piyush.genai.service.DocumentIngestionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Slf4j
@RestController
@RequestMapping("/api/v1/ingest")
@RequiredArgsConstructor
public class IngestionController {

    private final DocumentIngestionService ingestionService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<IngestionResponse> ingestKnowledge(@RequestParam("file") MultipartFile file) {

        if (file.isEmpty() || !MediaType.APPLICATION_PDF_VALUE.equals(file.getContentType())) {
            log.warn("Invalid file upload attempt. Content type: {}", file.getContentType());
            return ResponseEntity.badRequest()
                    .body(new IngestionResponse("FAILED", "Invalid payload. Please upload a valid PDF file."));
        }

        try {
            byte[] fileBytes = file.getBytes();
            String fileName = file.getOriginalFilename();
            
            ingestionService.processAndStorePdf(fileBytes, fileName);
            
            return ResponseEntity.ok()
                    .body(new IngestionResponse("SUCCESS", "Document ingestion started for: " + fileName));
        } catch (Exception e) {
            log.error("Failed to ingest document: {}", e.getMessage(), e);
            return ResponseEntity.internalServerError()
                    .body(new IngestionResponse("ERROR", "An error occurred during ingestion: " + e.getMessage()));
        }
    }
}


