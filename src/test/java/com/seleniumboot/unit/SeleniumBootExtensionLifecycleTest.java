package com.seleniumboot.unit;

import com.seleniumboot.config.SeleniumBootConfig;
import com.seleniumboot.driver.DriverManager;
import com.seleniumboot.internal.SeleniumBootContext;
import com.seleniumboot.junit5.SeleniumBootExtension;
import com.seleniumboot.listeners.Retryable;
import com.seleniumboot.metrics.ExecutionMetrics;
import com.seleniumboot.metrics.TestTiming;
import com.seleniumboot.reporting.ScreenshotManager;
import com.seleniumboot.test.NoBrowser;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ReflectiveInvocationContext;
import org.mockito.MockedStatic;
import org.opentest4j.TestAbortedException;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.lang.reflect.Method;
import java.util.Optional;

import static org.mockito.Mockito.*;
import static org.testng.Assert.*;

public class SeleniumBootExtensionLifecycleTest {
    static class BrowserFixture {
        public void browserTest() {}

        @Retryable(maxAttempts = 1)
        public void retryableTest() {}

        @NoBrowser
        public void apiTest() {}
    }

    private MockedStatic<SeleniumBootContext> framework;

    @BeforeMethod
    public void configureFramework() {
        framework = mockStatic(SeleniumBootContext.class, CALLS_REAL_METHODS);
        framework.when(SeleniumBootContext::getConfig).thenReturn(new SeleniumBootConfig());
    }

    @AfterMethod(alwaysRun = true)
    public void cleanup() {
        ExecutionMetrics.reset();
        SeleniumBootContext.clearCurrentTestId();
        framework.close();
    }

    @DataProvider
    public Object[][] outcomes() {
        return new Object[][]{
                {null, "PASSED"},
                {new AssertionError("broken assertion"), "FAILED"},
                {new TestAbortedException("unmet assumption"), "SKIPPED"}
        };
    }

    @Test(dataProvider = "outcomes")
    public void recordsOutcomeAndReleasesPerTestDriver(Throwable cause, String expected) throws Exception {
        ExtensionContext context = contextFor("browserTest", cause);

        SeleniumBootExtension extension = new SeleniumBootExtension();
        String id = BrowserFixture.class.getName() + "#browserTest";
        try (MockedStatic<DriverManager> drivers = mockStatic(DriverManager.class);
             MockedStatic<ScreenshotManager> screenshots = mockStatic(ScreenshotManager.class)) {
            screenshots.when(() -> ScreenshotManager.capture("browserTest")).thenReturn("failure.png");
            drivers.when(DriverManager::shouldQuitAfterTest).thenReturn(true);
            extension.beforeEach(context);
            drivers.verify(DriverManager::createDriver);
            assertEquals(SeleniumBootContext.getCurrentTestId(), id);

            extension.afterEach(context);
            drivers.verify(DriverManager::quitDriver);
            assertNull(SeleniumBootContext.getCurrentTestId());
            if ("FAILED".equals(expected)) {
                screenshots.verify(() -> ScreenshotManager.capture("browserTest"));
            } else {
                screenshots.verifyNoInteractions();
            }
        }

        TestTiming timing = ExecutionMetrics.getTiming(id);
        assertEquals(timing.getStatus(), expected);
        assertEquals(timing.getDescription(), "Browser test");
        if ("FAILED".equals(expected)) {
            assertEquals(timing.getErrorMessage(), cause.getMessage());
            assertEquals(timing.getScreenshotPath(), "failure.png");
        } else {
            assertNull(timing.getErrorMessage());
            assertNull(timing.getScreenshotPath());
        }
    }

    @Test
    public void retryableTestPropagatesItsAbortWithoutRecreatingADriver() throws Exception {
        ExtensionContext context = contextFor("retryableTest", null);
        @SuppressWarnings("unchecked")
        ReflectiveInvocationContext<Method> invocation = mock(ReflectiveInvocationContext.class);
        when(invocation.getExecutable()).thenReturn(BrowserFixture.class.getMethod("retryableTest"));
        when(context.getRequiredTestInstance()).thenReturn(new BrowserFixture());
        TestAbortedException abort = new TestAbortedException("missing prerequisite");
        SeleniumBootExtension extension = new SeleniumBootExtension();
        try (MockedStatic<DriverManager> drivers = mockStatic(DriverManager.class)) {
            TestAbortedException thrown = expectThrows(TestAbortedException.class,
                    () -> extension.interceptTestMethod(() -> { throw abort; }, invocation, context));
            assertSame(thrown, abort);
            drivers.verifyNoInteractions();
        }
    }

    @Test
    public void noBrowserTestRecordsOutcomeWithoutDriver() throws Exception {
        ExtensionContext context = contextFor("apiTest", null);
        SeleniumBootExtension extension = new SeleniumBootExtension();
        try (MockedStatic<DriverManager> drivers = mockStatic(DriverManager.class)) {
            extension.beforeEach(context);
            extension.afterEach(context);
            drivers.verify(DriverManager::createDriver, never());
            drivers.verify(DriverManager::quitDriver, never());
        }
        assertEquals(ExecutionMetrics.getTiming(BrowserFixture.class.getName() + "#apiTest").getStatus(), "PASSED");
    }

    @Test
    public void suiteDriverIsReleasedAtSuiteEnd() throws Exception {
        ExtensionContext context = contextFor("browserTest", null);
        SeleniumBootExtension extension = new SeleniumBootExtension();
        try (MockedStatic<DriverManager> drivers = mockStatic(DriverManager.class)) {
            drivers.when(DriverManager::shouldQuitAfterTest).thenReturn(false);
            extension.beforeEach(context);
            extension.afterEach(context);
            drivers.verify(DriverManager::quitDriver, never());
            extension.afterAll(context);
            drivers.verify(DriverManager::quitAllSuiteDrivers);
        }
    }

    private ExtensionContext contextFor(String name, Throwable cause) throws Exception {
        Method method = BrowserFixture.class.getMethod(name);
        ExtensionContext context = mock(ExtensionContext.class);
        doReturn(BrowserFixture.class).when(context).getRequiredTestClass();
        when(context.getRequiredTestMethod()).thenReturn(method);
        when(context.getDisplayName()).thenReturn("Browser test");
        when(context.getExecutionException()).thenReturn(Optional.ofNullable(cause));
        return context;
    }
}
