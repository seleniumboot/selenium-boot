package com.seleniumboot.config;

import com.seleniumboot.api.SeleniumBootApi;
import com.seleniumboot.internal.SeleniumBootContext;

/**
 * Sets the base URL at runtime, for applications whose address is only known once they are
 * running, such as a server started on a random free port.
 *
 * <pre>
 * {@literal @}BeforeAll
 * static void startApp() {
 *     int port = startServer();
 *     BaseUrl.set("http://localhost:" + port);
 * }
 * </pre>
 *
 * <p>The value replaces {@code execution.baseUrl} from {@code selenium-boot.yml} everywhere it is
 * used: {@code open()}, {@code open(path)}, {@code ApiClient} (unless {@code api.baseUrl} is set)
 * and the HTML report. It can be set before or after the framework starts. The report is written
 * when the whole run ends, so it shows the value in effect at that point.
 *
 * <p><b>Scope:</b> one value for the whole JVM, visible to every thread. Parallel tests that share
 * one application are safe. Parallel test classes that each start their own application must not
 * use it, because the last call wins; navigate with {@code getDriver().get(url)} there instead.
 */
@SeleniumBootApi(since = "3.13.0")
public final class BaseUrl {

    private static volatile String override;

    private BaseUrl() {}

    /**
     * Uses {@code url} as the base URL until {@link #clear()} or the next call.
     *
     * @throws IllegalArgumentException if {@code url} is null or blank
     */
    public static void set(String url) {
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException(
                    "Base URL must not be null or blank. Use BaseUrl.clear() to go back to selenium-boot.yml.");
        }
        override = url.trim();
    }

    /**
     * Returns the base URL in effect: the value passed to {@link #set}, otherwise
     * {@code execution.baseUrl} from the configuration, or {@code null} if neither is set.
     *
     * @throws IllegalStateException if no value was set and the framework has not started yet
     */
    public static String get() {
        String current = override;
        if (current != null) return current;
        SeleniumBootConfig.Execution execution = SeleniumBootContext.getConfig().getExecution();
        return execution != null ? execution.getBaseUrl() : null;
    }

    /** Removes the runtime value, so {@code execution.baseUrl} applies again. */
    public static void clear() {
        override = null;
    }
}
