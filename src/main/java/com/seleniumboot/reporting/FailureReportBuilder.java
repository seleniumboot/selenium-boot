package com.seleniumboot.reporting;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.seleniumboot.failure.FailureCategory;
import com.seleniumboot.failure.FailureSignature;
import com.seleniumboot.failure.FailureType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.seleniumboot.reporting.ReportHtmlSupport.capitalize;
import static com.seleniumboot.reporting.ReportHtmlSupport.escapeHtml;
import static com.seleniumboot.reporting.ReportHtmlSupport.safeStr;

/** Renders failure classification badges, failure details, same-cause groups, and failure rows. */
final class FailureReportBuilder {

    private FailureReportBuilder() {}

    static String buildFailureWhy(JsonNode test) {
        String cat = test.get("failureCategory").asText();
        String label;
        try {
            label = FailureCategory.valueOf(cat).label();
        } catch (IllegalArgumentException e) {
            label = cat;
        }
        String evidence = test.has("failureEvidence") ? test.get("failureEvidence").asText() : "";
        String typeBadge = "";
        if (test.has("failureType")) {
            String type = test.get("failureType").asText();
            String typeLabel;
            try {
                FailureType ft = FailureType.valueOf(type);
                if (ft == FailureType.FLAKY && !label.equalsIgnoreCase("Unknown")) {
                    typeLabel = "Flaky (" + label + ")";
                } else {
                    typeLabel = ft.label();
                }
            } catch (IllegalArgumentException e) {
                typeLabel = type;
            }
            String typeClass = "failure-type-" + type.toLowerCase(Locale.ROOT).replace('_', '-');
            typeBadge = "<span class=\"failure-type-badge " + typeClass + "\">" + escapeHtml(typeLabel) + "</span>";
        }
        String actionHtml = "";
        if (test.has("suggestedAction") && !test.get("suggestedAction").asText().isBlank()) {
            actionHtml = "<div class=\"failure-action\"><strong>Action:</strong> "
                    + escapeHtml(test.get("suggestedAction").asText()) + "</div>";
        }
        String categoryBadge = typeBadge.contains("(" + escapeHtml(label) + ")")
                ? ""
                : "<span class=\"failure-badge\">" + escapeHtml(label) + "</span>";
        return "<div class=\"failure-why\">" + typeBadge + categoryBadge
                + escapeHtml(evidence) + "</div>" + actionHtml;
    }

    static String buildFailureDetailPanel(JsonNode detail) {
        if (detail == null || detail.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("<div class=\"failure-detail-section\">"
                + "<div class=\"step-timeline-header\">Failure detail</div><ul>");
        detailItem(sb, "Failure type", detail, "failureType");
        detailItem(sb, "Suggested action", detail, "suggestedAction");
        detailItem(sb, "Failing locator", detail, "failingLocator");
        detailItem(sb, "Application frame", detail, "applicationFrame");
        detailItem(sb, "Last successful step", detail, "lastSuccessfulStep");
        detailItem(sb, "Page URL", detail, "pageUrl");
        detailItem(sb, "Page title", detail, "pageTitle");
        detailItem(sb, "Test status", detail, "testStatus");
        sb.append("</ul>");

        if (detail.has("healEvents") && detail.get("healEvents").size() > 0) {
            sb.append("<div class=\"step-timeline-header\">Self-healing events</div><ul>");
            for (JsonNode event : detail.get("healEvents")) {
                sb.append("<li>").append(escapeHtml(safeStr(event, "originalLocator")))
                  .append(" &rarr; ").append(escapeHtml(safeStr(event, "healedLocator")));
                if (event.has("strategy")) {
                    sb.append(" (").append(escapeHtml(event.get("strategy").asText())).append(")");
                }
                sb.append("</li>");
            }
            sb.append("</ul>");
        }

        if (detail.has("consoleErrors") && detail.get("consoleErrors").size() > 0) {
            sb.append("<div class=\"step-timeline-header\">Console errors</div><ul>");
            for (JsonNode error : detail.get("consoleErrors")) {
                sb.append("<li>").append(escapeHtml(error.asText())).append("</li>");
            }
            sb.append("</ul>");
        }

        if (detail.has("groupContext")) {
            JsonNode group = detail.get("groupContext");
            sb.append("<div class=\"step-timeline-header\">Same-cause group</div><ul>");
            if (group.has("size")) sb.append("<li>Size: ").append(group.get("size").asInt()).append("</li>");
            detailItem(sb, "Representative", group, "representativeTest");
            sb.append("</ul>");
            if (group.has("representativeScreenshot")) {
                ObjectNode screenshot = JsonNodeFactory.instance.objectNode();
                screenshot.put("screenshotPath", group.get("representativeScreenshot").asText());
                sb.append(HtmlReportGenerator.buildScreenshotCell(screenshot));
            }
            if (group.has("representativeTrace")) {
                sb.append(HtmlReportGenerator.buildTraceLink(group.get("representativeTrace").asText()));
            }
        }

        return sb.append("</div>").toString();
    }

    private static void detailItem(StringBuilder html, String label, JsonNode node, String field) {
        if (!node.has(field)) return;
        html.append("<li><strong>").append(label).append(":</strong> ")
            .append(escapeHtml(node.get(field).asText())).append("</li>");
    }

    static String buildFailureRows(JsonNode tests) {
        return buildFailureRows(tests, false);
    }

    static String buildFailureRows(JsonNode tests, boolean showBrowser) {
        if (tests == null) return noFailuresRow();
        // Newly failing first: it is the one a recent change most likely broke. The sort is
        // stable, so the classes and tests keep their order otherwise.
        List<JsonNode> ordered = new ArrayList<>();
        tests.forEach(ordered::add);
        ordered.sort(Comparator.comparingInt(t -> "NEWLY_FAILING".equals(DashboardSectionBuilder.testStatusOf(t)) ? 0 : 1));
        Map<String, List<JsonNode>> byClass = new LinkedHashMap<>();
        for (JsonNode test : ordered) {
            if (!"FAILED".equals(test.has("status") ? test.get("status").asText() : "")) continue;
            String cls = test.has("testClassName") ? test.get("testClassName").asText() : "";
            if (cls.isEmpty()) cls = "Unknown";
            String groupKey = showBrowser
                    ? cls + " [" + capitalize(test.has("browser") ? test.get("browser").asText("") : "") + "]"
                    : cls;
            byClass.computeIfAbsent(groupKey, k -> new ArrayList<>()).add(test);
        }
        if (byClass.isEmpty()) return noFailuresRow();

        int colspan = showBrowser ? 8 : 7;
        StringBuilder rows = new StringBuilder();
        int rowIndex = 50000; // offset avoids ID conflicts with the test-cases table
        for (Map.Entry<String, List<JsonNode>> entry : byClass.entrySet()) {
            String groupKey = escapeHtml(entry.getKey());
            int total = entry.getValue().size();
            // Non-collapsible group header for failures (always expanded)
            rows.append("<tr class=\"group-header\">"
                    + "<td colspan=\"" + colspan + "\">"
                    + "<span class=\"group-icon\">&#x25BC;</span> "
                    + "<strong>" + groupKey + "</strong>"
                    + "<span class=\"group-count\"> &mdash; " + total + " failure" + (total != 1 ? "s" : "") + "</span>"
                    + "</td></tr>");
            for (JsonNode test : entry.getValue()) {
                // The "failures:" prefix keeps these rows out of the Test Cases tab's group toggle,
                // which selects by data-group. Details start collapsed; the row stays visible.
                rows.append(HtmlReportGenerator.buildRow(test, rowIndex++, "failures:" + entry.getKey(), false, true, showBrowser));
            }
        }
        return rows.toString();
    }

    /**
     * "N tests, same cause" panel shown above the flat failure list. Only causes shared by two or
     * more tests are listed, largest first; the flat list below still shows every failure.
     */
    static String buildFailureGroups(JsonNode tests) {
        if (tests == null) return "";
        Map<String, List<JsonNode>> bySignature = new LinkedHashMap<>();
        for (JsonNode test : tests) {
            if (!"FAILED".equals(test.has("status") ? test.get("status").asText() : "")) continue;
            String signature = test.has("failureSignature")
                    ? test.get("failureSignature").asText()
                    : FailureSignature.of(
                            test.has("errorMessage") ? test.get("errorMessage").asText() : null,
                            test.has("stackTrace") ? test.get("stackTrace").asText() : null);
            bySignature.computeIfAbsent(signature, k -> new ArrayList<>()).add(test);
        }
        List<List<JsonNode>> groups = new ArrayList<>();
        for (List<JsonNode> g : bySignature.values()) {
            if (g.size() >= 2) groups.add(g);
        }
        if (groups.isEmpty()) return "";
        groups.sort((a, b) -> Integer.compare(b.size(), a.size()));

        StringBuilder sb = new StringBuilder("<div class=\"card section-mb failure-groups\">")
                .append("<div class=\"card-header\">Same cause (")
                .append(groups.size()).append(groups.size() == 1 ? " group" : " groups").append(")</div>")
                .append("<div class=\"card-body\">");
        for (List<JsonNode> g : groups) {
            JsonNode first = g.get(0);
            sb.append("<div class=\"failure-group\"><div class=\"failure-group-title\">");
            if (first.has("failureCategory")) {
                sb.append(buildFailureWhy(first)).append("");
            }
            sb.append("<strong>").append(g.size()).append(" tests, same cause</strong></div>");
            String msg = first.has("errorMessage") ? first.get("errorMessage").asText() : "";
            int nl = msg.indexOf('\n');
            if (nl >= 0) msg = msg.substring(0, nl);
            if (!msg.isEmpty()) {
                sb.append("<div class=\"failure-group-msg\">").append(escapeHtml(msg)).append("</div>");
            }
            sb.append("<ul class=\"failure-group-tests\">");
            for (JsonNode t : g) {
                sb.append("<li>").append(escapeHtml(t.has("testId") ? t.get("testId").asText() : "")).append("</li>");
            }
            sb.append("</ul></div>");
        }
        return sb.append("</div></div>").toString();
    }

    private static String noFailuresRow() {
        return "<tr><td colspan=\"7\" class=\"no-failures-msg\">&#10003; No failures in this run</td></tr>";
    }
}
