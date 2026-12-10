package ch.exense.step.library.playwright;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;

import java.io.Closeable;
import java.net.URI;

/**
 * What the Playwright keywords keep in the Step session: the browser opened by {@code Playwright_Start} on the
 * resolved address of the target. Step closes it with the session, which closes the browser if
 * {@code Playwright_Stop} did not.
 */
public class PlaywrightSession implements Closeable {

    private final Playwright playwright;
    private final Browser browser;
    private final Page page;
    private final URI base;
    private boolean closed;

    PlaywrightSession(Playwright playwright, Browser browser, Page page, URI sutUrl) {
        this.playwright = playwright;
        this.browser = browser;
        this.page = page;
        this.base = base(sutUrl);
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

    public synchronized boolean isClosed() {
        return closed;
    }

    /** Closes the browser. Does nothing if already done. */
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
