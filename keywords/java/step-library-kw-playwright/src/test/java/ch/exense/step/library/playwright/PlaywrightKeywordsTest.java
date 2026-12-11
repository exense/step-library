package ch.exense.step.library.playwright;

import ch.exense.step.registry.ApplicationRegistry;
import com.sun.net.httpserver.HttpServer;
import org.junit.After;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import step.core.reports.ErrorType;
import step.core.reports.Measure;
import step.functions.io.Output;
import step.grid.io.Attachment;
import step.handlers.javahandler.KeywordRunner;

import javax.json.Json;
import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static ch.exense.step.registry.ExecutionContext.LAUNCH_PROFILE_ENV;
import static ch.exense.step.registry.ExecutionContext.currentOs;

/**
 * Runs the keywords as Step does, through the Keyword API, against a registration form served locally and registered
 * as a Playwright target. Needs the Playwright browsers, which Playwright downloads at the first run.
 */
public class PlaywrightKeywordsTest {

    private static HttpServer server;
    private static Path registry;

    private KeywordRunner.ExecutionContext context;

    @BeforeClass
    public static void serveAndRegister() throws Exception {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            try (InputStream page = PlaywrightKeywordsTest.class.getResourceAsStream(
                path.endsWith("/") ? path + "index.html" : path)) {
                byte[] body = page == null ? new byte[0] : page.readAllBytes();
                exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
                exchange.sendResponseHeaders(page == null ? 404 : 200, page == null ? -1 : body.length);
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        server.start();

        registry = Files.createTempFile("application-registry", ".yaml");
        Files.writeString(registry, String.join("\n",
            "schemaVersion: 1",
            "revision: r7",
            "applications:",
            "  shop:",
            "    environments:",
            "      test:",
            "        sutUrl: http://localhost:" + server.getAddress().getPort() + "/app/",
            "        automation: {tool: playwright, settings: {browser: chromium}}",
            "        launchProfiles:",
            "          local: {os: " + currentOs() + "}",
            "  down:",
            "    environments:",
            "      test:",
            "        sutUrl: http://localhost:1/",
            "        automation: {tool: playwright}",
            "        launchProfiles:",
            "          local: {os: " + currentOs() + "}",
            "  desk:",
            "    environments:",
            "      test:",
            "        automation: {tool: oryon}",
            "        launchProfiles:",
            "          local: {os: " + currentOs() + ", startCommandTemplate: 'java {oryon-agent}'}",
            ""), StandardCharsets.UTF_8);
        PlaywrightKeywords.registryEnvironment = Map.of(
            ApplicationRegistry.REGISTRY_FILE_ENV, registry.toString(),
            LAUNCH_PROFILE_ENV, "local")::get;
    }

    @AfterClass
    public static void stopServing() throws Exception {
        server.stop(0);
        Files.deleteIfExists(registry);
    }

    @Before
    public void openContext() {
        context = KeywordRunner.getExecutionContext(PlaywrightKeywords.class);
        context.setThrowExceptionOnError(false);
    }

    @After
    public void closeContext() {
        context.close();
    }

    // ---- helpers ------------------------------------------------------------------------------------------------

    /**
     * The input of a keyword, from names and values; a Map value is an object, a List an array, a Boolean a boolean,
     * null a null.
     */
    private static String in(Object... namesAndValues) {
        JsonObjectBuilder input = Json.createObjectBuilder();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            add(input, (String) namesAndValues[i], namesAndValues[i + 1]);
        }
        return input.build().toString();
    }

    @SuppressWarnings("unchecked")
    private static void add(JsonObjectBuilder builder, String name, Object value) {
        if (value == null) {
            builder.addNull(name);
        } else if (value instanceof List) {
            javax.json.JsonArrayBuilder array = Json.createArrayBuilder();
            ((List<Object>) value).forEach(item -> array.add(item.toString()));
            builder.add(name, array);
        } else if (value instanceof Map) {
            JsonObjectBuilder object = Json.createObjectBuilder();
            ((Map<String, Object>) value).forEach((key, nested) -> add(object, key, nested));
            builder.add(name, object);
        } else if (value instanceof Boolean) {
            builder.add(name, (Boolean) value);
        } else if (value instanceof Integer) {
            builder.add(name, (Integer) value);
        } else {
            builder.add(name, value.toString());
        }
    }

    private Output<JsonObject> run(String keyword, String input) throws Exception {
        return context.run(keyword, input);
    }

    private Output<JsonObject> ok(String keyword, String input) throws Exception {
        Output<JsonObject> output = run(keyword, input);
        Assert.assertNull(keyword + " " + input + ": " + output.getError(), output.getError());
        return output;
    }

    private String error(String keyword, String input) throws Exception {
        Output<JsonObject> output = run(keyword, input);
        Assert.assertNotNull(keyword + " " + input + " should fail", output.getError());
        return output.getError().getMsg();
    }

    private void start() throws Exception {
        ok("Playwright_Start", in("applicationId", "shop", "environmentId", "test"));
    }

    private void act(String locator, String action, Object... more) throws Exception {
        Object[] input = new Object[4 + more.length];
        input[0] = "locator";
        input[1] = locator;
        input[2] = "action";
        input[3] = action;
        System.arraycopy(more, 0, input, 4, more.length);
        ok("Playwright_Action", in(input));
    }

    private JsonObject get(String locator, String property, Object... more) throws Exception {
        Object[] input = new Object[4 + more.length];
        input[0] = "locator";
        input[1] = locator;
        input[2] = "property";
        input[3] = property;
        System.arraycopy(more, 0, input, 4, more.length);
        return ok("Playwright_Get", in(input)).getPayload();
    }

    private void expectEvent(String event) throws Exception {
        ok("Playwright_Expect", in("locator", "#events", "assertion", "containsText", "expected", event));
    }

    private static List<Measure> measures(Output<JsonObject> output) {
        return output.getMeasures() == null ? List.of() : output.getMeasures();
    }

    // ---- scenarios ----------------------------------------------------------------------------------------------

    @Test
    public void registersAUserStepByStep() throws Exception {
        Output<JsonObject> started = ok("Playwright_Start", in("applicationId", "shop", "environmentId", "test"));
        Assert.assertEquals("shop/test", started.getPayload().getString("target"));
        Assert.assertEquals("local", started.getPayload().getString("launchProfile"));
        Assert.assertEquals("r7", started.getPayload().getString("registryRevision"));

        act("role=textbox[name=\"Full name\"]", "fill", "value", "Ada");
        act("data-testid=email", "fill", "value", "ada@example.invalid");
        act("role=combobox[name=\"Country\"]", "select", "value", "France");
        act("role=checkbox[name=\"I accept the terms\"]", "check");
        act("role=button[name=\"Register\"]", "click");

        // The confirmation appears 300 ms later: the assertion retries until it holds
        ok("Playwright_Expect", in("locator", "#result", "assertion", "hasText", "expected", "Welcome Ada (fr)"));
        Assert.assertEquals("ada@example.invalid", get("data-testid=email", "value").getString("value"));

        ok("Playwright_Stop", "{}");
        Assert.assertTrue(run("Playwright_Action", in("locator", "#register", "action", "click")).getError().getMsg()
            .contains(PlaywrightKeywords.NO_BROWSER));
    }

    @Test
    public void everyActionActs() throws Exception {
        start();
        act("#double", "dblclick");
        expectEvent("dblclick");
        act("#menu", "click", "options", Map.of("button", "right"));
        expectEvent("contextmenu");
        act("#hovered", "hover");
        expectEvent("hover");
        act("#email", "focus");
        expectEvent("focus email");

        act("#name", "type", "value", "Bob");
        Assert.assertEquals("Bob", get("#name", "value").getString("value"));
        act("#name", "press", "value", "Enter");
        expectEvent("key Enter");
        act("#name", "clear");
        Assert.assertEquals("", get("#name", "value").getString("value"));

        act("#terms", "check");
        Assert.assertTrue(get("#terms", "checked").getBoolean("value"));
        act("#terms", "uncheck");
        Assert.assertFalse(get("#terms", "checked").getBoolean("value"));
        act("#country", "select", "value", "fr");
        Assert.assertEquals("fr", get("#country", "value").getString("value"));

        Path upload = Files.createTempFile("upload", ".txt");
        try {
            act("#file", "upload", "value", upload.toString());
            expectEvent("file " + upload.getFileName());
        } finally {
            Files.deleteIfExists(upload);
        }

        act("#source", "dragTo", "target", "#target");
        expectEvent("dropped");
        act("#far", "scrollIntoView");
        ok("Playwright_Expect", in("locator", "#far", "assertion", "visible", "options", Map.of("timeout", 1000)));
    }

    @Test
    public void getReadsProperties() throws Exception {
        start();
        Assert.assertEquals("Full name", get("text=Full name", "text").getString("value").trim());
        Assert.assertEquals("Your name", get("#name", "attribute", "name", "placeholder").getString("value"));
        Assert.assertFalse("no such attribute, no value",
            get("#name", "attribute", "name", "title").containsKey("value"));
        Assert.assertEquals(2, get("role=textbox", "count").getInt("value"));
        Assert.assertTrue(get("#register", "visible").getBoolean("value"));
        Assert.assertFalse(get("#result", "visible").getBoolean("value"));
        Assert.assertTrue(get("#register", "enabled").getBoolean("value"));
        Assert.assertFalse(get("#disabled", "enabled").getBoolean("value"));
    }

    @Test
    public void expectAssertsWithRetryAndNegation() throws Exception {
        start();
        ok("Playwright_Expect", in("locator", "#result", "assertion", "hidden"));
        ok("Playwright_Expect", in("locator", "#result", "assertion", "visible", "not", true));
        ok("Playwright_Expect", in("locator", "#disabled", "assertion", "enabled", "not", true));
        ok("Playwright_Expect", in("locator", "role=textbox", "assertion", "hasCount", "expected", "2"));
        ok("Playwright_Expect", in("locator", "#terms", "assertion", "checked", "not", true));
        ok("Playwright_Expect", in("locator", "#form", "assertion", "containsText", "expected", "accept the TERMS",
            "options", Map.of("ignoreCase", true)));
        act("#name", "fill", "value", "Ada");
        ok("Playwright_Expect", in("locator", "#name", "assertion", "hasValue", "expected", "Ada"));
        ok("Playwright_Expect", in("assertion", "hasTitle", "expected", "Register"));
        ok("Playwright_Expect", in("assertion", "hasURL", "expected", "/"));

        // An assertion that does not hold is a business error: the application did not behave as expected
        Output<JsonObject> failed = run("Playwright_Expect", in("locator", "#name", "assertion", "hasValue",
            "expected", "Bob", "options", Map.of("timeout", 500)));
        Assert.assertEquals(ErrorType.BUSINESS, failed.getError().getType());
        Assert.assertTrue(failed.getError().getMsg(), failed.getError().getMsg().contains("Bob"));
    }

    @Test
    public void pageActionsStayInTheApplication() throws Exception {
        start();
        // A leading '/' is relative to the application (/app/), not to the root of the server
        ok("Playwright_Page", in("action", "navigate", "value", "/account/profile.html"));
        ok("Playwright_Expect", in("assertion", "hasURL", "expected", "account/profile.html"));
        ok("Playwright_Expect", in("locator", "role=heading", "assertion", "hasText", "expected", "Your profile"));

        ok("Playwright_Page", in("action", "back"));
        ok("Playwright_Page", in("action", "waitForURL", "value", "/"));
        ok("Playwright_Page", in("action", "forward"));
        ok("Playwright_Page", in("action", "waitForURL", "value", "**/account/*"));
        ok("Playwright_Page", in("action", "reload", "options", Map.of("waitUntil", "domcontentloaded")));
        ok("Playwright_Page", in("action", "waitForLoadState", "value", "networkidle"));
        ok("Playwright_Page", in("action", "waitForLoadState"));

        for (String address : List.of("https://example.invalid/", "//example.invalid/x")) {
            String error = error("Playwright_Page", in("action", "navigate", "value", address));
            Assert.assertTrue(error, error.contains("not an address"));
        }
    }

    @Test
    public void actionNameRecordsAMeasureWithTheStatusOfTheOperation() throws Exception {
        start();
        Output<JsonObject> named = ok("Playwright_Action", in("locator", "#register", "action", "click",
            "Action_Name", "Submit registration"));
        Assert.assertEquals(1, measures(named).size());
        Measure measure = measures(named).get(0);
        Assert.assertEquals("Submit registration", measure.getName());
        Assert.assertEquals(Measure.Status.PASSED, measure.getStatus());
        Assert.assertEquals("click", measure.getData().get("action"));
        Assert.assertEquals("#register", measure.getData().get("locator"));

        // Without Action_Name, or with a blank one, no measure
        Assert.assertTrue(measures(ok("Playwright_Action", in("locator", "#register", "action", "click"))).isEmpty());
        Assert.assertTrue(measures(ok("Playwright_Action", in("locator", "#register", "action", "click",
            "Action_Name", "  "))).isEmpty());

        // An assertion that does not hold: a failed measure and a business error
        Output<JsonObject> failed = run("Playwright_Expect", in("locator", "#disabled", "assertion", "enabled",
            "options", Map.of("timeout", 300), "Action_Name", "Button available"));
        Assert.assertEquals(ErrorType.BUSINESS, failed.getError().getType());
        Assert.assertEquals(Measure.Status.FAILED, measures(failed).get(0).getStatus());

        // A selector matching several elements: a technical error, with a screenshot
        Output<JsonObject> broken = run("Playwright_Action", in("locator", "role=textbox", "action", "click",
            "Action_Name", "Click a field"));
        Assert.assertEquals(ErrorType.TECHNICAL, broken.getError().getType());
        Assert.assertEquals(Measure.Status.TECHNICAL_ERROR, measures(broken).get(0).getStatus());
        List<String> attachments = broken.getAttachments().stream().map(Attachment::getName)
            .collect(Collectors.toList());
        Assert.assertTrue(attachments.toString(), attachments.contains("screenshot.png"));
    }

    @Test
    public void anElementNotFoundInTimeIsABusinessError() throws Exception {
        start();
        Output<JsonObject> output = run("Playwright_Action", in("locator", "#missing", "action", "click",
            "options", Map.of("timeout", 300)));
        Assert.assertEquals(ErrorType.BUSINESS, output.getError().getType());
    }

    @Test
    public void inputsAreCheckedAgainstTheOperation() throws Exception {
        start();
        Assert.assertEquals("The action 'fill' of Playwright_Action needs the input 'value'.",
            error("Playwright_Action", in("locator", "#name", "action", "fill")));
        Assert.assertEquals("The input 'value' is not used by the action 'click' of Playwright_Action.",
            error("Playwright_Action", in("locator", "#name", "action", "click", "value", "x")));
        Assert.assertEquals("The input 'locator' is not used by the assertion 'hasTitle' of Playwright_Expect, "
                + "which takes: expected.",
            error("Playwright_Expect", in("locator", "#name", "assertion", "hasTitle", "expected", "Register")));
        Assert.assertTrue(error("Playwright_Action", in("locator", "#name", "action", "tap"))
            .startsWith("Unknown action 'tap'. Use one of: click, dblclick, hover, fill"));
        Assert.assertTrue(error("Playwright_Expect", in("locator", "role=textbox", "assertion", "hasCount",
            "expected", "two")).contains("expects a number"));

        String unknownOption = error("Playwright_Action", in("locator", "#name", "action", "click",
            "options", Map.of("buton", "right")));
        Assert.assertTrue(unknownOption, unknownOption.startsWith(
            "Unknown option 'buton' for the action 'click' of Playwright_Action. Allowed: button, clickCount"));
        String unknownValue = error("Playwright_Action", in("locator", "#name", "action", "click",
            "options", Map.of("button", "up")));
        Assert.assertTrue(unknownValue, unknownValue.contains("'up' is not a valid value for MouseButton"));
        String nested = error("Playwright_Action", in("locator", "#name", "action", "click",
            "options", Map.of("position", Map.of("x", 1, "z", 2))));
        Assert.assertTrue(nested, nested.startsWith("Unknown option 'position.z'"));
        Assert.assertEquals("The property 'count' of Playwright_Get takes no options.",
            error("Playwright_Get", in("locator", "#name", "property", "count", "options", Map.of("timeout", 1))));
    }

    @Test
    public void aFailedStartLeavesNoBrowserBehind() throws Exception {
        Assert.assertNotNull(run("Playwright_Start", in("applicationId", "down", "environmentId", "test")).getError());
        // The failed start stored nothing: the session can start again
        start();
        ok("Playwright_Expect", in("assertion", "hasTitle", "expected", "Register"));
    }

    @Test
    public void actionsOutsideASessionFail() throws Exception {
        Assert.assertEquals(PlaywrightKeywords.NO_BROWSER,
            run("Playwright_Action", in("locator", "#register", "action", "click")).getError().getMsg());
        Assert.assertNull(run("Playwright_Stop", "{}").getError());
    }

    @Test
    public void startRefusesATargetOfAnotherTool() throws Exception {
        String error = error("Playwright_Start", in("applicationId", "desk", "environmentId", "test"));
        Assert.assertTrue(error, error.contains("automated with 'oryon', not playwright"));
        Assert.assertTrue(error("Playwright_Start", in("applicationId", "shop", "environmentId", "prod"))
            .contains("does not support target environment 'prod'"));
    }

    @Test
    public void startTakesLaunchAndContextOptions() throws Exception {
        Map<String, Object> viewport = Map.of("viewportSize", Map.of("width", 800, "height", 600), "locale", "de-CH");
        ok("Playwright_Start", in("applicationId", "shop", "environmentId", "test",
            "launchOptions", Map.of("slowMo", 10, "args", List.of("--disable-gpu")), "contextOptions", viewport));
        ok("Playwright_Expect", in("locator", "#environment", "assertion", "hasText", "expected", "800x600 de-CH"));
        ok("Playwright_Stop", "{}");

        // null unsets an Optional option: the page then takes the size of the window
        Map<String, Object> noViewport = new java.util.HashMap<>();
        noViewport.put("viewportSize", null);
        ok("Playwright_Start", in("applicationId", "shop", "environmentId", "test", "contextOptions", noViewport));
        ok("Playwright_Stop", "{}");
    }

    @Test
    public void startRefusesWrongOptionsBeforeLaunching() throws Exception {
        String unknown = error("Playwright_Start", in("applicationId", "shop", "environmentId", "test",
            "launchOptions", Map.of("slowmo", 10)));
        Assert.assertTrue(unknown, unknown.startsWith("Unknown option 'slowmo' for Playwright_Start. Allowed: "));
        Assert.assertTrue(unknown, unknown.contains("slowMo"));
        String nested = error("Playwright_Start", in("applicationId", "shop", "environmentId", "test",
            "contextOptions", Map.of("viewportSize", Map.of("width", 800, "depth", 2))));
        Assert.assertTrue(nested, nested.startsWith("Unknown option 'viewportSize.depth'"));
        Assert.assertTrue(error("Playwright_Start", in("applicationId", "shop", "environmentId", "test",
            "contextOptions", Map.of("baseURL", "http://elsewhere/"))).contains("the registry gives the address"));
        Assert.assertTrue(error("Playwright_Start", in("applicationId", "shop", "environmentId", "test",
            "trace", "always")).contains("Use one of: off, on, retainOnFailure."));
        // Nothing was opened: the session can start
        start();
    }

    @Test
    public void stopAttachesTheTrace() throws Exception {
        ok("Playwright_Start", in("applicationId", "shop", "environmentId", "test", "trace", "on"));
        act("#name", "fill", "value", "Ada");
        Attachment trace = traceOf(ok("Playwright_Stop", "{}"));
        Assert.assertNotNull("a trace is attached", trace);
        Assert.assertEquals("Step opens it in its trace viewer", "application/vnd.step.playwright-trace+zip",
            trace.getMimeType());
        Assert.assertTrue("the trace records the action", traceEvents(trace).contains("Ada"));
    }

    @Test
    public void aStepFailingInTheMiddleIsInTheTraceOfStop() throws Exception {
        ok("Playwright_Start", in("applicationId", "shop", "environmentId", "test", "trace", "on"));
        act("#name", "fill", "value", "Before the failure");
        Output<JsonObject> failed = run("Playwright_Expect", in("locator", "#result", "assertion", "visible",
            "options", Map.of("timeout", 200)));
        Assert.assertEquals(ErrorType.BUSINESS, failed.getError().getType());
        Assert.assertEquals(PlaywrightKeywords.SCREENSHOT_MIME_TYPE,
            attachment(failed, PlaywrightKeywords.SCREENSHOT_ATTACHMENT).getMimeType());
        act("#name", "fill", "value", "After the failure");

        // As in an after: Stop still runs, and its trace covers the whole session, the failure included
        String events = traceEvents(traceOf(ok("Playwright_Stop", "{}")));
        Assert.assertTrue(events.contains("Before the failure"));
        Assert.assertTrue("the failed assertion is recorded with its error",
            events.contains("\"method\":\"expect\"") && events.contains("\"error\":{\"message\":\"Expect failed"));
        Assert.assertTrue(events.contains("After the failure"));
    }

    @Test
    public void aFailedStartAttachesItsTrace() throws Exception {
        Output<JsonObject> failed = run("Playwright_Start", in("applicationId", "down", "environmentId", "test",
            "trace", "retainOnFailure"));
        Assert.assertNotNull(failed.getError());
        Attachment trace = traceOf(failed);
        Assert.assertNotNull("no Playwright_Stop will run: the start attaches its trace", trace);
        Assert.assertEquals(PlaywrightKeywords.TRACE_MIME_TYPE, trace.getMimeType());
        Assert.assertTrue(traceEvents(trace).contains("localhost:1"));
        Assert.assertNotNull(attachment(failed, PlaywrightKeywords.SCREENSHOT_ATTACHMENT));
    }

    @Test
    public void withoutDebugAPassingKeywordHasNoScreenshot() throws Exception {
        start();
        Assert.assertNull(screenshotOf(ok("Playwright_Get", in("locator", "#name", "property", "value"))));
    }

    @Test
    public void theDebugParameterAttachesAScreenshotToEveryOperationKeyword() throws Exception {
        Map<String, String> debug = new java.util.HashMap<>(Map.of(PlaywrightKeywords.DEBUG_PARAMETER, "true"));
        Output<JsonObject> started = context.run("Playwright_Start", in("applicationId", "shop", "environmentId",
            "test"), debug);
        Assert.assertNull("not Playwright_Start", started.getError());
        Assert.assertNull(screenshotOf(started));
        for (String[] call : new String[][] {
            {"Playwright_Action", in("locator", "#name", "action", "fill", "value", "Ada")},
            {"Playwright_Get", in("locator", "#name", "property", "value")},
            {"Playwright_Expect", in("locator", "#name", "assertion", "hasValue", "expected", "Ada")},
            {"Playwright_Page", in("action", "reload")}}) {
            Output<JsonObject> output = context.run(call[0], call[1], debug);
            Assert.assertNull(call[0], output.getError());
            Attachment screenshot = screenshotOf(output);
            Assert.assertNotNull(call[0] + " has a screenshot", screenshot);
            Assert.assertEquals(PlaywrightKeywords.SCREENSHOT_MIME_TYPE, screenshot.getMimeType());
        }
        Assert.assertNull("not Playwright_Stop", screenshotOf(context.run("Playwright_Stop", "{}", debug)));
    }

    @Test
    public void theDebugInputOverridesTheParameter() throws Exception {
        start();
        Assert.assertNotNull("on by input", screenshotOf(ok("Playwright_Get", in("locator", "#name", "property",
            "value", "debug", true))));
        Output<JsonObject> off = context.run("Playwright_Get", in("locator", "#name", "property", "value", "debug",
            false), new java.util.HashMap<>(Map.of(PlaywrightKeywords.DEBUG_PARAMETER, "true")));
        Assert.assertNull(off.getError());
        Assert.assertNull("off by input", screenshotOf(off));
    }

    @Test
    public void aFailedKeywordInDebugHasOneScreenshot() throws Exception {
        start();
        Output<JsonObject> failed = run("Playwright_Expect", in("locator", "#result", "assertion", "visible",
            "options", Map.of("timeout", 200), "debug", true));
        Assert.assertNotNull(failed.getError());
        Assert.assertEquals(1, failed.getAttachments().stream()
            .filter(a -> PlaywrightKeywords.SCREENSHOT_ATTACHMENT.equals(a.getName())).count());
    }

    private static Attachment screenshotOf(Output<JsonObject> output) {
        return attachment(output, PlaywrightKeywords.SCREENSHOT_ATTACHMENT);
    }

    // ---- frames ---------------------------------------------------------------------------------------------------

    @Test
    public void theFrameInputReachesAnElementInAnIframe() throws Exception {
        start();
        act("#code", "fill", "frame", "#checkout", "value", "A-42");
        Assert.assertEquals("A-42", get("#code", "value", "frame", "iframe[name=\"checkout\"]").getString("value"));
        ok("Playwright_Expect", in("locator", "#code", "frame", "#checkout", "assertion", "hasValue", "expected",
            "A-42"));
        Assert.assertTrue("not found outside the iframe", error("Playwright_Get", in("locator", "#code",
            "property", "value", "options", Map.of("timeout", 300))).contains("Timeout"));
    }

    @Test
    public void nestedIframesAreAListOuterFirst() throws Exception {
        start();
        Assert.assertEquals("1234", get("#pin", "value", "frame", "[\"#checkout\", \"#inner\"]")
            .getString("value"));
    }

    @Test
    public void theFrameInputNeedsALocator() throws Exception {
        start();
        Assert.assertTrue(error("Playwright_Expect", in("assertion", "hasTitle", "expected", "Register", "frame",
            "#checkout")).contains("'frame' is used with a locator"));
    }

    // ---- tabs -----------------------------------------------------------------------------------------------------

    @Test
    public void switchTabFollowsATabOpenedByTheApplication() throws Exception {
        start();
        act("#help-link", "click");
        page("switchTab", "last");
        ok("Playwright_Expect", in("assertion", "hasTitle", "expected", "Help center"));
        Assert.assertEquals("How can we help?", get("#help", "text").getString("value"));

        page("switchTab", "first");
        ok("Playwright_Expect", in("assertion", "hasTitle", "expected", "Register"));
        page("switchTab", "Help");
        ok("Playwright_Expect", in("assertion", "hasTitle", "expected", "Help center"));
        page("switchTab", "1");
        ok("Playwright_Expect", in("assertion", "hasTitle", "expected", "Register"));
        page("switchTab", "**/help.html");
        page("closeTab", null);
        ok("Playwright_Expect", in("assertion", "hasTitle", "expected", "Register"));
        Assert.assertTrue(error("Playwright_Page", in("action", "closeTab")).contains("last tab"));
    }

    @Test
    public void aTabClosedByTheApplicationGoesBackToThePreviousOne() throws Exception {
        start();
        act("#help-link", "click");
        page("switchTab", "last");
        act("#closeMe", "click");
        ok("Playwright_Expect", in("assertion", "hasTitle", "expected", "Register"));
    }

    @Test
    public void aTabThatDoesNotOpenIsABusinessError() throws Exception {
        start();
        Output<JsonObject> output = run("Playwright_Page", in("action", "switchTab", "value", "last", "options",
            Map.of("timeout", 300)));
        Assert.assertEquals(ErrorType.BUSINESS, output.getError().getType());
        Assert.assertTrue(output.getError().getMsg(), output.getError().getMsg().contains("1: 'Register'"));
    }

    // ---- console and timeout --------------------------------------------------------------------------------------

    @Test
    public void aFailureAttachesTheConsoleAndNamesThePage() throws Exception {
        start();
        act("#broken", "click");
        Output<JsonObject> failed = run("Playwright_Expect", in("locator", "#result", "assertion", "visible",
            "options", Map.of("timeout", 300)));
        Assert.assertTrue(failed.getError().getMsg(), failed.getError().getMsg().contains("On the page 'Register' ("));
        Attachment console = attachment(failed, PlaywrightKeywords.CONSOLE_ATTACHMENT);
        Assert.assertNotNull("console.log attached", console);
        Assert.assertEquals(PlaywrightKeywords.CONSOLE_MIME_TYPE, console.getMimeType());
        String log = new String(step.grid.io.AttachmentHelper.hexStringToByteArray(console.getHexContent()),
            StandardCharsets.UTF_8);
        Assert.assertTrue(log, log.contains("[tab 1] error: Something broke"));
        Assert.assertTrue(log, log.contains("[tab 1] pageerror: ") && log.contains("Boom"));
    }

    @Test
    public void theTimeoutOfStartIsTheDefaultOfTheActions() throws Exception {
        ok("Playwright_Start", in("applicationId", "shop", "environmentId", "test", "timeout", 500));
        long started = System.nanoTime();
        Output<JsonObject> failed = run("Playwright_Action", in("locator", "#missing", "action", "click"));
        Assert.assertEquals(ErrorType.BUSINESS, failed.getError().getType());
        Assert.assertTrue("waited 500 ms, not 30 s", System.nanoTime() - started < 5_000_000_000L);
        Assert.assertTrue(failed.getError().getMsg(), failed.getError().getMsg().contains("500ms"));
    }

    private void page(String action, String value) throws Exception {
        ok("Playwright_Page", value == null ? in("action", action) : in("action", action, "value", value));
    }

    /** The events of a trace: the text of the .trace entries of its zip. */
    private static String traceEvents(Attachment trace) throws Exception {
        StringBuilder events = new StringBuilder();
        try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(
            step.grid.io.AttachmentHelper.hexStringToByteArray(trace.getHexContent())))) {
            for (java.util.zip.ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                if (entry.getName().endsWith(".trace")) {
                    events.append(new String(zip.readAllBytes(), StandardCharsets.UTF_8));
                }
            }
        }
        return events.toString();
    }

    @Test
    public void aTraceRetainedOnFailureIsAttachedOnlyAfterAFailure() throws Exception {
        ok("Playwright_Start", in("applicationId", "shop", "environmentId", "test", "trace", "retainOnFailure"));
        act("#name", "fill", "value", "Ada");
        Assert.assertNull("nothing failed: no trace", traceOf(ok("Playwright_Stop", "{}")));

        ok("Playwright_Start", in("applicationId", "shop", "environmentId", "test", "trace", "retainOnFailure"));
        Assert.assertNotNull(run("Playwright_Expect", in("locator", "#result", "assertion", "visible",
            "options", Map.of("timeout", 200))).getError());
        Assert.assertNotNull("a keyword failed: the trace is kept", traceOf(ok("Playwright_Stop", "{}")));
    }

    @Test
    public void stopAttachesTheVideo() throws Exception {
        Path videos = Files.createTempDirectory("videos");
        try {
            ok("Playwright_Start", in("applicationId", "shop", "environmentId", "test",
                "contextOptions", Map.of("recordVideoDir", videos.toString())));
            act("#name", "fill", "value", "Ada");
            Attachment video = attachment(ok("Playwright_Stop", "{}"), PlaywrightKeywords.VIDEO_ATTACHMENT);
            Assert.assertNotNull("a video is attached", video);
            Assert.assertEquals(PlaywrightKeywords.VIDEO_MIME_TYPE, video.getMimeType());
            try (java.util.stream.Stream<Path> left = Files.list(videos)) {
                Assert.assertEquals("the attached video is deleted from the agent", 0, left.count());
            }
        } finally {
            Files.deleteIfExists(videos);
        }
    }

    private static Attachment traceOf(Output<JsonObject> stopped) {
        return attachment(stopped, PlaywrightKeywords.TRACE_ATTACHMENT);
    }

    private static Attachment attachment(Output<JsonObject> output, String name) {
        return output.getAttachments() == null ? null : output.getAttachments().stream()
            .filter(a -> name.equals(a.getName())).findFirst().orElse(null);
    }
}
