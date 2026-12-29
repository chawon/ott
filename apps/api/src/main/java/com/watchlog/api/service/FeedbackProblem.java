package com.watchlog.api.service;

import org.springframework.http.HttpStatus;

public class FeedbackProblem extends RuntimeException {
    private final HttpStatus status;

    public FeedbackProblem(HttpStatus status, String code) {
        super(code);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
