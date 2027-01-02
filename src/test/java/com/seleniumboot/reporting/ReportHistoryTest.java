package com.seleniumboot.reporting;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.seleniumboot.config.SeleniumBootConfig;
import org.testng.annotations.Test;

import static org.testng.Assert.*;

/** Tests for trend history data, kept report copies, pruning, and relative report base paths. */
public class ReportHistoryTest extends ReportTestContextSupport {

    @Test
    public void trendData_isChronological_andLimitedToLastRuns() throws Exception {
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("sb-history");
        System.setProperty("seleniumboot.history.dir", dir.toString());
        try {
            for (int i = 1; i <= 3; i++) {
                java.nio.file.Files.writeString(dir.resolve("selenium-boot-metrics-2026101" + i + "-10300" + i + ".json"),
                        "{\"passRate\":" + (i * 30) + ".0,\"failedTests\":" + i + ",\"flakyTests\":" + i + ",\"suiteDurationMs\":" + (i * 2000) + "}");
            }
            java.nio.file.Files.writeString(dir.resolve("selenium-boot-metrics-20261019-103000.json"), "not json");

            JsonNode trend = new ObjectMapper().readTree(ReportHistoryManager.buildTrendData(2));
            assertEquals(trend.size(), 1, "last 2 files taken, the unreadable one skipped");
            assertEquals(trend.get(0).get("passRate").asDouble(), 90.0);
            assertEquals(trend.get(0).get("durationSec").asDouble(), 6.0);
            assertEquals(trend.get(0).get("flakyTests").asInt(), 3, "flakyTests carried into trend entry");
            assertEquals(trend.get(0).get("label").asText(), "10-13 10:30");

            JsonNode all = new ObjectMapper().readTree(ReportHistoryManager.buildTrendData(20));
            assertEquals(all.size(), 3);
            assertEquals(all.get(0).get("passRate").asDouble(), 30.0, "oldest first");
            assertEquals(all.get(0).get("flakyTests").asInt(), 1, "flakyTests on oldest run");
            assertEquals(all.get(2).get("flakyTests").asInt(), 3, "flakyTests on newest run");
        } finally {
            System.clearProperty("seleniumboot.history.dir");
        }
    }

    @Test
    public void trendData_emptyWithoutHistory() throws Exception {
        System.setProperty("seleniumboot.history.dir",
                java.nio.file.Files.createTempDirectory("sb-empty").toString());
        try {
            assertEquals(ReportHistoryManager.buildTrendData(20), "[]");
            assertTrue(html(1, 0).contains("const trendData = [];"));
        } finally {
            System.clearProperty("seleniumboot.history.dir");
        }
    }

    @Test
    public void trendData_linksOnlyRunsWhoseReportWasKept() throws Exception {
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("sb-kept");
        System.setProperty("seleniumboot.history.dir", dir.toString());
        try {
            for (String ts : new String[]{"20261110-100000", "20261111-100000"}) {
                java.nio.file.Files.writeString(dir.resolve("selenium-boot-metrics-" + ts + ".json"), "{\"passRate\":50.0}");
            }
            java.nio.file.Files.writeString(dir.resolve("selenium-boot-report-20261111-100000.html"), "<html></html>");

            JsonNode trend = new ObjectMapper().readTree(ReportHistoryManager.buildTrendData(20));
            assertFalse(trend.get(0).has("report"), "no kept report, no link");
            assertEquals(trend.get(1).get("report").asText(), "selenium-boot-report-20261111-100000.html");
        } finally {
            System.clearProperty("seleniumboot.history.dir");
        }
    }

    @Test
    public void keepReportCopy_writesCopyWithLocalLinks_andPrunesOldest() throws Exception {
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("sb-keep");
        System.setProperty("seleniumboot.history.dir", dir.toString());
        try {
            String html = "<script>\nconst trendReportBase = \"../h/\";\nconst x = 1;\n</script>";
            ReportHistoryManager.keepReportCopy(html, 2, "selenium-boot-metrics-20261110-100000.json");
            ReportHistoryManager.keepReportCopy(html, 2, "selenium-boot-metrics-20261111-100000.json");
            ReportHistoryManager.keepReportCopy(html, 2, "selenium-boot-metrics-20261112-100000.json");

            assertFalse(java.nio.file.Files.exists(dir.resolve("selenium-boot-report-20261110-100000.html")), "oldest pruned");
            java.nio.file.Path newest = dir.resolve("selenium-boot-report-20261112-100000.html");
            assertTrue(java.nio.file.Files.exists(dir.resolve("selenium-boot-report-20261111-100000.html")));
            String copy = java.nio.file.Files.readString(newest);
            assertTrue(copy.contains("const trendReportBase = \"\";\nconst x = 1;"), "copy links siblings by file name: " + copy);
        } finally {
            System.clearProperty("seleniumboot.history.dir");
        }
    }

    @Test
    public void keepReportCopy_offByDefault() throws Exception {
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("sb-keep-off");
        System.setProperty("seleniumboot.history.dir", dir.toString());
        try {
            assertEquals(new SeleniumBootConfig.Flakiness().getKeepReports(), 0);
            ReportHistoryManager.keepReportCopy("<html></html>", 0, "selenium-boot-metrics-20261110-100000.json");
            ReportHistoryManager.keepReportCopy("<html></html>", 5, null);
            try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.list(dir)) {
                assertEquals(files.count(), 0L);
            }
        } finally {
            System.clearProperty("seleniumboot.history.dir");
        }
    }

    @Test
    public void trendReportBase_isRelativeToTheReport() throws Exception {
        java.nio.file.Path root = java.nio.file.Files.createTempDirectory("sb-base");
        System.setProperty("seleniumboot.reports.dir", root.resolve("target").toString());
        try {
            System.setProperty("seleniumboot.history.dir", root.resolve("target/metrics-history").toString());
            assertEquals(ReportHistoryManager.trendReportBase(), "\"metrics-history/\"");
            System.setProperty("seleniumboot.history.dir", root.resolve(".selenium-boot-history").toString());
            assertEquals(ReportHistoryManager.trendReportBase(), "\"../.selenium-boot-history/\"");
            assertTrue(html(1, 0).contains("const trendReportBase = \"../.selenium-boot-history/\";"));
        } finally {
            System.clearProperty("seleniumboot.history.dir");
            System.clearProperty("seleniumboot.reports.dir");
        }
    }
}
