package ch.exense.step.library.playwright;

import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.assertions.PageAssertions;

import java.util.function.Consumer;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * The {@code assertion} input of {@code Playwright_Expect}. Each assertion is retried until it holds or its timeout
 * (option {@code timeout}, 5 seconds by default) expires, so it also waits for a result that appears later. With
 * {@code not}, the assertion must not hold. Element assertions take a {@code locator}; page assertions do not.
 */
enum Assertion implements Operation {

    HAS_TEXT("hasText", c -> element(c).hasText(c.input("expected"),
        c.options(LocatorAssertions.HasTextOptions.class)), "locator", "expected"),
    CONTAINS_TEXT("containsText", c -> element(c).containsText(c.input("expected"),
        c.options(LocatorAssertions.ContainsTextOptions.class)), "locator", "expected"),
    HAS_VALUE("hasValue", c -> element(c).hasValue(c.input("expected"),
        c.options(LocatorAssertions.HasValueOptions.class)), "locator", "expected"),
    HAS_COUNT("hasCount", c -> element(c).hasCount(count(c), c.options(LocatorAssertions.HasCountOptions.class)),
        "locator", "expected"),
    VISIBLE("visible", c -> element(c).isVisible(c.options(LocatorAssertions.IsVisibleOptions.class)), "locator"),
    HIDDEN("hidden", c -> element(c).isHidden(c.options(LocatorAssertions.IsHiddenOptions.class)), "locator"),
    ENABLED("enabled", c -> element(c).isEnabled(c.options(LocatorAssertions.IsEnabledOptions.class)), "locator"),
    CHECKED("checked", c -> element(c).isChecked(c.options(LocatorAssertions.IsCheckedOptions.class)), "locator"),
    HAS_URL("hasURL", c -> page(c).hasURL(c.session().resolve(c.input("expected")).toString(),
        c.options(PageAssertions.HasURLOptions.class)), "expected"),
    HAS_TITLE("hasTitle", c -> page(c).hasTitle(c.input("expected"),
        c.options(PageAssertions.HasTitleOptions.class)), "expected");

    /** The optional inputs of {@code Playwright_Expect}, checked against those each assertion uses. */
    static final String[] OPTIONAL_INPUTS = {"locator", "expected"};

    private final String id;
    private final Consumer<Call> body;
    private final Inputs inputs;

    Assertion(String id, Consumer<Call> body, String... inputs) {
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

    /** Fails with an {@code AssertionError} when the assertion does not hold in time. */
    void verify(Call call) {
        body.accept(call);
    }

    private static LocatorAssertions element(Call call) {
        LocatorAssertions assertions = assertThat(call.locator());
        return call.negated() ? assertions.not() : assertions;
    }

    private static PageAssertions page(Call call) {
        PageAssertions assertions = assertThat(call.page());
        return call.negated() ? assertions.not() : assertions;
    }

    private static int count(Call call) {
        try {
            return Integer.parseInt(call.input("expected").trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("The " + call.description() + " expects a number, not '"
                + call.input("expected") + "'.");
        }
    }
}
