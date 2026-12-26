package com.watchlog.api.service;

public final class AdminAnalyticsRequestException extends IllegalArgumentException {
    AdminAnalyticsRequestException(String code) {
        super(code);
    }
}
