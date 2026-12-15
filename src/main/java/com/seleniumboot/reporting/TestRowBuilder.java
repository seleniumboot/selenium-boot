package com.seleniumboot.reporting;

import com.fasterxml.jackson.databind.JsonNode;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.seleniumboot.reporting.ReportHtmlSupport.capitalize;
import static com.seleniumboot.reporting.ReportHtmlSupport.escapeHtml;
import static com.seleniumboot.reporting.ReportHtmlSupport.shortTestName;

/** Renders grouped test-case rows, expandable detail panels, media cells, performance chips, and step timelines. */
final class TestRowBuilder {

    private TestRowBuilder() {}

    static String buildGroupedRows(JsonNode tests, boolean isMatrixRun) {
        if (tests == null) return "";
        StringBuilder rows = new StringBuilder();
        // Group tests by class name (+ browser when matrix) preserving insertion order
        Map<String, List<JsonNode>> byGroup = new LinkedHashMap<>();
        for (JsonNode test : tests) {
            String cls = test.has("testClassName") ? test.get("testClassName").asText() : "";
            if (cls.isEmpty()) cls = "Unknown";
            String groupKey = isMatrixRun
                    ? cls + " [" + capitalize(test.has("browser") ? test.get("browser").asText("") : "") + "]"
                    : cls;
            byGroup.computeIfAbsent(groupKey, k -> new ArrayList<>()).add(test);
        }
        int rowIndex = 0;
        for (Map.Entry<String, List<JsonNode>> entry : byGroup.entrySet()) {
            String groupId = entry.getKey();
            List<JsonNode> members = entry.getValue();
            long groupPassed  = members.stream().filter(t -> "PASSED".equals(t.has("status") ? t.get("status").asText() : "")).count();
            long groupFailed  = members.stream().filter(t -> "FAILED".equals(t.has("status") ? t.get("status").asText() : "")).count();
            long groupSkipped = members.stream().filter(t -> "SKIPPED".equals(t.has("status") ? t.get("status").asText() : "")).count();
            rows.append(buildGroupHeader(groupId, members.size(), groupPassed, groupFailed, groupSkipped, true, isMatrixRun));
            for (JsonNode test : members) {
                rows.append(buildRow(test, rowIndex++, groupId, true, isMatrixRun));
            }
        }
        return rows.toString();
    }

    static String buildScreenshotCell(JsonNode test) {
        if (!test.has("screenshotPath")) {
            return "<span class=\"no-screenshot\">—</span>";
        }
        File screenshotFile = new File(test.get("screenshotPath").asText());
        if (!screenshotFile.exists()) {
            return "<span class=\"no-screenshot\">—</span>";
        }
        try {
            byte[] bytes = Files.readAllBytes(screenshotFile.toPath());
            String base64 = Base64.getEncoder().encodeToString(bytes);
            String src = "data:image/png;base64," + base64;
            return "<img src=\"" + src + "\" class=\"screenshot-thumb\" "
                   + "onclick=\"openLightbox(this)\" title=\"Click to view full size\" />";
        } catch (IOException e) {
            return "<span class=\"screenshot-error\">load error</span>";
        }
    }

    private static String buildGroupHeader(String groupId, int total, long passed, long failed, long skipped, boolean collapsed) {
        return buildGroupHeader(groupId, total, passed, failed, skipped, collapsed, false);
    }

    private static String buildGroupHeader(String groupId, int total, long passed, long failed, long skipped, boolean collapsed, boolean showBrowser) {
        String groupKey = escapeHtml(groupId);
        String badges = "";
        if (passed  > 0) badges += "<span class=\"status-badge status-passed\">"  + passed  + " passed</span> ";
        if (failed  > 0) badges += "<span class=\"status-badge status-failed\">"  + failed  + " failed</span> ";
        if (skipped > 0) badges += "<span class=\"status-badge status-skipped\">" + skipped + " skipped</span>";
        String iconClass = collapsed ? "group-icon closed" : "group-icon";
        int colspan = showBrowser ? 8 : 7;
        return "<tr class=\"group-header\" data-group=\"" + groupKey + "\" onclick=\"toggleGroup('" + groupKey + "')\">"
                + "<td colspan=\"" + colspan + "\">"
                + "<span class=\"" + iconClass + "\" id=\"gicon-" + groupKey + "\">&#x25BC;</span> "
                + "<strong>" + groupKey + "</strong>"
                + "<span class=\"group-count\"> &mdash; " + total + " test" + (total != 1 ? "s" : "") + "</span>"
                + " &nbsp;" + badges
                + "</td>"
                + "</tr>";
    }

    private static String buildRow(JsonNode test, int rowIndex, String groupId, boolean collapsed) {
        return buildRow(test, rowIndex, groupId, collapsed, false);
    }

    private static String buildRow(JsonNode test, int rowIndex, String groupId, boolean collapsed, boolean showBrowser) {
        return buildRow(test, rowIndex, groupId, collapsed, collapsed, showBrowser);
    }

    /**
     * @param collapsed    hide the test row itself (its class group is collapsed)
     * @param detailHidden hide the expandable detail row under it
     */
    static String buildRow(JsonNode test, int rowIndex, String groupId, boolean collapsed,
                           boolean detailHidden, boolean showBrowser) {
        String status      = test.has("status")      ? test.get("status").asText()      : "UNKNOWN";
        String statusClass = "status-" + status.toLowerCase();
        String rawTestId   = test.has("testId")      ? test.get("testId").asText()      : "";
        String methodName  = escapeHtml(shortTestName(rawTestId));
        String description = test.has("description") ? escapeHtml(test.get("description").asText()) : "";
        long   logicMs     = test.hasNonNull("testLogicMs") ? test.get("testLogicMs").asLong(0L) : 0L;
        long   totalMs     = test.hasNonNull("totalMs")     ? test.get("totalMs").asLong(0L)     : 0L;
        int    retryCount  = test.has("retryCount")  ? test.get("retryCount").asInt()   : 0;
        String errorMsg      = test.has("errorMessage")  ? test.get("errorMessage").asText()  : null;
        String stackTrace    = test.has("stackTrace")    ? test.get("stackTrace").asText()    : null;
        String recordingPath = test.has("recordingPath") ? test.get("recordingPath").asText() : null;
        String tracePath     = test.has("tracePath")     ? test.get("tracePath").asText()     : null;
        String sessionUrl    = test.has("sessionUrl")    ? test.get("sessionUrl").asText()    : null;
        int    healedCount   = test.has("healedCount")   ? test.get("healedCount").asInt()    : 0;
        String aiAnalysis    = test.has("aiAnalysis")    ? test.get("aiAnalysis").asText()    : null;
        String browser     = test.has("browser")      ? capitalize(test.get("browser").asText()) : "";
        String screenshotCell = buildScreenshotCell(test);
        String groupKey    = escapeHtml(groupId);
        int colspan        = showBrowser ? 8 : 7;

        String retryBadge  = retryCount > 0
                ? "<span class=\"retry-badge\">&#x21bb; " + retryCount + "x</span> "
                : "";
        String healedBadge = healedCount > 0
                ? "<span class=\"healed-badge\" title=\"" + healedCount
                  + " locator(s) auto-healed\">&#x26A0; healed</span> "
                : "";

        JsonNode perfNode =
                test.has("performanceMetrics") && !test.get("performanceMetrics").isNull()
                ? test.get("performanceMetrics") : null;

        String stepsHtml   = buildStepTimeline(test);
        boolean hasDetail  = errorMsg != null || stackTrace != null || test.has("failureCategory") || !stepsHtml.isEmpty()
                             || recordingPath != null || aiAnalysis != null || perfNode != null || test.has("testStatus")
                             || test.has("failureDetail") || "FAILED".equals(status);
        String detailRow   = "";
        if (hasDetail) {
            String whyHtml       = DashboardSectionBuilder.buildTestStatusBadge(test)
                    + (test.has("failureCategory") ? FailureReportBuilder.buildFailureWhy(test) : "");
            String errorHtml     = whyHtml + (errorMsg != null ? "<div class=\"error-msg\">" + escapeHtml(errorMsg) + "</div>" : "");
            String traceHtml     = stackTrace    != null ? "<pre class=\"stack-trace\">"    + escapeHtml(stackTrace) + "</pre>" : "";
            String copyBtn       = "FAILED".equals(status) && (errorMsg != null || stackTrace != null)
                    ? "<button type=\"button\" class=\"copy-failure-btn\" data-test-id=\"" + escapeHtml(rawTestId)
                      + "\" onclick=\"copyFailure(this, event)\">Copy failure details</button>"
                    : "";
            String downloadBtn   = "<button type=\"button\" class=\"download-test-btn\" data-download-id=\"" + escapeHtml(rawTestId)
                    + "\" onclick=\"downloadTest(this, event)\" title=\"Export this test as a standalone HTML file\">Download this test</button>";
            String recordingHtml = recordingPath != null ? buildRecordingCell(recordingPath) : "";
            String traceLink     = tracePath     != null ? buildTraceLink(tracePath) : "";
            String sessionLink   = sessionUrl    != null ? buildSessionLink(sessionUrl) : "";
            String aiHtml        = aiAnalysis    != null ? buildAiAnalysisPanel(aiAnalysis) : "";
            String perfHtml      = perfNode      != null ? buildPerformancePanel(perfNode) : "";
            String failureDetail = test.has("failureDetail") ? FailureReportBuilder.buildFailureDetailPanel(test.get("failureDetail")) : "";
            String stepsSection = !stepsHtml.isEmpty()
                    ? "<div class=\"step-timeline-section\"><div class=\"step-timeline-header\">Steps (" + test.get("steps").size() + ")</div>"
                      + "<div class=\"step-timeline\">" + stepsHtml + "</div></div>"
                    : "";
            String detailDisplay = detailHidden ? " style=\"display:none\"" : "";
            detailRow = "<tr class=\"detail-row group-member\" data-group=\"" + groupKey + "\" id=\"detail-" + rowIndex + "\"" + detailDisplay + ">"
                    + "<td colspan=\"" + colspan + "\"><div class=\"detail-panel\">"
                    + copyBtn + downloadBtn + failureDetail + perfHtml + sessionLink + traceLink + stepsSection + recordingHtml + aiHtml + errorHtml + traceHtml
                    + "</div></td>"
                    + "</tr>";
        }

        String rowClass    = "group-member" + (hasDetail ? " expandable" : "");
        String clickAttr   = hasDetail ? " onclick=\"toggleDetail(" + rowIndex + ")\"" : "";
        String memberStyle = collapsed ? " style=\"display:none\"" : "";
        String iconOpen    = (!detailHidden && hasDetail) ? " open" : "";

        StringBuilder tagChips = new StringBuilder();
        StringBuilder tagDataAttr = new StringBuilder();
        if (test.has("tags") && test.get("tags").isArray()) {
            for (JsonNode tagNode : test.get("tags")) {
                String tag = tagNode.asText().trim();
                if (tag.isEmpty()) continue;
                if (tagDataAttr.length() > 0) tagDataAttr.append(",");
                tagDataAttr.append(escapeHtml(tag.toLowerCase()));
                tagChips.append("<span class=\"tag-chip\" data-tag=\"")
                        .append(escapeHtml(tag))
                        .append("\" onclick=\"filterByTag(this.dataset.tag, event)\" title=\"Filter by tag: ")
                        .append(escapeHtml(tag))
                        .append("\">")
                        .append(escapeHtml(tag))
                        .append("</span>");
            }
        }

        String testCellContent;
        if (tagChips.length() > 0) {
            testCellContent = "<div class=\"test-name-cell\">"
                    + "<div class=\"test-name-line\">" + retryBadge + healedBadge + methodName + "</div>"
                    + "<div class=\"tag-chips-wrap\">" + tagChips + "</div>"
                    + "</div>";
        } else {
            testCellContent = retryBadge + healedBadge + methodName;
        }

        String browserCell = showBrowser ? "<td class=\"browser-cell\">" + escapeHtml(browser) + "</td>" : "";
        String browserAttr = !browser.isEmpty() ? " data-browser=\"" + escapeHtml(browser) + "\"" : "";

        return "<tr class=\"" + rowClass + "\""
                + clickAttr
                + memberStyle
                + " data-group=\"" + groupKey + "\""
                + " data-status=\"" + status + "\""
                + " data-tags=\"" + tagDataAttr + "\""
                + " data-test=\"" + methodName.toLowerCase() + "\""
                + " data-logic-ms=\"" + logicMs + "\""
                + " data-total-ms=\"" + totalMs + "\""
                + browserAttr + ">"
                + "<td class=\"test-id\">" + testCellContent + "</td>"
                + "<td class=\"desc-cell\">" + description + "</td>"
                + browserCell
                + "<td><span class=\"status-badge " + statusClass + "\">" + status + "</span></td>"
                + "<td class=\"numeric\">" + logicMs + "</td>"
                + "<td class=\"numeric\">" + totalMs + "</td>"
                + "<td>" + screenshotCell + "</td>"
                + "<td>" + (hasDetail ? "<span class=\"expand-icon" + iconOpen + "\" id=\"icon-" + rowIndex + "\">&#x25BC;</span>" : "") + "</td>"
                + "</tr>"
                + detailRow;
    }

    private static String buildRecordingCell(String recordingPath) {
        File gif = new File(recordingPath);
        String label = gif.getName();
        if (!gif.exists()) {
            return "<div class=\"recording-section\"><span class=\"recording-label\">&#x1F3A5; Recording:</span> "
                    + "<span class=\"recording-missing\">" + escapeHtml(label) + " (file not found)</span></div>";
        }
        try {
            byte[] bytes = Files.readAllBytes(gif.toPath());
            String base64 = Base64.getEncoder().encodeToString(bytes);
            // Only embed if under 3 MB; otherwise show a path hint
            if (bytes.length < 3 * 1024 * 1024) {
                return "<div class=\"recording-section\">"
                        + "<div class=\"recording-label\">&#x1F3A5; Recording</div>"
                        + "<img src=\"data:image/gif;base64," + base64 + "\" class=\"recording-gif\" />"
                        + "</div>";
            }
        } catch (IOException ignored) {}
        // Fallback: show path
        return "<div class=\"recording-section\"><span class=\"recording-label\">&#x1F3A5; Recording:</span> "
                + "<span class=\"recording-path\">" + escapeHtml(recordingPath) + "</span></div>";
    }

    private static String buildPerformancePanel(JsonNode perf) {
        double lcp     = perf.has("lcp")      ? perf.get("lcp").asDouble(-1)      : -1;
        double fcp     = perf.has("fcp")      ? perf.get("fcp").asDouble(-1)      : -1;
        double ttfb    = perf.has("ttfb")     ? perf.get("ttfb").asDouble(-1)     : -1;
        double cls     = perf.has("cls")      ? perf.get("cls").asDouble(-1)      : -1;
        double domLoad = perf.has("domLoad")  ? perf.get("domLoad").asDouble(-1)  : -1;
        double pgLoad  = perf.has("pageLoad") ? perf.get("pageLoad").asDouble(-1) : -1;

        // Return nothing if all metrics are unavailable
        if (lcp < 0 && fcp < 0 && ttfb < 0 && cls < 0 && domLoad < 0 && pgLoad < 0) return "";

        StringBuilder sb = new StringBuilder();
        sb.append("<div class=\"perf-metrics\"><span class=\"perf-label\">&#x26A1; Performance</span>");
        if (lcp     >= 0) sb.append(perfChip("LCP",     formatMs(lcp),    lcpClass(lcp)));
        if (fcp     >= 0) sb.append(perfChip("FCP",     formatMs(fcp),    fcpClass(fcp)));
        if (ttfb    >= 0) sb.append(perfChip("TTFB",    formatMs(ttfb),   ttfbClass(ttfb)));
        if (cls     >= 0) sb.append(perfChip("CLS",     String.format("%.3f", cls), clsClass(cls)));
        if (domLoad >= 0) sb.append(perfChip("DOM",     formatMs(domLoad), "perf-na"));
        if (pgLoad  >= 0) sb.append(perfChip("Load",    formatMs(pgLoad),  "perf-na"));
        sb.append("</div>");
        return sb.toString();
    }

    private static String perfChip(String label, String value, String cls) {
        return "<span class=\"perf-chip " + cls + "\">" + label + " " + value + "</span>";
    }

    private static String formatMs(double ms) {
        return ms >= 1000
            ? String.format("%.2fs", ms / 1000)
            : String.format("%.0fms", ms);
    }

    private static String lcpClass(double ms) {
        return ms < 2500 ? "perf-good" : ms < 4000 ? "perf-warn" : "perf-bad";
    }

    private static String fcpClass(double ms) {
        return ms < 1800 ? "perf-good" : ms < 3000 ? "perf-warn" : "perf-bad";
    }

    private static String ttfbClass(double ms) {
        return ms < 800 ? "perf-good" : ms < 1800 ? "perf-warn" : "perf-bad";
    }

    private static String clsClass(double score) {
        return score < 0.1 ? "perf-good" : score < 0.25 ? "perf-warn" : "perf-bad";
    }

    private static String buildAiAnalysisPanel(String analysis) {
        return "<div class=\"ai-analysis-section\">"
                + "<div class=\"ai-analysis-header\">&#x1F916; AI Failure Analysis</div>"
                + "<div class=\"ai-analysis-body\">" + escapeHtml(analysis) + "</div>"
                + "</div>";
    }

    private static String buildSessionLink(String url) {
        return "<div class=\"trace-link-section\">"
                + "<a href=\"" + escapeHtml(url) + "\" target=\"_blank\" class=\"trace-link\">"
                + "&#x2601; View Session</a></div>";
    }

    static String buildTraceLink(String tracePath) {
        // tracePath is relative to target/ — the report is also at target/, so the href is correct
        return "<div class=\"trace-link-section\">"
                + "<a href=\"" + escapeHtml(tracePath) + "\" target=\"_blank\" class=\"trace-link\">"
                + "&#x1F50D; View Trace</a></div>";
    }

    private static String buildStepTimeline(JsonNode test) {
        if (!test.has("steps") || test.get("steps").size() == 0) return "";
        StringBuilder sb = new StringBuilder();
        int i = 1;
        for (JsonNode step : test.get("steps")) {
            String name     = step.has("name")     ? escapeHtml(step.get("name").asText())   : "";
            String status   = step.has("status")   ? step.get("status").asText().toUpperCase() : "INFO";
            long   offsetMs = step.has("offsetMs") ? step.get("offsetMs").asLong()            : 0L;
            String badgeClass = "step-badge-info";
            if ("PASS".equals(status)) badgeClass = "step-badge-pass";
            else if ("FAIL".equals(status)) badgeClass = "step-badge-fail";

            String thumbHtml = "";
            if (step.has("screenshotBase64")) {
                String src = "data:image/png;base64," + step.get("screenshotBase64").asText();
                thumbHtml = "<img src=\"" + src + "\" class=\"step-thumb\" "
                          + "onclick=\"openLightbox(this)\" title=\"Click to view full size\" />";
            }

            sb.append("<div class=\"step-item\">")
              .append("<span class=\"step-num\">").append(i++).append("</span>")
              .append("<span class=\"step-name\">").append(name).append("</span>")
              .append("<span class=\"step-offset\">+").append(offsetMs).append("ms</span>")
              .append("<span class=\"step-badge ").append(badgeClass).append("\">").append(status).append("</span>")
              .append(thumbHtml)
              .append("</div>");
        }
        return sb.toString();
    }
}
