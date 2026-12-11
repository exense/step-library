# step-library-kw-playwright

Step keywords that drive a web application in a browser with [Playwright for Java](https://playwright.dev/java/) (1.63).

The library has six keywords:

| Keyword | Does |
|---|---|
| [`Playwright_Start`](#playwright_start) | Opens the application in a browser, as the application registry describes it |
| [`Playwright_Stop`](#playwright_stop) | Closes the browser, and attaches the trace and video if they were recorded |
| [`Playwright_Action`](#playwright_action) | Acts on an element: click, fill, select, upload… |
| [`Playwright_Get`](#playwright_get) | Reads a property of an element: text, value, attribute… |
| [`Playwright_Expect`](#playwright_expect) | Asserts on an element or on the page, retrying until it holds |
| [`Playwright_Page`](#playwright_page) | Acts on the page: navigate, back, reload, wait, switch tabs… |

The four last keywords each cover a family of operations, selected by an enum input (`action`, `property` or `assertion`). The Step plan editor shows that input as a drop-down list.

A plan never holds the address of the application. `Playwright_Start` takes an application and an environment of the [application registry](#the-application-registry), which gives the address and the browser.

- [Quick start](#quick-start)
- [Packaging](#packaging)
- [The application registry](#the-application-registry)
- [Plan structure](#plan-structure)
- [Playwright_Start](#playwright_start)
- [Playwright_Stop](#playwright_stop)
- [Playwright_Action](#playwright_action)
- [Playwright_Get](#playwright_get)
- [Playwright_Expect](#playwright_expect)
- [Playwright_Page](#playwright_page)
- [Frames](#frames)
- [Tabs](#tabs)
- [Selectors](#selectors)
- [The options input](#the-options-input)
- [Measures: Action_Name](#measures-action_name)
- [Debug screenshots](#debug-screenshots)
- [Errors, screenshots and timing](#errors-screenshots-and-timing)
- [Browsers on the agent](#browsers-on-the-agent)
- [Not supported yet](#not-supported-yet)

## Quick start

```yaml
plans:
  - name: "Search the shop"
    root:
      testCase:
        children:
          - sequence:
              before:
                steps:
                  - callKeyword:
                      nodeName: "Open the shop"
                      keyword: "Playwright_Start"
                      inputs:
                        - applicationId: "opencart"
                        - environmentId: "${env}"
              children:
                - callKeyword:
                    nodeName: "Enter the search term"
                    keyword: "Playwright_Action"
                    inputs:
                      - locator: 'role=textbox[name="Search"]'
                      - action: "fill"
                      - value: "MacBook"
                - callKeyword:
                    nodeName: "Search"
                    keyword: "Playwright_Action"
                    inputs:
                      - locator: 'role=textbox[name="Search"]'
                      - action: "press"
                      - value: "Enter"
                - callKeyword:
                    nodeName: "Results shown"
                    keyword: "Playwright_Expect"
                    inputs:
                      - assertion: "hasTitle"
                      - expected: "Search - MacBook"
              after:
                steps:
                  - callKeyword:
                      nodeName: "Close the shop"
                      keyword: "Playwright_Stop"
```

A complete plan, which passed on a Step agent, is in [`step-plans/opencart`](step-plans/opencart).

## Packaging

The build produces two artifacts:

| Artifact | Holds | Use |
|---|---|---|
| `step-library-kw-playwright-<version>.jar` | The keywords and the Playwright driver for every platform (about 200 MB), and their declarations in `automation-package.yaml` | To copy into the package of the plans |
| `step-library-kw-playwright-<version>-automation-package.jar` (classifier `automation-package`) | At its root, the declarations and the jar, renamed `step-library-kw-playwright.jar` | To deploy the keywords on their own |

**Deployed on their own.** Upload `step-library-kw-playwright-<version>-automation-package.jar` as an automation package, or give Step its Maven coordinate, `mvn:ch.exense.step.library:step-library-kw-playwright:<version>:automation-package:jar`. Its six keywords, with their full schemas, are then available to every plan of the project. Do not upload the plain jar: its declarations name `step-library-kw-playwright.jar` as their `scriptFile`, which a jar alone does not hold, and Step would also register its `@Keyword` methods a second time.

**Copied into the package of the plans,** which keeps that package self-contained. The package then holds:

- `step-library-kw-playwright.jar` at its root: the jar, renamed.
- In its `automation-package.yaml`, under `keywords:`, the declarations of the jar's `automation-package.yaml`, copied unchanged. The schemas list the enums, so the plan editor shows drop-down lists and the description of each input.

The [OpenCart examples](step-plans/opencart) are packaged this way. The Step MCP tool `step_add_keyword_library` with `library: playwright` does both: it downloads the jar and copies the declarations it reads from it.

## The application registry

`Playwright_Start` resolves its target with the application registry of the agent that executes it. The agent needs two environment variables:

| Variable | Value |
|---|---|
| `STEP_APPLICATION_REGISTRY_FILE` | The path of the registry file |
| `STEP_APPLICATION_LAUNCH_PROFILE` | The launch profile of this agent, one declared by the target |

A target automated with Playwright:

```yaml
schemaVersion: 1
revision: "2026-12-10.1"
applications:
  opencart:
    displayName: "OpenCart"
    environments:
      demo:
        displayName: "Demo"
        sutUrl: "https://opencart.example.com"
        classification:
          criticality: "test"
          dataSensitivity: "synthetic"
          allowedActivities: ["record", "explore", "functional"]
        automation:
          tool: "playwright"
          settings:
            browser: "chromium"   # chromium (default), firefox or webkit
            headless: true        # true (default) or false
        launchProfiles:
          step-agent:
            os: "linux"
```

- `automation.tool` must be `playwright`. `Playwright_Start` refuses a target automated with another tool.
- `sutUrl` is the address `Playwright_Start` opens. Every path given to `Playwright_Page` and `Playwright_Expect` is resolved against it.
- `automation.settings.browser` chooses the browser. A plan cannot change it.
- `automation.settings.headless` is the default of the launch option `headless`, which a plan can override.

With the Step Helm chart, the registry can be mounted from the pool's ConfigMap (`extraConfigMaps`, `extraVolumeMounts` and `extraEnvVars` of the agent pool).

## Plan structure

Every call of a Playwright keyword must run in the same Step session as the `Playwright_Start` that opened the browser. The browser lives in that session.

- **A `testCase` runs its children in a session.** A functional test needs no `session` control. Elsewhere, such as in a `threadGroup`, wrap the calls in a `session` control.
- **Put `Playwright_Start` in the `before` and `Playwright_Stop` in the `after` of a `sequence` inside the test case,** as in the [quick start](#quick-start). The `after` runs even when a step fails or the execution is aborted, so the browser is always closed, and the trace and video are always attached.
- **Never put them in the `before` or `after` of the `testCase` or `session` itself.** These run outside its session: the steps would fail with "No browser in this session".

The browser is also closed when the session ends without `Playwright_Stop`. The trace and video are then lost, since only a keyword can attach them.

## Playwright_Start

Opens the target of the registry in a browser and keeps it in the Step session.

| Input | Type | Required | Description |
|---|---|---|---|
| `applicationId` | string | yes | The id of the application in the registry |
| `environmentId` | string | yes | The id of its environment, usually a Step parameter: `"${env}"` |
| `launchOptions` | object | no | [Launch options](#launch-options): slowMo, headless, browser arguments… |
| `contextOptions` | object | no | [Context options](#context-options): page size, locale, time zone, video… |
| `trace` | enum | no | [Trace](#trace) recording: `off` (default), `on` or `retainOnFailure` |
| `timeout` | number | no | How long actions, reads and page actions wait by default, in milliseconds: 30000 if not given, `0` for no limit. The `timeout` option of a step overrides it. Assertions keep their default of 5000 |

| Output | Description |
|---|---|
| `target` | The resolved target, `application/environment` |
| `launchProfile` | The launch profile of the agent |
| `registryRevision` | The revision of the registry that resolved the target |

The inputs are checked before anything is launched. An unknown option, a wrong enum value or a refused option fails at once and names the allowed ones. `Playwright_Start` fails if a browser is already open in the session. A failed start leaves no browser behind.

### Launch options

`launchOptions` takes the options of [`BrowserType.launch`](https://playwright.dev/java/docs/api/class-browsertype#browser-type-launch):

| Option | Type | Description |
|---|---|---|
| `headless` | boolean | `false` shows the browser window. The default comes from the registry, otherwise `true`. The agent needs a display: Xvfb on Linux |
| `slowMo` | number | Slows each Playwright operation down by this many milliseconds, to watch a run or to tame a fast page |
| `args` | list of strings | Extra browser arguments, such as `["--window-size=1920,1080"]` or `["--start-maximized"]` (Chromium) |
| `channel` | string | A branded browser installed on the agent instead of the bundled one: `chrome`, `chrome-beta`, `msedge`… (Chromium only) |
| `executablePath` | string | The browser executable on the agent, instead of the bundled one |
| `timeout` | number | Milliseconds to wait for the browser to start. Default 30000 |
| `proxy` | object | `{"server": "http://proxy:3128", "bypass": ".internal.example.com"}`. It may take `username` and `password`, which belong in protected Step parameters, never in the plan |
| `downloadsPath` | string | The directory on the agent for downloaded files |
| `tracesDir` | string | The directory on the agent where Playwright writes traces while recording them |
| `env` | object | Environment variables of the browser process |
| `chromiumSandbox` | boolean | Enables the Chromium sandbox. Default `false` |
| `firefoxUserPrefs` | object | Firefox preferences |
| `ignoreDefaultArgs` | list of strings | Default browser arguments to leave out |
| `ignoreAllDefaultArgs` | boolean | Leaves out all default browser arguments: dangerous |
| `handleSIGINT`, `handleSIGTERM`, `handleSIGHUP` | boolean | Whether the browser closes on these signals. Default `true` |
| `artifactsDir` | string | The directory on the agent for Playwright's artifacts |

The browser itself (`chromium`, `firefox` or `webkit`) is chosen by the registry, not by the plan.

### Context options

`contextOptions` takes the options of [`Browser.newContext`](https://playwright.dev/java/docs/api/class-browser#browser-new-context), which apply to the page of the session:

| Option | Type | Description |
|---|---|---|
| `viewportSize` | object or null | The size of the page in pixels, `{"width": 1920, "height": 1080}`. Default 1280 × 720. `null` lets the page take the size of the window |
| `screenSize` | object | The screen size the page sees in `window.screen`, `{"width": …, "height": …}` |
| `deviceScaleFactor` | number | Device pixels per CSS pixel, such as `2` for a high-density screen |
| `isMobile` | boolean | Mobile behaviour: the meta viewport tag is honoured (not in Firefox) |
| `hasTouch` | boolean | The page supports touch events |
| `userAgent` | string | The user agent string |
| `locale` | string | The language of the browser, such as `de-CH`: `navigator.language`, the `Accept-Language` header, number and date formats |
| `timezoneId` | string | The time zone, such as `Europe/Zurich` |
| `geolocation` | object | `{"latitude": 46.95, "longitude": 7.45, "accuracy": 10}`. Needs the `geolocation` permission |
| `permissions` | list of strings | Permissions granted to the page, such as `["geolocation", "clipboard-read"]` |
| `colorScheme` | enum or null | `light`, `dark` or `no_preference` |
| `reducedMotion` | enum or null | `reduce` or `no_preference` |
| `forcedColors` | enum or null | `active` or `none` |
| `contrast` | enum or null | `more` or `no_preference` |
| `javaScriptEnabled` | boolean | `false` disables JavaScript |
| `offline` | boolean | Emulates a network outage |
| `extraHTTPHeaders` | object | Headers sent with every request, such as `{"X-Test-Run": "nightly"}` |
| `ignoreHTTPSErrors` | boolean | Accepts invalid certificates, such as self-signed ones on a test environment |
| `bypassCSP` | boolean | Bypasses the Content-Security-Policy of the page |
| `acceptDownloads` | boolean | Whether downloads are accepted. Default `true` |
| `serviceWorkers` | enum | `allow` (default) or `block` |
| `strictSelectors` | boolean | Strict mode for every selector. Already the case for the element operations |
| `storageState` | string | Cookies and local storage to start with, as the JSON Playwright saves |
| `storageStatePath` | string | The same, from a file on the agent |
| `proxy` | object | A proxy for this context, as in the launch options |
| `clientCertificates` | list of objects | TLS client certificates: see the Playwright documentation |
| `recordVideoDir` | string | Records a [video](#video) of the session into this directory on the agent |
| `recordVideoSize` | object | The size of the video, `{"width": 1280, "height": 720}`. Default: the viewport, scaled down to fit 800 × 800 |
| `recordHarPath` | string | Records the network traffic as a HAR file at this path on the agent. Written on closing, and not attached |
| `recordHarMode`, `recordHarContent`, `recordHarOmitContent`, `recordHarUrlFilter` | | How the HAR file is recorded: see the Playwright documentation |

Two options are refused:

- `baseURL`: the registry gives the address of the application.
- `httpCredentials`: credentials do not belong in a plan.

Enum values ignore case, so `dark`, `DARK` and `Dark` are the same. `null` unsets an option whose default is not empty, which only the options marked "or null" accept. A file path is relative to the working directory of the agent.

### Window size

The size of the page is the **viewport**, set by `contextOptions.viewportSize`, 1280 × 720 by default. It applies with or without a visible window: a headless run renders exactly that size.

```yaml
- contextOptions: {viewportSize: {width: 1920, height: 1080}}
```

To have the page follow the window of a visible browser instead, unset the viewport and size the window:

```yaml
- launchOptions: {headless: false, args: ["--window-size=1920,1080"]}
- contextOptions: {viewportSize: null}
```

### slowMo

`launchOptions.slowMo` waits this many milliseconds before each Playwright operation. It helps to follow a visible run, or to tell whether a failure comes from the page being too fast for the test:

```yaml
- launchOptions: {headless: false, slowMo: 500}
```

Keep it out of performance plans: it adds to every measured time.

### Trace

A [Playwright trace](https://playwright.dev/java/docs/trace-viewer) records each operation of the session. For each one, it holds a screenshot, the DOM before and after, the console and the network.

| `trace` | Recorded | Attached by `Playwright_Stop` as `trace.zip` |
|---|---|---|
| `off` (default) | no | |
| `on` | yes | always |
| `retainOnFailure` | yes | only if a Playwright keyword of the session failed |

```yaml
- callKeyword:
    keyword: "Playwright_Start"
    inputs:
      - applicationId: "opencart"
      - environmentId: "${env}"
      - trace: "retainOnFailure"
```

- **Write the values in quotes.** YAML reads an unquoted `on` or `off` as a boolean. `true` and `false` are accepted as `on` and `off` all the same.
- **Open the attachment in Step:** `trace.zip` is attached with the MIME type `application/vnd.step.playwright-trace+zip`, so Step opens it in its embedded Playwright trace viewer. Outside Step, use `npx playwright show-trace trace.zip`, or drop the file on [trace.playwright.dev](https://trace.playwright.dev), where it stays in the browser.
- **A step failing in the middle is in the trace.** Recording goes on after a failure. The trace attached by `Playwright_Stop` covers the whole session: the steps before, the failed operation with its error, and any step after it.
- **Put `Playwright_Stop` in an `after`** (see [Plan structure](#plan-structure)). A failed step stops the steps that follow it, `Playwright_Stop` included, unless it is in an `after`, which runs anyway, even when the execution is aborted. Without it, the browser is closed when the session ends and the trace is lost.
- **A failed `Playwright_Start`** attaches its own trace, if one is recorded, and a screenshot, since no `Playwright_Stop` will follow.
- **What counts as a failure for `retainOnFailure`** is a Playwright keyword that failed. A Step `assert` on the output of `Playwright_Get` is not a Playwright keyword: use `Playwright_Expect` for checks that should keep the trace.
- **A trace costs time and space:** it adds a little time to each operation and makes an attachment of a few MB. Prefer `retainOnFailure` to `on` for regular runs, and keep traces out of load tests.

### Video

```yaml
- contextOptions: {recordVideoDir: "videos", recordVideoSize: {width: 1280, height: 720}}
```

The session is recorded into that directory on the agent, one video per tab: `Playwright_Stop` attaches that of the first tab. `Playwright_Stop` attaches the video as `video.webm` (`video/webm`, which Step plays in its viewer) and deletes it from the agent. Without `Playwright_Stop`, the video stays in that directory on the agent, unattached.

### Examples

A visible, slowed-down run, for showing or debugging a plan on an agent with a display:

```yaml
- callKeyword:
    nodeName: "Open the shop"
    keyword: "Playwright_Start"
    inputs:
      - applicationId: "opencart"
      - environmentId: "${env}"
      - launchOptions: {headless: false, slowMo: 300}
      - contextOptions: {viewportSize: {width: 1920, height: 1080}}
      - trace: "on"
```

A Swiss German mobile user in dark mode:

```yaml
      - contextOptions:
          viewportSize: {width: 390, height: 844}
          deviceScaleFactor: 3
          isMobile: true
          hasTouch: true
          locale: "de-CH"
          timezoneId: "Europe/Zurich"
          colorScheme: "dark"
```

A test environment with a self-signed certificate behind a proxy:

```yaml
      - launchOptions: {proxy: {server: "http://proxy.internal:3128"}}
      - contextOptions: {ignoreHTTPSErrors: true}
```

## Playwright_Stop

Closes the browser opened by `Playwright_Start`. It takes no input. Before closing, it attaches:

- `trace.zip`, if `Playwright_Start` records a [trace](#trace) and the trace mode keeps it.
- `video.webm`, if `Playwright_Start` records a [video](#video).

It does nothing if no browser is open, so it is safe in an `after`.

## Playwright_Action

Acts on the element given by `locator`. Each action first waits until the element can take it: attached, visible, stable, enabled, and for typing editable.

| Input | Type | Required | Description |
|---|---|---|---|
| `locator` | string | yes | The [selector](#selectors) of the element. It must match a single element |
| `action` | enum | yes | The action, below |
| `frame` | string | no | The selector of the [iframe](#frames) holding the element |
| `value` | string | per action | The text, key, option or file of the action |
| `target` | string | for `dragTo` | The selector of the element to drop onto |
| `options` | object | no | The [options](#the-options-input) of the Playwright method |
| `Action_Name` | string | no | The name of a [custom measure](#measures-action_name) around the action |
| `debug` | boolean | no | If `true`, attaches a [screenshot](#debug-screenshots) after the keyword, whatever its status; overrides the `playwright_debug` parameter |

| `action` | Does | `value` / `target` | Playwright method | Options |
|---|---|---|---|---|
| `click` | Clicks | | `Locator.click` | `button`, `clickCount`, `delay`, `force`, `modifiers`, `noWaitAfter`, `position`, `scroll`, `steps`, `timeout`, `trial` |
| `dblclick` | Double-clicks | | `Locator.dblclick` | `button`, `delay`, `force`, `modifiers`, `noWaitAfter`, `position`, `scroll`, `steps`, `timeout`, `trial` |
| `hover` | Moves the mouse over it | | `Locator.hover` | `force`, `modifiers`, `noWaitAfter`, `position`, `scroll`, `timeout`, `trial` |
| `fill` | Replaces the content of a field | `value`: the text | `Locator.fill` | `force`, `noWaitAfter`, `timeout` |
| `type` | Types key by key, firing each key event | `value`: the text | `Locator.pressSequentially` | `delay`, `noWaitAfter`, `timeout` |
| `press` | Presses a key or a combination | `value`: `Enter`, `Tab`, `ArrowDown`, `Control+A`… | `Locator.press` | `delay`, `noWaitAfter`, `timeout` |
| `check` | Checks a checkbox or radio button | | `Locator.check` | `force`, `noWaitAfter`, `position`, `scroll`, `timeout`, `trial` |
| `uncheck` | Unchecks a checkbox | | `Locator.uncheck` | `force`, `noWaitAfter`, `position`, `scroll`, `timeout`, `trial` |
| `select` | Selects an option of a `<select>` | `value`: the value or label of the option | `Locator.selectOption` | `force`, `noWaitAfter`, `timeout` |
| `clear` | Empties a field | | `Locator.clear` | `force`, `noWaitAfter`, `timeout` |
| `focus` | Gives it the focus | | `Locator.focus` | `timeout` |
| `scrollIntoView` | Scrolls it into view | | `Locator.scrollIntoViewIfNeeded` | `timeout` |
| `upload` | Sets the file of an `<input type=file>` | `value`: the path of the file on the agent | `Locator.setInputFiles` | `noWaitAfter`, `timeout` |
| `dragTo` | Drags it onto another element | `target`: the selector of the drop target | `Locator.dragTo` | `force`, `noWaitAfter`, `scroll`, `sourcePosition`, `steps`, `targetPosition`, `timeout`, `trial` |

The options most used:

| Option | Example | Description |
|---|---|---|
| `timeout` | `{timeout: 10000}` | Milliseconds to wait for the element. Default 30000, or the `timeout` of `Playwright_Start` |
| `button` | `{button: "right"}` | `left` (default), `right` or `middle` |
| `clickCount` | `{clickCount: 3}` | Number of clicks, such as 3 to select a paragraph |
| `modifiers` | `{modifiers: ["Control"]}` | Keys held down: `Alt`, `Control`, `ControlOrMeta`, `Meta`, `Shift` |
| `position` | `{position: {x: 5, y: 5}}` | Where to click, relative to the top left corner of the element |
| `force` | `{force: true}` | Skips the checks that the element can take the action |
| `delay` | `{delay: 100}` | Milliseconds between mouse down and up, or between keys |
| `trial` | `{trial: true}` | Performs the checks without acting: is the element clickable? |

Examples:

```yaml
- callKeyword:
    nodeName: "Open the context menu"
    keyword: "Playwright_Action"
    inputs:
      - locator: "#menu"
      - action: "click"
      - options: {button: "right"}
- callKeyword:
    nodeName: "Choose France"
    keyword: "Playwright_Action"
    inputs:
      - locator: 'role=combobox[name="Country"]'
      - action: "select"
      - value: "France"
- callKeyword:
    nodeName: "Attach the invoice"
    keyword: "Playwright_Action"
    inputs:
      - locator: "input[type=file]"
      - action: "upload"
      - value: "/data/invoice.pdf"
- callKeyword:
    nodeName: "Move the card to Done"
    keyword: "Playwright_Action"
    inputs:
      - locator: "text=Write the README"
      - action: "dragTo"
      - target: "#done"
```

## Playwright_Get

Reads a property of the element given by `locator` and returns it as the output `value`. It reads once, when the element is there. To wait for a value, use `Playwright_Expect`.

| Input | Type | Required | Description |
|---|---|---|---|
| `locator` | string | yes | The selector of the element. Except for `count`, it must match a single element |
| `property` | enum | yes | The property, below |
| `frame` | string | no | The selector of the [iframe](#frames) holding the element |
| `name` | string | for `attribute` | The name of the attribute |
| `options` | object | no | The options of the Playwright method |
| `Action_Name` | string | no | The name of a custom measure around the read |
| `debug` | boolean | no | If `true`, attaches a [screenshot](#debug-screenshots) after the keyword, whatever its status; overrides the `playwright_debug` parameter |

| `property` | Output `value` | Playwright method | Options |
|---|---|---|---|
| `text` | string: the visible text | `Locator.innerText` | `timeout` |
| `value` | string: the value of a field | `Locator.inputValue` | `timeout` |
| `attribute` | string, absent if the element has no such attribute | `Locator.getAttribute` | `timeout` |
| `count` | integer: the number of matching elements, 0 included | `Locator.count` | none |
| `visible` | boolean | `Locator.isVisible` | `timeout` |
| `enabled` | boolean | `Locator.isEnabled` | `timeout` |
| `checked` | boolean | `Locator.isChecked` | `timeout` |

Check a value with a Step `assert`, or reuse it in a later step:

```yaml
- callKeyword:
    nodeName: "Read the price"
    keyword: "Playwright_Get"
    inputs:
      - locator: "#content ul.list-unstyled h2"
      - property: "text"
    children:
      - assert:
          actual: "value"
          operator: "EQUALS"
          expected: "$1,202.00"
```

## Playwright_Expect

Asserts on the element given by `locator`, or on the page. It retries until the assertion holds or its timeout expires: 5 seconds by default. Use it for anything that appears after an action, such as a confirmation from the server.

| Input | Type | Required | Description |
|---|---|---|---|
| `assertion` | enum | yes | The assertion, below |
| `locator` | string | for element assertions | The selector of the element |
| `frame` | string | no | The selector of the [iframe](#frames) holding the element; element assertions only |
| `expected` | string | per assertion | The expected text, value, count, path or title |
| `not` | boolean | no | `true`: the assertion must not hold. Default `false` |
| `options` | object | no | The options of the Playwright assertion |
| `Action_Name` | string | no | The name of a custom measure around the assertion |
| `debug` | boolean | no | If `true`, attaches a [screenshot](#debug-screenshots) after the keyword, whatever its status; overrides the `playwright_debug` parameter |

| `assertion` | Holds when | `expected` | Options |
|---|---|---|---|
| `hasText` | The text of the element is `expected`, whitespace normalized | the text | `ignoreCase`, `timeout`, `useInnerText` |
| `containsText` | The text of the element contains `expected` | the text | `ignoreCase`, `timeout`, `useInnerText` |
| `hasValue` | The value of the field is `expected` | the value | `timeout` |
| `hasCount` | The selector matches `expected` elements | a number | `timeout` |
| `visible` | The element is visible | | `timeout`, `visible` |
| `hidden` | The element is hidden or absent | | `timeout` |
| `enabled` | The element is enabled | | `enabled`, `timeout` |
| `checked` | The checkbox is checked | | `checked`, `indeterminate`, `timeout` |
| `hasURL` | The page is at `expected`, a path of the application | the path | `ignoreCase`, `timeout` |
| `hasTitle` | The title of the page is `expected` | the title | `timeout` |

`hasURL` and `hasTitle` take no `locator`. The path of `hasURL` is resolved against the address of the application, like the one of `Playwright_Page`.

```yaml
- callKeyword:
    nodeName: "Confirmation shown"
    keyword: "Playwright_Expect"
    inputs:
      - locator: ".alert-success"
      - assertion: "containsText"
      - expected: "Success: You have added MacBook Air"
      - options: {timeout: 10000, ignoreCase: true}
- callKeyword:
    nodeName: "The spinner is gone"
    keyword: "Playwright_Expect"
    inputs:
      - locator: ".spinner"
      - assertion: "visible"
      - not: true
- callKeyword:
    nodeName: "Three results"
    keyword: "Playwright_Expect"
    inputs:
      - locator: ".product-thumb"
      - assertion: "hasCount"
      - expected: "3"
```

An assertion that does not hold in time fails the step as a business error: the application did not behave as expected.

## Playwright_Page

Acts on the page.

| Input | Type | Required | Description |
|---|---|---|---|
| `action` | enum | yes | The action, below |
| `value` | string | per action | The path, pattern or load state |
| `options` | object | no | The options of the Playwright method |
| `Action_Name` | string | no | The name of a custom measure around the action |
| `debug` | boolean | no | If `true`, attaches a [screenshot](#debug-screenshots) after the keyword, whatever its status; overrides the `playwright_debug` parameter |

| `action` | Does | `value` | Playwright method | Options |
|---|---|---|---|---|
| `navigate` | Opens a page of the application | A path, such as `index.php?route=checkout/cart` or `/account/login` | `Page.navigate` | `referer`, `timeout`, `waitUntil` |
| `back` | Goes back in the history | | `Page.goBack` | `timeout`, `waitUntil` |
| `forward` | Goes forward in the history | | `Page.goForward` | `timeout`, `waitUntil` |
| `reload` | Reloads the page | | `Page.reload` | `timeout`, `waitUntil` |
| `waitForURL` | Waits until the page is at a path | A path, or a glob pattern such as `**/account/*` | `Page.waitForURL` | `timeout`, `waitUntil` |
| `waitForLoadState` | Waits until the page reaches a load state | Optional: `load` (default), `domcontentloaded` or `networkidle` | `Page.waitForLoadState` | `timeout` |
| `switchTab` | Makes another [tab](#tabs) the one the keywords act on, waiting for it to open | `first`, `last`, a position from 1, or a part of the title, a glob pattern or a path of its address | `Page.bringToFront` | `timeout` (default: that of the session) |
| `closeTab` | Closes the current tab and goes back to the one selected before it | | `Page.close` | |

- **Paths are relative to the address of the application,** even with a leading `/`: on `https://host/shop/`, `/account` opens `https://host/shop/account`. An address such as `https://…` is refused: the registry gives the address.
- **`waitUntil`** is when the navigation counts as done: `load` (default), `domcontentloaded`, `networkidle` or `commit`.

```yaml
- callKeyword:
    nodeName: "Open the cart"
    keyword: "Playwright_Page"
    inputs:
      - action: "navigate"
      - value: "index.php?route=checkout/cart"
      - options: {waitUntil: "networkidle"}
```

## Frames

An element inside an iframe is reached with the `frame` input of `Playwright_Action`, `Playwright_Get` and `Playwright_Expect` (element assertions): the selector of the iframe. The `locator` is then looked up inside it. Each step names its iframe, so there is nothing to enter or leave, and a step without `frame` acts on the page itself.

```yaml
- callKeyword:
    nodeName: "Enter the card number"
    keyword: "Playwright_Action"
    inputs:
      - locator: "#card-number"
      - frame: "iframe[name=\"payment\"]"
      - action: "fill"
      - value: "4111 1111 1111 1111"
```

- **Nested iframes** are a JSON list of their selectors, outermost first: `frame: '["#checkout", "#card"]'`. A value that is not such a list, like `[name="payment"]`, is one selector.
- **`dragTo`** looks up its `target` in the same iframe as the `locator`.
- **Page assertions** (`hasURL`, `hasTitle`) and `Playwright_Page` concern the tab, not an iframe: `frame` is refused there.

## Tabs

A link with `target="_blank"` or a `window.open` opens a new tab, as a popup does. The keywords keep acting on the current tab until `Playwright_Page` switches to another one:

```yaml
- callKeyword:
    nodeName: "Open the help"
    keyword: "Playwright_Action"
    inputs:
      - locator: "role=link[name=\"Help\"]"
      - action: "click"
- callKeyword:
    nodeName: "Go to the help tab"
    keyword: "Playwright_Page"
    inputs:
      - action: "switchTab"
      - value: "last"
# … steps in the help tab …
- callKeyword:
    nodeName: "Close the help tab"
    keyword: "Playwright_Page"
    inputs:
      - action: "closeTab"
```

| `switchTab` value | Selects |
|---|---|
| `first` | The first tab, the one `Playwright_Start` opened |
| `last` | The tab opened last, other than the current one |
| `2` | The tab at that position, counted from 1 in the order the tabs were opened |
| `Help center` | The tab opened last, other than the current one, whose title contains the value |
| `**/help/*` | The tab whose address matches the glob pattern; a pattern can match another site, such as a payment provider |
| `help.html` | The tab at that path of the application |

- **`switchTab` waits for the tab,** up to its `timeout` option or the default timeout of the session, since a tab opened by a click appears a moment later. A tab that never matches is a business error listing the open tabs.
- **When the application closes the current tab** (`window.close()`), the keywords go back to the tab selected before it.
- **`closeTab` refuses to close the last tab:** `Playwright_Stop` closes the browser.
- **The trace covers every tab; the video is that of the first tab only.**

## Selectors

`locator`, and `target` of `dragTo`, take a [Playwright selector](https://playwright.dev/java/docs/other-locators). The most durable ones name what the user sees:

| Selector | Matches | Equivalent locator method |
|---|---|---|
| `role=button[name="Register"]` | An element by its ARIA role and accessible name | `getByRole(AriaRole.BUTTON, …setName("Register"))` |
| `role=textbox[name="E-mail"]` | A field by its label | `getByLabel("E-mail")` |
| `text=Full name` | An element by its text | `getByText("Full name")` |
| `[placeholder*="Your name" i]` | A field by its placeholder | `getByPlaceholder("Your name")` |
| `data-testid=email` | An element by its `data-testid` attribute | `getByTestId("email")` |
| `#result`, `.alert-success`, `input[name^="quantity"]` | CSS | `locator("…")` |
| `xpath=//table//tr[2]` | XPath | `locator("xpath=…")` |
| `h4 >> text="MacBook Air"` | A chain: the second selector within the first | `locator("h4").getByText(…)` |

- **Accessible names match case-insensitively and as a substring.** `text="MacBook Air"`, in quotes, matches the exact text.
- **A selector must match a single element** (except for `Playwright_Get` `count` and `Playwright_Expect` `hasCount`). A selector matching several fails at once ("strict mode violation") instead of acting on the wrong one: make it more specific.
- **In YAML, write a selector containing double quotes in single quotes,** as in the examples.

## The options input

`options` takes any option of the Playwright method behind the operation, as listed in its table. They are mapped onto the Playwright option class of the method, such as `Locator.ClickOptions`.

- **The mapping is strict.** An unknown option, including in a nested object such as `position`, fails with the allowed ones instead of being ignored. So does an enum value that does not exist.
- **Enum values ignore case:** `right`, `RIGHT`, `networkidle`.
- **An operation with no options**, such as `Playwright_Get` `count`, refuses any.
- **`timeout` is in milliseconds,** like every duration.

The same rules apply to `launchOptions` and `contextOptions` of `Playwright_Start`.

## Measures: Action_Name

`Action_Name` is an optional input of `Playwright_Action`, `Playwright_Get`, `Playwright_Expect` and `Playwright_Page`, as in the Selenium library.

- **Given,** the keyword records a custom measure of that name around the operation, with its status: `PASSED`, `FAILED` for a business error, or `TECHNICAL_ERROR`. The measure data holds the operation and the locator.
- **Empty or absent,** no custom measure is recorded. Every keyword call still has its own measure, named after the keyword.

Use it in performance and monitoring plans to name the steps that matter in business terms, such as `Search` or `Add to cart`. Those measures appear in Step's analytics and can be checked with performance assertions.

## Debug screenshots

In debug mode, `Playwright_Action`, `Playwright_Get`, `Playwright_Expect` and `Playwright_Page` attach `screenshot.png` (`image/png`), a screenshot of the page after the keyword, whatever its status: `PASSED`, `FAILED` or `TECHNICAL_ERROR`. `Playwright_Start` and `Playwright_Stop` take no screenshot.

| Set | Where | Applies to |
|---|---|---|
| The `playwright_debug` parameter, `true` | A Step parameter (Parameters screen, or a `set` in the plan) | Every operation keyword of the execution |
| The `debug` input, `true` or `false` | One keyword call | That call only, overriding the parameter |

- **The screenshot is taken after the operation and its measure:** the `Action_Name` measure does not include it, but the keyword's own measure does.
- **A failed keyword has a single screenshot,** the one taken at the failure.
- **Use it for setting up or troubleshooting a plan,** not in load tests: every keyword then sends an image to the controller.

Turning it on for one execution, through the parameter:

```yaml
- set:
    key: "playwright_debug"
    value: "true"
```

Or with the parameter off, for one step:

```yaml
- callKeyword:
    nodeName: "Search"
    keyword: "Playwright_Action"
    inputs:
      - locator: "role=button[name=\"Search\"]"
      - action: "click"
      - debug: true
```

## Errors, screenshots and timing

- **Business error** (the step is `FAILED`): an element not found in time, or an assertion that does not hold. The application did not behave as expected.
- **Technical error:** anything else, such as a wrong input, an unknown option, a selector matching several elements, a registry problem, or a call with no browser in the session.
- **A failed keyword attaches `screenshot.png`,** a screenshot of the page at the moment of the failure. In [debug mode](#debug-screenshots), every operation keyword attaches one.
- **A failed keyword attaches `console.log`** (`text/plain`) if the page logged anything: the last 200 console messages, uncaught page errors (`pageerror`) and failed requests (`requestfailed`) of every tab, each with its time and tab number, such as `10:42:07.311 [tab 1] error: Something broke`.
- **The message of a business error names the page:** `On the page 'Checkout' (https://…/checkout)`.
- **An input the operation does not use is refused,** as is a missing one it needs. The error names the inputs the operation takes.
- **Actions wait for their element:** 30 seconds by default, the `timeout` of `Playwright_Start` if given, or the `timeout` option of the step. Assertions retry for 5 seconds by default.
- **Check a result that appears later with `Playwright_Expect`,** which retries. `Playwright_Get` followed by an `assert` reads once, possibly before the page has updated.

## Browsers on the agent

`Playwright_Start` extracts the Playwright driver from the jar and, when they are missing from its cache, downloads the browsers, which needs internet access from the agent. On the agents tested so far, a start took about a minute. Two environment variables of the agent pool avoid the download, if the browsers are already in the image or on a volume:

| Variable | Value |
|---|---|
| `PLAYWRIGHT_BROWSERS_PATH` | The directory holding the browsers |
| `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD` | `1` |

Linux agents also need the system libraries of the browsers (`npx playwright install-deps`), which the Step agent images include. A visible browser (`headless: false`) needs a display, such as Xvfb.

## Not supported yet

Browser dialogs (`alert`, `confirm`, `prompt`, which Playwright dismisses without an error), downloads, running JavaScript in the page, network mocking and the other features not covered yet are listed by priority in [FOLLOW-UP.md](FOLLOW-UP.md).
