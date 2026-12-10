package ch.exense.step.library.playwright;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Request;
import com.microsoft.playwright.Tracing;
import com.microsoft.playwright.Video;

import java.io.Closeable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

/**
 * What the Playwright keywords keep in the Step session: the browser opened by {@code Playwright_Start} on the
 * resolved address of the target, its tabs and the one the keywords act on, the last console messages, and its
 * trace if one is recorded. Step closes it with the session, which closes the
 * browser if {@code Playwright_Stop} did not; the trace is then lost, since only a keyword can attach it.
 */
public class PlaywrightSession implements Closeable {

    private final Playwright playwright;
    private final Browser browser;
    private final BrowserContext context;
    /** The first tab, whose video Playwright_Stop attaches. */
    private final Page first;
    /** The tab the keywords act on, and those selected before it, most recent first. */
    private Page current;
    private final Deque<Page> previous = new ArrayDeque<>();
    /** The last console messages, page errors and failed requests of every tab, oldest first. */
    private final Deque<String> console = new ArrayDeque<>();
    private final URI base;
    private final TraceMode trace;
    private final boolean video;
    /** Playwright's default timeout, which Playwright_Start may change. */
    static final double DEFAULT_TIMEOUT_MS = 30_000;
    private double defaultTimeout = DEFAULT_TIMEOUT_MS;
    private boolean failed;
    private boolean closed;

    /**
     * @param video whether the context records a video (the context option recordVideoDir is given)
     */
    PlaywrightSession(Playwright playwright, Browser browser, BrowserContext context, Page page, URI sutUrl,
                      TraceMode trace, boolean video) {
        this.playwright = playwright;
        this.browser = browser;
        this.context = context;
        this.first = page;
        this.current = page;
        this.base = base(sutUrl);
        this.trace = trace;
        this.video = video;
        // Playwright delivers the events while the keywords call it, on the thread of the keyword
        context.onConsoleMessage(message -> log(message.page(), message.type(),
            message.text() + (message.location() == null || message.location().isEmpty() ? ""
                : " (" + message.location() + ")")));
        context.onWebError(error -> log(error.page(), "pageerror", error.error()));
        context.onRequestFailed(request -> log(pageOf(request), "requestfailed",
            request.method() + " " + request.url() + ": " + request.failure()));
    }

    /** The tab of a request; none for the request of a service worker, which has no frame. */
    private static Page pageOf(Request request) {
        try {
            return request.frame().page();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Sets how long actions, reads and page actions wait by default, in milliseconds. Assertions keep theirs. */
    void defaultTimeout(double milliseconds) {
        defaultTimeout = milliseconds;
        context.setDefaultTimeout(milliseconds);
    }

    double defaultTimeout() {
        return defaultTimeout;
    }

    /** The number of console lines kept: the last ones. */
    static final int CONSOLE_LINES = 200;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    private synchronized void log(Page page, String type, String text) {
        if (console.size() == CONSOLE_LINES) {
            console.removeFirst();
        }
        console.addLast(LocalTime.now().format(TIME) + " [tab " + tabNumber(page) + "] " + type + ": " + text);
    }

    private String tabNumber(Page page) {
        int index = page == null ? -1 : context.pages().indexOf(page);
        return index < 0 ? "?" : String.valueOf(index + 1);
    }

    /** The console messages, page errors and failed requests kept, one per line; empty when there are none. */
    synchronized String consoleLog() {
        return console.isEmpty() ? "" : String.join("\n", console) + "\n";
    }

    /** The address of the application as a directory, so that relative paths keep its context path. */
    private static URI base(URI sutUrl) {
        String path = sutUrl.getRawPath();
        if (path == null || path.isEmpty()) {
            path = "/";
        } else if (!path.endsWith("/")) {
            path += "/";
        }
        return URI.create(sutUrl.getScheme() + "://" + sutUrl.getRawAuthority() + path);
    }

    /**
     * The tab the keywords act on. When the application closed it, the tab selected before it, or else the first
     * tab still open.
     */
    public synchronized Page getPage() {
        while (current.isClosed() && !previous.isEmpty()) {
            current = previous.removeFirst();
        }
        if (current.isClosed()) {
            List<Page> open = context.pages();
            if (!open.isEmpty()) {
                current = open.get(0);
            }
        }
        return current;
    }

    /** The open tabs, in the order they were opened. */
    List<Page> tabs() {
        return context.pages();
    }

    /** Makes a tab the one the keywords act on, and brings it to the front. */
    synchronized void switchTo(Page tab) {
        if (tab != current) {
            previous.remove(tab);
            previous.addFirst(current);
            current = tab;
        }
        tab.bringToFront();
    }

    /** Closes the tab the keywords act on, which go back to the tab selected before it. */
    synchronized void closeTab() {
        Page closing = getPage();
        if (tabs().size() <= 1) {
            throw new IllegalStateException("This is the last tab: close the browser with Playwright_Stop.");
        }
        closing.close();
        getPage().bringToFront();
    }

    /**
     * Resolves a path against the address of the target, refusing any address: a plan names pages of its target,
     * never an address. A leading '/' is relative to the application too, not to the root of the server, so that
     * {@code /account/register} on {@code https://host/app/} gives {@code https://host/app/account/register}.
     */
    URI resolve(String path) {
        URI relative;
        try {
            relative = URI.create(path.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Not a valid path: '" + path + "'.", e);
        }
        if (relative.isAbsolute() || relative.getRawAuthority() != null) {
            throw new IllegalArgumentException("Give a path relative to the application, not an address: '" + path + "'.");
        }
        String raw = relative.toString();
        while (raw.startsWith("/")) {
            raw = raw.substring(1);
        }
        return base.resolve(raw);
    }

    /** Records that a Playwright keyword of the session failed, which keeps a {@code retainOnFailure} trace. */
    synchronized void markFailed() {
        failed = true;
    }

    /**
     * Stops recording the trace and returns it as a temporary zip file, to be attached and deleted by the caller.
     * Empty when no trace is recorded, or when a {@code retainOnFailure} trace is discarded because nothing failed.
     */
    synchronized Optional<Path> stopTrace() {
        if (closed || trace == TraceMode.OFF) {
            return Optional.empty();
        }
        if (trace == TraceMode.RETAIN_ON_FAILURE && !failed) {
            context.tracing().stop();
            return Optional.empty();
        }
        try {
            Path zip = Files.createTempFile("playwright-trace", ".zip");
            context.tracing().stop(new Tracing.StopOptions().setPath(zip));
            return Optional.of(zip);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create the trace file", e);
        }
    }

    /**
     * Closes the page and returns the video of the session, recorded when the context option recordVideoDir is
     * given: Playwright writes it on closing. Empty when no video is recorded. The caller deletes the file.
     */
    synchronized Optional<Path> closeVideo() {
        if (closed || !video) {
            return Optional.empty();
        }
        Video recorded = first.video();
        context.close();
        return Optional.of(recorded.path());
    }

    public synchronized boolean isClosed() {
        return closed;
    }

    /** Closes the browser, discarding a trace not stopped before. Does nothing if already done. */
    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            browser.close();
        } finally {
            playwright.close();
        }
    }
}
