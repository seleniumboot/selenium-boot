package com.seleniumboot.reporting;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.testng.annotations.Test;

import static org.testng.Assert.*;

/** Tests for Results by Tag, copy-failure button, and standalone per-test HTML export. */
public class ReportTagsAndExportTest extends ReportTestContextSupport {

    @Test
    public void resultsByTag_omittedWhenNoTags() throws Exception {
        String reportHtml = html(3, 0);
        assertFalse(reportHtml.contains("<span>Results by Tag</span>"), "card must be omitted when no tests have tags");
        assertFalse(reportHtml.contains("id=\"tagResultsCard\""));
    }

    @Test
    public void resultsByTag_renderedWhenTagsPresent() throws Exception {
        String json = """
{
            "totalTests": 3,
            "passedTests": 2,
            "failedTests": 1,
            "skippedTests": 0,
            "passRate": 66.7,
            "tests": [
                {
                    "testId": "com.example.LoginTest.validLogin",
                    "testClassName": "LoginTest",
                    "status": "PASSED",
                    "tags": ["smoke", "auth"],
                    "testLogicMs": 100,
                    "totalMs": 150
                },
                {
                    "testId": "com.example.LoginTest.invalidLogin",
                    "testClassName": "LoginTest",
                    "status": "FAILED",
                    "tags": ["auth"],
                    "testLogicMs": 200,
                    "totalMs": 250,
                    "errorMessage": "login failed"
                },
                {
                    "testId": "com.example.CheckoutTest.placeOrder",
                    "testClassName": "CheckoutTest",
                    "status": "PASSED",
                    "tags": ["smoke"],
                    "testLogicMs": 300,
                    "totalMs": 350
                }
            ]
        }""";
        JsonNode root = new ObjectMapper().readTree(json);
        String reportHtml = HtmlReportGenerator.buildHtml(root);

        // 1. Dashboard Results by Tag card
        assertTrue(reportHtml.contains("id=\"tagResultsCard\""), "tag results card must be present");
        assertTrue(reportHtml.contains("Results by Tag"));
        assertTrue(reportHtml.contains("2 tags"), "two unique tags: auth and smoke");

        // 2. Auth tag stats: 2 total, 1 passed, 1 failed -> 50.0%
        assertTrue(reportHtml.contains("data-tag=\"auth\""));
        assertTrue(reportHtml.contains("onclick=\"filterByTag(this.dataset.tag, event)\""));
        assertTrue(reportHtml.contains("50.0%"));

        // 3. Smoke tag stats: 2 total, 2 passed -> 100.0%
        assertTrue(reportHtml.contains("data-tag=\"smoke\""));
        assertTrue(reportHtml.contains("100.0%"));

        // 4. Test Cases table rows have data-tags and chips
        assertTrue(reportHtml.contains("data-tags=\"smoke,auth\""));
        assertTrue(reportHtml.contains("data-tags=\"auth\""));
        assertTrue(reportHtml.contains("data-tags=\"smoke\""));
        assertTrue(reportHtml.contains("class=\"tag-chip\""));

        // 5. Active tag filter pill is present in the markup
        assertTrue(reportHtml.contains("id=\"activeTagPill\""));
    }

    @Test
    public void buildHtml_tagWithQuote_renderedSafelyWithDataTag() throws Exception {
        String json = """
        {
            "totals": { "total": 1, "passed": 1, "failed": 0, "skipped": 0 },
            "tests": [
                {
                    "testId": "com.example.SpecialTagTest.testQuoteTag",
                    "testClassName": "SpecialTagTest",
                    "status": "PASSED",
                    "tags": ["it's", "x');alert(1);//"],
                    "testLogicMs": 100,
                    "totalMs": 120
                }
            ]
        }
        """;
        JsonNode root = new ObjectMapper().readTree(json);
        String reportHtml = HtmlReportGenerator.buildHtml(root);

        // Tags with quotes and injection payloads must be safely placed in data-tag attribute
        assertTrue(reportHtml.contains("data-tag=\"it's\""), "tag with quote must be safely in data-tag");
        assertTrue(reportHtml.contains("data-tag=\"x');alert(1);//\""), "tag with JS payload must be safely in data-tag");
        assertTrue(reportHtml.contains("onclick=\"filterByTag(this.dataset.tag, event)\""));

        // Must NOT interpolate quotes into inline JavaScript calls
        assertFalse(reportHtml.contains("filterByTag('it's'"));
        assertFalse(reportHtml.contains("filterByTag('x');alert(1);//'"));
    }

    @Test
    public void copyFailureButton_onlyOnFailedTestsWithErrorDetail() throws Exception {
        String json = """
        {"totalTests":3,"passedTests":1,"failedTests":1,"skippedTests":1,"passRate":33.3,"tests":[
          {"testId":"a.A.ok","status":"PASSED","testLogicMs":1,"totalMs":1,"stepsNote":"x","description":"d","performanceMetrics":{"pageLoadMs":1}},
          {"testId":"a.A.bad<x>","status":"FAILED","testLogicMs":1,"totalMs":1,"errorMessage":"boom","stackTrace":"at a.b"},
          {"testId":"a.A.skip","status":"SKIPPED","testLogicMs":1,"totalMs":1,"errorMessage":"skipped because"}
        ]}""";
        String reportHtml = HtmlReportGenerator.buildHtml(new ObjectMapper().readTree(json));
        String body = reportHtml.substring(reportHtml.indexOf("<tbody"));
        assertFalse(body.contains("data-test-id=\"a.A.ok\""), "no button on passed tests");
        assertFalse(body.contains("data-test-id=\"a.A.skip\""), "no button on skipped tests");
        assertTrue(body.contains("data-test-id=\"a.A.bad&lt;x&gt;\""), "test id is escaped in the attribute");
        assertTrue(reportHtml.contains("function copyFailure("));
        assertTrue(reportHtml.contains("document.execCommand('copy')"), "file:// fallback present");
    }

    @Test
    public void downloadTestButton_presentInDetailRow() throws Exception {
        String json = """
        {"totalTests":3,"passedTests":1,"failedTests":1,"skippedTests":1,"passRate":33.3,"tests":[
          {"testId":"a.A.ok","status":"PASSED","testLogicMs":1,"totalMs":1,"stepsNote":"x","description":"d","performanceMetrics":{"pageLoadMs":1}},
          {"testId":"a.A.bad<x>","status":"FAILED","testLogicMs":1,"totalMs":1,"errorMessage":"boom","stackTrace":"at a.b"},
          {"testId":"a.A.skip","status":"SKIPPED","testLogicMs":1,"totalMs":1,"errorMessage":"skipped because"}
        ]}""";
        String reportHtml = HtmlReportGenerator.buildHtml(new ObjectMapper().readTree(json));
        String body = reportHtml.substring(reportHtml.indexOf("<tbody"));

        // Download button rendered with escaped test ID
        assertTrue(body.contains("class=\"download-test-btn\""), "download-test-btn must be present in detail row");
        assertTrue(body.contains("data-download-id=\"a.A.bad&lt;x&gt;\""), "test id is escaped in data-download-id");
        assertTrue(body.contains("data-download-id=\"a.A.ok\""), "download button available on passed test with detail");
        assertTrue(body.contains("data-download-id=\"a.A.skip\""), "download button available on skipped test with error detail");
        assertTrue(body.contains("onclick=\"downloadTest(this, event)\""), "download button must invoke downloadTest");

        // Existing copy failure button constraint is not broken
        assertFalse(body.contains("data-test-id=\"a.A.ok\""), "copy failure button only on failed tests");
    }

    @Test
    public void downloadTestScript_containsStandaloneExportLogic() throws Exception {
        String reportHtml = html(1, 0);

        // JavaScript functions present
        assertTrue(reportHtml.contains("function downloadTest("), "report must define downloadTest function");
        assertTrue(reportHtml.contains("function buildStandaloneTestHtml("), "report must define buildStandaloneTestHtml function");

        // Blob and download mechanics
        assertTrue(reportHtml.contains("new Blob("), "downloadTest must create a client-side Blob");
        assertTrue(reportHtml.contains("URL.createObjectURL("), "downloadTest must create an object URL for download");
        assertTrue(reportHtml.contains(".download ="), "downloadTest must set download attribute on anchor");

        // Theme fidelity
        assertTrue(reportHtml.contains("data-theme"), "buildStandaloneTestHtml must preserve data-theme");
        assertTrue(reportHtml.contains("document.querySelector('style')"), "buildStandaloneTestHtml must read inline CSS from style element");

        // Self-contained lightbox and offline script
        assertTrue(reportHtml.contains("function openLightbox("), "offline script must define lightbox support");
        assertTrue(reportHtml.contains("function toggleDark("), "offline script must define theme toggle");

        // Tag pills call filterByTag, which the standalone file doesn't define
        assertTrue(reportHtml.contains("function stripReportOnlyHandlers("), "export must neutralise report-only handlers");
        assertTrue(reportHtml.contains("stripReportOnlyHandlers(testRowClone)"), "test row clone must be stripped");
        assertTrue(reportHtml.contains("stripReportOnlyHandlers(detailRowClone)"), "detail row clone must be stripped");
    }

    @Test
    public void downloadTestCss_containsButtonAndTableCardRules() throws Exception {
        String reportHtml = html(1, 0);

        assertTrue(reportHtml.contains(".download-test-btn"), "report CSS must define .download-test-btn");
        assertTrue(reportHtml.contains(".table-card"), "report CSS must define .table-card");
        assertTrue(reportHtml.contains(".table-wrap"), "report CSS must define .table-wrap");
        assertTrue(reportHtml.contains(".detail-panel"), "report CSS must define .detail-panel");
    }

    @Test
    public void downloadTest_matrixRun_preservesBrowserDataAttribute() throws Exception {
        String json = """
        {
            "totalTests": 2,
            "passedTests": 1,
            "failedTests": 1,
            "skippedTests": 0,
            "passRate": 50.0,
            "tests": [
                {
                    "testId": "com.example.MatrixTest.loginChrome",
                    "status": "PASSED",
                    "browser": "chrome",
                    "testLogicMs": 100,
                    "totalMs": 200,
                    "performanceMetrics": {"pageLoadMs": 50}
                },
                {
                    "testId": "com.example.MatrixTest.loginFirefox",
                    "status": "FAILED",
                    "browser": "firefox",
                    "testLogicMs": 150,
                    "totalMs": 250,
                    "errorMessage": "Element not found"
                }
            ]
        }
        """;
        String reportHtml = HtmlReportGenerator.buildHtml(new ObjectMapper().readTree(json));

        assertTrue(reportHtml.contains("data-browser=\"Chrome\""), "Row should carry capitalized data-browser attribute for Chrome");
        assertTrue(reportHtml.contains("data-browser=\"Firefox\""), "Row should carry capitalized data-browser attribute for Firefox");
        assertTrue(reportHtml.contains("data-download-id=\"com.example.MatrixTest.loginChrome\""));
        assertTrue(reportHtml.contains("data-download-id=\"com.example.MatrixTest.loginFirefox\""));
    }

    @Test
    public void downloadTest_standaloneExport_isFullySelfContainedAndHasNoExternalFetches() throws Exception {
        String reportHtml = html(1, 0);

        // Verify report.css has no external network imports or URLs
        int styleStart = reportHtml.indexOf("<style>");
        int styleEnd = reportHtml.indexOf("</style>");
        String css = reportHtml.substring(styleStart, styleEnd);
        assertFalse(css.contains("http://"), "CSS must not contain external HTTP references");
        assertFalse(css.contains("https://"), "CSS must not contain external HTTPS references");
        assertFalse(css.contains("@import"), "CSS must not contain @import rules");

        // Verify standalone generator template in report.js does not fetch external resources
        int scriptStart = reportHtml.lastIndexOf("<script>");
        int scriptEnd = reportHtml.lastIndexOf("</script>");
        String js = reportHtml.substring(scriptStart, scriptEnd);
        assertFalse(js.contains("fetch("), "Export logic must not perform network fetch requests");
        assertFalse(js.contains("XMLHttpRequest"), "Export logic must not perform XHR requests");
        assertTrue(js.contains("new Blob("), "Export must generate file in-memory using client-side Blob");
        assertTrue(js.contains("buildStandaloneTestHtml"), "Export must include standalone HTML builder");
    }
}
