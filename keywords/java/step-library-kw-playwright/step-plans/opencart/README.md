# Examples: the OpenCart demo shop

`automation-package.yaml` holds the keyword declarations and four plans against the OpenCart demo shop. Each plan
shows other features of the keywords. All four passed on a Step Enterprise agent.

| Plan | Shows |
|---|---|
| OpenCart - Add a MacBook Air to the cart | A functional test: actions, a read checked by an `assert`, retrying assertions, `Action_Name` measures |
| OpenCart - Browse the desktops on video | A video of the session, attached by `Playwright_Stop` as `video.webm`; hover, select, `waitForURL`, `hasCount`, `nth=` |
| OpenCart - Contact form validation | Error messages checked with `hasCount`, `hasText`, `containsText` and `not`; a `debug` screenshot on one step; a trace kept only on failure |
| OpenCart - Catalogue response times | A thread group of two users, each with its own browser in a `session`, a `for` loop of three rounds, and four custom measures |

The shop has no iframe and no link that opens a new tab: the `frame` input and the `switchTab` action are shown in
the [module README](../../README.md#frames).

## What the plans show

### All plans

- A `testCase` runs its children in a session, which keeps the browser between the keyword calls, so the
  functional plans need no `session` node. `Playwright_Start` and `Playwright_Stop` are in the `before` and `after`
  of a `sequence` inside the test case, not in those of the test case itself: these run outside its session.
  `after` runs even when a step fails or the execution is aborted, so the browser is always closed and the trace or
  video attached.
- `Playwright_Start` takes only `applicationId: opencart` and `environmentId: demo`. The shop's address comes from
  the application registry, and the package never holds it.
- Each step that changes the page is followed by a `Playwright_Expect` on the new page, usually its title.

### Add a MacBook Air to the cart

- `Playwright_Get` reads the price once, after the product page is shown, and an `assert` checks it.
- `h4 >> text="MacBook Air"` narrows the product link to its heading, because `role=link[name="MacBook Air"]`
  matches two links.
- The confirmation appears after a server round trip, so its check gets `options: {timeout: 10000}`.
- `Action_Name` is set on four steps: Search, Open product, Add to cart and Open cart. Each records a custom
  measure with the step's status.

### Browse the desktops on video

- `contextOptions: {recordVideoDir: "videos", …}` records the session on the agent. "Close the shop, attaching the
  video" (`Playwright_Stop`) attaches it as `video.webm`, which Step plays in its attachment viewer, and deletes it
  from the agent.
- The Desktops menu opens on `hover`; `select` takes the label of an option, `Price (Low > High)`.
- Sorting reloads the page with new parameters: `waitForURL` with a glob pattern waits for it before checking the
  first product, `.product-thumb h4 >> nth=0`.

### Contact form validation

- The form is never sent with valid values: that would send an e-mail. The plan checks the messages of the form
  instead, which the server returns with the page.
- `debug: true` on "Three fields refused" attaches a screenshot of the refused form, whether the step passes or
  not. The other steps take one only if they fail.
- `trace: "retainOnFailure"`: `Playwright_Stop` attaches `trace.zip` only if a step failed.
- `#input-name ~ .text-danger` is the message next to the name field. The labels of this form are not linked to
  their fields, so `role=textbox[name="Your Name"]` finds nothing: the plan uses the ids of the fields.
- "The name is accepted" checks that the message is gone, with `assertion: visible` and `not: true`.

### Catalogue response times

- A `threadGroup` has no implicit session: the `session` control gives each user its own browser, opened once and
  used for three rounds by the `for` loop.
- The four steps with an `Action_Name` record the measures Home page, Category, Search and Product page, which
  Step's analytics show per user and round.
- `timeout: 15000` on `Playwright_Start`: a page that takes longer than 15 seconds fails its step instead of waiting
  30.
- No trace, video, `slowMo` or debug screenshot: they would add to the measured times.

## Running them

1. Build the module, then copy `target/step-library-kw-playwright-<version>.jar` next to `automation-package.yaml`,
   as `step-library-kw-playwright.jar`.
2. Zip the folder and upload the zip as an automation package. Executing the package runs the four plans, each as
   its own execution.
3. The executing agent needs `STEP_APPLICATION_REGISTRY_FILE` pointing to a registry that declares the target, and
   `STEP_APPLICATION_LAUNCH_PROFILE` naming one of its launch profiles:

```yaml
schemaVersion: 1
revision: "2026-12-10.1"
applications:
  opencart:
    displayName: "OpenCart"
    environments:
      demo:
        displayName: "Demo"
        sutUrl: "https://opencart-prf.stepcloud.ch"
        classification:
          criticality: "test"
          dataSensitivity: "synthetic"
          allowedActivities: ["record", "explore", "functional"]
        automation:
          tool: "playwright"
        launchProfiles:
          step-agent:
            os: "linux"
            startTimeoutMs: 60000
```

`Playwright_Start` took between one and one and a half minutes on each run on an agent of the `java` pool.

The prices, product names and messages are those of the demo shop's data. If that data changes, the plans fail at
the step that checks them.
