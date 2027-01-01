package com.seleniumboot.reporting;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.File;
import java.io.FileWriter;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static com.seleniumboot.reporting.ReportHtmlSupport.escapeHtml;
import static com.seleniumboot.reporting.ReportHtmlSupport.formatDuration;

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

    static String buildHtml(JsonNode root) {

        String executionPercentiles =
                root.has("executionPercentilesMs")
                        ? root.get("executionPercentilesMs").toString()
                        : "{}";

        String[] metadata = ReportMetadataBuilder.buildMetadataSection(root);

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
                .replace("{{SUITE_DURATION}}", formatDuration(suiteMs))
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
