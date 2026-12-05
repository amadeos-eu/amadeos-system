package eu.amadeos.system.settings;

import eu.amadeos.system.display.DisplayApplier;
import eu.amadeos.system.input.InputApplier;
import eu.amadeos.system.xsettings.ScaleEnvironment;
import eu.amadeos.system.xsettings.XSettingsSync;

import java.util.Arrays;

/**
 * Entry point of the amadeos-settings jar: {@code amadeos-settings} opens the Settings, {@code amadeos-settings
 * backdrop} (or another control) opens them at that control, {@code amadeos-settings input} applies the
 * keyboard, mouse and bell settings (started at login by {@code /etc/amadeos/autostart.d/10-amadeos-input} and
 * on Apply in the Settings), {@code amadeos-settings display-apply} sets the saved monitor layout (started at
 * login by {@code /etc/amadeos/autostart.d/15-amadeos-display}), {@code amadeos-settings xsettings} writes the
 * configuration of the XSETTINGS daemon (started at login by {@code /etc/amadeos/autostart.d/12-amadeos-xsettings}). {@code amadeos-style}, the name of the Settings,
 * still works.
 */
public final class SettingsLauncher {
    private SettingsLauncher() {
    }

    public static void main(String[] args) {
        String mode = args.length > 0 ? args[0] : "";
        String[] rest = args.length > 0 ? Arrays.copyOfRange(args, 1, args.length) : args;
        switch (mode) {
            case "input" -> InputApplier.main(rest);
            // "display" opens the Display control; this sets the saved monitor layout at login.
            case "display-apply" -> DisplayApplier.main(rest);
            // Writes the XSETTINGS daemon's file at login (/etc/amadeos/autostart.d/12-amadeos-xsettings).
            case "xsettings" -> XSettingsSync.main(rest);
            // Prints the scale of Settings > Display for amadeos-session at login and sets Xft.dpi.
            case "scale-env" -> ScaleEnvironment.main(rest);
            // "style", "settings" and "config" are names used before.
            case "", "style", "settings", "config" -> SettingsWindow.main(rest);
            default -> {
                if (isControl(mode)) {
                    SettingsWindow.main(args);
                } else {
                    System.err.println("Usage: amadeos-settings [input | color | font | backdrop | workspaces | panel"
                            + " | keyboard | mouse | beep | display | display-apply | xsettings | scale-env | screen | power | window | notifications | clipboard | startup | applications | network | bluetooth | printers | users | passwords | updates"
                            + " | language | datetime]");
                    System.exit(2);
                }
            }
        }
    }

    private static boolean isControl(String name) {
        return Arrays.stream(SettingsCategory.values()).anyMatch(c -> c.name().equalsIgnoreCase(name));
    }
}
