package com.seleniumboot.reporting;

import com.fasterxml.jackson.databind.JsonNode;
import com.seleniumboot.config.BaseUrl;
import com.seleniumboot.config.SeleniumBootConfig;
import com.seleniumboot.internal.SeleniumBootContext;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

import static com.seleniumboot.reporting.ReportHtmlSupport.escapeHtml;

/** Renders the one-line run summary and collapsed run-configuration metadata card. */
final class ReportMetadataBuilder {

    private ReportMetadataBuilder() {}

    /** @return {run summary line, collapsed run-configuration block} */
    static String[] buildMetadataSection(JsonNode root) {
        String profile = System.getProperty("selenium.boot.profile", "default");

        SeleniumBootConfig config = SeleniumBootContext.getConfig();

        SeleniumBootConfig.Browser browserCfg = config.getBrowser();
        SeleniumBootConfig.Execution executionCfg = config.getExecution();
        SeleniumBootConfig.Retry retryCfg = config.getRetry();
        SeleniumBootConfig.Timeouts timeoutsCfg = config.getTimeouts();

        String browser = browserCfg != null ? browserCfg.getName() : "unknown";
        boolean headless = browserCfg != null && browserCfg.isHeadless();
        String executionMode = executionCfg != null ? executionCfg.getMode() : "unknown";
        String baseUrl = executionCfg != null ? BaseUrl.get() : null;
        String gridUrl = executionCfg != null ? executionCfg.getGridUrl() : null;
        String parallel = executionCfg != null ? executionCfg.getParallel() : "none";
        int threadCount = executionCfg != null ? executionCfg.getThreadCount() : 1;
        int maxSessions = executionCfg != null ? executionCfg.getMaxActiveSessions() : 5;
        boolean retryEnabled = retryCfg != null && retryCfg.isEnabled();
        int maxAttempts = retryCfg != null ? retryCfg.getMaxAttempts() : 1;
        int explicitTimeout = timeoutsCfg != null ? timeoutsCfg.getExplicit() : 10;
        int pageLoadTimeout = timeoutsCfg != null ? timeoutsCfg.getPageLoad() : 30;

        String timestamp = LocalDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));

        // Ordered so the one-line summary reads naturally; empty values are dropped.
        Map<String, String> meta = new LinkedHashMap<>();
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
}
