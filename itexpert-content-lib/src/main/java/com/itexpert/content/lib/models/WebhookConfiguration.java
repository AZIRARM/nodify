package com.itexpert.content.lib.models;

public record WebhookConfiguration(
        String name,
        String url,
        String secret,
        String method,
        String appName,
        boolean watchData
) {
    public String normalizedMethod() {
        if (method == null || method.isBlank()) {
            return "POST";
        }
        return method.trim().toUpperCase();
    }
}