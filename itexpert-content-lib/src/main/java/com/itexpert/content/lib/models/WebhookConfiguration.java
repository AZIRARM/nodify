package com.itexpert.content.lib.models;

public record WebhookConfiguration(
        String name,
        String url,
        String secret,
        String method,
        String contentCode,
        String appName
) {
    public String normalizedMethod() {
        if (method == null || method.isBlank()) {
            return "POST";
        }
        return method.trim().toUpperCase();
    }
}