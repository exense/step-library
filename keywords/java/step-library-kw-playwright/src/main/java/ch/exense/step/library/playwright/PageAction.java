package ch.exense.step.library.playwright;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.LoadState;

import java.util.function.Consumer;

/**
 * The {@code action} input of {@code Playwright_Page}: what is done on the page as a whole. Paths are relative to the
 * address of the application, which the registry gives: a plan never holds an address.
 */
enum PageAction implements Operation {

    NAVIGATE("navigate", c -> c.page().navigate(c.session().resolve(c.input("value")).toString(),
        c.options(Page.NavigateOptions.class)), "value"),
    BACK("back", c -> c.page().goBack(c.options(Page.GoBackOptions.class))),
    FORWARD("forward", c -> c.page().goForward(c.options(Page.GoForwardOptions.class))),
    RELOAD("reload", c -> c.page().reload(c.options(Page.ReloadOptions.class))),
    WAIT_FOR_URL("waitForURL", c -> c.page().waitForURL(url(c), c.options(Page.WaitForURLOptions.class)), "value"),
    WAIT_FOR_LOAD_STATE("waitForLoadState", c -> c.page().waitForLoadState(loadState(c),
        c.options(Page.WaitForLoadStateOptions.class)), "value?"),
    SWITCH_TAB("switchTab", c -> c.session().switchTo(Tabs.find(c)), "value"),
    CLOSE_TAB("closeTab", c -> {
        c.noOptions();
        c.session().closeTab();
    });

    /** The optional inputs of {@code Playwright_Page}, checked against those each action uses. */
    static final String[] OPTIONAL_INPUTS = {"value"};

    private final String id;
    private final Consumer<Call> body;
    private final Inputs inputs;

    PageAction(String id, Consumer<Call> body, String... inputs) {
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

    /** A glob pattern such as {@code **}{@code /account/*} as given, else a path resolved against the application. */
    private static String url(Call call) {
        String value = call.input("value");
        return value.contains("*") ? value : call.session().resolve(value).toString();
    }

    private static LoadState loadState(Call call) {
        String value = call.input("value");
        return value == null || value.isEmpty() ? LoadState.LOAD : Options.parseEnum(LoadState.class, value, "load state");
    }
}
