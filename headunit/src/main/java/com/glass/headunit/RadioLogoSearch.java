package com.glass.headunit;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Pages through the directory for logos of one station name: Malaysian stations first, the rest of the world only after those run out. Pure apart from the source. */
final class RadioLogoSearch {

    /** Where the pages come from (the directory); malaysia says which list, offset where in it. */
    interface Source { List<RadioPick.Cand> page(boolean malaysia, int offset) throws IOException; }

    private static final int MAX_PAGES_PER_STEP = 4;

    private final String query;
    private final Set<String> seen = new HashSet<>();
    private boolean malaysia = true;
    private int offset;
    private boolean done;

    RadioLogoSearch(String query) { this.query = query; }

    /** True when the whole directory has been looked through. */
    boolean exhausted() { return done; }

    /** True while the answers still come from the Malaysian list. */
    boolean inMalaysia() { return malaysia && !done; }

    /**
     * The next logos to show (at most max, none seen before). Reads pages until it has something, the directory is
     * through, or a few pages were read; call it again for more. Throws when the directory cannot be reached.
     */
    List<RadioPick.Cand> next(Source src, int max) throws IOException {
        List<RadioPick.Cand> out = new ArrayList<>();
        for (int pages = 0; pages < MAX_PAGES_PER_STEP && !done && out.isEmpty(); pages++) {
            final boolean fromMy = malaysia;
            List<RadioPick.Cand> page = src.page(fromMy, offset);
            offset += RadioBrowser.PAGE;
            if (page.size() < RadioBrowser.PAGE) {
                if (malaysia) { malaysia = false; offset = 0; } else done = true;
            }
            List<RadioPick.Cand> usable = new ArrayList<>();
            for (RadioPick.Cand c : page) if (fromMy || !"MY".equalsIgnoreCase(c.country)) usable.add(c);   // Malaysian ones were shown first
            for (RadioPick.Cand c : RadioPick.logos(query, usable, RadioBrowser.PAGE)) {
                if (out.size() >= max) break;
                if (seen.add(c.logo.toLowerCase(Locale.ROOT))) out.add(c);
            }
        }
        return out;
    }
}
