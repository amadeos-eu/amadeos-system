package eu.amadeos.system.xsettings;

import eu.amadeos.commons.theme.DesktopTheme;
import eu.amadeos.commons.theme.HorizonThemes;
import eu.amadeos.system.display.DisplayScale;
import eu.amadeos.system.input.GtkSettingsIni;
import eu.amadeos.system.input.PointerSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.Color;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ToolkitSettingsTest {
    @TempDir
    Path dir;

    private static final PointerSettings POINTER = new PointerSettings("Adwaita", 32);

    @Test
    void gtkThemeFollowsTheDesktopColours() {
        assertEquals("Adwaita", ToolkitSettings.gtkTheme(DesktopTheme.WARM_MOTIF));
        assertEquals("Adwaita-dark", ToolkitSettings.gtkTheme(DesktopTheme.DARK_SLATE));
        assertEquals("Adwaita-dark", ToolkitSettings.gtkTheme(HorizonThemes.find(
                HorizonThemes.id(new java.util.Properties())).orElseThrow()));
        assertEquals("HighContrastInverse", ToolkitSettings.gtkTheme(
                DesktopTheme.fromBase("high-contrast-dark", "High contrast", Color.BLACK)));
        assertEquals("HighContrast", ToolkitSettings.gtkTheme(
                DesktopTheme.fromBase("high-contrast-light", "High contrast", Color.WHITE)));
    }

    @Test
    void fontSizeFollowsSettingsFont() {
        assertEquals(10, ToolkitSettings.of(DesktopTheme.WARM_MOTIF, POINTER, 400, DisplayScale.NORMAL).fontPoints());
        assertEquals(15, ToolkitSettings.of(DesktopTheme.WARM_MOTIF.withFontSize(DesktopTheme.MAX_FONT_SIZE),
                POINTER, 400, DisplayScale.NORMAL).fontPoints());
        assertEquals(8, ToolkitSettings.of(DesktopTheme.WARM_MOTIF.withFontSize(DesktopTheme.MIN_FONT_SIZE),
                POINTER, 400, DisplayScale.NORMAL).fontPoints());
    }

    @Test
    void xsettingsdConfigHasEveryKey() {
        ToolkitSettings s = new ToolkitSettings("Adwaita-dark", true, POINTER, 11, 450, new DisplayScale(175));
        assertEquals("""
                # Written by amadeOS Settings; changes here are overwritten.
                Net/ThemeName "Adwaita-dark"
                Gtk/CursorThemeName "Adwaita"
                Gtk/CursorThemeSize 32
                Gtk/FontName "Sans 11"
                Gtk/MonospaceFontName "Monospace 11"
                Xft/Antialias 1
                Xft/Hinting 1
                Xft/HintStyle "hintslight"
                Xft/RGBA "none"
                Net/DoubleClickTime 450
                Gdk/WindowScalingFactor 2
                Gdk/UnscaledDPI 86016
                Xft/DPI 172032
                """, s.xsettingsdConfig());
        assertEquals("\"ab\"", ToolkitSettings.quote("a\"\\\nb"));
    }

    @Test
    void gtkIniKeepsOtherLines() {
        ToolkitSettings s = new ToolkitSettings("Adwaita", false, POINTER, 10, 400, DisplayScale.NORMAL);
        String ini = GtkSettingsIni.set("[Settings]\ngtk-icon-theme-name=Papirus\ngtk-theme-name=Foo\n", s.gtkIni());
        assertTrue(ini.contains("gtk-icon-theme-name=Papirus\n"));
        assertTrue(ini.contains("gtk-theme-name=Adwaita\n"));
        assertFalse(ini.contains("Foo"));
        assertTrue(ini.contains("gtk-application-prefer-dark-theme=0\n"));
        assertTrue(ini.contains("gtk-double-click-time=400\n"));
        assertTrue(ini.contains("gtk-xft-dpi=98304\n"));
        assertEquals(1, ini.split("\\[Settings]", -1).length - 1);
    }

    @Test
    void gtkSettingsIniAddsMissingKeysAfterTheHeader() {
        Map<String, String> v = new LinkedHashMap<>();
        v.put("a", "1");
        v.put("b", "2");
        assertEquals("[Settings]\na=1\nb=2\n", GtkSettingsIni.set("", v));
        assertEquals("[Settings]\na=1\nx=y\nb=2\n", GtkSettingsIni.set("[Settings]\nx=y\nb = 9\n", v));
        assertEquals("[Other]\nq=r\n\n[Settings]\na=1\nb=2\n", GtkSettingsIni.set("[Other]\nq=r\n", v));
    }

    @Test
    void updateWritesFilesAndTellsTheDaemon() throws Exception {
        Path config = dir.resolve(".config");
        Files.createDirectories(config.resolve("gtk-3.0"));
        Files.writeString(config.resolve("gtk-3.0/settings.ini"), "[Settings]\ngtk-icon-theme-name=Papirus\n");
        List<List<String>> run = new ArrayList<>();
        XSettingsSync sync = new XSettingsSync(config.resolve("amadeos"), config,
                () -> new ToolkitSettings("Adwaita-dark", true, POINTER, 10, 400, DisplayScale.NORMAL), run::add);
        assertTrue(sync.update());
        assertTrue(Files.readString(config.resolve("amadeos/xsettingsd.conf")).contains("Net/ThemeName \"Adwaita-dark\""));
        String gtk3 = Files.readString(config.resolve("gtk-3.0/settings.ini"));
        assertTrue(gtk3.contains("gtk-icon-theme-name=Papirus") && gtk3.contains("gtk-theme-name=Adwaita-dark"));
        assertTrue(Files.readString(config.resolve("gtk-4.0/settings.ini")).contains("gtk-application-prefer-dark-theme=1"));
        assertFalse(Files.exists(config.resolve("amadeos/xsettingsd.conf.tmp")));
        assertEquals(List.of("gsettings", "set", "org.gnome.desktop.interface", "color-scheme", "prefer-dark"), run.get(0));
        assertEquals("pkill", run.getLast().getFirst());
        assertTrue(run.getLast().containsAll(List.of("-HUP", "-x", "xsettingsd")));
    }
}
