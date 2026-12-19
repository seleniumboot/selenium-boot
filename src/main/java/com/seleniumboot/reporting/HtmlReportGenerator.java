package com.seleniumboot.reporting;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.seleniumboot.config.SeleniumBootConfig;
import com.seleniumboot.internal.SeleniumBootContext;

import java.io.File;
import java.io.FileWriter;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static com.seleniumboot.reporting.ReportHtmlSupport.escapeHtml;

public final class HtmlReportGenerator {

    private HtmlReportGenerator() {}

    public static void generate() {

        try {

            File jsonFile = ReportPaths.metricsJson();

            if (!jsonFile.exists()) {
                System.err.println(
                        "[Selenium Boot] Metrics JSON not found. Skipping HTML report."
                );
                return;
            }

            ObjectMapper mapper = new ObjectMapper();
            JsonNode root = mapper.readTree(jsonFile);

            String html = buildHtml(root);

            File reportFile = ReportPaths.htmlReport();
            File reportDir = reportFile.getParentFile();
            if (reportDir != null && !reportDir.exists()) {
                reportDir.mkdirs();
            }

            try (FileWriter writer = new FileWriter(reportFile)) {
                writer.write(html);
            }

            System.out.println(
                    "[Selenium Boot] HTML report generated at " + reportFile.getPath()
            );

            ReportHistoryManager.keepReportCopy(html, ReportHistoryManager.keepReportsSetting(),
                    com.seleniumboot.metrics.ExecutionMetrics.lastHistoryName());

        } catch (Exception e) {
            System.err.println(
                    "[Selenium Boot] HTML report generation failed: "
                            + e.getMessage()
            );
        }
    }

    /** @return {run summary line, collapsed run-configuration block} */
    private static String[] buildMetadataSection(JsonNode root) {
        String profile = System.getProperty("selenium.boot.profile", "default");

        SeleniumBootConfig config = SeleniumBootContext.getConfig();

        SeleniumBootConfig.Browser browserCfg = config.getBrowser();
        SeleniumBootConfig.Execution executionCfg = config.getExecution();
        SeleniumBootConfig.Retry retryCfg = config.getRetry();
        SeleniumBootConfig.Timeouts timeoutsCfg = config.getTimeouts();

        String browser = browserCfg != null ? browserCfg.getName() : "unknown";
        boolean headless = browserCfg != null && browserCfg.isHeadless();
        String executionMode = executionCfg != null ? executionCfg.getMode() : "unknown";
        String baseUrl = executionCfg != null ? executionCfg.getBaseUrl() : null;
        String gridUrl = executionCfg != null ? executionCfg.getGridUrl() : null;
        String parallel = executionCfg != null ? executionCfg.getParallel() : "none";
        int threadCount = executionCfg != null ? executionCfg.getThreadCount() : 1;
        int maxSessions = executionCfg != null ? executionCfg.getMaxActiveSessions() : 5;
        boolean retryEnabled = retryCfg != null && retryCfg.isEnabled();
        int maxAttempts = retryCfg != null ? retryCfg.getMaxAttempts() : 1;
        int explicitTimeout = timeoutsCfg != null ? timeoutsCfg.getExplicit() : 10;
        int pageLoadTimeout = timeoutsCfg != null ? timeoutsCfg.getPageLoad() : 30;

        String timestamp = java.time.LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));

        // Ordered so the one-line summary reads naturally; empty values are dropped.
        java.util.Map<String, String> meta = new java.util.LinkedHashMap<>();
        meta.put("Browser", browser + (headless ? " (headless)" : ""));
        meta.put("Execution Mode", executionMode);
        meta.put("Parallel", parallel);
        meta.put("Thread Count", String.valueOf(threadCount));
        meta.put("Retry", retryEnabled ? "Enabled (max " + maxAttempts + ")" : "Disabled");
        meta.put("Profile", profile);
        meta.put("Base URL", baseUrl);
        meta.put("Grid URL", gridUrl);
        meta.put("Max Sessions", String.valueOf(maxSessions));
        meta.put("Explicit Timeout", explicitTimeout + "s");
        meta.put("Page Load Timeout", pageLoadTimeout + "s");
        meta.put("Build Number", ciValue("BUILD_NUMBER"));
        meta.put("Branch", ciValue("GIT_BRANCH"));
        meta.put("Commit", ciValue("GIT_COMMIT"));
        meta.put("Generated At", timestamp);
        meta.values().removeIf(v -> v == null || v.isBlank());

        StringBuilder summary = new StringBuilder();
        for (String key : new String[]{"Browser", "Execution Mode", "Thread Count", "Retry", "Branch", "Generated At"}) {
            String v = meta.get(key);
            if (v == null) continue;
            if (summary.length() > 0) summary.append(" &middot; ");
            summary.append("Thread Count".equals(key) ? escapeHtml(v) + " threads"
                         : "Retry".equals(key) ? "retry " + escapeHtml(v.toLowerCase())
                         : escapeHtml(v));
        }

        StringBuilder sb = new StringBuilder();
        sb.append("<details class=\"card metadata-card\" style=\"margin-bottom:24px;\">\n");
        sb.append("  <summary class=\"card-header\">Run configuration</summary>\n");
        sb.append("  <div class=\"card-body\">\n");
        sb.append("    <div class=\"meta-grid\">\n");
        meta.forEach((k, v) -> appendMetaItem(sb, k, escapeHtml(v)));
        sb.append("    </div>\n");
        sb.append("  </div>\n");
        sb.append("</details>\n");

        return new String[]{"<div class=\"run-summary\">" + summary + "</div>\n", sb.toString()};
    }

    /** CI-provided value, or null when not running under CI (so the row is omitted). */
    private static String ciValue(String env) {
        String v = System.getenv(env);
        return v == null || v.isBlank() ? null : v;
    }

    private static void appendMetaItem(StringBuilder sb, String label, String value) {
        sb.append("      <div class=\"meta-item\">\n");
        sb.append("        <span class=\"meta-label\">").append(label).append("</span>\n");
        sb.append("        <span class=\"meta-value\">").append(value).append("</span>\n");
        sb.append("      </div>\n");
    }

    static String buildHtml(JsonNode root) {

        String executionPercentiles =
                root.has("executionPercentilesMs")
                        ? root.get("executionPercentilesMs").toString()
                        : "{}";

        String[] metadata = buildMetadataSection(root);

        int totalTests    = root.has("totalTests")    ? root.get("totalTests").asInt()    : 0;
        int passedTests   = root.has("passedTests")   ? root.get("passedTests").asInt()   : 0;
        int failedTests   = root.has("failedTests")   ? root.get("failedTests").asInt()   : 0;
        int skippedTests  = root.has("skippedTests")  ? root.get("skippedTests").asInt()  : 0;
        long totalTimeMs   = root.has("totalTimeMs")   ? root.get("totalTimeMs").asLong()  : 0L;
        // Wall-clock suite duration; older metrics JSON lacks it, so fall back to the summed test time.
        long suiteMs = root.has("suiteDurationMs") && root.get("suiteDurationMs").asLong() > 0
                ? root.get("suiteDurationMs").asLong() : totalTimeMs;
        long averageTimeMs = root.has("averageTimeMs") ? root.get("averageTimeMs").asLong(): 0L;
        double passRate    = root.has("passRate")       ? root.get("passRate").asDouble()   : 0.0;
        int flakyTests     = root.has("flakyTests")     ? root.get("flakyTests").asInt()    : 0;
        int recoveredTests = root.has("recoveredTests") ? root.get("recoveredTests").asInt(): 0;

        String passRateClass = passRate >= 80 ? "rate-good" : passRate >= 60 ? "rate-warn" : "rate-bad";
        String passRateStr   = String.format("%.1f", passRate);

        String donutData = String.format(
                "{\"passed\":%d,\"failed\":%d,\"skipped\":%d}", passedTests, failedTests, skippedTests);

        JsonNode tests = root.has("tests") ? root.get("tests") : null;

        // Detect matrix run: any test entry with a non-null "browser" field
        boolean isMatrixRun = false;
        if (tests != null) {
            for (JsonNode test : tests) {
                if (test.has("browser") && !test.get("browser").asText("").isEmpty()) {
                    isMatrixRun = true;
                    break;
                }
            }
        }

        String rows = TestRowBuilder.buildGroupedRows(tests, isMatrixRun);

        String aiRunSummary     = root.hasNonNull("aiRunSummary")
                ? "<div class=\"card section-mb\"><div class=\"card-header\">&#x1F916; AI Run Summary</div>"
                  + "<div class=\"card-body ai-analysis-body\">" + escapeHtml(root.get("aiRunSummary").asText()) + "</div></div>"
                : "";
        String retrySection     = DashboardSectionBuilder.buildRetrySection(flakyTests, recoveredTests);
        String slowestSection   = tests != null ? DashboardSectionBuilder.buildSlowestTests(tests) : "";
        String timelineSection  = TimelineSectionBuilder.buildTimelineSection(tests);
        String tagResults       = tests != null ? DashboardSectionBuilder.buildTagResultsSection(tests) : "";
        String flakinessSection = DashboardSectionBuilder.buildFlakinessSection()
                + DashboardSectionBuilder.buildTestStatusSection(tests);
        String failureRows    = FailureReportBuilder.buildFailureRows(tests, isMatrixRun);
        String failureGroups  = FailureReportBuilder.buildFailureGroups(tests);
        String failureBadge   = failedTests > 0
                ? "<span class=\"nav-count nav-count-fail\">" + failedTests + "</span>"
                : "";

        String failuresShortcut = failedTests > 0
                ? "<div class=\"failures-shortcut\"><strong>" + failedTests + " failed.</strong> "
                  + "<a href=\"#\" onclick=\"showTab('failures', document.querySelector('.nav-item[onclick*=\\'failures\\']')); return false;\">View failures &rarr;</a></div>\n"
                : "";

        String template = loadTemplate();

        return template
                .replace("{{CHART_JS}}", loadResource("report/chart.umd.min.js"))
                .replace("{{REPORT_CSS}}", loadResource("report/report.css"))
                .replace("{{REPORT_JS}}", loadResource("report/report.js"))
                .replace("{{REPORT_MARKUP}}", loadMarkup())
                .replace("{{BROWSER_HEADER}}", isMatrixRun ? "<th>Browser</th>" : "")
                .replace("{{RUN_SUMMARY}}", metadata[0])
                .replace("{{METADATA}}", metadata[1])
                .replace("{{PASSED}}", String.valueOf(passedTests))
                .replace("{{FAILED}}", String.valueOf(failedTests))
                .replace("{{SKIPPED}}", String.valueOf(skippedTests))
                .replace("{{TOTAL_TESTS}}", String.valueOf(totalTests))
                .replace("{{TOTAL_TIME_MS}}", String.valueOf(totalTimeMs))
                .replace("{{SUITE_DURATION}}", ReportHtmlSupport.formatDuration(suiteMs))
                .replace("{{AVG_TIME_MS}}", String.valueOf(averageTimeMs))
                .replace("{{PASS_RATE}}", passRateStr)
                .replace("{{PASS_RATE_CLASS}}", passRateClass)
                .replace("{{FLAKY_TESTS}}", String.valueOf(flakyTests))
                .replace("{{RECOVERED_TESTS}}", String.valueOf(recoveredTests))
                .replace("{{AI_RUN_SUMMARY}}", aiRunSummary)
                .replace("{{RETRY_SECTION}}", retrySection)
                .replace("{{SLOWEST_TESTS}}", slowestSection)
                .replace("{{TIMELINE_SECTION}}", timelineSection)
                .replace("{{TAG_RESULTS}}", tagResults)
                .replace("{{FLAKINESS_SECTION}}", flakinessSection)
                .replace("{{DONUT_DATA}}", donutData)
                .replace("{{TREND_DATA}}", ReportHistoryManager.buildTrendData(20))
                .replace("{{TREND_REPORT_BASE}}", ReportHistoryManager.trendReportBase())
                .replace("{{ROWS}}", rows)
                .replace("{{FAILURE_ROWS}}", failureRows)
                .replace("{{FAILURE_GROUPS}}", failureGroups)
                .replace("{{FAILURE_BADGE}}", failureBadge)
                .replace("{{FAILURES_SHORTCUT}}", failuresShortcut)
                .replace("{{EXECUTION_PERCENTILES}}", executionPercentiles.replace("'", "\\'"));
    }

    private static String loadTemplate() {
        return loadResource("report-template.html");
    }

    private static String loadMarkup() {
        return loadResource("report/partials/appbar.html")
                + loadResource("report/partials/lightbox.html")
                + "<div class=\"layout\">\n"
                + loadResource("report/partials/sidebar.html")
                + "<main class=\"main-content\">\n"
                + loadResource("report/partials/dashboard.html")
                + loadResource("report/partials/tests.html")
                + loadResource("report/partials/failures.html")
                + "</main>\n</div>\n";
    }

    private static String loadResource(String name) {
        try (InputStream is = HtmlReportGenerator.class
                .getClassLoader()
                .getResourceAsStream(name)) {
            if (is == null) {
                throw new IllegalStateException(name + " not found in classpath");
            }
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Failed to load " + name, e);
        }
    }
}
