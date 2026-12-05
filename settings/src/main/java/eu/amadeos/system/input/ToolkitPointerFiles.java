package eu.amadeos.system.input;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Hands the pointer to programs that do not read the X resources alone: GTK 3 and 4 take
 * {@code gtk-cursor-theme-name} and {@code gtk-cursor-theme-size} from their {@code settings.ini} when no XSETTINGS
 * daemon runs (while xsettingsd runs, its values win, see {@code XSettingsSync}), and the user's default cursor
 * theme {@code ~/.icons/default/index.theme} serves programs that ask for the theme "default". Other lines of these
 * files stay as they are.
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
        Map<String, String> values = new LinkedHashMap<>();
        values.put("gtk-cursor-theme-name", s.theme());
        values.put("gtk-cursor-theme-size", Integer.toString(s.size()));
        return GtkSettingsIni.set(old, values);
    }
    // --8<-- [end:gtk-settings]
}
