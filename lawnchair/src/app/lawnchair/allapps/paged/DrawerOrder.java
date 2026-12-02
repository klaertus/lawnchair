package app.lawnchair.allapps.paged;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure ordering logic for the paged app drawer (One UI style custom order).
 * Keys are {@code app:<ComponentKey>} or {@code folder:<id>}.
 */
public final class DrawerOrder {

    public static final String APP_PREFIX = "app:";
    public static final String FOLDER_PREFIX = "folder:";

    private DrawerOrder() { }

    /**
     * Orders the visible keys: keys with a stored rank first (by rank), then keys without
     * one sorted by {@code fallback}. Stored keys that aren't visible are left out.
     */
    public static List<String> resolve(List<String> visibleKeys, Map<String, Integer> stored,
            Comparator<String> fallback) {
        List<String> ranked = new ArrayList<>();
        List<String> unranked = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String key : visibleKeys) {
            if (!seen.add(key)) continue;
            if (stored.containsKey(key)) {
                ranked.add(key);
            } else {
                unranked.add(key);
            }
        }
        ranked.sort(Comparator.comparing(stored::get));
        unranked.sort(fallback);
        ranked.addAll(unranked);
        return ranked;
    }

    /**
     * Returns the full new rank map after moving {@code key} to {@code toIndex} in the visible
     * {@code layout}. Stored keys that aren't visible keep their place relative to the visible
     * item that preceded them. Ranks are compacted to 0..n-1.
     */
    public static Map<String, Integer> withMove(List<String> layout, Map<String, Integer> stored,
            String key, int toIndex) {
        // Full previous order: visible layout with hidden stored keys re-inserted.
        List<String> full = mergeHidden(layout, stored);

        List<String> visible = new ArrayList<>(layout);
        visible.remove(key);
        int index = Math.max(0, Math.min(toIndex, visible.size()));
        String anchor = index == 0 ? null : visible.get(index - 1);

        full.remove(key);
        int insertAt;
        if (anchor == null) {
            // Just before the first visible item; leading hidden keys stay at the very start.
            int firstVisible = visible.isEmpty() ? full.size() : full.indexOf(visible.get(0));
            insertAt = firstVisible < 0 ? 0 : firstVisible;
        } else {
            insertAt = full.indexOf(anchor) + 1;
            // Skip hidden keys that are attached after the anchor.
            Set<String> visibleSet = new HashSet<>(visible);
            while (insertAt < full.size() && !visibleSet.contains(full.get(insertAt))) {
                insertAt++;
            }
        }
        full.add(insertAt, key);
        return ranksOf(full);
    }

    /** Ranks from a full sort of {@code keys}. */
    public static Map<String, Integer> sorted(List<String> keys, Comparator<String> cmp) {
        List<String> list = new ArrayList<>(keys);
        list.sort(cmp);
        return ranksOf(list);
    }

    /** Removes the {@code app:} keys belonging to {@code packageName} (app uninstalled). */
    public static Map<String, Integer> withoutPackage(Map<String, Integer> stored,
            String packageName) {
        String prefix = APP_PREFIX + packageName + "/";
        Map<String, Integer> result = new HashMap<>();
        for (Map.Entry<String, Integer> e : stored.entrySet()) {
            if (!e.getKey().startsWith(prefix)) {
                result.put(e.getKey(), e.getValue());
            }
        }
        return result;
    }

    private static List<String> mergeHidden(List<String> layout, Map<String, Integer> stored) {
        Set<String> visibleSet = new HashSet<>(layout);
        List<String> hidden = new ArrayList<>();
        for (String k : stored.keySet()) {
            if (!visibleSet.contains(k)) hidden.add(k);
        }
        hidden.sort(Comparator.comparing(stored::get));

        List<String> full = new ArrayList<>(layout);
        for (String h : hidden) {
            int rank = stored.get(h);
            // Insert after the last visible item whose stored rank is lower than the hidden one.
            int insertAt = 0;
            for (int i = 0; i < full.size(); i++) {
                Integer r = stored.get(full.get(i));
                if (r != null && r < rank) insertAt = i + 1;
            }
            full.add(insertAt, h);
        }
        return full;
    }

    private static Map<String, Integer> ranksOf(List<String> list) {
        Map<String, Integer> result = new HashMap<>();
        for (int i = 0; i < list.size(); i++) {
            result.put(list.get(i), i);
        }
        return result;
    }
}
