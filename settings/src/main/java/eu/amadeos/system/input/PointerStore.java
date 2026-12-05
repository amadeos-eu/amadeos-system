package eu.amadeos.system.input;

import eu.amadeos.commons.config.PropertiesFile;
import eu.amadeos.system.base.xdg.XdgDirectories;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Reads and writes {@code ~/.config/amadeos/pointer.conf} ({@code theme}, {@code size}). Without that file the
 * pointer Settings &gt; Accessibility kept in {@code accessibility.conf} until 1.4 is taken over, and written
 * to {@code pointer.conf} the first time.
 */
public final class PointerStore {
    public static final String FILE_NAME = "pointer.conf";

    private final Path file;
    private final Path legacy;

    public PointerStore(Path file, Path legacyAccessibility) {
        this.file = file;
        this.legacy = legacyAccessibility;
    }

    public static PointerStore user() {
        Path dir = XdgDirectories.amadeosConfigDir();
        return new PointerStore(dir.resolve(FILE_NAME), dir.resolve(AccessibilityStore.FILE_NAME));
    }

    /** True once the user chose a pointer, here or on the old Accessibility page. */
    public boolean chosen() {
        return Files.isRegularFile(file) || legacyPointer() != null;
    }

    public PointerSettings load() {
        if (Files.isRegularFile(file)) {
            Properties p = read(file);
            return new PointerSettings(p.getProperty("theme"), integer(p.getProperty("size"), 24));
        }
        Properties old = legacyPointer();
        if (old != null) {
            // Taken over once, so that saving Accessibility, which no longer writes these keys, loses nothing.
            PointerSettings taken = new PointerSettings(PointerSettings.legacyTheme(old.getProperty("pointer")),
                    integer(old.getProperty("pointer.size"), 24));
            try {
                save(taken);
            } catch (RuntimeException e) {
                // read-only home: the old file keeps serving
            }
            return taken;
        }
        return PointerSettings.DEFAULTS;
    }

    public void save(PointerSettings s) {
        Properties p = new Properties();
        p.setProperty("theme", s.theme());
        p.setProperty("size", Integer.toString(s.size()));
        PropertiesFile.store(file, p, "amadeOS mouse pointer (Settings > Mouse)");
    }

    private Properties legacyPointer() {
        if (legacy == null || !Files.isRegularFile(legacy)) return null;
        Properties p = read(legacy);
        return p.getProperty("pointer") == null ? null : p;
    }

    private static Properties read(Path path) {
        try {
            return PropertiesFile.load(path);
        } catch (RuntimeException e) {
            return new Properties();
        }
    }

    private static int integer(String value, int fallback) {
        try {
            return value == null ? fallback : Integer.parseInt(value.strip());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
