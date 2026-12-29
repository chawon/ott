package com.watchlog.api.web;

import com.watchlog.api.service.FeedbackProblem;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice(assignableTypes = {FeedbackController.class, AdminFeedbackController.class})
public class FeedbackExceptionHandler {
    @ExceptionHandler(FeedbackProblem.class)
    ResponseEntity<Map<String, String>> problem(FeedbackProblem error) {
        return ResponseEntity.status(error.status()).body(Map.of("code", error.getMessage()));
    }
}
