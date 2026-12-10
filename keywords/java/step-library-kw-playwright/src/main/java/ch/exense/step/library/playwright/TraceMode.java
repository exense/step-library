package ch.exense.step.library.playwright;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The {@code trace} input of {@code Playwright_Start}: whether the session records a Playwright trace, which
 * {@code Playwright_Stop} attaches as {@code trace.zip}. Open it with {@code npx playwright show-trace trace.zip} or on
 * trace.playwright.dev.
 */
enum TraceMode {

    /** No trace: the default. */
    OFF("off"),
    /** A trace of the whole session, always attached. */
    ON("on"),
    /** A trace of the whole session, attached only if a Playwright keyword of the session failed. */
    RETAIN_ON_FAILURE("retainOnFailure");

    private final String id;

    TraceMode(String id) {
        this.id = id;
    }

    String id() {
        return id;
    }

    static List<String> ids() {
        return Arrays.stream(values()).map(TraceMode::id).collect(Collectors.toList());
    }

    /**
     * The mode of that id, ignoring case, '_' and '-'; absent or empty means off. {@code true} and {@code false} are
     * read as on and off, since YAML reads an unquoted on or off as a boolean.
     */
    static TraceMode parse(String value) {
        if (value == null || value.trim().isEmpty() || value.trim().equalsIgnoreCase("false")) {
            return OFF;
        }
        if (value.trim().equalsIgnoreCase("true")) {
            return ON;
        }
        for (TraceMode mode : values()) {
            if (Operation.normalize(mode.id).equals(Operation.normalize(value.trim()))) {
                return mode;
            }
        }
        throw new IllegalArgumentException("'" + value + "' is not a valid trace mode for Playwright_Start. Use one of: "
            + String.join(", ", ids()) + ".");
    }
}
