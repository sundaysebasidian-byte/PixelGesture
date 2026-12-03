package com.pixelgesture;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Snapshot shared by display, filtering and selection. Positions never identify apps. */
final class AppCatalog {
    static final class Entry {
        final String pkg, name;
        String display;
        final String search;

        Entry(String pkg, String rawName) {
            this.pkg = pkg;
            this.name = rawName == null || rawName.trim().isEmpty() ? pkg : rawName.trim();
            this.search = (name + "\n" + pkg).toLowerCase(Locale.ROOT);
        }
        @Override public String toString() { return display; }
    }

    private final Map<String, Entry> byPackage = new HashMap<>();
    final List<Entry> rows;

    AppCatalog(List<Entry> entries, Locale locale) {
        Map<String, Integer> counts = new HashMap<>();
        for (Entry row : entries) {
            if (byPackage.putIfAbsent(row.pkg, row) == null)
                counts.put(row.name, counts.getOrDefault(row.name, 0) + 1);
        }
        ArrayList<Entry> sorted = new ArrayList<>(byPackage.values());
        Collator collator = Collator.getInstance(locale);
        for (Entry e : sorted)
            e.display = counts.get(e.name) > 1 ? e.name + " · " + e.pkg : e.name;
        sorted.sort((a, b) -> {
            int cmp = collator.compare(a.name, b.name);
            return cmp == 0 ? a.pkg.compareTo(b.pkg) : cmp;
        });
        rows = Collections.unmodifiableList(sorted);
    }

    Entry find(String pkg) { return byPackage.get(pkg); }
    List<Entry> matching(String query) {
        String term = query.trim().toLowerCase(Locale.ROOT);
        if (term.isEmpty()) return rows;
        List<Entry> result = new ArrayList<>();
        for (Entry row : rows) if (row.search.contains(term)) result.add(row);
        return result;
    }
}
