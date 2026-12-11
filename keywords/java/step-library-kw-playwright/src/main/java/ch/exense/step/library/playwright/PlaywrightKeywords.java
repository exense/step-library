package ch.exense.step.library.playwright;

import ch.exense.step.library.commons.AbstractEnhancedKeyword;
import ch.exense.step.library.commons.BusinessException;
import ch.exense.step.registry.ApplicationRegistry;
import ch.exense.step.registry.ExecutionContext;
import ch.exense.step.registry.LaunchSpec;
import ch.exense.step.registry.PersistentEnvironment;
import ch.exense.step.registry.RegistryException;
import com.google.gson.reflect.TypeToken;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.Tracing;
import step.core.reports.Measure;
import step.grid.io.AttachmentHelper;
import step.reporting.CommonMimeTypes;
import step.handlers.javahandler.JsonObjectMapper;
import step.handlers.javahandler.Keyword;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Type;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Keywords driving a web application through Playwright. {@code Playwright_Start} opens the target of the application
 * registry in a browser and keeps it in the Step session, where the other keywords find it: a plan calls them within a
 * Session. The browser is closed by {@code Playwright_Stop}, or else when the session ends. A plan never holds an
 * address: the registry gives it, with the browser and whether it is headless. {@code Playwright_Start} takes any
 * other Playwright launch and context option, such as {@code slowMo} or {@code viewportSize}, and can record a trace
 * and a video, which {@code Playwright_Stop} attaches.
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
    /** The input by which an operation keyword overrides the {@link #DEBUG_PARAMETER} parameter. */
    static final String DEBUG = "debug";
    /** The Step parameter that turns on the debug screenshot for every operation keyword. */
    static final String DEBUG_PARAMETER = "playwright_debug";
    static final String TRACE_ATTACHMENT = "trace.zip";
    static final String VIDEO_ATTACHMENT = "video.webm";
    static final String SCREENSHOT_ATTACHMENT = "screenshot.png";
    /** The MIME type by which Step opens a trace in its embedded Playwright trace viewer. */
    static final String TRACE_MIME_TYPE = CommonMimeTypes.APPLICATION_PLAYWRIGHT_TRACE;
    static final String VIDEO_MIME_TYPE = "video/webm";
    static final String SCREENSHOT_MIME_TYPE = "image/png";
    static final String CONSOLE_ATTACHMENT = "console.log";
    static final String CONSOLE_MIME_TYPE = "text/plain";

    /** The environment the registry is read from; replaced in the tests. */
    static Function<String, String> registryEnvironment = new PersistentEnvironment();

    // ---- lifecycle ----------------------------------------------------------------------------------------------

    @Keyword(name = "Playwright_Start", schema = KeywordSchemas.START,
        description = "Opens the web application given by the applicationId and "
        + "environmentId of the application registry in a browser, and keeps it in the session for the other "
        + "Playwright keywords. Optionally takes Playwright launch and context options, and records a trace that "
        + "Playwright_Stop attaches.")
    public void start() {
        String applicationId = requiredString("applicationId");
        String environmentId = requiredString("environmentId");
        Map<String, Object> launchOptions = optional("launchOptions", OPTIONS);
        Map<String, Object> contextOptions = optional("contextOptions", OPTIONS);
        String trace = optional("trace", String.class);
        Integer timeout = optional("timeout", Integer.class);
        PlaywrightSession existing = session.get(PlaywrightSession.class);
        if (existing != null && !existing.isClosed()) {
            throw new IllegalStateException("A browser is already open in this session. Call Playwright_Stop first.");
        }
        // The inputs are checked before anything is resolved or launched
        TraceMode traceMode = TraceMode.parse(trace);
        if (timeout != null && timeout < 0) {
            throw new IllegalArgumentException("The timeout of Playwright_Start is in milliseconds, 0 for none, not "
                + timeout + ".");
        }
        BrowserType.LaunchOptions launch = Options.map(launchOptions, BrowserType.LaunchOptions.class,
            "Playwright_Start", "launchOptions");
        refuse(contextOptions, "baseURL", "the registry gives the address of the application");
        refuse(contextOptions, "httpCredentials", "credentials do not belong in a plan");
        Browser.NewContextOptions context = Options.map(contextOptions, Browser.NewContextOptions.class,
            "Playwright_Start", "contextOptions");

        LaunchSpec spec = ApplicationRegistry.fromEnvironment(registryEnvironment)
            .resolveLaunch(applicationId, environmentId, ExecutionContext.fromEnvironment(registryEnvironment));
        String target = spec.application().id() + "/" + spec.environment().id();
        if (!TOOL.equals(spec.tool())) {
            throw new RegistryException("Registry target '" + target + "' is automated with '" + spec.tool()
                + "', not " + TOOL + ".");
        }
        URI sutUrl = URI.create(spec.sutUrl().orElseThrow(
            () -> new RegistryException("Registry target '" + target + "' declares no sutUrl.")));
        if (launch.headless == null) {
            launch.setHeadless(Boolean.parseBoolean(setting(spec, "headless", "true")));
        }

        PlaywrightSession opened = open(setting(spec, "browser", "chromium"), launch, context, traceMode, target,
            sutUrl);
        if (timeout != null) {
            opened.defaultTimeout(timeout);
        }
        // Stored only once the application is open: a failed start leaves no browser behind in the session, but
        // attaches what it recorded, since no Playwright_Stop will
        perform(null, Map.of(), () -> {
            try {
                return opened.getPage().navigate(sutUrl.toString());
            } catch (RuntimeException e) {
                try {
                    opened.markFailed();
                    attachScreenshot(opened);
                    attachConsole(opened);
                    attach(opened.stopTrace(), TRACE_ATTACHMENT, TRACE_MIME_TYPE);
                } catch (RuntimeException attachError) {
                    logger.warn("Could not attach the recordings of the failed start", attachError);
                } finally {
                    opened.close();
                }
                throw e;
            }
        });
        session.put(opened);
        output.add("target", target);
        output.add("launchProfile", spec.profile().id());
        output.add("registryRevision", spec.registryRevision());
    }

    // ---- inputs ---------------------------------------------------------------------------------------------------

    /** The type of the options inputs, mapped as Step maps an {@code @Input Map<String, Object>} parameter. */
    private static final Type OPTIONS = new TypeToken<Map<String, Object>>() { }.getType();

    /**
     * The input of that name, converted as Step converts an {@code @Input} parameter, or null when not given. The
     * keywords read their inputs themselves: their schemas, given by {@code @Keyword(schema = ...)}, cannot be
     * combined with {@code @Input} parameters.
     */
    @SuppressWarnings("unchecked")
    private <T> T optional(String name, Type type) {
        return input.containsKey(name) ? (T) JsonObjectMapper.jsonValueToJavaObject(input.get(name), type) : null;
    }

    private String requiredString(String name) {
        if (!input.containsKey(name)) {
            throw new RuntimeException("Missing required input '" + name + "'");
        }
        return optional(name, String.class);
    }

    private static void refuse(Map<String, Object> options, String option, String reason) {
        if (options != null && options.containsKey(option)) {
            throw new IllegalArgumentException("The context option '" + option + "' cannot be given to "
                + "Playwright_Start: " + reason + ".");
        }
    }

    private static PlaywrightSession open(String browserName, BrowserType.LaunchOptions launch,
                                          Browser.NewContextOptions contextOptions, TraceMode trace, String target,
                                          URI sutUrl) {
        Playwright playwright = Playwright.create();
        try {
            Browser browser = browserType(playwright, browserName).launch(launch);
            BrowserContext context = browser.newContext(contextOptions);
            if (trace != TraceMode.OFF) {
                context.tracing().start(new Tracing.StartOptions()
                    .setName(target.replace('/', '-'))
                    .setTitle(target)
                    .setScreenshots(true)
                    .setSnapshots(true));
            }
            return new PlaywrightSession(playwright, browser, context, context.newPage(), sutUrl, trace,
                contextOptions.recordVideoDir != null);
        } catch (RuntimeException e) {
            playwright.close();
            throw e;
        }
    }

    @Keyword(name = "Playwright_Stop", schema = KeywordSchemas.STOP,
        description = "Closes the browser opened by Playwright_Start, attaching the "
        + "trace as trace.zip and the video as video.webm if Playwright_Start records them. Does nothing if no browser "
        + "is open.")
    public void stop() {
        PlaywrightSession playwrightSession = session.get(PlaywrightSession.class);
        if (playwrightSession == null || playwrightSession.isClosed()) {
            return;
        }
        try {
            attach(playwrightSession.stopTrace(), TRACE_ATTACHMENT, TRACE_MIME_TYPE);
            attach(playwrightSession.closeVideo(), VIDEO_ATTACHMENT, VIDEO_MIME_TYPE);
        } finally {
            playwrightSession.close();
        }
    }

    /**
     * Attaches a file recorded by the session, then deletes it from the agent. The MIME type tells Step how to show
     * it: a trace with {@link #TRACE_MIME_TYPE} opens in Step's Playwright trace viewer.
     */
    private void attach(Optional<Path> file, String name, String mimeType) {
        if (file.isEmpty()) {
            return;
        }
        try {
            try {
                output.addAttachment(AttachmentHelper.generateAttachmentFromByteArray(Files.readAllBytes(file.get()),
                    name, mimeType));
            } finally {
                Files.deleteIfExists(file.get());
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not attach " + name, e);
        }
    }

    // ---- operations ---------------------------------------------------------------------------------------------

    @Keyword(name = "Playwright_Action", schema = KeywordSchemas.ACTION,
        description = "Acts on the element given by its Playwright selector: click, "
        + "dblclick, hover, fill, type, press, check, uncheck, select, clear, focus, scrollIntoView, upload or "
        + "dragTo. The action waits until the element can take it.")
    public void action() {
        String locator = requiredString("locator");
        String action = requiredString("action");
        String frame = optional("frame", String.class);
        String value = optional("value", String.class);
        String target = optional("target", String.class);
        Map<String, Object> options = optional("options", OPTIONS);
        String actionName = optional(ACTION_NAME, String.class);
        Boolean debug = optional(DEBUG, Boolean.class);
        this.debug = debug;
        ElementAction operation = Operation.parse(ElementAction.values(), action, "action");
        Call call = new Call(requireSession(), "Playwright_Action", "action", operation, locator, frame,
            inputs("value", value, "target", target), options, false);
        perform(actionName, data("action", operation.id(), locator), () -> {
            operation.run(call);
            return null;
        });
    }

    @Keyword(name = "Playwright_Get", schema = KeywordSchemas.GET,
        description = "Reads a property of the element given by its Playwright "
        + "selector, returned as the output value: text, value, attribute (given by name), count, visible, enabled or "
        + "checked. It reads once: to wait for a value, use Playwright_Expect.")
    public void get() {
        String locator = requiredString("locator");
        String property = requiredString("property");
        String frame = optional("frame", String.class);
        String name = optional("name", String.class);
        Map<String, Object> options = optional("options", OPTIONS);
        String actionName = optional(ACTION_NAME, String.class);
        Boolean debug = optional(DEBUG, Boolean.class);
        this.debug = debug;
        ElementProperty operation = Operation.parse(ElementProperty.values(), property, "property");
        Call call = new Call(requireSession(), "Playwright_Get", "property", operation, locator, frame,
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

    @Keyword(name = "Playwright_Expect", schema = KeywordSchemas.EXPECT,
        description = "Asserts on the element given by its Playwright selector "
        + "(hasText, containsText, hasValue, hasCount, visible, hidden, enabled, checked) or on the page (hasURL, "
        + "hasTitle), retrying until it holds or the timeout option (5 seconds by default) expires. With not, the "
        + "assertion must not hold.")
    public void expect() {
        String locator = optional("locator", String.class);
        String assertion = requiredString("assertion");
        String frame = optional("frame", String.class);
        String expected = optional("expected", String.class);
        Boolean not = optional("not", Boolean.class);
        Map<String, Object> options = optional("options", OPTIONS);
        String actionName = optional(ACTION_NAME, String.class);
        Boolean debug = optional(DEBUG, Boolean.class);
        this.debug = debug;
        Assertion operation = Operation.parse(Assertion.values(), assertion, "assertion");
        Call call = new Call(requireSession(), "Playwright_Expect", "assertion", operation, locator, frame,
            inputs("locator", locator, "expected", expected), options, Boolean.TRUE.equals(not));
        perform(actionName, data("assertion", operation.id(), locator), () -> {
            operation.verify(call);
            return null;
        });
    }

    @Keyword(name = "Playwright_Page", schema = KeywordSchemas.PAGE,
        description = "Acts on the page: navigate (to the path given as value, "
        + "relative to the address of the application), back, forward, reload, waitForURL (path or glob pattern as "
        + "value), waitForLoadState (load, domcontentloaded or networkidle as value), switchTab (to the tab given as "
        + "value, waiting for it) or closeTab.")
    public void page() {
        String action = requiredString("action");
        String value = optional("value", String.class);
        Map<String, Object> options = optional("options", OPTIONS);
        String actionName = optional(ACTION_NAME, String.class);
        Boolean debug = optional(DEBUG, Boolean.class);
        this.debug = debug;
        PageAction operation = Operation.parse(PageAction.values(), action, "action");
        Call call = new Call(requireSession(), "Playwright_Page", "action", operation, null, null,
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
            throw new BusinessException(e.getMessage() + onPage(), e);
        } catch (AssertionError e) {
            status = Measure.Status.FAILED;
            throw new BusinessException(e.getMessage() + onPage());
        } catch (RuntimeException e) {
            status = Measure.Status.TECHNICAL_ERROR;
            throw e;
        } finally {
            if (!measure.isEmpty()) {
                output.stopMeasure(status, data);
            }
        }
    }

    /**
     * Attaches a screenshot of the page to a failed keyword, and records the failure for a {@code retainOnFailure}
     * trace, then lets Step report the error.
     */
    @Override
    public boolean onError(Exception e) {
        PlaywrightSession playwrightSession = openSession();
        if (playwrightSession != null) {
            playwrightSession.markFailed();
            attachScreenshot(playwrightSession);
            attachConsole(playwrightSession);
        }
        return super.onError(e);
    }

    /**
     * In debug mode, attaches a screenshot of the page to an operation keyword whatever its outcome, taken after the
     * operation and its measure. Debug mode is the {@link #DEBUG} input of the keyword if given, otherwise the
     * {@link #DEBUG_PARAMETER} parameter. A failed keyword already has its screenshot from {@link #onError}.
     */
    @Override
    public void afterKeyword(String keywordName, Keyword annotation) {
        try {
            PlaywrightSession playwrightSession = openSession();
            if (OPERATION_KEYWORDS.contains(keywordName) && !screenshotAttached && playwrightSession != null
                && isDebug()) {
                attachScreenshot(playwrightSession);
            }
        } finally {
            super.afterKeyword(keywordName, annotation);
        }
    }

    static final Set<String> OPERATION_KEYWORDS = Set.of("Playwright_Action", "Playwright_Get", "Playwright_Expect",
        "Playwright_Page");

    /** Set by the operation keywords from their {@link #DEBUG} input, null when not given. */
    private Boolean debug;
    private boolean screenshotAttached;

    private boolean isDebug() {
        if (debug != null) {
            return debug;
        }
        return properties != null && Boolean.parseBoolean(String.valueOf(properties.get(DEBUG_PARAMETER)).trim());
    }

    private PlaywrightSession openSession() {
        PlaywrightSession playwrightSession = session != null ? session.get(PlaywrightSession.class) : null;
        return playwrightSession != null && !playwrightSession.isClosed() ? playwrightSession : null;
    }

    /** Attaches the last console messages, page errors and failed requests of the session, if there are any. */
    private void attachConsole(PlaywrightSession playwrightSession) {
        String log = playwrightSession.consoleLog();
        if (!log.isEmpty()) {
            output.addAttachment(AttachmentHelper.generateAttachmentFromByteArray(
                log.getBytes(StandardCharsets.UTF_8), CONSOLE_ATTACHMENT, CONSOLE_MIME_TYPE));
        }
    }

    private void attachScreenshot(PlaywrightSession playwrightSession) {
        try {
            output.addAttachment(AttachmentHelper.generateAttachmentFromByteArray(
                playwrightSession.getPage().screenshot(), SCREENSHOT_ATTACHMENT, SCREENSHOT_MIME_TYPE));
            screenshotAttached = true;
        } catch (RuntimeException screenshotError) {
            logger.warn("Could not take a screenshot of the page", screenshotError);
        }
    }

    // ---- internals ----------------------------------------------------------------------------------------------

    /** The page of the session, for an error message: its title and address. */
    private String onPage() {
        PlaywrightSession playwrightSession = openSession();
        if (playwrightSession == null) {
            return "";
        }
        Page page = playwrightSession.getPage();
        String title;
        try {
            title = page.title();
        } catch (RuntimeException e) {
            title = "?";
        }
        return "\nOn the page '" + title + "' (" + page.url() + ")";
    }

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
