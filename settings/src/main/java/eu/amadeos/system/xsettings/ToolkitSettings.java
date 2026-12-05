package eu.amadeos.system.xsettings;

import eu.amadeos.commons.swing.AmadeUI;
import eu.amadeos.commons.theme.DesktopTheme;
import eu.amadeos.system.display.DisplayScale;
import eu.amadeos.system.input.PointerSettings;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * What the desktop's Settings hand to the other toolkits (GTK 3 and 4, Java's AWT, Qt with its GTK platform theme):
 * the GTK theme that goes with the desktop's colours, the mouse pointer, the font size, smooth text, the
 * double-click time and the scale of Settings &gt; Display. {@link #xsettingsdConfig()} is the configuration of the XSETTINGS daemon xsettingsd, which
 * running programs follow at once; {@link #gtkIni()} the same for the {@code settings.ini} of GTK, read by programs
 * that start while no daemon runs. Pure, so it can be tested.
 *
 * @param gtkTheme      Adwaita, Adwaita-dark, HighContrast or HighContrastInverse
 * @param dark          whether the desktop's colours are dark (GTK 4 and the portals: {@code color-scheme})
 * @param pointer       Settings &gt; Mouse &gt; Pointer
 * @param fontPoints    the size of the user interface font in points, from Settings &gt; Font
 * @param doubleClickMs Settings &gt; Mouse, the time between the two clicks of a double click
 * @param scale         Settings &gt; Display &gt; Scale in effect
 */
public record ToolkitSettings(String gtkTheme, boolean dark, PointerSettings pointer, int fontPoints,
                             int doubleClickMs, DisplayScale scale) {

    /** The size of GTK's own default font, "Sans 10", which matches Settings &gt; Font's middle size. */
    static final int GTK_DEFAULT_POINTS = 10;

    /** The settings for a desktop theme (look, palette, font size), the pointer and the double-click time. */
    public static ToolkitSettings of(DesktopTheme theme, PointerSettings pointer, int doubleClickMs,
                                     DisplayScale scale) {
        return new ToolkitSettings(gtkTheme(theme), theme.isDark(), pointer,
                Math.round(GTK_DEFAULT_POINTS * AmadeUI.fontScale(theme.fontSize())), doubleClickMs, scale);
    }

    // --8<-- [start:gtk-theme]
    /**
     * GTK's theme for a desktop theme: the two high contrast palettes of Settings &gt; Accessibility get GTK's
     * own high contrast themes, every other dark palette (Horizon dark, Dark Slate ...) Adwaita-dark, which GTK 3
     * only finds by that name with the package gnome-themes-extra-data (a one-line theme that loads GTK's built-in
     * dark Adwaita).
     */
    static String gtkTheme(DesktopTheme theme) {
        boolean dark = theme.isDark();
        if (theme.id().toLowerCase(Locale.ROOT).startsWith("high-contrast")) {
            return dark ? "HighContrastInverse" : "HighContrast";
        }
        return dark ? "Adwaita-dark" : "Adwaita";
    }
    // --8<-- [end:gtk-theme]

    // --8<-- [start:xsettingsd]
    /** The text of {@code ~/.config/amadeos/xsettingsd.conf}: one setting per line, strings in quotes. */
    public String xsettingsdConfig() {
        StringBuilder out = new StringBuilder("# Written by amadeOS Settings; changes here are overwritten.\n");
        xsettings().forEach((name, value) -> out.append(name).append(' ')
                .append(value instanceof String s ? quote(s) : value).append('\n'));
        return out.toString();
    }

    /** The XSETTINGS by name; values are strings or integers. */
    Map<String, Object> xsettings() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("Net/ThemeName", gtkTheme);
        s.put("Gtk/CursorThemeName", pointer.theme());
        s.put("Gtk/CursorThemeSize", pointer.size());
        s.put("Gtk/FontName", "Sans " + fontPoints);
        s.put("Gtk/MonospaceFontName", "Monospace " + fontPoints);
        // Greyscale smoothing with slight hinting, as -Dawt.useSystemAAFontSettings=on in the Java options:
        // it suits every screen, sub-pixel smoothing only panels with a known RGB order.
        s.put("Xft/Antialias", 1);
        s.put("Xft/Hinting", 1);
        s.put("Xft/HintStyle", "hintslight");
        s.put("Xft/RGBA", "none");
        s.put("Net/DoubleClickTime", doubleClickMs);
        // Settings > Display > Scale: GTK draws its windows at the whole factor and its text at the rest; the
        // resolutions are in 1024ths of a dot per inch.
        s.put("Gdk/WindowScalingFactor", scale.factor());
        s.put("Gdk/UnscaledDPI", scale.gtkUnscaledDpi() * 1024);
        s.put("Xft/DPI", scale.xftDpi() * 1024);
        return s;
    }
    // --8<-- [end:xsettingsd]

    /** The keys of GTK's {@code settings.ini} that carry the same as the XSETTINGS. */
    public Map<String, String> gtkIni() {
        Map<String, String> ini = new LinkedHashMap<>();
        ini.put("gtk-theme-name", gtkTheme);
        ini.put("gtk-application-prefer-dark-theme", dark ? "1" : "0");
        ini.put("gtk-cursor-theme-name", pointer.theme());
        ini.put("gtk-cursor-theme-size", Integer.toString(pointer.size()));
        ini.put("gtk-font-name", "Sans " + fontPoints);
        ini.put("gtk-xft-antialias", "1");
        ini.put("gtk-xft-hinting", "1");
        ini.put("gtk-xft-hintstyle", "hintslight");
        ini.put("gtk-xft-rgba", "none");
        ini.put("gtk-double-click-time", Integer.toString(doubleClickMs));
        ini.put("gtk-xft-dpi", Integer.toString(scale.xftDpi() * 1024));
        return ini;
    }

    /** A string in xsettingsd's quotes; quotes, backslashes and line breaks have no place in these values. */
    static String quote(String value) {
        return '"' + value.replaceAll("[\"\\\\\\r\\n]", "") + '"';
    }
}
