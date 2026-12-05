package eu.amadeos.system.xsettings;

import eu.amadeos.system.display.DisplayApplier;
import eu.amadeos.system.display.DisplayScale;
import eu.amadeos.system.display.ScaleStore;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * {@code amadeos-settings scale-env}: hands the scale of Settings &gt; Display to the session at login, before the
 * window manager and the panel start. It sets the font resolution {@code Xft.dpi} in the X resources (Chromium,
 * Electron, Firefox, Qt, LibreOffice and xterm read it) and prints the shell lines {@code amadeos-session}
 * evaluates: Java programs get the whole factor as {@code -Dsun.java2d.uiScale} through {@code JDK_JAVA_OPTIONS},
 * which every {@code java} launcher reads, and {@code AMADEOS_SCALE} tells programs the percentage. GTK takes its
 * factor from the XSETTINGS daemon instead, so that it can follow a change at once.
 */
public final class ScaleEnvironment {
    private ScaleEnvironment() {
    }

    // --8<-- [start:exports]
    /** The shell lines for a scale; Java's option only where the factor is more than 1. */
    static String exports(DisplayScale scale) {
        StringBuilder out = new StringBuilder("export AMADEOS_SCALE=" + scale.percent() + "\n");
        if (scale.factor() > 1) {
            out.append("export JDK_JAVA_OPTIONS=\"${JDK_JAVA_OPTIONS:+$JDK_JAVA_OPTIONS }-Dsun.java2d.uiScale=")
                    .append(scale.factor()).append("\"\n");
        }
        return out.toString();
    }

    /** The X resources: the font resolution in dots per inch. */
    static String resources(DisplayScale scale) {
        return "Xft.dpi: " + scale.xftDpi() + "\n";
    }
    // --8<-- [end:exports]

    /** Sets {@code Xft.dpi} on the display; false if xrdb could not run. */
    public static boolean setResources(DisplayScale scale) {
        try {
            Process p = new ProcessBuilder(List.of("xrdb", "-nocpp", "-merge")).redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            try (OutputStream in = p.getOutputStream()) {
                in.write(resources(scale).getBytes(StandardCharsets.UTF_8));
            }
            if (!p.waitFor(10, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return false;
            }
            return p.exitValue() == 0;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    public static void main(String[] args) {
        DisplayScale scale = ScaleStore.user().effective(new DisplayApplier()::query);
        setResources(scale);
        System.out.print(exports(scale));
    }
}
