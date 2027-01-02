package com.seleniumboot.unit;

import com.seleniumboot.assertion.SeleniumAssert;
import com.seleniumboot.config.SeleniumBootConfig;
import com.seleniumboot.driver.DriverManager;
import com.seleniumboot.internal.SeleniumBootContext;
import com.seleniumboot.visual.VisualAssert;
import com.seleniumboot.visual.VisualTolerance;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/**
 * Since 7.13.0 {@code org.testng.Assert} calls AssertJ, so a project that pins an older AssertJ
 * got a {@code NoSuchMethodError} instead of the framework's failure message. These tests run
 * failing framework assertions in a class loader that cannot see AssertJ at all.
 */
public class AssertionsWithoutAssertJTest {

    private URLClassLoader isolated;
    private Path dir;

    @BeforeClass
    public void isolate() throws Exception {
        List<URL> urls = new ArrayList<>();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            if (!new File(entry).getName().startsWith("assertj-")) urls.add(new File(entry).toURI().toURL());
        }
        isolated = new URLClassLoader(urls.toArray(new URL[0]), ClassLoader.getPlatformClassLoader());
        dir = Files.createTempDirectory("assertions-without-assertj");
    }

    @AfterClass(alwaysRun = true)
    public void cleanUp() throws Exception {
        if (isolated != null) isolated.close();
        if (dir != null) {
            try (Stream<Path> files = Files.walk(dir)) {
                files.sorted(Comparator.reverseOrder()).map(Path::toFile).forEach(File::delete);
            }
        }
    }

    @Test
    public void assertJIsNotVisible() {
        expectThrows(ClassNotFoundException.class,
                () -> isolated.loadClass("org.assertj.core.api.Assertions"));
    }

    @DataProvider
    public Object[][] failures() {
        return new Object[][]{
                {"locator", "Expected element to be visible: By.id: missing (timeout: 0s)"},
                {"page", "Expected page title [Dashboard]; actual: [Login] (timeout: 0s)"},
                {"visualDiff", "[VisualAssert] 'diff' differs by 100.00% (tolerance: 0.00%). Diff image: "},
                {"visualUnreadable", "[VisualAssert] Failed to read baseline 'unreadable': "},
        };
    }

    @Test(dataProvider = "failures")
    public void failureKeepsItsTypeAndMessage(String scenario, String message) throws Exception {
        Throwable thrown = null;
        try {
            isolated.loadClass(Scenarios.class.getName())
                    .getMethod(scenario, String.class).invoke(null, dir.toString());
        } catch (InvocationTargetException e) {
            thrown = e.getCause();
        }
        assertEquals(thrown == null ? null : thrown.getClass(), AssertionError.class, "thrown: " + thrown);
        assertTrue(thrown.getMessage().startsWith(message), thrown.getMessage());
    }

    /** Runs inside the isolated class loader, so it has its own framework state. */
    public static class Scenarios {

        public static void locator(String dir) {
            withDriver(dir, () -> SeleniumAssert.assertThat(By.id("missing")).isVisible());
        }

        public static void page(String dir) {
            withDriver(dir, () -> SeleniumAssert.assertThatPage().hasTitle("Dashboard"));
        }

        public static void visualDiff(String dir) throws Exception {
            configure(dir);
            BufferedImage baseline = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB);
            ImageIO.write(baseline, "PNG", new File(dir, "diff.png"));
            BufferedImage current = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB);
            current.createGraphics().fillRect(0, 0, 4, 4);
            VisualAssert.compare("diff", current, VisualTolerance.exact());
        }

        public static void visualUnreadable(String dir) {
            configure(dir);
            new File(dir, "unreadable.png").mkdir();
            VisualAssert.compare("unreadable",
                    new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), VisualTolerance.exact());
        }

        private static void withDriver(String dir, Runnable assertion) {
            configure(dir);
            DriverManager.pushSessionOverride((WebDriver) Proxy.newProxyInstance(
                    Scenarios.class.getClassLoader(), new Class<?>[]{WebDriver.class}, (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "getTitle": return "Login";
                            case "findElement": throw new org.openqa.selenium.NoSuchElementException("none");
                            case "toString": return "fake driver";
                            default: throw new UnsupportedOperationException(method.getName());
                        }
                    }));
            try {
                assertion.run();
            } finally {
                DriverManager.popSessionOverride();
            }
        }

        private static void configure(String dir) {
            SeleniumBootConfig.Timeouts timeouts = new SeleniumBootConfig.Timeouts();
            timeouts.setExplicit(0);
            SeleniumBootConfig.Visual visual = new SeleniumBootConfig.Visual();
            visual.setBaselineDir(dir);
            visual.setDiffDir(dir);
            SeleniumBootConfig config = new SeleniumBootConfig();
            config.setTimeouts(timeouts);
            config.setVisual(visual);
            SeleniumBootContext.initialize(config);
        }
    }
}
