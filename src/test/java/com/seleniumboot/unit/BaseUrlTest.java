package com.seleniumboot.unit;

import com.seleniumboot.client.ApiClient;
import com.seleniumboot.config.BaseUrl;
import com.seleniumboot.config.SeleniumBootConfig;
import com.seleniumboot.cucumber.BaseCucumberSteps;
import com.seleniumboot.driver.DriverManager;
import com.seleniumboot.internal.SeleniumBootContext;
import com.seleniumboot.junit5.BaseJUnit5Test;
import com.seleniumboot.precondition.BaseConditions;
import com.seleniumboot.test.BaseTest;
import com.sun.net.httpserver.HttpServer;
import org.openqa.selenium.WebDriver;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.lang.reflect.Field;
import java.net.InetSocketAddress;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/** {@link BaseUrl} must win over {@code execution.baseUrl} wherever the base URL is used (#324). */
public class BaseUrlTest {

    private static final String YML = "https://from-yml.example";
    private static final String RUNTIME = "http://localhost:54321";

    private WebDriver driver;

    private static class TestNgProbe extends BaseTest {
        void go() { open(); }
        void go(String path) { open(path); }
    }

    private static class JUnitProbe extends BaseJUnit5Test {
        void go() { open(); }
        void go(String path) { open(path); }
    }

    private static class CucumberProbe extends BaseCucumberSteps {
        void go() { open(); }
        void go(String path) { open(path); }
    }

    private static class ConditionsProbe extends BaseConditions {
        void go() { open(); }
        void go(String path) { open(path); }
    }

    @BeforeMethod
    public void setUp() throws Exception {
        resetContext();
        driver = mock(WebDriver.class);
        DriverManager.pushSessionOverride(driver);
    }

    @AfterMethod(alwaysRun = true)
    public void tearDown() throws Exception {
        DriverManager.popSessionOverride();
        BaseUrl.clear();
        resetContext();
    }

    private static void resetContext() throws Exception {
        Field f = SeleniumBootContext.class.getDeclaredField("CONFIG");
        f.setAccessible(true);
        ((AtomicReference<?>) f.get(null)).set(null);
    }

    private static SeleniumBootConfig startFramework(String ymlBaseUrl) {
        SeleniumBootConfig config = new SeleniumBootConfig();
        config.setExecution(new SeleniumBootConfig.Execution());
        config.getExecution().setBaseUrl(ymlBaseUrl);
        SeleniumBootContext.initialize(config);
        return config;
    }

    @Test
    public void testNgOpen_usesRuntimeValue() {
        startFramework(YML);
        BaseUrl.set(RUNTIME);
        new TestNgProbe().go();
        new TestNgProbe().go("/login");
        verify(driver).get(RUNTIME);
        verify(driver).get(RUNTIME + "/login");
    }

    @Test
    public void junit5Open_usesRuntimeValue() {
        startFramework(YML);
        BaseUrl.set(RUNTIME);
        new JUnitProbe().go();
        new JUnitProbe().go("/login");
        verify(driver).get(RUNTIME);
        verify(driver).get(RUNTIME + "/login");
    }

    @Test
    public void cucumberOpen_usesRuntimeValue() {
        startFramework(YML);
        BaseUrl.set(RUNTIME);
        new CucumberProbe().go();
        new CucumberProbe().go("/login");
        verify(driver).get(RUNTIME);
        verify(driver).get(RUNTIME + "/login");
    }

    @Test
    public void preConditionOpen_usesRuntimeValue() {
        startFramework(YML);
        BaseUrl.set(RUNTIME);
        new ConditionsProbe().go();
        new ConditionsProbe().go("/login");
        verify(driver).get(RUNTIME);
        verify(driver).get(RUNTIME + "/login");
    }

    @Test
    public void open_worksWithNoBaseUrlInYml() {
        startFramework(null);
        BaseUrl.set(RUNTIME);
        new TestNgProbe().go();
        verify(driver).get(RUNTIME);
    }

    @Test
    public void valueSetBeforeTheFrameworkStarts_isKept() {
        BaseUrl.set(RUNTIME);
        startFramework(YML);
        assertEquals(BaseUrl.get(), RUNTIME);
    }

    @Test
    public void clear_goesBackToYml() {
        startFramework(YML);
        BaseUrl.set(RUNTIME);
        BaseUrl.clear();
        new TestNgProbe().go();
        verify(driver).get(YML);
    }

    @Test
    public void get_returnsNullWhenNothingIsConfigured() {
        startFramework(null);
        assertNull(BaseUrl.get());
    }

    @Test
    public void get_beforeStartWithNoValue_throws() {
        expectThrows(IllegalStateException.class, BaseUrl::get);
    }

    @Test
    public void lastCallWins_andIsVisibleToOtherThreads() {
        startFramework(YML);
        BaseUrl.set("http://localhost:1111");
        CompletableFuture.runAsync(() -> BaseUrl.set(RUNTIME)).join();
        assertEquals(BaseUrl.get(), RUNTIME);
        assertEquals(CompletableFuture.supplyAsync(BaseUrl::get).join(), RUNTIME);
    }

    @Test
    public void set_rejectsNullAndBlank_andKeepsThePreviousValue() {
        BaseUrl.set(RUNTIME);
        for (String bad : new String[] {null, "", "  "}) {
            expectThrows(IllegalArgumentException.class, () -> BaseUrl.set(bad));
        }
        assertEquals(BaseUrl.get(), RUNTIME);
    }

    @Test
    public void apiClient_usesRuntimeValue_unlessApiBaseUrlIsSet() throws Exception {
        HttpServer app = server(200);
        HttpServer api = server(202);
        try {
            SeleniumBootConfig config = startFramework("http://localhost:1");
            BaseUrl.set(url(app));
            assertEquals(ApiClient.get("/x").send().status(), 200);

            config.setApi(new SeleniumBootConfig.Api());
            config.getApi().setBaseUrl(url(api));
            assertEquals(ApiClient.get("/x").send().status(), 202);
        } finally {
            app.stop(0);
            api.stop(0);
        }
    }

    @Test
    public void missingBaseUrlMessage_mentionsTheRuntimeOption() {
        startFramework(null);
        IllegalStateException e = expectThrows(IllegalStateException.class, () -> new TestNgProbe().go());
        assertTrue(e.getMessage().contains("BaseUrl.set"), e.getMessage());
    }

    private static HttpServer server(int status) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", ex -> {
            ex.sendResponseHeaders(status, -1);
            ex.close();
        });
        server.start();
        return server;
    }

    private static String url(HttpServer server) {
        return "http://localhost:" + server.getAddress().getPort();
    }
}
