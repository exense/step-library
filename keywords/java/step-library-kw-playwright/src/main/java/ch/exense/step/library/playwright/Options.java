package ch.exense.step.library.playwright;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.TypeAdapter;
import com.google.gson.TypeAdapterFactory;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Maps the {@code options} input of a keyword onto the option class Playwright takes for the operation, such as
 * {@code Locator.ClickOptions}: every option Playwright offers is available without code per option. The mapping is
 * strict: an unknown option or enum value fails with the allowed ones, instead of being silently ignored. Enum values
 * are matched ignoring case, so {@code right} selects {@code MouseButton.RIGHT}. An option Playwright declares as an
 * {@code Optional} takes null to unset it, such as {@code "viewportSize": null}; a file path is given as a string.
 */
final class Options {

    private static final Gson GSON = new GsonBuilder()
        .serializeNulls()
        .registerTypeAdapterFactory(new LenientEnums())
        .registerTypeAdapterFactory(new Optionals())
        .registerTypeHierarchyAdapter(Path.class, new PathAdapter().nullSafe())
        .create();

    private Options() {
    }

    /**
     * @param options   the {@code options} input, or null
     * @param type      the Playwright option class of the operation
     * @param operation names the operation in the error messages
     */
    static <T> T map(Map<String, Object> options, Class<T> type, String operation) {
        return map(options, type, operation, "options");
    }

    /**
     * @param input the name of the input holding the options, for the error messages
     */
    static <T> T map(Map<String, Object> options, Class<T> type, String operation, String input) {
        JsonElement tree = GSON.toJsonTree(options == null ? Map.of() : options);
        if (!tree.isJsonObject()) {
            throw new IllegalArgumentException("The input '" + input + "' of " + operation + " must be an object.");
        }
        check(tree.getAsJsonObject(), type, operation, "");
        try {
            return GSON.fromJson(tree, type);
        } catch (JsonParseException | NumberFormatException e) {
            throw new IllegalArgumentException("Invalid options for " + operation + ": " + e.getMessage(), e);
        }
    }

    /** The constant of {@code type} named by {@code value}, ignoring case, '_' and '-'. */
    static <E extends Enum<E>> E parseEnum(Class<E> type, String value, String what) {
        for (E constant : type.getEnumConstants()) {
            if (Operation.normalize(constant.name()).equals(Operation.normalize(value.trim()))) {
                return constant;
            }
        }
        throw new IllegalArgumentException("'" + value + "' is not a valid " + what + ". Use one of: "
            + Arrays.stream(type.getEnumConstants()).map(c -> c.name().toLowerCase()).collect(Collectors.joining(", "))
            + ".");
    }

    private static void check(JsonObject object, Class<?> type, String operation, String prefix) {
        Map<String, Field> fields = fields(type);
        for (Map.Entry<String, JsonElement> option : object.entrySet()) {
            Field field = fields.get(option.getKey());
            if (field == null) {
                throw new IllegalArgumentException("Unknown option '" + prefix + option.getKey() + "' for " + operation
                    + ". Allowed: " + (fields.isEmpty() ? "none" : String.join(", ", fields.keySet())) + ".");
            }
            Class<?> valueType = valueType(field);
            if (option.getValue().isJsonObject() && isOptionClass(valueType)) {
                check(option.getValue().getAsJsonObject(), valueType, operation, prefix + option.getKey() + ".");
            }
        }
    }

    /** The public instance fields of a Playwright option class, which are its options. */
    private static Map<String, Field> fields(Class<?> type) {
        Map<String, Field> fields = new TreeMap<>();
        for (Field field : type.getFields()) {
            if (!Modifier.isStatic(field.getModifiers())) {
                fields.put(field.getName(), field);
            }
        }
        return fields;
    }

    /** The type of the value of an option: that of the field, or the one it wraps if it is an Optional. */
    private static Class<?> valueType(Field field) {
        if (field.getType() == Optional.class && field.getGenericType() instanceof ParameterizedType) {
            Type wrapped = ((ParameterizedType) field.getGenericType()).getActualTypeArguments()[0];
            if (wrapped instanceof Class) {
                return (Class<?>) wrapped;
            }
        }
        return field.getType();
    }

    private static boolean isOptionClass(Class<?> type) {
        return type.getName().startsWith("com.microsoft.playwright.") && !type.isEnum();
    }

    /** Reads enum values ignoring case, and fails on an unknown value with the allowed ones. */
    private static final class LenientEnums implements TypeAdapterFactory {

        @Override
        @SuppressWarnings({"unchecked", "rawtypes"})
        public <T> TypeAdapter<T> create(Gson gson, TypeToken<T> token) {
            Class<?> raw = token.getRawType();
            if (!Enum.class.isAssignableFrom(raw) || raw == Enum.class) {
                return null;
            }
            Class enumType = raw.isEnum() ? raw : raw.getSuperclass();
            return new TypeAdapter<T>() {
                @Override
                public void write(JsonWriter out, T value) throws IOException {
                    out.value(value == null ? null : ((Enum<?>) value).name());
                }

                @Override
                public T read(JsonReader in) throws IOException {
                    if (in.peek() == JsonToken.NULL) {
                        in.nextNull();
                        return null;
                    }
                    try {
                        return (T) parseEnum(enumType, in.nextString(), "value for " + enumType.getSimpleName());
                    } catch (IllegalArgumentException e) {
                        throw new JsonParseException(e.getMessage(), e);
                    }
                }
            };
        }
    }

    /** Reads an Optional option: null unsets it (Optional.empty()), any other value is wrapped. */
    private static final class Optionals implements TypeAdapterFactory {

        @Override
        @SuppressWarnings({"unchecked", "rawtypes"})
        public <T> TypeAdapter<T> create(Gson gson, TypeToken<T> token) {
            if (token.getRawType() != Optional.class) {
                return null;
            }
            Type wrapped = token.getType() instanceof ParameterizedType
                ? ((ParameterizedType) token.getType()).getActualTypeArguments()[0] : Object.class;
            TypeAdapter delegate = gson.getAdapter(TypeToken.get(wrapped));
            return (TypeAdapter<T>) new TypeAdapter<Optional<?>>() {
                @Override
                public void write(JsonWriter out, Optional<?> value) throws IOException {
                    if (value == null || value.isEmpty()) {
                        out.nullValue();
                    } else {
                        delegate.write(out, value.get());
                    }
                }

                @Override
                public Optional<?> read(JsonReader in) throws IOException {
                    if (in.peek() == JsonToken.NULL) {
                        in.nextNull();
                        return Optional.empty();
                    }
                    return Optional.ofNullable(delegate.read(in));
                }
            };
        }
    }

    /** Reads a file path option from a string: a path on the agent running the keyword. */
    private static final class PathAdapter extends TypeAdapter<Path> {

        @Override
        public void write(JsonWriter out, Path value) throws IOException {
            out.value(value.toString());
        }

        @Override
        public Path read(JsonReader in) throws IOException {
            return Paths.get(in.nextString());
        }
    }
}
