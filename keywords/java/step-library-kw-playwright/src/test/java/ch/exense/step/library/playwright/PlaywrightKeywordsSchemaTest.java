package ch.exense.step.library.playwright;

import jakarta.json.JsonObject;
import jakarta.json.JsonString;
import org.junit.Assert;
import org.junit.Test;
import org.yaml.snakeyaml.Yaml;
import step.handlers.javahandler.Keyword;
import step.handlers.javahandler.jsonschema.KeywordJsonSchemaCreator;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * The schemas of the keywords ({@code @Keyword(schema = ...)}, from {@link KeywordSchemas}) as Step reads them, and
 * their enums against the operation enums: one statement of each operation, checked here instead of kept in sync by
 * hand.
 */
public class PlaywrightKeywordsSchemaTest {

    /** The enum inputs of the declarations, by keyword and input, and the operations they must list. */
    private static final Map<String, Operation[]> ENUMS = Map.of(
        "Playwright_Action.action", ElementAction.values(),
        "Playwright_Get.property", ElementProperty.values(),
        "Playwright_Expect.assertion", Assertion.values(),
        "Playwright_Page.action", PageAction.values());

    /** The optional inputs each keyword checks against its operations. */
    private static final Map<String, String[]> OPTIONAL_INPUTS = Map.of(
        "Playwright_Action", ElementAction.OPTIONAL_INPUTS,
        "Playwright_Get", ElementProperty.OPTIONAL_INPUTS,
        "Playwright_Expect", Assertion.OPTIONAL_INPUTS,
        "Playwright_Page", PageAction.OPTIONAL_INPUTS);

    private static Map<String, JsonObject> generated() throws Exception {
        KeywordJsonSchemaCreator creator = new KeywordJsonSchemaCreator();
        Map<String, JsonObject> schemas = new HashMap<>();
        for (Method method : PlaywrightKeywords.class.getMethods()) {
            Keyword keyword = method.getAnnotation(Keyword.class);
            if (keyword != null) {
                schemas.put(keyword.name(), creator.createJsonSchemaForKeyword(method));
            }
        }
        return schemas;
    }

    /** Each keyword's description and schema, as given by its annotation. */
    static Map<String, Map<String, Object>> declared() {
        Map<String, Map<String, Object>> declarations = new HashMap<>();
        for (Method method : PlaywrightKeywords.class.getMethods()) {
            Keyword keyword = method.getAnnotation(Keyword.class);
            if (keyword != null) {
                // JSON is YAML
                declarations.put(keyword.name(), Map.of("description", keyword.description(),
                    "schema", new Yaml().load(keyword.schema())));
            }
        }
        return declarations;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Map<String, Object>> properties(Map<String, Object> declaration) {
        return (Map<String, Map<String, Object>>) ((Map<String, Object>) declaration.get("schema")).get("properties");
    }

    private static Set<String> keys(JsonObject schema, String member) {
        if (!schema.containsKey(member)) {
            return Set.of();
        }
        return "properties".equals(member)
            ? new TreeSet<>(schema.getJsonObject(member).keySet())
            : schema.getJsonArray(member).getValuesAs(JsonString.class).stream().map(JsonString::getString)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void stepReadsTheSchemasOfTheAnnotations() throws Exception {
        Map<String, JsonObject> generated = generated();
        Map<String, Map<String, Object>> declared = declared();
        Assert.assertEquals(Set.of("Playwright_Start", "Playwright_Stop", "Playwright_Action", "Playwright_Get",
            "Playwright_Expect", "Playwright_Page"), generated.keySet());
        for (Map.Entry<String, JsonObject> keyword : generated.entrySet()) {
            Map<String, Map<String, Object>> properties = properties(declared.get(keyword.getKey()));
            Assert.assertEquals(keyword.getKey(), new TreeSet<>(properties.keySet()),
                keys(keyword.getValue(), "properties"));
            Assert.assertTrue(keyword.getKey() + " requires only its inputs",
                properties.keySet().containsAll(keys(keyword.getValue(), "required")));
            properties.forEach((name, property) -> Assert.assertNotNull(keyword.getKey() + "." + name,
                property.get("type")));
        }
    }

    @Test
    public void theDescriptorDeclaresNoKeyword() throws Exception {
        try (InputStream in = PlaywrightKeywordsSchemaTest.class.getResourceAsStream("/automation-package.yaml")) {
            Map<String, Object> descriptor = new Yaml().load(in);
            Assert.assertFalse("Step would register the annotated keywords a second time",
                descriptor.containsKey("keywords"));
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    public void enumsListTheOperations() throws Exception {
        Map<String, Map<String, Object>> declared = declared();
        Set<String> declaredEnums = new HashSet<>();
        for (Map.Entry<String, Map<String, Object>> keyword : declared.entrySet()) {
            properties(keyword.getValue()).forEach((name, property) -> {
                if (property.containsKey("enum")) {
                    declaredEnums.add(keyword.getKey() + "." + name);
                }
            });
        }
        Set<String> expectedEnums = new HashSet<>(ENUMS.keySet());
        expectedEnums.add(TRACE);
        Assert.assertEquals("every enum input maps to its operations", expectedEnums, declaredEnums);

        ENUMS.forEach((input, operations) -> {
            String[] keywordAndInput = input.split("\\.");
            Map<String, Object> property = properties(declared.get(keywordAndInput[0])).get(keywordAndInput[1]);
            Assert.assertEquals(input, Operation.ids(operations), property.get("enum"));
        });
        // Quoted in the YAML: an unquoted on or off would be read as a boolean
        Assert.assertEquals(TRACE, TraceMode.ids(), properties(declared.get("Playwright_Start")).get("trace").get("enum"));
    }

    private static final String TRACE = "Playwright_Start.trace";

    @Test
    public void operationsUseOnlyDeclaredInputs() throws Exception {
        Map<String, Map<String, Object>> declared = declared();
        ENUMS.forEach((input, operations) -> {
            String keyword = input.split("\\.")[0];
            Set<String> optional = new HashSet<>(Arrays.asList(OPTIONAL_INPUTS.get(keyword)));
            Assert.assertTrue(keyword, properties(declared.get(keyword)).keySet().containsAll(optional));
            for (Operation operation : operations) {
                Assert.assertTrue(keyword + " " + operation.id() + " uses " + operation.inputs().accepted(),
                    optional.containsAll(operation.inputs().accepted()));
            }
        });
    }

    @Test
    public void everyInputIsDescribedAndEveryOperationMeasurable() throws Exception {
        for (Map.Entry<String, Map<String, Object>> keyword : declared().entrySet()) {
            Assert.assertNotNull(keyword.getKey(), keyword.getValue().get("description"));
            properties(keyword.getValue()).forEach((name, property) ->
                Assert.assertNotNull(keyword.getKey() + "." + name, property.get("description")));
            if (OPTIONAL_INPUTS.containsKey(keyword.getKey())) {
                Assert.assertTrue(keyword.getKey(),
                    properties(keyword.getValue()).containsKey(PlaywrightKeywords.ACTION_NAME));
            }
        }
    }
}
