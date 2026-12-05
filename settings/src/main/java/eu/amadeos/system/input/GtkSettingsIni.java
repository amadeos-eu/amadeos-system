package eu.amadeos.system.input;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sets keys in the {@code [Settings]} group of a GTK {@code settings.ini} ({@code ~/.config/gtk-3.0},
 * {@code gtk-4.0}): keys already there get the new value in their line, missing ones are added right after the
 * group's header, in the order given; the group is added if missing. Other lines and groups stay as they are.
 */
public final class GtkSettingsIni {
    private GtkSettingsIni() {
    }

    // --8<-- [start:set]
    public static String set(String old, Map<String, String> values) {
        List<String> lines = new ArrayList<>(old.isEmpty() ? List.of() : List.of(old.split("\n", -1)));
        if (!lines.isEmpty() && lines.getLast().isEmpty()) lines.removeLast();
        int group = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).strip().equals("[Settings]")) group = i;
        }
        if (group < 0) {
            if (!lines.isEmpty()) lines.add("");
            lines.add("[Settings]");
            values.forEach((key, value) -> lines.add(key + "=" + value));
            return String.join("\n", lines) + "\n";
        }
        Set<String> done = new HashSet<>();
        for (int i = group + 1; i < lines.size() && !lines.get(i).strip().startsWith("["); i++) {
            String key = lines.get(i).split("=", 2)[0].strip();
            if (values.containsKey(key)) {
                lines.set(i, key + "=" + values.get(key));
                done.add(key);
            }
        }
        int at = group + 1;
        for (Map.Entry<String, String> e : values.entrySet()) {
            if (!done.contains(e.getKey())) lines.add(at++, e.getKey() + "=" + e.getValue());
        }
        return String.join("\n", lines) + "\n";
    }
    // --8<-- [end:set]
}
