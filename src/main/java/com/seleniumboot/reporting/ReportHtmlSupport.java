package com.seleniumboot.reporting;

import com.fasterxml.jackson.databind.JsonNode;

/** Shared HTML escaping, formatting, and JSON field helpers for report builders. */
final class ReportHtmlSupport {

    private ReportHtmlSupport() {}

    /** hh:mm:ss; hours are not capped at 24. */
    static String formatDuration(long ms) {
        long totalSeconds = Math.max(0, ms) / 1000;
        return String.format("%02d:%02d:%02d", totalSeconds / 3600, (totalSeconds % 3600) / 60, totalSeconds % 60);
    }

    static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase();
    }

    static String shortTestName(String testId) {
        if (testId == null) return "";
        int lastDot = testId.lastIndexOf('.');
        return lastDot >= 0 ? testId.substring(lastDot + 1) : testId;
    }

    static String escapeHtml(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;")
                    .replace("<", "&lt;")
                    .replace(">", "&gt;")
                    .replace("\"", "&quot;");
    }

    static String safeStr(JsonNode node, String field) {
        return node.has(field) ? node.get(field).asText("") : "";
    }
}
