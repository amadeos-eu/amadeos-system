package eu.amadeos.system.input;

import java.util.Locale;

/**
 * Settings &gt; Accessibility: the keyboard aids of XKB's AccessX (sticky, slow and bounce keys, mouse keys) and
 * high contrast. The defaults change nothing. The mouse pointer has its own {@link PointerSettings} (Settings &gt;
 * Mouse); {@code pointer} and {@code pointer.size} of older files are read from there.
 *
 * @param stickyKeys    Shift, Ctrl, Alt and Super stay pressed until the next key
 * @param stickyLock    pressing a modifier twice locks it until it is pressed a third time
 * @param stickyTwoKeys pressing two keys together switches sticky keys off again
 * @param slowKeys      a key counts only after it has been held for {@code slowKeysMs}
 * @param bounceKeys    a key pressed again within {@code bounceKeysMs} is ignored
 * @param mouseKeys     the number pad moves the pointer and clicks
 * @param gestures      Shift pressed five times switches sticky keys on, Shift held for 8 seconds slow keys
 * @param feedback      a beep when a key aid is switched on or off, a key is accepted or rejected
 * @param contrast      high contrast colours; {@code previousTheme} is the palette to go back to
 */
public record AccessibilitySettings(boolean stickyKeys, boolean stickyLock,
                                    boolean stickyTwoKeys, boolean slowKeys, int slowKeysMs, boolean bounceKeys,
                                    int bounceKeysMs, boolean mouseKeys, boolean gestures, boolean feedback,
                                    Contrast contrast, String previousTheme) {

    public static final AccessibilitySettings DEFAULTS = new AccessibilitySettings(false, true,
            false, false, 300, false, 300, false, false, true, Contrast.OFF, "");

    /** No high contrast, white on black, or black on white. */
    public enum Contrast {
        OFF(""), DARK("high-contrast-dark"), LIGHT("high-contrast-light");

        private final String themeId;

        Contrast(String themeId) {
            this.themeId = themeId;
        }

        /** The palette in /etc/amadeos/themes, empty for OFF. */
        public String themeId() {
            return themeId;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public AccessibilitySettings {
        slowKeysMs = Math.clamp(slowKeysMs, 50, 2000);
        bounceKeysMs = Math.clamp(bounceKeysMs, 50, 2000);
        if (contrast == null) contrast = Contrast.OFF;
        if (previousTheme == null) previousTheme = "";
    }

    public AccessibilitySettings withKeys(boolean sticky, boolean lock, boolean twoKeys, boolean slow, int slowMs,
                                          boolean bounce, int bounceMs, boolean mouse, boolean gestureKeys,
                                          boolean beep) {
        return new AccessibilitySettings(sticky, lock, twoKeys, slow, slowMs, bounce, bounceMs,
                mouse, gestureKeys, beep, contrast, previousTheme);
    }

    public AccessibilitySettings withContrast(Contrast value, String previous) {
        return new AccessibilitySettings(stickyKeys, stickyLock, stickyTwoKeys, slowKeys,
                slowKeysMs, bounceKeys, bounceKeysMs, mouseKeys, gestures, feedback, value, previous);
    }
}
