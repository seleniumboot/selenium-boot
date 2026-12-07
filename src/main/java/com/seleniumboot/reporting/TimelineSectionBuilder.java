package com.seleniumboot.reporting;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.seleniumboot.reporting.ReportHtmlSupport.escapeHtml;
import static com.seleniumboot.reporting.ReportHtmlSupport.shortTestName;

/** Renders the Gantt-style parallel execution timeline card. */
final class TimelineSectionBuilder {

    /** Minimum bar width in percent, so very short tests stay visible. */
    private static final double MIN_TIMELINE_BAR_PCT = 0.4;

    private TimelineSectionBuilder() {}

    private static final class TimelineEntry {
        String testId;
        String shortName;
        String thread;
        String status;
        long start;
        long end;
        long duration;
    }

    /**
     * Gantt-style timeline: one lane per thread, one bar per test positioned by
     * {@code startedAtMs} offset from the earliest start. {@code end = startedAtMs + totalMs}.
     * Tests without {@code startedAtMs} are left out; the card is hidden when none have it (e.g. old history files).
     * Handles single-thread runs and degrades cleanly.
     */
    static String buildTimelineSection(JsonNode tests) {
        if (tests == null || !tests.isArray() || tests.size() == 0) return "";

        List<TimelineEntry> entries = new ArrayList<>();
        for (JsonNode test : tests) {
            // Tests that never started (e.g. skipped by dependency) have no start time; leave them out
            long startedAt = test.hasNonNull("startedAtMs") ? test.get("startedAtMs").asLong() : 0L;
            if (startedAt <= 0) continue;
            long totalMs = test.has("totalMs") ? test.get("totalMs").asLong() : 0L;
            if (totalMs <= 0) continue;

            TimelineEntry e = new TimelineEntry();
            String rawId = test.has("testId") ? test.get("testId").asText() : "unknown";
            e.testId    = rawId;
            e.shortName = shortTestName(rawId);
            String thread = test.hasNonNull("thread") ? test.get("thread").asText("") : "";
            e.thread = thread.isBlank() ? "unknown" : thread;
            e.status = test.has("status") ? test.get("status").asText() : "UNKNOWN";
            e.duration = totalMs;
            e.start = startedAt;
            e.end = startedAt + totalMs;
            entries.add(e);
        }

        if (entries.isEmpty()) return "";

        // Group by thread name; one lane per thread
        Map<String, List<TimelineEntry>> lanes = new LinkedHashMap<>();
        for (TimelineEntry e : entries) {
            lanes.computeIfAbsent(e.thread, k -> new ArrayList<>()).add(e);
        }
        for (List<TimelineEntry> lane : lanes.values()) {
            lane.sort(Comparator.comparingLong(e -> e.start));
        }

        long t0 = Long.MAX_VALUE;
        long t1 = Long.MIN_VALUE;
        for (TimelineEntry e : entries) {
            t0 = Math.min(t0, e.start);
            t1 = Math.max(t1, e.end);
        }
        long span = Math.max(1L, t1 - t0);

        StringBuilder sb = new StringBuilder();
        sb.append("<div class=\"card section-mb timeline-card\">\n");
        sb.append("  <div class=\"card-header timeline-header\"><span>Timeline</span>")
          .append("<span class=\"timeline-legend\">")
          .append("<span class=\"tl-key tl-key-passed\">Passed</span>")
          .append("<span class=\"tl-key tl-key-failed\">Failed</span>")
          .append("<span class=\"tl-key tl-key-skipped\">Skipped</span>")
          .append("</span></div>\n");
        sb.append("  <div class=\"card-body timeline-body\">\n");
        sb.append("    <div class=\"gantt-wrap\"><div class=\"gantt\">\n");

        // Time axis (0..100% of the run span)
        sb.append("      <div class=\"gantt-row gantt-axis-row\">")
          .append("<div class=\"gantt-lane-name\"></div>")
          .append("<div class=\"gantt-track gantt-axis-track\">");
        for (int i = 0; i <= 4; i++) {
            long offset = Math.round(span * i / 4.0);
            sb.append("<span class=\"gantt-tick\" style=\"left:").append(timelinePct(i * 25.0)).append("%\">")
              .append(escapeHtml(formatTimelineTick(offset)))
              .append("</span>");
        }
        sb.append("</div></div>\n");

        // One lane per thread
        for (Map.Entry<String, List<TimelineEntry>> lane : lanes.entrySet()) {
            sb.append("      <div class=\"gantt-row gantt-lane\">")
              .append("<div class=\"gantt-lane-name\" title=\"").append(escapeHtml(lane.getKey())).append("\">")
              .append(escapeHtml(timelineLaneLabel(lane.getKey()))).append("</div>")
              .append("<div class=\"gantt-track\">");

            for (TimelineEntry e : lane.getValue()) {
                double leftPct  = (e.start - t0) * 100.0 / span;
                double widthPct = e.duration * 100.0 / span;
                if (widthPct < MIN_TIMELINE_BAR_PCT) widthPct = MIN_TIMELINE_BAR_PCT;
                if (leftPct < 0) leftPct = 0;
                if (leftPct + widthPct > 100) leftPct = Math.max(0, 100 - widthPct);

                String title = escapeHtml(e.testId)
                        + "&#10;Thread: " + escapeHtml(e.thread)
                        + "&#10;Status: " + escapeHtml(e.status)
                        + "&#10;Duration: " + formatTimelineDuration(e.duration)
                        + "&#10;Started: +" + formatTimelineDuration(Math.max(0, e.start - t0));

                sb.append("<div class=\"gantt-bar gantt-bar-").append(timelineStatusSlug(e.status))
                  .append("\" style=\"left:").append(timelinePct(leftPct))
                  .append("%;width:").append(timelinePct(widthPct))
                  .append("%\" title=\"").append(title).append("\">")
                  .append("<span class=\"gantt-bar-label\">").append(escapeHtml(e.shortName)).append("</span>")
                  .append("</div>");
            }
            sb.append("</div></div>\n");
        }

        sb.append("    </div></div>\n");
        sb.append("  </div>\n</div>\n");
        return sb.toString();
    }

    /** Drops TestNG's shared "TestNG-test-" thread prefix so the distinguishing part of the name fits the lane. */
    static String timelineLaneLabel(String thread) {
        return thread.startsWith("TestNG-test-") && thread.length() > "TestNG-test-".length()
                ? thread.substring("TestNG-test-".length()) : thread;
    }

    private static String timelineStatusSlug(String status) {
        if (status == null) return "unknown";
        switch (status.toUpperCase(Locale.ROOT)) {
            case "PASSED":  return "passed";
            case "FAILED":  return "failed";
            case "SKIPPED": return "skipped";
            default:        return "unknown";
        }
    }

    private static String timelinePct(double value) {
        return String.format(Locale.ROOT, "%.3f", Math.max(0, value));
    }

    private static String formatTimelineTick(long ms) {
        if (ms <= 0) return "0s";
        if (ms < 1000) return ms + "ms";
        if (ms < 60_000) return String.format(Locale.ROOT, "%.1fs", ms / 1000.0);
        long totalSeconds = ms / 1000;
        return (totalSeconds / 60) + "m "
                + String.format(Locale.ROOT, "%02d", totalSeconds % 60) + "s";
    }

    private static String formatTimelineDuration(long ms) {
        if (ms < 1000) return ms + " ms";
        if (ms < 60_000) return String.format(Locale.ROOT, "%.1f s", ms / 1000.0);
        long totalSeconds = ms / 1000;
        return (totalSeconds / 60) + "m "
                + String.format(Locale.ROOT, "%02d", totalSeconds % 60) + "s";
    }
}
