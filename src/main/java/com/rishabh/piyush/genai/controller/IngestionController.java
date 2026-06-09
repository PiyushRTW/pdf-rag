package com.rishabh.piyush.genai.controller;

import com.rishabh.piyush.genai.model.IngestionJobResponse;
import com.rishabh.piyush.genai.model.IngestionMode;
import com.rishabh.piyush.genai.model.IngestionSubmissionResponse;
import com.rishabh.piyush.genai.service.DocumentIngestionService;
import com.rishabh.piyush.genai.service.IngestionQueueFullException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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
    public ResponseEntity<IngestionSubmissionResponse> ingestKnowledge(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "mode", defaultValue = "LIVE") String mode) {

        if (file.isEmpty() || !MediaType.APPLICATION_PDF_VALUE.equals(file.getContentType())) {
            log.warn("Invalid file upload attempt. Content type: {}", file.getContentType());
            return ResponseEntity.badRequest()
                    .body(new IngestionSubmissionResponse("FAILED", "Invalid payload. Please upload a valid PDF file.", null));
        }

        try {
            byte[] fileBytes = file.getBytes();
            String fileName = file.getOriginalFilename();
            IngestionJobResponse job = ingestionService.submitPdf(fileBytes, fileName, resolveMode(mode));

            return ResponseEntity.status(HttpStatus.ACCEPTED)
                    .body(new IngestionSubmissionResponse(
                            "ACCEPTED",
                            "Document ingestion queued for: " + fileName,
                            job.jobId()));
        } catch (IngestionQueueFullException e) {
            log.warn("Rejected ingestion request because the queue is full: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(new IngestionSubmissionResponse("REJECTED", e.getMessage(), null));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(new IngestionSubmissionResponse("FAILED", e.getMessage(), null));
        } catch (Exception e) {
            log.error("Failed to ingest document: {}", e.getMessage(), e);
            return ResponseEntity.internalServerError()
                    .body(new IngestionSubmissionResponse("ERROR", "An error occurred during ingestion: " + e.getMessage(), null));
        }
    }

    @GetMapping(value = "/{jobId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<IngestionJobResponse> getJob(@PathVariable String jobId) {
        return this.ingestionService.getJob(jobId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private IngestionMode resolveMode(String mode) {
        try {
            return IngestionMode.valueOf(mode.trim().toUpperCase());
        }
        catch (Exception _ ) {
            throw new IllegalArgumentException("Invalid ingestion mode. Supported values are LIVE and BULK.");
        }
    }
}


