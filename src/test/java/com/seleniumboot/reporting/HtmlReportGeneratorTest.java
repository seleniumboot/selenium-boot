package com.seleniumboot.reporting;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.testng.annotations.Test;

import static org.testng.Assert.*;

/** The dashboard leads with results; run configuration is a one-line summary plus a collapsed block. */
public class HtmlReportGeneratorTest extends ReportTestContextSupport {

    @Test
    public void statsComeBeforeRunConfiguration() throws Exception {
        String html = html(3, 0);
        int stats = html.indexOf("class=\"card stat-card passed-card");
        int config = html.indexOf("Run configuration");
        assertTrue(stats > 0 && config > stats, "stat cards must precede the run configuration block");
    }

    @Test
    public void runConfigurationIsCollapsedByDefault() throws Exception {
        String html = html(3, 0);
        assertTrue(html.contains("<details class=\"card metadata-card\""));
        assertFalse(html.contains("<details class=\"card metadata-card\" open"));
    }

    @Test
    public void generatedReportEmbedsAssetsForOfflineUse() throws Exception {
        String html = html(1, 0);
        assertTrue(html.contains("--primary: #303f9f"));
        assertTrue(html.contains("function showTab(tabId, el)"));
        assertTrue(html.contains("Chart"));
        assertFalse(html.contains("<script src="));
        assertFalse(html.contains("<link href="));
    }

    @Test
    public void generatedReportHasBalancedStructuralTags() throws Exception {
        String html = html(1, 0);
        assertEquals(countTag(html, "nav", false), countTag(html, "nav", true));
        assertEquals(countTag(html, "main", false), countTag(html, "main", true));
        assertEquals(countTag(html, "div", false), countTag(html, "div", true));
    }

    private static int countTag(String html, String tag, boolean closing) {
        String marker = closing ? "</" + tag : "<" + tag;
        int count = 0;
        int index = 0;
        while ((index = html.indexOf(marker, index)) >= 0) {
            count++;
            index += marker.length();
        }
        return count;
    }

    @Test
    public void summaryLineCarriesTheKeyFacts() throws Exception {
        String html = html(3, 0);
        assertTrue(html.contains("class=\"run-summary\""));
        assertTrue(html.contains("chrome (headless)"));
        assertTrue(html.contains("4 threads"));
    }

    @Test
    public void emptyRowsAreOmitted() throws Exception {
        String html = html(3, 0);
        assertFalse(html.contains("Grid URL"), "no grid configured -> no row");
        assertFalse(html.contains(">unknown<"));
    }

    @Test
    public void failuresShortcutOnlyWhenSomethingFailed() throws Exception {
        assertFalse(html(3, 0).contains("View failures"));
        assertTrue(html(2, 1).contains("View failures"));
    }

    @Test
    public void durationIsFormattedAsHhMmSs() {
        assertEquals(ReportHtmlSupport.formatDuration(0), "00:00:00");
        assertEquals(ReportHtmlSupport.formatDuration(59_999), "00:00:59");
        assertEquals(ReportHtmlSupport.formatDuration(3_661_000), "01:01:01");
        assertEquals(ReportHtmlSupport.formatDuration(100L * 3600_000), "100:00:00", "hours are not capped");
    }

    @Test
    public void reportShowsSuiteWallClockInHhMmSs() throws Exception {
        JsonNode root = new ObjectMapper().readTree(
                "{\"totalTests\":2,\"passedTests\":2,\"failedTests\":0,\"skippedTests\":0,"
                + "\"passRate\":100.0,\"totalTimeMs\":7200000,\"suiteDurationMs\":3661000,\"tests\":[]}");
        String html = HtmlReportGenerator.buildHtml(root);
        assertTrue(html.contains("Duration: <strong>01:01:01</strong>"));
        assertFalse(html.contains("7200000 ms"));
        assertTrue(html.contains("<div class=\"stat-value\">01:01:01</div>"), "stat tile shows suite time");
        assertFalse(html.contains("Avg Time (ms)"), "per-test average tile is gone");
    }

    @Test
    public void aiRunSummary_rendersEscaped_andIsAbsentWithout() throws Exception {
        assertFalse(html(1, 0).contains("AI Run Summary"));
        JsonNode root = new ObjectMapper().readTree(
                "{\"totalTests\":1,\"failedTests\":1,\"passRate\":0.0,\"tests\":[],"
                + "\"aiRunSummary\":\"Most failures share <b>one</b> cause.\"}");
        String html = HtmlReportGenerator.buildHtml(root);
        assertTrue(html.contains("AI Run Summary"));
        assertTrue(html.contains("Most failures share &lt;b&gt;one&lt;/b&gt; cause."), "summary text is HTML-escaped");
    }

    @Test
    public void generate_writesValidReportWithSortableColumnsToDisk() throws Exception {
        java.nio.file.Path tempDir = java.nio.file.Files.createTempDirectory("sb-e2e-report");
        String originalReportsDir = System.getProperty("seleniumboot.reports.dir");
        System.setProperty("seleniumboot.reports.dir", tempDir.toString());
        try {
            // Write a sample metrics JSON file
            String sampleMetricsJson = """
            {
                "totalTests": 2,
                "passedTests": 1,
                "failedTests": 1,
                "skippedTests": 0,
                "passRate": 50.0,
                "suiteDurationMs": 2500,
                "tests": [
                    {
                        "testId": "com.example.SampleTest.testAlpha",
                        "testClassName": "SampleTest",
                        "status": "PASSED",
                        "testLogicMs": 500,
                        "totalMs": 800
                    },
                    {
                        "testId": "com.example.SampleTest.testBeta",
                        "testClassName": "SampleTest",
                        "status": "FAILED",
                        "testLogicMs": 1200,
                        "totalMs": 1700,
                        "errorMessage": "Assertion failed"
                    }
                ]
            }
            """;
            java.nio.file.Files.writeString(tempDir.resolve("selenium-boot-metrics.json"), sampleMetricsJson);

            // Execute generate()
            HtmlReportGenerator.generate();

            // Verify report file was created
            java.nio.file.Path reportPath = tempDir.resolve("selenium-boot-report.html");
            assertTrue(java.nio.file.Files.exists(reportPath), "selenium-boot-report.html must exist on disk");
            assertTrue(java.nio.file.Files.size(reportPath) > 0, "Report file must not be empty");

            // Read generated HTML and verify sortable columns and data attributes
            String generatedHtml = java.nio.file.Files.readString(reportPath);
            assertTrue(generatedHtml.contains("class=\"sortable\""), "Generated report on disk must contain sortable headers");
            assertTrue(generatedHtml.contains("sortTestTable('test')"), "Generated report on disk must contain test sort handler");
            assertTrue(generatedHtml.contains("sortTestTable('logic')"), "Generated report on disk must contain logic sort handler");
            assertTrue(generatedHtml.contains("data-logic-ms=\"500\""), "Generated report on disk must contain row data-logic-ms");
            assertTrue(generatedHtml.contains("data-total-ms=\"800\""), "Generated report on disk must contain row data-total-ms");
            assertTrue(generatedHtml.contains("data-logic-ms=\"1200\""), "Generated report on disk must contain row data-logic-ms");
            assertTrue(generatedHtml.contains("data-total-ms=\"1700\""), "Generated report on disk must contain row data-total-ms");
            assertTrue(generatedHtml.contains("function sortTestTable"), "Generated report on disk must contain sorting script");
        } finally {
            if (originalReportsDir != null) {
                System.setProperty("seleniumboot.reports.dir", originalReportsDir);
            } else {
                System.clearProperty("seleniumboot.reports.dir");
            }
        }
    }

    @Test
    public void reportEmbedsChartThemeUpdateSupport() throws Exception {
        String html = html(2, 1);
        assertTrue(html.contains("function updateChartsTheme()"), "Report must include chart theme update handler");
        assertTrue(html.contains("toggleDark()"), "Report must include dark mode toggle function");
        assertTrue(html.contains("Chart.defaults.color = color('--text-secondary')"), "Chart defaults must use theme text secondary");
        assertTrue(html.contains("Chart.defaults.borderColor = color('--border')"), "Chart defaults must use theme border");
        assertTrue(html.contains("donutChart.data.datasets[0].borderColor = surfaceColor"), "Donut chart border must use theme surface");
        assertTrue(html.contains("updateChartsTheme();"), "toggleDark must trigger updateChartsTheme");
    }
}
