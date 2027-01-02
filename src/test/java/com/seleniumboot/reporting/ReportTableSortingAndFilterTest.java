package com.seleniumboot.reporting;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.testng.annotations.Test;

import static org.testng.Assert.*;

/** Tests for persisted status/tag filters and sortable columns in the test cases table. */
public class ReportTableSortingAndFilterTest extends ReportTestContextSupport {

    @Test
    public void buildHtml_statusFilterPersistence_persistsAndRestoresFilter() throws Exception {
        String reportHtml = html(1, 0);

        // 1. Canonical storage key
        assertTrue(reportHtml.contains("sb-status-filter"),
                "Report must use the canonical 'sb-status-filter' storage key");

        // 2. setFilter persistence and removal on 'ALL'
        assertTrue(reportHtml.contains("localStorage.setItem('sb-status-filter'"),
                "setFilter must persist non-ALL status filter to localStorage");
        assertTrue(reportHtml.contains("localStorage.removeItem('sb-status-filter'"),
                "setFilter must remove stored status filter when 'ALL' is selected");

        // 3. Status filter restoration on page load
        assertTrue(reportHtml.contains("localStorage.getItem('sb-status-filter'"),
                "Report initialization must retrieve persisted status from localStorage");
        assertTrue(reportHtml.contains("['PASSED', 'FAILED', 'SKIPPED', 'FLAKY']"),
                "Status restoration must validate against allowed status values");
        assertTrue(reportHtml.contains(".filter-btn"),
                "Status restoration must update the active class on filter buttons");
        assertTrue(reportHtml.contains("activeFilter"),
                "Status restoration must set activeFilter variable");
    }

    @Test
    public void buildHtml_tagFilterPersistence_persistsAndClearsFilter() throws Exception {
        String reportHtml = html(1, 0);

        // 1. Canonical storage key
        assertTrue(reportHtml.contains("sb-tag-filter"),
                "Report must use the canonical 'sb-tag-filter' storage key");

        // 2. filterByTag persistence & clearTagFilter removal
        assertTrue(reportHtml.contains("localStorage.setItem('sb-tag-filter'"),
                "filterByTag must persist selected tag to localStorage");
        assertTrue(reportHtml.contains("localStorage.removeItem('sb-tag-filter'"),
                "clearTagFilter must remove stored tag filter from localStorage");

        // 3. Tag filter restoration on page load
        assertTrue(reportHtml.contains("localStorage.getItem('sb-tag-filter'"),
                "Report initialization must retrieve persisted tag from localStorage");
        assertTrue(reportHtml.contains("activeTagPill"),
                "Tag restoration must manage activeTagPill visibility");
        assertTrue(reportHtml.contains("activeTagName"),
                "Tag restoration must update activeTagName display");
    }

    @Test
    public void buildHtml_tagFilterRestoration_guardsAgainstMissingTags() throws Exception {
        String reportHtml = html(1, 0);

        // Verify missing tag validation inspects table rows before applying filter
        assertTrue(reportHtml.contains("#testTable tbody tr.group-member"),
                "Tag restoration must query test table member rows to locate matching tags");
        assertTrue(reportHtml.contains("data-tags"),
                "Tag restoration must inspect data-tags on table rows before activating filter");
        assertTrue(reportHtml.contains("tagFound"),
                "Tag restoration must track whether the stored tag actually exists in the report");
    }

    @Test
    public void buildHtml_filterStorageAccess_isGuardedByTryCatch() throws Exception {
        String reportHtml = html(1, 0);

        int scriptStart = reportHtml.lastIndexOf("<script>");
        int scriptEnd = reportHtml.lastIndexOf("</script>");
        assertTrue(scriptStart > 0 && scriptEnd > scriptStart, "Generated HTML must contain embedded script block");
        String js = reportHtml.substring(scriptStart, scriptEnd);

        // General error guarding
        assertTrue(js.contains("try {") || js.contains("try{"), "Storage access must use try blocks");
        assertTrue(js.contains("catch (e)") || js.contains("catch(e)") || js.contains("catch (err)"),
                "Storage access must catch storage exceptions");

        // Specific function error handling checks
        assertTrue(js.matches("(?s).*function setFilter[^{]*\\{.*?try\\s*\\{.*?localStorage\\.(setItem|removeItem)\\('sb-status-filter'.*?\\}\\s*catch.*"),
                "setFilter localStorage writes must be enclosed in try/catch");
        assertTrue(js.matches("(?s).*function filterByTag[^{]*\\{.*?try\\s*\\{.*?localStorage\\.(setItem|removeItem)\\('sb-tag-filter'.*?\\}\\s*catch.*"),
                "filterByTag localStorage writes must be enclosed in try/catch");
        assertTrue(js.matches("(?s).*function clearTagFilter[^{]*\\{.*?try\\s*\\{.*?localStorage\\.removeItem\\('sb-tag-filter'.*?\\}\\s*catch.*"),
                "clearTagFilter localStorage removal must be enclosed in try/catch");
        assertTrue(js.matches("(?s).*\\(function\\(\\)\\s*\\{.*?try\\s*\\{.*?sb-status-filter.*?sb-tag-filter.*?\\}\\s*catch.*"),
                "Filter restoration routine on load must be enclosed in try/catch");
    }

    @Test
    public void buildHtml_filterRestoration_preservesDashboardTabWithoutTabPersistence() throws Exception {
        String reportHtml = html(1, 0);

        // Default markup states
        assertTrue(reportHtml.contains("id=\"tab-dashboard\" class=\"tab-pane active\""),
                "Dashboard tab pane must be active by default");
        assertTrue(reportHtml.contains("nav-item active\" onclick=\"showTab('dashboard', this)\""),
                "Dashboard navigation item must be active by default");

        // Must not introduce any tab persistence key
        assertFalse(reportHtml.contains("sb-tab"),
                "Generated report must not introduce sb-tab persistence keys");

        // Filter restoration block must not switch tabs
        int scriptStart = reportHtml.lastIndexOf("<script>");
        String js = reportHtml.substring(scriptStart);
        int restoreBlock = js.indexOf("sb-status-filter");
        assertTrue(restoreBlock > 0, "Filter restoration script must exist");
        String restorationScript = js.substring(restoreBlock);
        assertFalse(restorationScript.contains("showTab('tests'"),
                "Filter restoration must not call showTab('tests') on load");
    }

    // ── Sortable Columns in Test Cases Table (Issue #217) ──

    @Test
    public void buildHtml_sortableHeaders_haveSortableClassClickHandlersAndSortIcons() throws Exception {
        String reportHtml = html(1, 0);

        int tableStart = reportHtml.indexOf("<table id=\"testTable\">");
        int theadEnd = reportHtml.indexOf("</thead>", tableStart);
        assertTrue(tableStart > 0 && theadEnd > tableStart, "testTable thead must be present in HTML");
        String theadHtml = reportHtml.substring(tableStart, theadEnd);

        // 1. Test column header
        assertTrue(theadHtml.contains("sortTestTable('test')"),
                "Test column header must contain sortTestTable('test') onclick handler");
        assertTrue(theadHtml.contains("data-sort-key=\"test\""),
                "Test column header must carry data-sort-key=\"test\"");

        // 2. Status column header
        assertTrue(theadHtml.contains("sortTestTable('status')"),
                "Status column header must contain sortTestTable('status') onclick handler");
        assertTrue(theadHtml.contains("data-sort-key=\"status\""),
                "Status column header must carry data-sort-key=\"status\"");

        // 3. Logic (ms) column header
        assertTrue(theadHtml.contains("sortTestTable('logic')"),
                "Logic ms column header must contain sortTestTable('logic') onclick handler");
        assertTrue(theadHtml.contains("data-sort-key=\"logic\""),
                "Logic ms column header must carry data-sort-key=\"logic\"");

        // 4. Total (ms) column header
        assertTrue(theadHtml.contains("sortTestTable('total')"),
                "Total ms column header must contain sortTestTable('total') onclick handler");
        assertTrue(theadHtml.contains("data-sort-key=\"total\""),
                "Total ms column header must carry data-sort-key=\"total\"");

        // 5. Check sortable class and sort-icon presence
        int sortableClassCount = 0;
        int idx = 0;
        while ((idx = theadHtml.indexOf("class=\"sortable\"", idx)) >= 0) {
            sortableClassCount++;
            idx += "class=\"sortable\"".length();
        }
        assertEquals(sortableClassCount, 4, "There should be exactly 4 sortable column headers");

        int sortIconCount = 0;
        idx = 0;
        while ((idx = theadHtml.indexOf("class=\"sort-icon\"", idx)) >= 0) {
            sortIconCount++;
            idx += "class=\"sort-icon\"".length();
        }
        assertEquals(sortIconCount, 4, "There should be exactly 4 sort-icon elements in the thead");
    }

    @Test
    public void buildHtml_nonSortableHeaders_doNotCarrySortControls() throws Exception {
        String reportHtml = html(1, 0);

        int tableStart = reportHtml.indexOf("<table id=\"testTable\">");
        int theadEnd = reportHtml.indexOf("</thead>", tableStart);
        assertTrue(tableStart > 0 && theadEnd > tableStart, "testTable thead must be present in HTML");
        String theadHtml = reportHtml.substring(tableStart, theadEnd);

        // Split into <th> chunks to inspect non-sortable columns individually
        String[] ths = theadHtml.split("<th");
        for (String th : ths) {
            if (th.contains(">Description<") || th.contains(">Screenshot<") || th.contains(">Detail<")) {
                assertFalse(th.contains("sortable"), "Non-sortable column must not have sortable class: " + th);
                assertFalse(th.contains("sortTestTable"), "Non-sortable column must not have sort onclick: " + th);
                assertFalse(th.contains("sort-icon"), "Non-sortable column must not have sort-icon span: " + th);
            }
        }
    }

    @Test
    public void buildHtml_testRows_carryLogicAndTotalMsDataAttributes() throws Exception {
        String json = """
        {
            "totalTests": 2,
            "passedTests": 1,
            "failedTests": 1,
            "skippedTests": 0,
            "passRate": 50.0,
            "tests": [
                {
                    "testId": "com.example.OrderTest.checkoutSuccess",
                    "testClassName": "OrderTest",
                    "status": "PASSED",
                    "testLogicMs": 1420,
                    "totalMs": 2850
                },
                {
                    "testId": "com.example.OrderTest.paymentFailure",
                    "testClassName": "OrderTest",
                    "status": "FAILED",
                    "testLogicMs": 0,
                    "totalMs": 500,
                    "errorMessage": "gateway timeout"
                }
            ]
        }
        """;
        JsonNode root = new ObjectMapper().readTree(json);
        String reportHtml = HtmlReportGenerator.buildHtml(root);

        // Passed test row assertions
        assertTrue(reportHtml.contains("data-test=\"checkoutsuccess\""), "methodName lowercased in data-test");
        assertTrue(reportHtml.contains("data-status=\"PASSED\""), "status attribute present");
        assertTrue(reportHtml.contains("data-logic-ms=\"1420\""), "data-logic-ms must match testLogicMs");
        assertTrue(reportHtml.contains("data-total-ms=\"2850\""), "data-total-ms must match totalMs");

        // Failed test row assertions
        assertTrue(reportHtml.contains("data-test=\"paymentfailure\""), "methodName lowercased in data-test");
        assertTrue(reportHtml.contains("data-status=\"FAILED\""), "status attribute present");
        assertTrue(reportHtml.contains("data-logic-ms=\"0\""), "data-logic-ms handles 0 cleanly");
        assertTrue(reportHtml.contains("data-total-ms=\"500\""), "data-total-ms must match totalMs");
    }

    @Test
    public void buildHtml_sortingScript_includesSortingLogicAndFilterIntegration() throws Exception {
        String reportHtml = html(1, 0);

        int scriptStart = reportHtml.lastIndexOf("<script>");
        int scriptEnd = reportHtml.lastIndexOf("</script>");
        assertTrue(scriptStart > 0 && scriptEnd > scriptStart, "Generated HTML must contain embedded script block");
        String js = reportHtml.substring(scriptStart, scriptEnd);

        // 1. Function and state tracking
        assertTrue(js.contains("function sortTestTable(") || js.contains("sortTestTable = function("),
                "Report script must define sortTestTable function");
        assertTrue(js.contains("currentSortCol") && js.contains("currentSortDir"),
                "Report script must track currentSortCol and currentSortDir");

        // 2. Supported sort keys
        assertTrue(js.contains("'test'") && js.contains("'status'") && js.contains("'logic'") && js.contains("'total'"),
                "Sorting logic must support 'test', 'status', 'logic', and 'total' keys");

        // 3. Numeric attributes and comparison
        assertTrue(js.contains("data-logic-ms") && js.contains("data-total-ms"),
                "Sorting logic must query data-logic-ms and data-total-ms attributes");

        // 4. Sort indicator styling update
        assertTrue(js.contains(".sort-icon") && js.contains("'asc'") && js.contains("'desc'"),
                "Sorting logic must toggle asc and desc classes on .sort-icon elements");

        // 5. Group preservation and detail row pairing
        assertTrue(js.contains("detail-row"),
                "Sorting logic must maintain pairing with contiguous detail-row elements");
        assertTrue(js.contains("group-header") || js.contains("data-group"),
                "Sorting logic must preserve class group headers");

        // 6. Filter cooperation
        assertTrue(js.contains("applySearch()"),
                "sortTestTable must call applySearch() to refresh visibility under active filters");
    }

    @Test
    public void buildHtml_matrixRun_preservesSortingDataAttributesAndBrowserColumn() throws Exception {
        String json = """
        {
            "totalTests": 2,
            "passedTests": 2,
            "failedTests": 0,
            "skippedTests": 0,
            "passRate": 100.0,
            "tests": [
                {
                    "testId": "com.example.MatrixTest.testCrossBrowser",
                    "testClassName": "MatrixTest",
                    "browser": "chrome",
                    "status": "PASSED",
                    "testLogicMs": 850,
                    "totalMs": 1200
                },
                {
                    "testId": "com.example.MatrixTest.testCrossBrowser",
                    "testClassName": "MatrixTest",
                    "browser": "firefox",
                    "status": "PASSED",
                    "testLogicMs": 950,
                    "totalMs": 1350
                }
            ]
        }
        """;
        JsonNode root = new ObjectMapper().readTree(json);
        String reportHtml = HtmlReportGenerator.buildHtml(root);

        // Verify matrix groups
        assertTrue(reportHtml.contains("MatrixTest [Chrome]"), "Matrix run must include browser in group header");
        assertTrue(reportHtml.contains("MatrixTest [Firefox]"), "Matrix run must include browser in group header");

        // Verify browser cells
        assertTrue(reportHtml.contains("<th>Browser</th>"), "Matrix run must include <th>Browser</th> in thead");
        assertTrue(reportHtml.contains("<td class=\"browser-cell\">Chrome</td>"));
        assertTrue(reportHtml.contains("<td class=\"browser-cell\">Firefox</td>"));

        // Verify sorting data attributes are present on both matrix rows
        assertTrue(reportHtml.contains("data-logic-ms=\"850\""));
        assertTrue(reportHtml.contains("data-total-ms=\"1200\""));
        assertTrue(reportHtml.contains("data-logic-ms=\"950\""));
        assertTrue(reportHtml.contains("data-total-ms=\"1350\""));

        // Verify table still contains sortable headers
        assertTrue(reportHtml.contains("onclick=\"sortTestTable('test')\""));
        assertTrue(reportHtml.contains("onclick=\"sortTestTable('logic')\""));
    }

    @Test
    public void buildHtml_sortableHeaderCss_includesSortIconsAndActiveStates() throws Exception {
        String reportHtml = html(1, 0);

        int styleStart = reportHtml.indexOf("<style>");
        int styleEnd = reportHtml.indexOf("</style>");
        assertTrue(styleStart > 0 && styleEnd > styleStart, "Report must contain embedded style block");
        String css = reportHtml.substring(styleStart, styleEnd);

        assertTrue(css.contains(".sortable"), "CSS must contain .sortable selector");
        assertTrue(css.contains(".sort-icon"), "CSS must contain .sort-icon selector");
        assertTrue(css.contains(".sort-icon.asc") || css.contains(".asc"), "CSS must support asc sort icon state");
        assertTrue(css.contains(".sort-icon.desc") || css.contains(".desc"), "CSS must support desc sort icon state");
    }
}
