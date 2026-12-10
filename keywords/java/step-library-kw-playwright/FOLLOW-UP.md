# step-library-kw-playwright: follow-up

Features left out of the first version, ordered by priority. Priority 1 (frames, tabs, console logs on failure,
default timeout) is implemented and not listed here.

## Priority 2

| Feature | What it would add | Likely shape |
|---|---|---|
| Browser dialogs | Today Playwright dismisses every `alert`, `confirm` and `prompt` silently: a "Delete? OK" step is cancelled without an error | An unexpected dialog fails the keyword that triggered it (the dialog is still dismissed). A `Playwright_Page` action `onDialog` (`accept` or `dismiss`, option `promptText`) handles the next one, and the triggering keyword outputs `dialogType` and `dialogMessage` |
| Downloads | Check and attach a file the application lets the user download | `Playwright_Action` option or a `Playwright_Page` action wrapping `page.waitForDownload`, attaching the file |
| HAR recording | The network of the session, for diagnosis | `contextOptions.recordHarPath` already reaches Playwright; `Playwright_Stop` would attach the HAR like the video |
| Saving the login state | Log in once, reuse the session in later plans | `Playwright_Page` action `saveStorageState`; `contextOptions.storageStatePath` already loads one |
| Overlays and cookie banners | Dismiss an overlay whenever it appears, without a step for it | `page.addLocatorHandler`, declared on `Playwright_Start` or by a `Playwright_Page` action |
| Test-id attribute | `data-testid` is the only test id today | `selectors().setTestIdAttribute`, a `Playwright_Start` input |
| Aria snapshot on failure | The accessible tree of the page, what an AI needs to repair a locator | `locator("body").ariaSnapshot()` attached as `aria-snapshot.yaml` next to the failure screenshot; a `matchesAriaSnapshot` assertion |
| Typed locators | Role, label, placeholder, test id… as inputs, mapped onto `getBy*`, instead of selector strings | Optional structured inputs next to `locator`, which stays as the escape hatch |
| Element details | The label of a `<select>` (Get `value` gives the value), `check: false` on a radio button | Fixes in `ElementProperty` and `ElementAction` |

## Priority 3

| Feature | What it would add |
|---|---|
| Network mocking | `page.route`, `routeFromHAR`: answer requests with fixed data |
| API calls | `APIRequestContext`, sharing the cookies of the browser |
| Clock | `page.clock()`: freeze or move the time of the page |
| Device emulation | Playwright's device presets (the Java client has none: they would have to be packaged) |
| Remote browser | `connect` / `connectOverCDP`: no browser on the agent |
| PDF | `page.pdf()` of the page (Chromium only) |
| Cookies and storage | Read, set and clear cookies and local storage |

## The escape hatch: `Playwright_Script`

One keyword running a script, for what the atomic keywords cannot express: loops, conditions, computed values,
an API not covered yet. It mirrors `Oryon_Script`, which the agent skill allows only for loops, conditions or
computed values that the atomic keywords cannot express. Two forms:

- **JavaScript in the page** (`page.evaluate`, the result as output), like the Selenium library's
  `Execute_Javascript`. Cheap, but it sees only the DOM: no waiting, frames or tabs.
- **A script against the Playwright API.** Everything, but it needs a script engine in the jar.

A policy decision more than a technical one: the business-user agent's rule is one atomic keyword per UI action,
never a script, and a script is a step a business user cannot read or edit in the plan editor.

## Outside the keywords

- **Release of `application-registry`:** the module depends on a branch snapshot, which must not reach master.
- **Jar size and start time:** the jar is 216 MB, the Playwright driver of every OS, and `Playwright_Start` takes
  about a minute on every run. Options: exclude the other OS drivers, provide the driver and browsers on the
  agents (`PLAYWRIGHT_BROWSERS_PATH`, `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD`), or Node keywords.
- **Tests in CI:** they download Chromium and need its system libraries; tag them `LocalOnly` or check the build
  agents.
- **A plain-URL mode:** `Playwright_Start` works only with the application registry.
- **Upgrading a package to a new release (step-mcp-server, `step_add_keyword_library`):** for a package that
  already has the library, the tool keeps both the jar and the declarations, so the package can never get a newer
  version through it. Needed from the second release on, once packages generated with the first one exist.
  - First, a warning when the declarations of a package differ from those in its jar: it finds stale packages
    without rewriting anything.
  - Then an input such as `refresh: true`: download the pinned version again, replace the jar, replace the
    declarations of the keywords the jar declares, leave other keywords and the plans as they are, report the
    declarations that changed, and validate the package.
