package ch.exense.step.library.playwright;

import com.microsoft.playwright.Locator;

import java.nio.file.Paths;
import java.util.function.Consumer;

/**
 * The {@code action} input of {@code Playwright_Action}: what is done on the element given by {@code locator}. Adding
 * an action is adding a constant here and its id to the schema enum, which {@code PlaywrightKeywordsSchemaTest} checks.
 */
enum ElementAction implements Operation {

    CLICK("click", c -> c.locator().click(c.options(Locator.ClickOptions.class))),
    DBLCLICK("dblclick", c -> c.locator().dblclick(c.options(Locator.DblclickOptions.class))),
    HOVER("hover", c -> c.locator().hover(c.options(Locator.HoverOptions.class))),
    FILL("fill", c -> c.locator().fill(c.input("value"), c.options(Locator.FillOptions.class)), "value"),
    TYPE("type", c -> c.locator().pressSequentially(c.input("value"),
        c.options(Locator.PressSequentiallyOptions.class)), "value"),
    PRESS("press", c -> c.locator().press(c.input("value"), c.options(Locator.PressOptions.class)), "value"),
    CHECK("check", c -> c.locator().check(c.options(Locator.CheckOptions.class))),
    UNCHECK("uncheck", c -> c.locator().uncheck(c.options(Locator.UncheckOptions.class))),
    SELECT("select", c -> c.locator().selectOption(c.input("value"), c.options(Locator.SelectOptionOptions.class)),
        "value"),
    CLEAR("clear", c -> c.locator().clear(c.options(Locator.ClearOptions.class))),
    FOCUS("focus", c -> c.locator().focus(c.options(Locator.FocusOptions.class))),
    SCROLL_INTO_VIEW("scrollIntoView", c -> c.locator().scrollIntoViewIfNeeded(
        c.options(Locator.ScrollIntoViewIfNeededOptions.class))),
    UPLOAD("upload", c -> c.locator().setInputFiles(Paths.get(c.input("value")),
        c.options(Locator.SetInputFilesOptions.class)), "value"),
    DRAG_TO("dragTo", c -> c.locator().dragTo(c.page().locator(c.input("target")),
        c.options(Locator.DragToOptions.class)), "target");

    /** The optional inputs of {@code Playwright_Action}, checked against those each action uses. */
    static final String[] OPTIONAL_INPUTS = {"value", "target"};

    private final String id;
    private final Consumer<Call> body;
    private final Inputs inputs;

    ElementAction(String id, Consumer<Call> body, String... inputs) {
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

    void run(Call call) {
        body.accept(call);
    }
}
