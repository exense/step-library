package ch.exense.step.library.playwright;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * One operation of a keyword family, selected by the enum input of the keyword ({@code action}, {@code property} or
 * {@code assertion}), with the optional inputs it requires or accepts.
 */
interface Operation {

    /** The value of the enum input naming this operation, as declared in the keyword schema. */
    String id();

    /** The inputs this operation uses, beyond those every operation of its keyword takes. */
    Inputs inputs();

    /** The ids of the operations, in declaration order: the {@code enum} of the keyword schema. */
    static List<String> ids(Operation[] operations) {
        return Arrays.stream(operations).map(Operation::id).collect(Collectors.toList());
    }

    /** The operation named by {@code id}, ignoring case. */
    static <O extends Operation> O parse(O[] operations, String id, String input) {
        if (id != null) {
            for (O operation : operations) {
                if (operation.id().equalsIgnoreCase(id.trim())) {
                    return operation;
                }
            }
        }
        throw new IllegalArgumentException("Unknown " + input + " '" + id + "'. Use one of: "
            + String.join(", ", ids(operations)) + ".");
    }

    /** The optional inputs of an operation: those it requires, and those it accepts without requiring them. */
    final class Inputs {

        private final Set<String> required;
        private final Set<String> accepted;

        private Inputs(Set<String> required, Set<String> accepted) {
            this.required = required;
            this.accepted = accepted;
        }

        /** Each spec names an input, required unless it ends with {@code ?}. */
        static Inputs of(String... specs) {
            Set<String> required = new LinkedHashSet<>();
            Set<String> accepted = new LinkedHashSet<>();
            for (String spec : specs) {
                String name = spec.endsWith("?") ? spec.substring(0, spec.length() - 1) : spec;
                accepted.add(name);
                if (!spec.endsWith("?")) {
                    required.add(name);
                }
            }
            return new Inputs(Collections.unmodifiableSet(required), Collections.unmodifiableSet(accepted));
        }

        boolean requires(String input) {
            return required.contains(input);
        }

        boolean accepts(String input) {
            return accepted.contains(input);
        }

        Set<String> accepted() {
            return accepted;
        }
    }

    /** Normalizes an enum constant or a user value for a lenient comparison: case, '_' and '-' ignored. */
    static String normalize(String value) {
        return value.replace("_", "").replace("-", "").toLowerCase(Locale.ROOT);
    }
}
