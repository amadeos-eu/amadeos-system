package eu.amadeos.system.input;

import eu.amadeos.system.display.DisplayApplier;
import eu.amadeos.system.display.ScaleStore;
import eu.amadeos.system.xsettings.XSettingsSync;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * Runs the {@link XCommands} against the current display. Used by the Settings (Apply) and at login
 * ({@code amadeos.jar input}, from {@code /etc/amadeos/autostart.d/10-amadeos-input}), there also for the
 * accessibility settings.
 */
public class InputApplier {
    private static final Logger LOGGER = Logger.getLogger(InputApplier.class.getName());

    /** Applies the commands; returns the ones that failed (empty if all worked). */
    public List<XCommands.Command> apply(List<XCommands.Command> commands) {
        List<XCommands.Command> failed = new ArrayList<>();
        for (XCommands.Command command : commands) {
            if (run(command, null) != 0) failed.add(command);
        }
        if (!failed.isEmpty()) LOGGER.warning("Input settings not applied: " + failed);
        return failed;
    }

    public List<XCommands.Command> applyAll(InputSettings settings) {
        return apply(XCommands.all(settings, pointerButtons()));
    }

    /**
     * Applies the pointer: the X resources (their failures are returned), then, without complaint when they are
     * missing, the GNOME settings and the GTK and default theme files.
     */
    public List<XCommands.Command> applyPointer(PointerSettings pointer) {
        List<XCommands.Command> failed = apply(XCommands.pointer(pointer, scaleFactor()));
        applyQuietly(XCommands.pointerGnome(pointer));
        writeToolkitFiles(pointer);
        return failed;
    }

    /** The whole factor of Settings &gt; Display &gt; Scale in effect, 1 or 2. */
    protected int scaleFactor() {
        return ScaleStore.user().effective(new DisplayApplier()::query).factor();
    }

    /** Runs commands whose failure does not matter, e.g. gsettings on a computer without it. */
    protected void applyQuietly(List<XCommands.Command> commands) {
        for (XCommands.Command command : commands) run(command, null);
    }

    protected void writeToolkitFiles(PointerSettings pointer) {
        ToolkitPointerFiles.user().write(pointer);
        syncToolkits();
    }

    /**
     * Hands the settings to the running GTK and Java programs through the XSETTINGS daemon (theme, pointer, font
     * size, double-click time); called after every change in the Settings that one of them follows.
     */
    public void syncToolkits() {
        XSettingsSync.user().update();
    }

    public int pointerButtons() {
        StringBuilder out = new StringBuilder();
        run(XCommands.Command.of("xmodmap", "-pp"), out);
        return XCommands.pointerButtons(out.toString());
    }

    /** Exit code of the command, -1 if it could not run. */
    protected int run(XCommands.Command command, StringBuilder output) {
        try {
            Process process = new ProcessBuilder(command.args()).redirectErrorStream(true).start();
            try (OutputStream stdin = process.getOutputStream()) {
                if (command.stdin() != null) stdin.write(command.stdin().getBytes(StandardCharsets.UTF_8));
            }
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return -1;
            }
            try (InputStream out = process.getInputStream()) {
                String text = new String(out.readAllBytes(), StandardCharsets.UTF_8);
                if (output != null) output.append(text);
            }
            return process.exitValue();
        } catch (IOException e) {
            LOGGER.fine("Cannot run " + command + ": " + e.getMessage());
            return -1;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return -1;
        }
    }

    /** {@code amadeos.jar input}: applies the stored settings at login. */
    public static void main(String[] args) {
        InputApplier applier = new InputApplier();
        List<XCommands.Command> failed = new ArrayList<>(applier.applyAll(InputSettingsStore.user().load()));
        // The pointer always: without Xcursor.size libXcursor takes the size from the screen's resolution, which
        // made the classic pointer double or triple size on large screens.
        failed.addAll(applier.apply(XCommands.pointer(PointerStore.user().load(), applier.scaleFactor())));
        // Accessibility only when the user changed something, so a computer without xkbset logs no warning.
        AccessibilitySettings accessibility = AccessibilityStore.user().load();
        if (!accessibility.equals(AccessibilitySettings.DEFAULTS)) {
            failed.addAll(applier.apply(XCommands.accessibility(accessibility)));
        }
        System.exit(failed.isEmpty() ? 0 : 1);
    }
}
