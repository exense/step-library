package ch.exense.step.library.playwright;

import com.microsoft.playwright.Locator;

import java.util.function.Function;

/**
 * The {@code property} input of {@code Playwright_Get}: what is read from the element given by {@code locator}, and
 * returned as the output {@code value} (a string, a number or a boolean). It is read once: to wait for a value, use
 * {@code Playwright_Expect}, which retries.
 */
enum ElementProperty implements Operation {

    TEXT("text", c -> c.locator().innerText(c.options(Locator.InnerTextOptions.class))),
    VALUE("value", c -> c.locator().inputValue(c.options(Locator.InputValueOptions.class))),
    ATTRIBUTE("attribute", c -> c.locator().getAttribute(c.input("name"),
        c.options(Locator.GetAttributeOptions.class)), "name"),
    COUNT("count", c -> {
        c.noOptions();
        return c.locator().count();
    }),
    VISIBLE("visible", c -> c.locator().isVisible(c.options(Locator.IsVisibleOptions.class))),
    ENABLED("enabled", c -> c.locator().isEnabled(c.options(Locator.IsEnabledOptions.class))),
    CHECKED("checked", c -> c.locator().isChecked(c.options(Locator.IsCheckedOptions.class)));

    /** The optional inputs of {@code Playwright_Get}, checked against those each property uses. */
    static final String[] OPTIONAL_INPUTS = {"name"};

    private final String id;
    private final Function<Call, Object> body;
    private final Inputs inputs;

    ElementProperty(String id, Function<Call, Object> body, String... inputs) {
        this.id = id;
        this.body = body;
        this.inputs = Inputs.of(inputs);
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public Inputs inputs() {
        return inputs;
    }

    /** @return the value read, null for an attribute the element does not have */
    Object read(Call call) {
        return body.apply(call);
    }
}
