package ch.exense.step.library.playwright;

/**
 * The input schemas of the Playwright keywords, given to Step by {@code @Keyword(schema = ...)}: the enums of the
 * operations, which the Step plan editor shows as drop-down lists, and the description of each input, which it shows
 * as their tooltips. PlaywrightKeywordsSchemaTest checks them against the operation enums.
 */
final class KeywordSchemas {

    private KeywordSchemas() {
    }

    static final String START = """
        {
          "type": "object",
          "properties": {
            "applicationId": {
              "type": "string",
              "description": "The id of the application in the application registry."
            },
            "environmentId": {
              "type": "string",
              "description": "The id of the target environment of the application in the application registry."
            },
            "launchOptions": {
              "type": "object",
              "description": "Options of the Playwright browser launch, e.g. {\\"slowMo\\": 500} to slow each operation down by 500 ms, {\\"headless\\": false} to show the browser, or {\\"args\\": [\\"--window-size=1920,1080\\"]}. The browser itself is chosen by the registry. An unknown option fails with the allowed ones."
            },
            "contextOptions": {
              "type": "object",
              "description": "Options of the Playwright browser context, e.g. {\\"viewportSize\\": {\\"width\\": 1920, \\"height\\": 1080}} for the size of the page, {\\"locale\\": \\"de-CH\\", \\"timezoneId\\": \\"Europe/Zurich\\"}, or {\\"recordVideoDir\\": \\"videos\\"} to record a video, which Playwright_Stop attaches as video.webm. baseURL and httpCredentials are refused. An unknown option fails with the allowed ones."
            },
            "trace": {
              "type": "string",
              "enum": [
                "off",
                "on",
                "retainOnFailure"
              ],
              "description": "Records a Playwright trace of the session, which Playwright_Stop attaches as trace.zip: off (the default), on (always attached) or retainOnFailure (attached only if a Playwright keyword failed). Open it with npx playwright show-trace trace.zip or on trace.playwright.dev."
            },
            "timeout": {
              "type": "number",
              "description": "How long actions, reads and page actions wait by default, in milliseconds: 30000 if not given, 0 for no limit. The timeout option of a step overrides it. Assertions keep their own default of 5000."
            }
          },
          "required": [
            "applicationId",
            "environmentId"
          ]
        }""";

    static final String STOP = """
        {
          "type": "object",
          "properties": {},
          "required": []
        }""";

    static final String ACTION = """
        {
          "type": "object",
          "properties": {
            "locator": {
              "type": "string",
              "description": "The Playwright selector of the element, e.g. role=button[name=\\"Register\\"]. It must match a single element."
            },
            "action": {
              "type": "string",
              "enum": [
                "click",
                "dblclick",
                "hover",
                "fill",
                "type",
                "press",
                "check",
                "uncheck",
                "select",
                "clear",
                "focus",
                "scrollIntoView",
                "upload",
                "dragTo"
              ],
              "description": "The action to perform on the element."
            },
            "frame": {
              "type": "string",
              "description": "The Playwright selector of the iframe holding the element, e.g. iframe[name=\\"payment\\"]. For nested iframes, a JSON list of their selectors, outermost first: [\\"#outer\\", \\"#inner\\"]. The locator is then looked up inside that iframe."
            },
            "value": {
              "type": "string",
              "description": "Required by fill (the text replacing the content), type (the text typed key by key), press (a key such as Enter or Control+A), select (the value or label of the option) and upload (the path of the file on the agent). Not used by the other actions."
            },
            "target": {
              "type": "string",
              "description": "Required by dragTo: the Playwright selector of the element to drop onto. Not used by the other actions."
            },
            "options": {
              "type": "object",
              "description": "Options of the Playwright method of the action, e.g. {\\"timeout\\": 5000} or for click {\\"button\\": \\"right\\", \\"modifiers\\": [\\"Control\\"]}. An unknown option fails with the allowed ones."
            },
            "Action_Name": {
              "type": "string",
              "description": "If given, the name of a custom measure recorded around the action. No measure is recorded without it."
            },
            "debug": {
              "type": "boolean",
              "description": "If true, attaches a screenshot of the page after the keyword, whatever its status. Overrides the playwright_debug parameter for this keyword."
            }
          },
          "required": [
            "locator",
            "action"
          ]
        }""";

    static final String GET = """
        {
          "type": "object",
          "properties": {
            "locator": {
              "type": "string",
              "description": "The Playwright selector of the element, e.g. #result. Except for count, it must match a single element."
            },
            "property": {
              "type": "string",
              "enum": [
                "text",
                "value",
                "attribute",
                "count",
                "visible",
                "enabled",
                "checked"
              ],
              "description": "The property to read: the visible text, the value of a field, an attribute, the number of matching elements, or whether the element is visible, enabled or checked."
            },
            "frame": {
              "type": "string",
              "description": "The Playwright selector of the iframe holding the element, e.g. iframe[name=\\"payment\\"]. For nested iframes, a JSON list of their selectors, outermost first: [\\"#outer\\", \\"#inner\\"]. The locator is then looked up inside that iframe."
            },
            "name": {
              "type": "string",
              "description": "Required by attribute: the name of the attribute. Not used by the other properties."
            },
            "options": {
              "type": "object",
              "description": "Options of the Playwright method of the property, e.g. {\\"timeout\\": 5000}. An unknown option fails with the allowed ones."
            },
            "Action_Name": {
              "type": "string",
              "description": "If given, the name of a custom measure recorded around the read. No measure is recorded without it."
            },
            "debug": {
              "type": "boolean",
              "description": "If true, attaches a screenshot of the page after the keyword, whatever its status. Overrides the playwright_debug parameter for this keyword."
            }
          },
          "required": [
            "locator",
            "property"
          ]
        }""";

    static final String EXPECT = """
        {
          "type": "object",
          "properties": {
            "locator": {
              "type": "string",
              "description": "Required by the element assertions: the Playwright selector of the element. Not used by hasURL and hasTitle."
            },
            "assertion": {
              "type": "string",
              "enum": [
                "hasText",
                "containsText",
                "hasValue",
                "hasCount",
                "visible",
                "hidden",
                "enabled",
                "checked",
                "hasURL",
                "hasTitle"
              ],
              "description": "The assertion to verify, retrying until it holds."
            },
            "frame": {
              "type": "string",
              "description": "The Playwright selector of the iframe holding the element, e.g. iframe[name=\\"payment\\"]. For nested iframes, a JSON list of their selectors, outermost first: [\\"#outer\\", \\"#inner\\"]. The locator is then looked up inside that iframe. Element assertions only."
            },
            "expected": {
              "type": "string",
              "description": "Required by hasText, containsText, hasValue, hasCount (a number), hasURL (a path relative to the address of the application) and hasTitle. Not used by the other assertions."
            },
            "not": {
              "type": "boolean",
              "description": "If true, the assertion must not hold. False by default."
            },
            "options": {
              "type": "object",
              "description": "Options of the Playwright assertion, e.g. {\\"timeout\\": 10000} or for hasText {\\"ignoreCase\\": true}. An unknown option fails with the allowed ones."
            },
            "Action_Name": {
              "type": "string",
              "description": "If given, the name of a custom measure recorded around the assertion. No measure is recorded without it."
            },
            "debug": {
              "type": "boolean",
              "description": "If true, attaches a screenshot of the page after the keyword, whatever its status. Overrides the playwright_debug parameter for this keyword."
            }
          },
          "required": [
            "assertion"
          ]
        }""";

    static final String PAGE = """
        {
          "type": "object",
          "properties": {
            "action": {
              "type": "string",
              "enum": [
                "navigate",
                "back",
                "forward",
                "reload",
                "waitForURL",
                "waitForLoadState",
                "switchTab",
                "closeTab"
              ],
              "description": "The action to perform on the page."
            },
            "value": {
              "type": "string",
              "description": "Required by navigate (a path relative to the address of the application, never an address) and waitForURL (such a path, or a glob pattern such as **/account/*). Optional for waitForLoadState (load by default, domcontentloaded or networkidle). Required by switchTab: first, last (the tab opened last, other than the current one), a position counted from 1, or a part of the title, a glob pattern or a path of the address of the tab."
            },
            "options": {
              "type": "object",
              "description": "Options of the Playwright method of the action, e.g. {\\"timeout\\": 30000} or for navigate {\\"waitUntil\\": \\"networkidle\\"}. An unknown option fails with the allowed ones."
            },
            "Action_Name": {
              "type": "string",
              "description": "If given, the name of a custom measure recorded around the action. No measure is recorded without it."
            },
            "debug": {
              "type": "boolean",
              "description": "If true, attaches a screenshot of the page after the keyword, whatever its status. Overrides the playwright_debug parameter for this keyword."
            }
          },
          "required": [
            "action"
          ]
        }""";
}
