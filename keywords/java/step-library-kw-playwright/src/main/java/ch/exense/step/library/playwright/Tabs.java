package ch.exense.step.library.playwright;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.TimeoutError;

import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Finds the tab named by the {@code value} of the {@code switchTab} action of {@code Playwright_Page}, waiting for it
 * up to the timeout, since a tab opened by the application, such as a popup, appears after the action that opens it.
 * <ul>
 * <li>{@code first}: the first tab;</li>
 * <li>{@code last}: the tab opened last, other than the current one;</li>
 * <li>a number: the tab at that position, counted from 1 in the order the tabs were opened;</li>
 * <li>else, the tab opened last, other than the current one, whose title contains the value, or whose address
 * matches it as a glob pattern ({@code **}{@code /help/*}) or as a path of the application.</li>
 * </ul>
 */
final class Tabs {

    /** The options of {@code switchTab}. */
    public static class SwitchTabOptions {
        /** Milliseconds to wait for the tab; by default, the default timeout of the session. */
        public Double timeout;
    }

    private Tabs() {
    }

    static Page find(Call call) {
        SwitchTabOptions options = call.options(SwitchTabOptions.class);
        double timeout = options.timeout != null ? options.timeout : call.session().defaultTimeout();
        String value = call.input("value").trim();
        long deadline = System.nanoTime() + (long) (timeout * 1_000_000);
        while (true) {
            Page found = match(call.session(), value, false);
            if (found != null) {
                return found;
            }
            if (System.nanoTime() >= deadline) {
                found = match(call.session(), value, true);
                if (found != null) {
                    return found;
                }
                throw new TimeoutError("No tab matches '" + value + "' after " + (long) timeout + " ms. Open tabs: "
                    + describe(call.session()) + ".");
            }
            // Playwright delivers the tabs opened meanwhile while it is called
            call.session().getPage().waitForTimeout(100);
        }
    }

    /**
     * @param orCurrent whether the current tab may match a title or an address, when no other does
     */
    private static Page match(PlaywrightSession session, String value, boolean orCurrent) {
        List<Page> tabs = session.tabs();
        Page current = session.getPage();
        if (value.equalsIgnoreCase("first")) {
            return tabs.isEmpty() ? null : tabs.get(0);
        }
        if (value.matches("\\d+")) {
            int position = Integer.parseInt(value);
            if (position < 1) {
                throw new IllegalArgumentException("Tabs are counted from 1, not " + position + ".");
            }
            return position <= tabs.size() ? tabs.get(position - 1) : null;
        }
        boolean last = value.equalsIgnoreCase("last");
        for (int i = tabs.size() - 1; i >= 0; i--) {
            Page tab = tabs.get(i);
            if (tab != current && !tab.isClosed() && (last || matches(session, tab, value))) {
                return tab;
            }
        }
        return orCurrent && !last && matches(session, current, value) ? current : null;
    }

    private static boolean matches(PlaywrightSession session, Page tab, String value) {
        String url = tab.url();
        if (value.contains("*")) {
            if (glob(value).matcher(url).matches()) {
                return true;
            }
        } else {
            try {
                if (session.resolve(value).toString().equals(url)) {
                    return true;
                }
            } catch (IllegalArgumentException notAPath) {
                // a title
            }
        }
        try {
            return tab.title().contains(value);
        } catch (RuntimeException closing) {
            return false;
        }
    }

    /** A Playwright glob: {@code **} matches anything, {@code *} anything but '/'. */
    static Pattern glob(String glob) {
        StringBuilder regex = new StringBuilder();
        for (int i = 0; i < glob.length(); i++) {
            char c = glob.charAt(i);
            if (c == '*') {
                if (i + 1 < glob.length() && glob.charAt(i + 1) == '*') {
                    regex.append(".*");
                    i++;
                } else {
                    regex.append("[^/]*");
                }
            } else {
                regex.append(Pattern.quote(String.valueOf(c)));
            }
        }
        return Pattern.compile(regex.toString());
    }

    private static String describe(PlaywrightSession session) {
        List<Page> tabs = session.tabs();
        return tabs.stream().map(tab -> {
            String title;
            try {
                title = tab.title();
            } catch (RuntimeException closing) {
                title = "?";
            }
            return (tabs.indexOf(tab) + 1) + ": '" + title + "' (" + tab.url() + ")";
        }).collect(Collectors.joining(", "));
    }
}
