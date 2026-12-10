package ch.exense.step.library.playwright;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Tracing;
import com.microsoft.playwright.Video;

import java.io.Closeable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * What the Playwright keywords keep in the Step session: the browser opened by {@code Playwright_Start} on the
 * resolved address of the target, and its trace if one is recorded. Step closes it with the session, which closes the
 * browser if {@code Playwright_Stop} did not; the trace is then lost, since only a keyword can attach it.
 */
public class PlaywrightSession implements Closeable {

    private final Playwright playwright;
    private final Browser browser;
    private final BrowserContext context;
    private final Page page;
    private final URI base;
    private final TraceMode trace;
    private final boolean video;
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
        this.page = page;
        this.base = base(sutUrl);
        this.trace = trace;
        this.video = video;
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

    public Page getPage() {
        return page;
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
        Video recorded = page.video();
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
