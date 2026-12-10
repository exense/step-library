package ch.exense.step.library.playwright;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;

import java.util.Map;

/**
 * One keyword call: the operation it selects and the inputs it was given, checked against those the operation
 * requires or accepts. An empty string counts as an absent input.
 */
final class Call {

    private final PlaywrightSession session;
    private final String description;
    private final String locator;
    private final Map<String, String> inputs;
    private final Map<String, Object> options;
    private final boolean negated;

    /**
     * @param keyword   the keyword name, for the error messages
     * @param input     the name of the enum input selecting the operation (action, property, assertion)
     * @param operation the selected operation
     * @param locator   the {@code locator} input, or null
     * @param inputs    the optional inputs of the keyword, by name, null when absent
     * @param options   the {@code options} input, or null
     * @param negated   the {@code not} input of {@code Playwright_Expect}, false elsewhere
     */
    Call(PlaywrightSession session, String keyword, String input, Operation operation, String locator,
         Map<String, String> inputs, Map<String, Object> options, boolean negated) {
        this.locator = locator;
        this.session = session;
        this.description = input + " '" + operation.id() + "' of " + keyword;
        this.inputs = inputs;
        this.options = options;
        this.negated = negated;
        for (Map.Entry<String, String> given : inputs.entrySet()) {
            boolean present = isPresent(given.getValue());
            if (present && !operation.inputs().accepts(given.getKey())) {
                throw new IllegalArgumentException("The input '" + given.getKey() + "' is not used by the "
                    + description + (operation.inputs().accepted().isEmpty() ? "."
                    : ", which takes: " + String.join(", ", operation.inputs().accepted()) + "."));
            }
            if (!present && operation.inputs().requires(given.getKey())) {
                throw new IllegalArgumentException("The " + description + " needs the input '" + given.getKey() + "'.");
            }
        }
    }

    private static boolean isPresent(String value) {
        return value != null && !value.isEmpty();
    }

    PlaywrightSession session() {
        return session;
    }

    Page page() {
        return session.getPage();
    }

    /** The element given by the {@code locator} input. */
    Locator locator() {
        return page().locator(locator);
    }

    /** The input of that name; the constructor has checked it is given when the operation requires it. */
    String input(String name) {
        return inputs.get(name);
    }

    /** The {@code options} input mapped onto the Playwright option class of the operation. */
    <T> T options(Class<T> type) {
        return Options.map(options, type, "the " + description);
    }

    /** Fails when options are given to an operation Playwright offers none for. */
    void noOptions() {
        if (options != null && !options.isEmpty()) {
            throw new IllegalArgumentException("The " + description + " takes no options.");
        }
    }

    boolean negated() {
        return negated;
    }

    String description() {
        return description;
    }
}
