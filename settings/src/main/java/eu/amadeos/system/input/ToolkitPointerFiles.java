package eu.amadeos.system.input;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Hands the pointer to programs that do not read the X resources alone: GTK 3 and 4 take
 * {@code gtk-cursor-theme-name} and {@code gtk-cursor-theme-size} from their {@code settings.ini} (amadeOS runs no
 * XSETTINGS daemon), and the user's default cursor theme {@code ~/.icons/default/index.theme} serves programs
 * that ask for the theme "default". Other lines of these files stay as they are.
 */
public final class ToolkitPointerFiles {
    private final Path home;
    private final Path configHome;

    public ToolkitPointerFiles(Path home, Path configHome) {
        this.home = home;
        this.configHome = configHome;
    }

    public static ToolkitPointerFiles user() {
        Path home = Path.of(System.getProperty("user.home"));
        String config = System.getenv("XDG_CONFIG_HOME");
        return new ToolkitPointerFiles(home, config == null || config.isBlank() ? home.resolve(".config") : Path.of(config));
    }

    /** Writes the three files; returns false if one could not be written. */
    public boolean write(PointerSettings s) {
        boolean ok = true;
        for (String gtk : List.of("gtk-3.0", "gtk-4.0")) {
            Path ini = configHome.resolve(gtk).resolve("settings.ini");
            try {
                String old = Files.isRegularFile(ini) ? Files.readString(ini) : "";
                Files.createDirectories(ini.getParent());
                Files.writeString(ini, gtkSettings(old, s));
            } catch (IOException | RuntimeException e) {
                ok = false;
            }
        }
        try {
            Path index = home.resolve(".icons/default/index.theme");
            Files.createDirectories(index.getParent());
            Files.writeString(index, "# Written by amadeOS Settings > Mouse\n[Icon Theme]\nName=Default\nInherits="
                    + s.theme() + "\n");
        } catch (IOException | RuntimeException e) {
            ok = false;
        }
        return ok;
    }

    // --8<-- [start:gtk-settings]
    /** The settings.ini text with the two cursor keys set in its [Settings] group, which is added if missing. */
    static String gtkSettings(String old, PointerSettings s) {
        List<String> lines = new ArrayList<>(old.isEmpty() ? List.of() : List.of(old.split("\n", -1)));
        if (!lines.isEmpty() && lines.getLast().isEmpty()) lines.removeLast();
        String name = "gtk-cursor-theme-name=" + s.theme();
        String size = "gtk-cursor-theme-size=" + s.size();
        int group = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).strip().equals("[Settings]")) group = i;
        }
        if (group < 0) {
            if (!lines.isEmpty()) lines.add("");
            lines.addAll(List.of("[Settings]", name, size));
            return String.join("\n", lines) + "\n";
        }
        boolean nameSet = false;
        boolean sizeSet = false;
        int end = group + 1;
        while (end < lines.size() && !lines.get(end).strip().startsWith("[")) {
            String key = lines.get(end).split("=", 2)[0].strip();
            if (key.equals("gtk-cursor-theme-name")) {
                lines.set(end, name);
                nameSet = true;
            } else if (key.equals("gtk-cursor-theme-size")) {
                lines.set(end, size);
                sizeSet = true;
            }
            end++;
        }
        if (!sizeSet) lines.add(group + 1, size);
        if (!nameSet) lines.add(group + 1, name);
        return String.join("\n", lines) + "\n";
    }
    // --8<-- [end:gtk-settings]
}
