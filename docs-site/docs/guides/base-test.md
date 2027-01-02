---
description: "BaseTest is the one superclass every Selenium Boot test extends, the only setup required. Driver lifecycle, waits, and reporting come for free."
id: base-test
title: BaseTest
sidebar_position: 1
---

# BaseTest

`BaseTest` is the mandatory superclass for all Selenium Boot tests. Extending it is the only setup required.

---

## Usage

```java
import com.seleniumboot.test.BaseTest;
import org.testng.annotations.Test;

public class LoginTest extends BaseTest {

    @Test
    public void loginTest() {
        open();  // navigate to baseUrl
        // test steps
    }
}
```

---

## What BaseTest does

- Registers `SuiteExecutionListener` (framework bootstrap, config loading, report generation)
- Registers `TestExecutionListener` (driver creation, screenshot on failure, metrics recording)
- Provides helper methods so tests never interact with `WebDriver` or config directly

---

## Available methods

### `open()`
Navigates the browser to the `baseUrl` configured in `selenium-boot.yml`.

```java
open();  // → browser.get(config.execution.baseUrl)
```

### `open(String path)`
Navigates to `baseUrl + path`.

```java
open("/login");    // → browser.get("https://your-app.com/login")
open("/admin");    // → browser.get("https://your-app.com/admin")
```

### Application on a random port

If the address is only known once your application is running, set it with `BaseUrl.set(url)`
(since 3.13.0). It replaces `execution.baseUrl`, and works the same on TestNG, JUnit 5 and
Cucumber. You don't need a `baseUrl` in `selenium-boot.yml`.

```java
import com.seleniumboot.config.BaseUrl;

@BeforeClass   // JUnit 5: a static @BeforeAll method
public void startApp() {
    int port = startServer();   // your own code
    BaseUrl.set("http://localhost:" + port);
}

@Test
public void login() {
    open("/login");   // → http://localhost:<port>/login
}
```

`BaseUrl.clear()` goes back to the value in `selenium-boot.yml`. The HTML report is written at the
end of the run and shows the value in effect then.

:::caution Parallel tests
There is one value for the whole JVM. Parallel tests that share one application are fine. If
parallel test classes each start their own application, the last `BaseUrl.set` wins, so use
`getDriver().get(url)` in those classes instead.
:::

### `getDriver()`
Returns the `WebDriver` instance bound to the current thread.

```java
WebDriver driver = getDriver();
```

:::caution
Never call `driver.quit()` or `new ChromeDriver()` in your test code.
The framework manages the driver lifecycle — creating it before each test and quitting it after.
:::

---

## Rules

| Rule | Reason |
|---|---|
| Do NOT create `WebDriver` manually | Framework manages lifecycle |
| Do NOT call `driver.quit()` | Causes session errors in subsequent steps |
| Do NOT use `Thread.sleep()` | Use `WaitEngine` instead |
| Do NOT manage retry in `@AfterMethod` | Framework handles retry automatically |
