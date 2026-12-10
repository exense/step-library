# Example: adding a product to the cart of OpenCart

`automation-package.yaml` holds the keyword declarations and the plan "OpenCart - Add a MacBook Air to the cart". It passed on a Step Enterprise agent against the OpenCart demo shop, with all 15 steps PASSED.

## What the plan shows

- Every Playwright call is inside a `session`: `Playwright_Start` comes first and `Playwright_Stop` last.
- `Playwright_Start` takes only `applicationId: opencart` and `environmentId: demo`. The shop's address comes from the application registry, and the package never holds it.
- Each step that changes the page is followed by a `Playwright_Expect` on the new page, here its title. Only then does `Playwright_Get` read the price once and an `assert` check it.
- `h4 >> text="MacBook Air"` narrows the product link to its heading, because `role=link[name="MacBook Air"]` matches two links.
- The confirmation appears after a server round trip, so its check gets `options: {timeout: 10000}`.
- `Action_Name` is set on four steps: Search, Open product, Add to cart and Open cart. Each records a custom measure with the step's status. The other steps record none.

## Running it

1. Build the module, then copy `target/step-library-kw-playwright-<version>.jar` next to `automation-package.yaml`, as `step-library-kw-playwright.jar`.
2. Zip the folder and upload the zip as an automation package.
3. The executing agent needs `STEP_APPLICATION_REGISTRY_FILE` pointing to a registry that declares the target, and `STEP_APPLICATION_LAUNCH_PROFILE` naming one of its launch profiles:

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

The first run on an agent downloads the Playwright browsers, so `Playwright_Start` takes about a minute.

The price and the product names are those of the demo shop's data. If that data changes, the plan fails at the step that reads them.
