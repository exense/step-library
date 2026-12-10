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
 * The published declarations ({@code automation-package.yaml}) against the schemas Step generates from the
 * {@code @Input} parameters, and their enums against the operation enums: one statement of each input and of each
 * operation, checked here instead of kept in sync by hand.
 */
public class PlaywrightKeywordsSchemaTest {

    static final String JAR = "step-library-kw-playwright.jar";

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

    @SuppressWarnings("unchecked")
    static Map<String, Map<String, Object>> declared() throws Exception {
        try (InputStream in = PlaywrightKeywordsSchemaTest.class.getResourceAsStream("/automation-package.yaml")) {
            Map<String, Object> descriptor = new Yaml().load(in);
            Map<String, Map<String, Object>> declarations = new HashMap<>();
            for (Map<String, Object> entry : (List<Map<String, Object>>) descriptor.get("keywords")) {
                Map<String, Object> script = (Map<String, Object>) entry.get("GeneralScript");
                Assert.assertEquals(JAR, script.get("scriptFile"));
                declarations.put((String) script.get("name"), script);
            }
            return declarations;
        }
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
    public void declarationsMatchTheKeywordInputs() throws Exception {
        Map<String, JsonObject> generated = generated();
        Map<String, Map<String, Object>> declared = declared();
        Assert.assertEquals(new TreeSet<>(generated.keySet()), new TreeSet<>(declared.keySet()));

        for (Map.Entry<String, JsonObject> keyword : generated.entrySet()) {
            Map<String, Object> schema = (Map<String, Object>) declared.get(keyword.getKey()).get("schema");
            Map<String, Map<String, Object>> properties = properties(declared.get(keyword.getKey()));
            Assert.assertEquals(keyword.getKey(), keys(keyword.getValue(), "properties"),
                new TreeSet<>(properties.keySet()));
            Assert.assertEquals(keyword.getKey(), keys(keyword.getValue(), "required"),
                new TreeSet<>((List<String>) schema.get("required")));
            for (String property : properties.keySet()) {
                Assert.assertEquals(keyword.getKey() + "." + property,
                    keyword.getValue().getJsonObject("properties").getJsonObject(property).getString("type"),
                    properties.get(property).get("type"));
            }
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
