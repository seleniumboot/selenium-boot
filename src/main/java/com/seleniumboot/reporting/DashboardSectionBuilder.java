package com.seleniumboot.reporting;

import com.fasterxml.jackson.databind.JsonNode;
import com.seleniumboot.flakiness.FlakinessAnalyzer;
import com.seleniumboot.flakiness.FlakinessScore;
import com.seleniumboot.flakiness.TestStatus;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import static com.seleniumboot.reporting.ReportHtmlSupport.escapeHtml;
import static com.seleniumboot.reporting.ReportHtmlSupport.shortTestName;

/** Renders dashboard summary widgets: retry summary, slowest tests, flakiness, test status, and tag results. */
final class DashboardSectionBuilder {

    private DashboardSectionBuilder() {}

    static String testStatusOf(JsonNode test) {
        return test.has("testStatus") ? test.get("testStatus").asText() : "";
    }

    private static String testStatusLabel(String status) {
        try {
            return TestStatus.valueOf(status).label();
        } catch (IllegalArgumentException e) {
            return status;
        }
    }

    static String buildTestStatusBadge(JsonNode test) {
        String status = testStatusOf(test);
        if (status.isEmpty()) return "";
        return "<div class=\"failure-why\"><span class=\"failure-badge\">"
                + escapeHtml(testStatusLabel(status)) + "</span></div>";
    }

    /** Tests flagged by retries or history, next to the Flakiness Radar. Empty when none are. */
    static String buildTestStatusSection(JsonNode tests) {
        if (tests == null) return "";
        List<JsonNode> flagged = new ArrayList<>();
        for (JsonNode t : tests) {
            if (!testStatusOf(t).isEmpty()) flagged.add(t);
        }
        if (flagged.isEmpty()) return "";
        String[] order = {"NEWLY_FAILING", "CONSISTENTLY_FAILING", "INTERMITTENT", "PASSED_ON_RETRY"};
        flagged.sort(Comparator.comparingInt(t -> Arrays.asList(order).indexOf(testStatusOf(t))));

        StringBuilder sb = new StringBuilder();
        sb.append("<div class=\"card section-mb\">\n");
        sb.append("  <div class=\"card-header\">&#x26A0; Test status (this run vs history)</div>\n");
        sb.append("  <div class=\"card-body flakiness-section\">\n");
        for (JsonNode t : flagged) {
            String status = testStatusOf(t);
            String cls = "NEWLY_FAILING".equals(status) || "CONSISTENTLY_FAILING".equals(status)
                    ? "risk-high" : "risk-watch";
            String id = t.has("testId") ? t.get("testId").asText() : "";
            String shortName = shortTestName(id);
            sb.append("    <div class=\"flakiness-item\">\n");
            sb.append("      <span class=\"").append(cls).append("\">")
              .append(escapeHtml(testStatusLabel(status))).append("</span>\n");
            sb.append("      <span class=\"flakiness-name\" title=\"").append(escapeHtml(id)).append("\">")
              .append(escapeHtml(shortName)).append("</span>\n");
            sb.append("    </div>\n");
        }
        sb.append("  </div>\n</div>\n");
        return sb.toString();
    }

    static String buildRetrySection(int flakyTests, int recoveredTests) {
        if (flakyTests == 0) return "";
        int stillFailing = flakyTests - recoveredTests;
        return "<div class=\"card section-mb\">"
                + "<div class=\"card-header\">Retry Summary</div>"
                + "<div class=\"card-body\">"
                + "<div class=\"summary-row retry-summary-row\">"
                + "<div class=\"card stat-card\"><div class=\"stat-value stat-value-warn\">" + flakyTests + "</div><div class=\"stat-label\">Retried</div></div>"
                + "<div class=\"card stat-card\"><div class=\"stat-value stat-value-good\">" + recoveredTests + "</div><div class=\"stat-label\">Recovered</div></div>"
                + "<div class=\"card stat-card\"><div class=\"stat-value stat-value-bad\">"  + stillFailing + "</div><div class=\"stat-label\">Still Failing</div></div>"
                + "</div></div></div>";
    }

    static String buildSlowestTests(JsonNode tests) {
        List<JsonNode> list = new ArrayList<>();
        tests.forEach(list::add);
        list.sort((a, b) -> Long.compare(
                b.has("totalMs") ? b.get("totalMs").asLong() : 0L,
                a.has("totalMs") ? a.get("totalMs").asLong() : 0L));
        int count = Math.min(5, list.size());
        long max = count > 0 && list.get(0).has("totalMs") ? list.get(0).get("totalMs").asLong() : 1L;
        if (max == 0) max = 1L;

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < count; i++) {
            JsonNode t = list.get(i);
            String rawId = t.has("testId") ? t.get("testId").asText() : "unknown";
            String name  = escapeHtml(shortTestName(rawId));
            long   ms    = t.has("totalMs") ? t.get("totalMs").asLong() : 0L;
            int    pct   = (int) (ms * 100 / max);
            sb.append("<div class=\"slow-item\">")
              .append("<span class=\"slow-name\">").append(name).append("</span>")
              .append("<div class=\"slow-bar-wrap\"><div class=\"slow-bar\" style=\"width:").append(pct).append("%\"></div></div>")
              .append("<span class=\"slow-ms\">").append(ms).append(" ms</span>")
              .append("</div>");
        }
        return sb.toString();
    }

    static String buildFlakinessSection() {
        List<FlakinessScore> scores = FlakinessAnalyzer.getLastResult();
        List<FlakinessScore> risky = scores.stream()
                .filter(s -> s.getRisk() != FlakinessScore.Risk.STABLE)
                .collect(Collectors.toList());
        if (risky.isEmpty()) return "";

        StringBuilder sb = new StringBuilder();
        sb.append("<div class=\"card section-mb\">\n");
        sb.append("  <div class=\"card-header\">&#x26A0; Flakiness Radar</div>\n");
        sb.append("  <div class=\"card-body flakiness-section\">\n");
        for (FlakinessScore s : risky) {
            String riskClass = s.getRisk() == FlakinessScore.Risk.HIGH
                    ? "risk-high" : "risk-watch";
            String riskLabel = s.getRisk().name();
            String shortName = shortTestName(s.getTestId());
            sb.append("    <div class=\"flakiness-item\">\n");
            sb.append("      <span class=\"").append(riskClass).append("\">").append(riskLabel).append("</span>\n");
            sb.append("      <span class=\"flakiness-name\" title=\"").append(escapeHtml(s.getTestId())).append("\">")
              .append(escapeHtml(shortName)).append("</span>\n");
            sb.append("      <span class=\"flakiness-rate\">")
              .append(String.format("%.1f", s.getFailureRate())).append("% fail")
              .append(" (").append(s.getRunsAnalysed()).append(" runs)")
              .append("</span>\n");
            sb.append("    </div>\n");
        }
        sb.append("  </div>\n</div>\n");
        return sb.toString();
    }

    private static class TagStat {
        int total = 0;
        int passed = 0;
        int failed = 0;
        int skipped = 0;
    }

    static String buildTagResultsSection(JsonNode tests) {
        if (tests == null) return "";
        Map<String, TagStat> statsMap = new LinkedHashMap<>();
        for (JsonNode test : tests) {
            if (!test.has("tags") || !test.get("tags").isArray()) continue;
            String status = test.has("status") ? test.get("status").asText() : "UNKNOWN";
            for (JsonNode tagNode : test.get("tags")) {
                String tag = tagNode.asText().trim();
                if (tag.isEmpty()) continue;
                TagStat stat = statsMap.computeIfAbsent(tag, k -> new TagStat());
                stat.total++;
                if ("PASSED".equalsIgnoreCase(status)) stat.passed++;
                else if ("FAILED".equalsIgnoreCase(status)) stat.failed++;
                else if ("SKIPPED".equalsIgnoreCase(status)) stat.skipped++;
            }
        }
        if (statsMap.isEmpty()) return "";

        List<String> sortedTags = new ArrayList<>(statsMap.keySet());
        sortedTags.sort(String.CASE_INSENSITIVE_ORDER);

        StringBuilder sb = new StringBuilder();
        sb.append("<div class=\"card section-mb\" id=\"tagResultsCard\">\n")
          .append("  <div class=\"card-header\" style=\"display:flex;justify-content:space-between;align-items:center;\">\n")
          .append("    <span>Results by Tag</span>\n")
          .append("    <span class=\"group-count\">").append(sortedTags.size())
          .append(" tag").append(sortedTags.size() != 1 ? "s" : "").append("</span>\n")
          .append("  </div>\n")
          .append("  <div class=\"card-body\" style=\"padding:16px 24px;\">\n")
          .append("    <div class=\"table-wrap\">\n")
          .append("      <table class=\"tag-summary-table\">\n")
          .append("        <thead>\n")
          .append("          <tr>\n")
          .append("            <th>Tag</th>\n")
          .append("            <th>Total</th>\n")
          .append("            <th>Passed</th>\n")
          .append("            <th>Failed</th>\n")
          .append("            <th>Skipped</th>\n")
          .append("            <th>Pass Rate</th>\n")
          .append("          </tr>\n")
          .append("        </thead>\n")
          .append("        <tbody>\n");

        for (String tag : sortedTags) {
            TagStat stat = statsMap.get(tag);
            double rate = stat.total == 0 ? 0.0 : Math.round((stat.passed * 1000.0) / stat.total) / 10.0;
            String rateClass = rate >= 80.0 ? "rate-good" : rate >= 60.0 ? "rate-warn" : "rate-bad";
            String escapedTag = escapeHtml(tag);

            String passedBadge = stat.passed > 0
                    ? "<span class=\"status-badge status-passed\">" + stat.passed + " passed</span>"
                    : "<span style=\"color:var(--text-secondary);\">0</span>";
            String failedBadge = stat.failed > 0
                    ? "<span class=\"status-badge status-failed\">" + stat.failed + " failed</span>"
                    : "<span style=\"color:var(--text-secondary);\">0</span>";
            String skippedBadge = stat.skipped > 0
                    ? "<span class=\"status-badge status-skipped\">" + stat.skipped + " skipped</span>"
                    : "<span style=\"color:var(--text-secondary);\">0</span>";

            sb.append("          <tr>\n")
              .append("            <td>\n")
              .append("              <span class=\"tag-chip\" data-tag=\"")
              .append(escapedTag)
              .append("\" onclick=\"filterByTag(this.dataset.tag, event)\" title=\"Filter by tag: ")
              .append(escapedTag)
              .append("\">")
              .append(escapedTag)
              .append("</span>\n")
              .append("            </td>\n")
              .append("            <td><strong>").append(stat.total).append("</strong></td>\n")
              .append("            <td>").append(passedBadge).append("</td>\n")
              .append("            <td>").append(failedBadge).append("</td>\n")
              .append("            <td>").append(skippedBadge).append("</td>\n")
              .append("            <td><span class=\"tag-rate ").append(rateClass).append("\">")
              .append(String.format(Locale.US, "%.1f%%", rate))
              .append("</span></td>\n")
              .append("          </tr>\n");
        }

        sb.append("        </tbody>\n")
          .append("      </table>\n")
          .append("    </div>\n")
          .append("  </div>\n")
          .append("</div>\n");

        return sb.toString();
    }
}
