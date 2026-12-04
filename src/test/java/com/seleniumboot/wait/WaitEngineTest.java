package com.seleniumboot.wait;

import com.seleniumboot.config.SeleniumBootConfig;
import com.seleniumboot.driver.DriverManager;
import com.seleniumboot.internal.SeleniumBootContext;
import org.mockito.MockedStatic;
import org.openqa.selenium.Alert;
import org.openqa.selenium.By;
import org.openqa.selenium.NoAlertPresentException;
import org.openqa.selenium.NoSuchElementException;
import org.openqa.selenium.StaleElementReferenceException;
import org.openqa.selenium.TimeoutException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.testng.Assert.*;

/**
 * Unit tests for {@link WaitEngine}.
 * All tests use a mocked WebDriver — no real browser required.
 */
public class WaitEngineTest {

    private static final By LOCATOR = By.id("target");

    private WebDriver mockDriver;
    private SeleniumBootConfig.Timeouts timeouts;
    private MockedStatic<DriverManager> driverManagerMock;
    private MockedStatic<SeleniumBootContext> contextMock;

    @BeforeMethod
    public void setup() {
        mockDriver = mock(WebDriver.class);

        driverManagerMock = mockStatic(DriverManager.class);
        driverManagerMock.when(DriverManager::getDriver).thenReturn(mockDriver);

        timeouts = new SeleniumBootConfig.Timeouts();
        timeouts.setExplicit(0); // fail fast on timeout paths
        SeleniumBootConfig config = new SeleniumBootConfig();
        config.setTimeouts(timeouts);

        contextMock = mockStatic(SeleniumBootContext.class);
        contextMock.when(SeleniumBootContext::getConfig).thenReturn(config);
        contextMock.when(SeleniumBootContext::getCurrentTestId).thenReturn("wait-engine-unit-test");
    }

    @AfterMethod
    public void teardown() {
        driverManagerMock.close();
        contextMock.close();
    }

    // ------------------------------------------------------------------
    // Visibility
    // ------------------------------------------------------------------

    @Test
    public void waitForVisible_returnsElementWhenDisplayed() {
        WebElement element = mock(WebElement.class);
        when(element.isDisplayed()).thenReturn(true);
        when(mockDriver.findElement(LOCATOR)).thenReturn(element);

        WebElement result = WaitEngine.waitForVisible(LOCATOR);

        assertSame(result, element);
    }

    @Test
    public void waitForVisible_retriesUntilElementAppears() {
        timeouts.setExplicit(1);
        WebElement element = mock(WebElement.class);
        when(element.isDisplayed()).thenReturn(true);
        when(mockDriver.findElement(LOCATOR))
                .thenThrow(new NoSuchElementException("not yet rendered"))
                .thenReturn(element);

        WebElement result = WaitEngine.waitForVisible(LOCATOR);

        assertSame(result, element);
    }

    @Test(expectedExceptions = TimeoutException.class)
    public void waitForVisible_throwsTimeoutWhenNotDisplayed() {
        WebElement element = mock(WebElement.class);
        when(element.isDisplayed()).thenReturn(false);
        when(mockDriver.findElement(LOCATOR)).thenReturn(element);

        WaitEngine.waitForVisible(LOCATOR);
    }

    @Test
    public void waitForInvisible_returnsTrueWhenElementHidden() {
        WebElement element = mock(WebElement.class);
        when(element.isDisplayed()).thenReturn(false);
        when(mockDriver.findElement(LOCATOR)).thenReturn(element);

        assertTrue(WaitEngine.waitForInvisible(LOCATOR));
    }

    @Test
    public void waitForInvisible_returnsTrueWhenElementMissing() {
        when(mockDriver.findElement(LOCATOR)).thenThrow(new NoSuchElementException("gone"));

        assertTrue(WaitEngine.waitForInvisible(LOCATOR));
    }

    @Test(expectedExceptions = TimeoutException.class)
    public void waitForInvisible_throwsTimeoutWhenStillVisible() {
        WebElement element = mock(WebElement.class);
        when(element.isDisplayed()).thenReturn(true);
        when(mockDriver.findElement(LOCATOR)).thenReturn(element);

        WaitEngine.waitForInvisible(LOCATOR);
    }

    // ------------------------------------------------------------------
    // Interactability
    // ------------------------------------------------------------------

    @Test
    public void waitForClickable_returnsElementWhenDisplayedAndEnabled() {
        WebElement element = mock(WebElement.class);
        when(element.isDisplayed()).thenReturn(true);
        when(element.isEnabled()).thenReturn(true);
        when(mockDriver.findElement(LOCATOR)).thenReturn(element);

        WebElement result = WaitEngine.waitForClickable(LOCATOR);

        assertSame(result, element);
    }

    @Test(expectedExceptions = TimeoutException.class)
    public void waitForClickable_throwsTimeoutWhenDisabled() {
        WebElement element = mock(WebElement.class);
        when(element.isDisplayed()).thenReturn(true);
        when(element.isEnabled()).thenReturn(false);
        when(mockDriver.findElement(LOCATOR)).thenReturn(element);

        WaitEngine.waitForClickable(LOCATOR);
    }

    @Test
    public void waitForStaleness_returnsTrueWhenElementBecomesStale() {
        WebElement element = mock(WebElement.class);
        when(element.isEnabled()).thenThrow(new StaleElementReferenceException("stale"));

        assertTrue(WaitEngine.waitForStaleness(element));
    }

    @Test(expectedExceptions = TimeoutException.class)
    public void waitForStaleness_throwsTimeoutWhenElementRemainsAttached() {
        WebElement element = mock(WebElement.class);
        when(element.isEnabled()).thenReturn(true);

        WaitEngine.waitForStaleness(element);
    }

    // ------------------------------------------------------------------
    // Content
    // ------------------------------------------------------------------

    @Test
    public void waitForText_returnsElementWhenTextMatches() {
        WebElement element = mock(WebElement.class);
        when(element.getText()).thenReturn("Order Confirmed");
        when(mockDriver.findElement(LOCATOR)).thenReturn(element);

        WebElement result = WaitEngine.waitForText(LOCATOR, "Order Confirmed");

        assertSame(result, element);
    }

    @Test(expectedExceptions = TimeoutException.class)
    public void waitForText_throwsTimeoutWhenTextDoesNotMatch() {
        WebElement element = mock(WebElement.class);
        when(element.getText()).thenReturn("Loading...");
        when(mockDriver.findElement(LOCATOR)).thenReturn(element);

        WaitEngine.waitForText(LOCATOR, "Order Confirmed");
    }

    @Test
    public void waitForTextMatches_returnsElementWhenRegexMatches() {
        WebElement element = mock(WebElement.class);
        when(element.getText()).thenReturn("$49.99");
        when(mockDriver.findElement(LOCATOR)).thenReturn(element);

        WebElement result = WaitEngine.waitForTextMatches(LOCATOR, "\\$\\d+\\.\\d{2}");

        assertSame(result, element);
    }

    @Test(expectedExceptions = TimeoutException.class)
    public void waitForTextMatches_throwsTimeoutWhenRegexDoesNotMatch() {
        WebElement element = mock(WebElement.class);
        when(element.getText()).thenReturn("Free");
        when(mockDriver.findElement(LOCATOR)).thenReturn(element);

        WaitEngine.waitForTextMatches(LOCATOR, "\\$\\d+\\.\\d{2}");
    }

    @Test
    public void waitForAttribute_returnsElementWhenAttributeEqualsValue() {
        WebElement element = mock(WebElement.class);
        when(element.getAttribute("aria-expanded")).thenReturn("true");
        when(mockDriver.findElement(LOCATOR)).thenReturn(element);

        WebElement result = WaitEngine.waitForAttribute(LOCATOR, "aria-expanded", "true");

        assertSame(result, element);
    }

    @Test(expectedExceptions = TimeoutException.class)
    public void waitForAttribute_throwsTimeoutWhenAttributeDiffers() {
        WebElement element = mock(WebElement.class);
        when(element.getAttribute("aria-expanded")).thenReturn("false");
        when(mockDriver.findElement(LOCATOR)).thenReturn(element);

        WaitEngine.waitForAttribute(LOCATOR, "aria-expanded", "true");
    }

    @Test
    public void waitForAttributeContains_returnsElementWhenAttributeContainsSubstring() {
        WebElement element = mock(WebElement.class);
        when(element.getAttribute("class")).thenReturn("btn btn-primary active");
        when(mockDriver.findElement(LOCATOR)).thenReturn(element);

        WebElement result = WaitEngine.waitForAttributeContains(LOCATOR, "class", "active");

        assertSame(result, element);
    }

    @Test(expectedExceptions = TimeoutException.class)
    public void waitForAttributeContains_throwsTimeoutWhenSubstringMissing() {
        WebElement element = mock(WebElement.class);
        when(element.getAttribute("class")).thenReturn("btn btn-primary");
        when(mockDriver.findElement(LOCATOR)).thenReturn(element);

        WaitEngine.waitForAttributeContains(LOCATOR, "class", "active");
    }

    // ------------------------------------------------------------------
    // Navigation
    // ------------------------------------------------------------------

    @Test
    public void waitForTitle_returnsTrueWhenTitleMatches() {
        when(mockDriver.getTitle()).thenReturn("Dashboard");

        assertTrue(WaitEngine.waitForTitle("Dashboard"));
    }

    @Test(expectedExceptions = TimeoutException.class)
    public void waitForTitle_throwsTimeoutWhenTitleDiffers() {
        when(mockDriver.getTitle()).thenReturn("Login");

        WaitEngine.waitForTitle("Dashboard");
    }

    @Test
    public void waitForUrlContains_returnsTrueWhenUrlContainsFragment() {
        when(mockDriver.getCurrentUrl()).thenReturn("https://example.com/orders/42");

        assertTrue(WaitEngine.waitForUrlContains("/orders/"));
    }

    @Test(expectedExceptions = TimeoutException.class)
    public void waitForUrlContains_throwsTimeoutWhenFragmentMissing() {
        when(mockDriver.getCurrentUrl()).thenReturn("https://example.com/home");

        WaitEngine.waitForUrlContains("/orders/");
    }

    @Test
    public void waitForUrlMatches_returnsTrueWhenUrlMatchesRegex() {
        when(mockDriver.getCurrentUrl()).thenReturn("https://example.com/orders/12345");

        assertTrue(WaitEngine.waitForUrlMatches(".*/orders/\\d+"));
    }

    @Test(expectedExceptions = TimeoutException.class)
    public void waitForUrlMatches_throwsTimeoutWhenUrlDoesNotMatchRegex() {
        when(mockDriver.getCurrentUrl()).thenReturn("https://example.com/orders/abc");

        WaitEngine.waitForUrlMatches(".*/orders/\\d+");
    }

    // ------------------------------------------------------------------
    // Alert & Custom ExpectedCondition
    // ------------------------------------------------------------------

    @Test
    public void waitForAlert_returnsAlertWhenPresent() {
        WebDriver.TargetLocator targetLocator = mock(WebDriver.TargetLocator.class);
        Alert alert = mock(Alert.class);
        when(mockDriver.switchTo()).thenReturn(targetLocator);
        when(targetLocator.alert()).thenReturn(alert);

        Alert result = WaitEngine.waitForAlert();

        assertSame(result, alert);
    }

    @Test(expectedExceptions = TimeoutException.class)
    public void waitForAlert_throwsTimeoutWhenNoAlertPresent() {
        WebDriver.TargetLocator targetLocator = mock(WebDriver.TargetLocator.class);
        when(mockDriver.switchTo()).thenReturn(targetLocator);
        when(targetLocator.alert()).thenThrow(new NoAlertPresentException("no alert"));

        WaitEngine.waitForAlert();
    }

    @Test
    public void wait_customConditionReturnsValueWhenSatisfied() {
        String result = WaitEngine.wait(driver -> "ready");

        assertEquals(result, "ready");
    }

    @Test(expectedExceptions = TimeoutException.class)
    public void wait_customConditionThrowsTimeoutWhenNull() {
        WaitEngine.wait(driver -> null);
    }
}