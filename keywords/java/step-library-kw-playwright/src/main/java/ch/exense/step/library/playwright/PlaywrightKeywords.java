package ch.exense.step.library.playwright;

import ch.exense.step.library.commons.AbstractEnhancedKeyword;
import ch.exense.step.library.commons.BusinessException;
import ch.exense.step.registry.ApplicationRegistry;
import ch.exense.step.registry.ExecutionContext;
import ch.exense.step.registry.LaunchSpec;
import ch.exense.step.registry.PersistentEnvironment;
import ch.exense.step.registry.RegistryException;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.TimeoutError;
import step.core.reports.Measure;
import step.grid.io.AttachmentHelper;
import step.handlers.javahandler.Input;
import step.handlers.javahandler.Keyword;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Keywords driving a web application through Playwright. {@code Playwright_Start} opens the target of the application
 * registry in a browser and keeps it in the Step session, where the other keywords find it: a plan calls them within a
 * Session. The browser is closed by {@code Playwright_Stop}, or else when the session ends. A plan never holds an
 * address: the registry gives it.
 * <p>
 * Each other keyword covers a family of operations, selected by an enum input: {@code Playwright_Action} acts on an
 * element, {@code Playwright_Get} reads it, {@code Playwright_Expect} asserts on it or on the page (retrying), and
 * {@code Playwright_Page} acts on the page. The input {@code options} takes any option Playwright offers for the
 * operation, such as {@code {"timeout": 5000}}.
 * <p>
 * Elements are given by a Playwright selector such as {@code role=button[name="Register"]}. A selector matching
 * several elements fails at once.
 * <p>
 * Given an {@code Action_Name}, a keyword records a custom measure of that name around the operation, as the Selenium
 * keywords do; without one it records none. A timeout or an assertion that does not hold is a business error: the
 * application did not behave as expected. Any other failure is a technical error.
 */
public class PlaywrightKeywords extends AbstractEnhancedKeyword {

    static final String TOOL = "playwright";
    static final String NO_BROWSER = "No browser in this session: call Playwright_Start first, within a Session.";
    static final String ACTION_NAME = "Action_Name";

    /** The environment the registry is read from; replaced in the tests. */
    static Function<String, String> registryEnvironment = new PersistentEnvironment();

    // ---- lifecycle ----------------------------------------------------------------------------------------------

    @Keyword(name = "Playwright_Start", description = "Opens the web application given by the applicationId and "
        + "environmentId of the application registry in a browser, and keeps it in the session for the other "
        + "Playwright keywords.")
    public void start(@Input(name = "applicationId", required = true) String applicationId,
                      @Input(name = "environmentId", required = true) String environmentId) {
        PlaywrightSession existing = session.get(PlaywrightSession.class);
        if (existing != null && !existing.isClosed()) {
            throw new IllegalStateException("A browser is already open in this session. Call Playwright_Stop first.");
        }
        LaunchSpec spec = ApplicationRegistry.fromEnvironment(registryEnvironment)
            .resolveLaunch(applicationId, environmentId, ExecutionContext.fromEnvironment(registryEnvironment));
        String target = spec.application().id() + "/" + spec.environment().id();
        if (!TOOL.equals(spec.tool())) {
            throw new RegistryException("Registry target '" + target + "' is automated with '" + spec.tool()
                + "', not " + TOOL + ".");
        }
        URI sutUrl = URI.create(spec.sutUrl().orElseThrow(
            () -> new RegistryException("Registry target '" + target + "' declares no sutUrl.")));

        PlaywrightSession opened = open(spec, sutUrl);
        // Stored only once the application is open: a failed start leaves no browser behind in the session
        perform(null, Map.of(), () -> {
            try {
                return opened.getPage().navigate(sutUrl.toString());
            } catch (RuntimeException e) {
                opened.close();
                throw e;
            }
        });
        session.put(opened);
        output.add("target", target);
        output.add("launchProfile", spec.profile().id());
        output.add("registryRevision", spec.registryRevision());
    }

    private static PlaywrightSession open(LaunchSpec spec, URI sutUrl) {
        Playwright playwright = Playwright.create();
        try {
            Browser browser = browserType(playwright, setting(spec, "browser", "chromium"))
                .launch(new BrowserType.LaunchOptions()
                    .setHeadless(Boolean.parseBoolean(setting(spec, "headless", "true"))));
            Page page = browser.newContext().newPage();
            return new PlaywrightSession(playwright, browser, page, sutUrl);
        } catch (RuntimeException e) {
            playwright.close();
            throw e;
        }
    }

    @Keyword(name = "Playwright_Stop", description = "Closes the browser opened by Playwright_Start. Does nothing if "
        + "none is open.")
    public void stop() {
        PlaywrightSession playwrightSession = session.get(PlaywrightSession.class);
        if (playwrightSession != null) {
            playwrightSession.close();
        }
    }

    // ---- operations ---------------------------------------------------------------------------------------------

    @Keyword(name = "Playwright_Action", description = "Acts on the element given by its Playwright selector: click, "
        + "dblclick, hover, fill, type, press, check, uncheck, select, clear, focus, scrollIntoView, upload or "
        + "dragTo. The action waits until the element can take it.")
    public void action(@Input(name = "locator", required = true) String locator,
                       @Input(name = "action", required = true) String action,
                       @Input(name = "value") String value,
                       @Input(name = "target") String target,
                       @Input(name = "options") Map<String, Object> options,
                       @Input(name = ACTION_NAME) String actionName) {
        ElementAction operation = Operation.parse(ElementAction.values(), action, "action");
        Call call = new Call(requireSession(), "Playwright_Action", "action", operation, locator,
            inputs("value", value, "target", target), options, false);
        perform(actionName, data("action", operation.id(), locator), () -> {
            operation.run(call);
            return null;
        });
    }

    @Keyword(name = "Playwright_Get", description = "Reads a property of the element given by its Playwright "
        + "selector, returned as the output value: text, value, attribute (given by name), count, visible, enabled or "
        + "checked. It reads once: to wait for a value, use Playwright_Expect.")
    public void get(@Input(name = "locator", required = true) String locator,
                    @Input(name = "property", required = true) String property,
                    @Input(name = "name") String name,
                    @Input(name = "options") Map<String, Object> options,
                    @Input(name = ACTION_NAME) String actionName) {
        ElementProperty operation = Operation.parse(ElementProperty.values(), property, "property");
        Call call = new Call(requireSession(), "Playwright_Get", "property", operation, locator,
            inputs("name", name), options, false);
        Object read = perform(actionName, data("property", operation.id(), locator), () -> operation.read(call));
        if (read instanceof Boolean) {
            output.add("value", (Boolean) read);
        } else if (read instanceof Integer) {
            output.add("value", (Integer) read);
        } else if (read != null) {
            output.add("value", read.toString());
        }
    }

    @Keyword(name = "Playwright_Expect", description = "Asserts on the element given by its Playwright selector "
        + "(hasText, containsText, hasValue, hasCount, visible, hidden, enabled, checked) or on the page (hasURL, "
        + "hasTitle), retrying until it holds or the timeout option (5 seconds by default) expires. With not, the "
        + "assertion must not hold.")
    public void expect(@Input(name = "locator") String locator,
                       @Input(name = "assertion", required = true) String assertion,
                       @Input(name = "expected") String expected,
                       @Input(name = "not", defaultValue = "false") Boolean not,
                       @Input(name = "options") Map<String, Object> options,
                       @Input(name = ACTION_NAME) String actionName) {
        Assertion operation = Operation.parse(Assertion.values(), assertion, "assertion");
        Call call = new Call(requireSession(), "Playwright_Expect", "assertion", operation, locator,
            inputs("locator", locator, "expected", expected), options, Boolean.TRUE.equals(not));
        perform(actionName, data("assertion", operation.id(), locator), () -> {
            operation.verify(call);
            return null;
        });
    }

    @Keyword(name = "Playwright_Page", description = "Acts on the page: navigate (to the path given as value, "
        + "relative to the address of the application), back, forward, reload, waitForURL (path or glob pattern as "
        + "value) or waitForLoadState (load, domcontentloaded or networkidle as value).")
    public void page(@Input(name = "action", required = true) String action,
                     @Input(name = "value") String value,
                     @Input(name = "options") Map<String, Object> options,
                     @Input(name = ACTION_NAME) String actionName) {
        PageAction operation = Operation.parse(PageAction.values(), action, "action");
        Call call = new Call(requireSession(), "Playwright_Page", "action", operation, null,
            inputs("value", value), options, false);
        perform(actionName, data("action", operation.id(), null), () -> {
            operation.run(call);
            return null;
        });
    }

    // ---- measures and failures ----------------------------------------------------------------------------------

    /**
     * Runs an operation, within a custom measure named {@code actionName} if one is given, as the Selenium keywords
     * do. The measure is recorded with the status of the operation. A timeout or an assertion that does not hold
     * becomes a business error; any other failure stays a technical error.
     */
    private <T> T perform(String actionName, Map<String, Object> data, Supplier<T> operation) {
        String measure = actionName == null ? "" : actionName.trim();
        if (!measure.isEmpty()) {
            output.startMeasure(measure);
        }
        Measure.Status status = Measure.Status.PASSED;
        try {
            return operation.get();
        } catch (TimeoutError e) {
            status = Measure.Status.FAILED;
            throw new BusinessException(e.getMessage(), e);
        } catch (AssertionError e) {
            status = Measure.Status.FAILED;
            throw new BusinessException(e.getMessage());
        } catch (RuntimeException e) {
            status = Measure.Status.TECHNICAL_ERROR;
            throw e;
        } finally {
            if (!measure.isEmpty()) {
                output.stopMeasure(status, data);
            }
        }
    }

    /** Attaches a screenshot of the page to a failed keyword, then lets Step report the error. */
    @Override
    public boolean onError(Exception e) {
        PlaywrightSession playwrightSession = session != null ? session.get(PlaywrightSession.class) : null;
        if (playwrightSession != null && !playwrightSession.isClosed()) {
            try {
                output.addAttachment(AttachmentHelper.generateAttachmentFromByteArray(
                    playwrightSession.getPage().screenshot(), "screenshot.png"));
            } catch (RuntimeException screenshotError) {
                logger.warn("Could not take a screenshot of the failure", screenshotError);
            }
        }
        return super.onError(e);
    }

    // ---- internals ----------------------------------------------------------------------------------------------

    private PlaywrightSession requireSession() {
        PlaywrightSession playwrightSession = session != null ? session.get(PlaywrightSession.class) : null;
        if (playwrightSession == null || playwrightSession.isClosed()) {
            throw new IllegalStateException(NO_BROWSER);
        }
        return playwrightSession;
    }

    /** The optional inputs of a call, by name, in pairs: name, value. */
    private static Map<String, String> inputs(String... namesAndValues) {
        Map<String, String> inputs = new LinkedHashMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            inputs.put(namesAndValues[i], namesAndValues[i + 1]);
        }
        return inputs;
    }

    /** The data of the custom measure: the operation and the element. */
    private static Map<String, Object> data(String input, String operation, String locator) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put(input, operation);
        if (locator != null && !locator.isEmpty()) {
            data.put("locator", locator);
        }
        return data;
    }

    private static String setting(LaunchSpec spec, String key, String fallback) {
        Object value = spec.toolSettings().get(key);
        return value == null ? fallback : value.toString();
    }

    private static BrowserType browserType(Playwright playwright, String browser) {
        switch (browser.toLowerCase(Locale.ROOT)) {
            case "chromium":
                return playwright.chromium();
            case "firefox":
                return playwright.firefox();
            case "webkit":
                return playwright.webkit();
            default:
                throw new RegistryException("Unsupported browser '" + browser + "': use chromium, firefox or webkit.");
        }
    }
}
