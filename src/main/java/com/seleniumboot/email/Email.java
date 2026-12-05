package com.seleniumboot.email;

import com.seleniumboot.api.SeleniumBootApi;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Represents a received email. Returned by {@link MailboxClient#waitForEmail}.
 */
@SeleniumBootApi(since = "2.0.0")
public final class Email {

    private static final Pattern ANCHOR_START = Pattern.compile("<a\\b[^<>]*", Pattern.CASE_INSENSITIVE);
    private static final Pattern HREF_START = Pattern.compile("\\shref=[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern QUOTE = Pattern.compile("[\"']");
    private static final Pattern ANGLE = Pattern.compile("[<>]");
    private static final Pattern ANCHOR_END = Pattern.compile("</a>", Pattern.CASE_INSENSITIVE);

    private final String subject;
    private final String body;
    private final String htmlBody;
    private final String from;
    private final String to;

    public Email(String subject, String body, String htmlBody, String from, String to) {
        this.subject  = subject  != null ? subject  : "";
        this.body     = body     != null ? body     : "";
        this.htmlBody = htmlBody != null ? htmlBody : "";
        this.from     = from     != null ? from     : "";
        this.to       = to       != null ? to       : "";
    }

    private static String stripTags(String text) {
        StringBuilder visible = new StringBuilder();
        int from = 0;
        int start;
        while ((start = text.indexOf('<', from)) >= 0) {
            int end = text.indexOf('>', start + 1);
            if (end < 0) {
                break;
            }
            if (end == start + 1) {
                visible.append(text, from, end + 1);
            } else {
                visible.append(text, from, start);
            }
            from = end + 1;
        }
        return visible.append(text, from, text.length()).toString();
    }

    public String subject()  { return subject; }
    public String body()     { return body; }
    public String htmlBody() { return htmlBody; }
    public String from()     { return from; }
    public String to()       { return to; }

    // ── Assertions ────────────────────────────────────────────────────────

    public void assertSubject(String expected) {
        if (!subject.equals(expected)) {
            throw new AssertionError(
                "[Email] Expected subject [" + expected + "] but was [" + subject + "]");
        }
    }

    public void assertBodyContains(String text) {
        if (!body.contains(text) && !htmlBody.contains(text)) {
            throw new AssertionError(
                "[Email] Expected body to contain [" + text + "] but it did not.\n" +
                "Plain body: " + body);
        }
    }

    // ── Link extraction ───────────────────────────────────────────────────

    /**
     * Finds and returns the href of the first anchor tag whose visible text equals
     * {@code linkText} (case-insensitive, leading/trailing whitespace ignored).
     *
     * <pre>
     * String verifyUrl = email.extractLink("Verify Email");
     * open(verifyUrl);
     * </pre>
     *
     * @throws AssertionError if no matching anchor is found
     */
    public String extractLink(String linkText) {
        String source = !htmlBody.isEmpty() ? htmlBody : body;
        if (source.isEmpty()) {
            throw new AssertionError("[Email] Email has no body content to extract a link from");
        }
        // Find the last closing tag once to avoid rescanning the tail for each unclosed anchor.
        Matcher closingTag = ANCHOR_END.matcher(source);
        int lastClosingTag = -1;
        while (closingTag.find()) {
            lastClosingTag = closingTag.start();
        }

        Matcher opening = ANCHOR_START.matcher(source);
        Matcher href = HREF_START.matcher(source);
        Matcher quote = QUOTE.matcher(source);
        Matcher angle = ANGLE.matcher(source);
        int quoteIndex = -1;
        int angleIndex = -1;
        int searchFrom = 0;
        while (searchFrom < lastClosingTag && opening.find(searchFrom)
                && opening.start() < lastClosingTag) {
            searchFrom = opening.end();
            href.region(opening.start() + 2, opening.end());
            while (href.find()) {
                int valueStart = href.end();
                // These cursors advance across candidates, even when an href spans an angle bracket.
                if (quoteIndex < valueStart) {
                    quoteIndex = quote.find(valueStart) ? quote.start() : source.length();
                }
                if (quoteIndex == valueStart || quoteIndex >= lastClosingTag) {
                    continue;
                }
                if (angleIndex <= quoteIndex) {
                    angleIndex = angle.find(quoteIndex + 1) ? angle.start() : source.length();
                }
                if (angleIndex >= lastClosingTag || source.charAt(angleIndex) != '>') {
                    continue;
                }

                closingTag.find(angleIndex + 1);
                String anchorText = stripTags(source.substring(angleIndex + 1, closingTag.start()));
                if (anchorText.trim().equalsIgnoreCase(linkText.trim())) {
                    return source.substring(valueStart, quoteIndex);
                }
                searchFrom = closingTag.end();
                break;
            }
        }
        throw new AssertionError(
            "[Email] No link with text '" + linkText + "' found in email body");
    }

    @Override
    public String toString() {
        return "Email{subject='" + subject + "', from='" + from + "', to='" + to + "'}";
    }
}
