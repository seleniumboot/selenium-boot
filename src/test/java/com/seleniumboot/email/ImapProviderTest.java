package com.seleniumboot.email;

import com.seleniumboot.config.SeleniumBootConfig;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.Flags;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.internet.MimeMessage;
import org.mockito.MockedStatic;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Properties;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/** Unit tests for {@link ImapProvider}. The mail session, store and folder are mocked, so no network is used. */
public class ImapProviderTest {

    private static final String PLAIN = """
            From: sender@example.com
            To: user@example.com
            Subject: Welcome
            Content-Type: text/plain; charset=utf-8

            Hello there""";

    private static final String HTML = """
            From: sender@example.com
            To: other@example.com
            Subject: Verify
            Content-Type: text/html; charset=utf-8

            <a href="https://example.com/verify">Verify Email</a>""";

    private static final String MULTIPART = """
            From: sender@example.com
            To: user@example.com
            Subject: Both
            MIME-Version: 1.0
            Content-Type: multipart/alternative; boundary="b1"

            --b1
            Content-Type: text/plain; charset=utf-8

            Plain part
            --b1
            Content-Type: text/html; charset=utf-8

            <p>HTML part</p>
            --b1--
            """;

    /** How most mail clients send a message with an attachment. */
    private static final String WITH_ATTACHMENT = """
            From: sender@example.com
            To: user@example.com
            Subject: Invoice
            MIME-Version: 1.0
            Content-Type: multipart/mixed; boundary="outer"

            --outer
            Content-Type: multipart/alternative; boundary="inner"

            --inner
            Content-Type: text/plain; charset=utf-8

            Plain part
            --inner
            Content-Type: text/html; charset=utf-8

            <a href="https://example.com/invoice">View invoice</a>
            --inner--
            --outer
            Content-Type: application/pdf; name="invoice.pdf"
            Content-Disposition: attachment; filename="invoice.pdf"
            Content-Transfer-Encoding: base64

            JVBERi0xLjQK
            --outer--
            """;

    /** An HTML-only message with a text file attached. */
    private static final String HTML_WITH_TEXT_ATTACHMENT = """
            From: sender@example.com
            To: user@example.com
            Subject: Notes
            MIME-Version: 1.0
            Content-Type: multipart/mixed; boundary="outer"

            --outer
            Content-Type: text/html; charset=utf-8

            <p>See the attached notes</p>
            --outer
            Content-Type: text/plain; charset=utf-8; name="notes.txt"
            Content-Disposition: attachment; filename="notes.txt"

            Contents of the attached file
            --outer--
            """;

    private SeleniumBootConfig.Email.Imap config;
    private Properties sessionProperties;
    private Session session;
    private Store store;
    private Folder folder;
    private MockedStatic<Session> sessions;

    @BeforeMethod
    public void mockMailbox() throws MessagingException {
        config = new SeleniumBootConfig.Email.Imap();
        config.setHost("imap.example.com");
        config.setUsername("user");
        config.setPassword("secret");

        session = mock(Session.class);
        store = mock(Store.class);
        folder = mock(Folder.class);
        when(session.getStore(anyString())).thenReturn(store);
        when(store.getFolder("INBOX")).thenReturn(folder);
        when(folder.getMessages()).thenReturn(new Message[0]);

        sessions = mockStatic(Session.class);
        sessions.when(() -> Session.getInstance(any(Properties.class))).thenAnswer(invocation -> {
            sessionProperties = invocation.getArgument(0);
            return session;
        });
    }

    @AfterMethod(alwaysRun = true)
    public void closeSessionMock() {
        sessions.close();
    }

    // ── Connecting ────────────────────────────────────────────────────────

    @Test
    public void fetchAll_withSsl_connectsOverImaps() throws MessagingException {
        new ImapProvider(config).fetchAll();

        verify(session).getStore("imaps");
        verify(store).connect("imap.example.com", 993, "user", "secret");
        assertEquals(sessionProperties.getProperty("mail.store.protocol"), "imaps");
        assertEquals(sessionProperties.getProperty("mail.imap.ssl.enable"), "true");
    }

    @Test
    public void fetchAll_withoutSsl_connectsOverImap() throws MessagingException {
        config.setSsl(false);
        config.setPort(143);

        new ImapProvider(config).fetchAll();

        verify(session).getStore("imap");
        verify(store).connect("imap.example.com", 143, "user", "secret");
        assertEquals(sessionProperties.getProperty("mail.store.protocol"), "imap");
        assertEquals(sessionProperties.getProperty("mail.imap.port"), "143");
    }

    @Test
    public void fetchAll_resolvesCredentialPlaceholders() throws MessagingException {
        String property = "imapProviderTest.password";
        config.setUsername("${imapProviderTest.notSet}");
        config.setPassword("${" + property + "}");
        System.setProperty(property, "resolved");
        try {
            new ImapProvider(config).fetchAll();
        } finally {
            System.clearProperty(property);
        }

        verify(store).connect("imap.example.com", 993, "${imapProviderTest.notSet}", "resolved");
    }

    @Test
    public void fetchAll_whenLoginFails_reportsTheCause() throws MessagingException {
        AuthenticationFailedException failure = new AuthenticationFailedException("bad credentials");
        doThrow(failure).when(store).connect(anyString(), anyInt(), anyString(), anyString());

        IllegalStateException e =
                expectThrows(IllegalStateException.class, () -> new ImapProvider(config).fetchAll());

        assertSame(e.getCause(), failure);
        assertTrue(e.getMessage().contains("bad credentials"), e.getMessage());
    }

    // ── Reading messages ──────────────────────────────────────────────────

    @Test
    public void fetchAll_readsPlainTextMessage() throws MessagingException {
        Email email = fetchOnly(PLAIN);

        assertEquals(email.subject(), "Welcome");
        assertEquals(email.from(), "sender@example.com");
        assertEquals(email.to(), "user@example.com");
        assertEquals(email.body(), "Hello there");
        assertEquals(email.htmlBody(), "");
        verify(folder).open(Folder.READ_ONLY);
        verify(folder).close(false);
        verify(store).close();
    }

    @Test
    public void fetchAll_readsHtmlMessage() throws MessagingException {
        Email email = fetchOnly(HTML);

        assertEquals(email.body(), "");
        assertEquals(email.extractLink("Verify Email"), "https://example.com/verify");
    }

    @Test
    public void fetchAll_readsBothPartsOfMultipartMessage() throws MessagingException {
        Email email = fetchOnly(MULTIPART);

        assertEquals(email.body(), "Plain part");
        assertEquals(email.htmlBody(), "<p>HTML part</p>");
    }

    @Test
    public void fetchAll_readsBodiesNestedNextToAnAttachment() throws MessagingException {
        Email email = fetchOnly(WITH_ATTACHMENT);

        assertEquals(email.body(), "Plain part");
        assertEquals(email.extractLink("View invoice"), "https://example.com/invoice");
    }

    @Test
    public void fetchAll_doesNotReadATextAttachmentAsTheBody() throws MessagingException {
        Email email = fetchOnly(HTML_WITH_TEXT_ATTACHMENT);

        assertEquals(email.body(), "");
        assertEquals(email.htmlBody(), "<p>See the attached notes</p>");
    }

    @Test
    public void fetchAll_missingHeadersBecomeEmptyStrings() throws MessagingException {
        Email email = fetchOnly("Content-Type: text/plain\n\nNo headers");

        assertEquals(email.subject(), "");
        assertEquals(email.from(), "");
        assertEquals(email.to(), "");
        assertEquals(email.body(), "No headers");
    }

    // ── Waiting through MailboxClient ─────────────────────────────────────

    @Test
    public void waitForEmail_returnsMessageForRecipient() throws MessagingException {
        Message[] inbox = {message(PLAIN), message(HTML)};
        when(folder.getMessages()).thenReturn(inbox);

        Email email = mailbox().waitForEmail(EmailCriteria.to("other@example.com").timeout(5));

        assertEquals(email.subject(), "Verify");
    }

    @Test
    public void waitForEmail_whenNothingArrives_failsAfterTimeout() throws MessagingException {
        AssertionError e = expectThrows(AssertionError.class,
                () -> mailbox().waitForEmail(EmailCriteria.to("user@example.com").timeout(1)));

        assertTrue(e.getMessage().contains("received within 1s"), e.getMessage());
        verify(folder, atLeastOnce()).getMessages();
    }

    // ── Clearing ──────────────────────────────────────────────────────────

    @Test
    public void clear_deletesAndExpungesEveryMessage() throws MessagingException {
        Message first = message(PLAIN);
        Message second = message(HTML);
        when(folder.getMessages()).thenReturn(new Message[] {first, second});

        new ImapProvider(config).clear();

        verify(folder).open(Folder.READ_WRITE);
        assertTrue(first.isSet(Flags.Flag.DELETED));
        assertTrue(second.isSet(Flags.Flag.DELETED));
        verify(folder).close(true);
        verify(store).close();
    }

    @Test
    public void clear_whenFolderCannotBeOpened_reportsTheCause() throws MessagingException {
        MessagingException failure = new MessagingException("folder is read-only");
        doThrow(failure).when(folder).open(Folder.READ_WRITE);

        IllegalStateException e =
                expectThrows(IllegalStateException.class, () -> new ImapProvider(config).clear());

        assertSame(e.getCause(), failure);
        verify(store).close();
    }

    // ── Helpers ───────────────────────────────────────────────────────────

    private Email fetchOnly(String source) throws MessagingException {
        Message[] inbox = {message(source)};
        when(folder.getMessages()).thenReturn(inbox);

        List<Email> emails = new ImapProvider(config).fetchAll();

        assertEquals(emails.size(), 1);
        return emails.get(0);
    }

    private MailboxClient mailbox() {
        SeleniumBootConfig.Email emailConfig = new SeleniumBootConfig.Email();
        emailConfig.setPollIntervalMs(50);
        return new MailboxClient(new ImapProvider(config), emailConfig);
    }

    /** Parses a raw message the way a mail client would. */
    private static Message message(String source) throws MessagingException {
        return new MimeMessage(null, new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
    }
}
