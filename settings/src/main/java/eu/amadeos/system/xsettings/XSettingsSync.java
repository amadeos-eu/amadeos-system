package eu.amadeos.system.xsettings;

import eu.amadeos.commons.theme.ThemeStore;
import eu.amadeos.system.base.xdg.XdgDirectories;
import eu.amadeos.system.display.DisplayApplier;
import eu.amadeos.system.display.ScaleStore;
import eu.amadeos.system.input.GtkSettingsIni;
import eu.amadeos.system.input.InputSettingsStore;
import eu.amadeos.system.input.PointerStore;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Hands the desktop's settings to the other toolkits while the session runs. amadeOS starts the XSETTINGS daemon
 * xsettingsd at login ({@code /etc/amadeos/autostart.d/12-amadeos-xsettings}) with
 * {@code ~/.config/amadeos/xsettingsd.conf}; {@link #update()} writes that file anew from the Settings' files,
 * and the daemon, told with SIGHUP, passes the new values to every running GTK and Java program at once: the
 * GTK theme light or dark like the desktop, the pointer, the font size, smooth text, the double-click time. The
 * same values go into GTK's {@code settings.ini} (programs started while no daemon runs) and, for GTK 4 and the
 * desktop portals, into the GNOME settings. Called by the Settings after a change of the theme, the font size, the
 * pointer or the mouse, and at login ({@code amadeos-settings xsettings}).
 */
public final class XSettingsSync {
    private static final Logger LOGGER = Logger.getLogger(XSettingsSync.class.getName());
    public static final String FILE_NAME = "xsettingsd.conf";

    private final Path amadeosConfig;
    private final Path configHome;
    private final Supplier<ToolkitSettings> settings;
    private final Consumer<List<String>> commands;

    /**
     * @param amadeosConfig {@code ~/.config/amadeos}, where xsettingsd.conf goes
     * @param configHome    {@code ~/.config}, with GTK's {@code gtk-3.0} and {@code gtk-4.0}
     * @param settings      reads the current settings
     * @param commands      runs a command, its failure ignored (gsettings, pkill)
     */
    public XSettingsSync(Path amadeosConfig, Path configHome, Supplier<ToolkitSettings> settings,
                         Consumer<List<String>> commands) {
        this.amadeosConfig = amadeosConfig;
        this.configHome = configHome;
        this.settings = settings;
        this.commands = commands;
    }

    /** The running user's: the files under {@code $XDG_CONFIG_HOME}, the real commands. */
    public static XSettingsSync user() {
        Path amadeos = XdgDirectories.amadeosConfigDir();
        return new XSettingsSync(amadeos, amadeos.getParent(), () -> ToolkitSettings.of(ThemeStore.system().current(),
                PointerStore.user().load(), InputSettingsStore.user().load().mouse().doubleClickMs(),
                ScaleStore.user().effective(new DisplayApplier()::query)), XSettingsSync::runQuietly);
    }

    // --8<-- [start:update]
    /** Writes the files and tells a running xsettingsd to read them; returns false if a file could not be written. */
    public boolean update() {
        ToolkitSettings s = settings.get();
        boolean ok = write(amadeosConfig.resolve(FILE_NAME), s.xsettingsdConfig());
        for (String gtk : List.of("gtk-3.0", "gtk-4.0")) {
            Path ini = configHome.resolve(gtk).resolve("settings.ini");
            try {
                String old = Files.isRegularFile(ini) ? Files.readString(ini) : "";
                ok &= write(ini, GtkSettingsIni.set(old, s.gtkIni()));
            } catch (IOException e) {
                ok = false;
            }
        }
        // GTK 4 with libadwaita and the portals' file dialogs ask the GNOME settings whether to be dark.
        commands.accept(List.of("gsettings", "set", "org.gnome.desktop.interface", "color-scheme",
                s.dark() ? "prefer-dark" : "default"));
        commands.accept(List.of("gsettings", "set", "org.gnome.desktop.interface", "gtk-theme", s.gtkTheme()));
        // Only the user's own daemon; without one (before login is done, or switched off) nothing happens.
        commands.accept(List.of("pkill", "-HUP", "-x", "-u", Long.toString(uid()), "xsettingsd"));
        return ok;
    }
    // --8<-- [end:update]

    /** Writes through a temporary file, so the daemon never reads half a file. */
    static boolean write(Path file, String text) {
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, text);
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException | RuntimeException e) {
            LOGGER.warning("Cannot write " + file + ": " + e.getMessage());
            return false;
        }
    }

    private static long uid() {
        try {
            Object uid = Files.getAttribute(Path.of("/proc/self"), "unix:uid");
            return ((Number) uid).longValue();
        } catch (IOException | RuntimeException e) {
            return -1;
        }
    }

    private static void runQuietly(List<String> command) {
        try {
            Process p = new ProcessBuilder(command).redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            if (!p.waitFor(10, TimeUnit.SECONDS)) p.destroyForcibly();
        } catch (IOException e) {
            LOGGER.fine("Cannot run " + command + ": " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** {@code amadeos-settings xsettings}: writes the files at login, before the daemon starts. */
    public static void main(String[] args) {
        System.exit(user().update() ? 0 : 1);
    }
}
