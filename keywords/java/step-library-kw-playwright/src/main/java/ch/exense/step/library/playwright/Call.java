package ch.exense.step.library.playwright;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.microsoft.playwright.FrameLocator;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * One keyword call: the operation it selects and the inputs it was given, checked against those the operation
 * requires or accepts. An empty string counts as an absent input.
 */
final class Call {

    private final PlaywrightSession session;
    private final String description;
    private final String locator;
    private final List<String> frames;
    private final Map<String, String> inputs;
    private final Map<String, Object> options;
    private final boolean negated;

    /**
     * @param keyword   the keyword name, for the error messages
     * @param input     the name of the enum input selecting the operation (action, property, assertion)
     * @param operation the selected operation
     * @param locator   the {@code locator} input, or null
     * @param frame     the {@code frame} input, or null: the selector of the iframe holding the element, or a JSON
     *                  array of selectors for nested iframes, outermost first
     * @param inputs    the optional inputs of the keyword, by name, null when absent
     * @param options   the {@code options} input, or null
     * @param negated   the {@code not} input of {@code Playwright_Expect}, false elsewhere
     */
    Call(PlaywrightSession session, String keyword, String input, Operation operation, String locator, String frame,
         Map<String, String> inputs, Map<String, Object> options, boolean negated) {
        this.locator = locator;
        this.frames = frames(frame);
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
        if (!frames.isEmpty() && !isPresent(locator)) {
            throw new IllegalArgumentException("The input 'frame' is used with a locator: the " + description
                + " takes none.");
        }
    }

    /**
     * The selectors of the iframes, outermost first: a JSON array of strings, or else one selector, such as
     * {@code [name="checkout"]}, which is not JSON.
     */
    static List<String> frames(String frame) {
        List<String> frames = new ArrayList<>();
        if (!isPresent(frame) || frame.trim().isEmpty()) {
            return frames;
        }
        String trimmed = frame.trim();
        if (trimmed.startsWith("[")) {
            try {
                JsonElement parsed = JsonParser.parseString(trimmed);
                if (parsed.isJsonArray()) {
                    JsonArray array = parsed.getAsJsonArray();
                    for (JsonElement element : array) {
                        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()
                            || element.getAsString().trim().isEmpty()) {
                            throw new IllegalArgumentException("The input 'frame' lists the selectors of nested "
                                + "iframes as strings, outermost first, not: " + trimmed);
                        }
                        frames.add(element.getAsString().trim());
                    }
                    if (frames.isEmpty()) {
                        throw new IllegalArgumentException("The input 'frame' is an empty list.");
                    }
                    return frames;
                }
            } catch (com.google.gson.JsonParseException notJson) {
                // a CSS attribute selector such as [name="checkout"]
            }
        }
        frames.add(trimmed);
        return frames;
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

    /** The element given by the {@code locator} input, inside the iframes of the {@code frame} input if given. */
    Locator locator() {
        return locator(locator);
    }

    /** The element given by a selector, in the same iframe as the {@code locator} input. */
    Locator locator(String selector) {
        if (frames.isEmpty()) {
            return page().locator(selector);
        }
        FrameLocator frame = page().frameLocator(frames.get(0));
        for (String nested : frames.subList(1, frames.size())) {
            frame = frame.frameLocator(nested);
        }
        return frame.locator(selector);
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
