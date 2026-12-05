package eu.amadeos.system.input;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PointerTest {
    @TempDir
    Path dir;

    @Test
    void sizesSnapToTheFourChoices() {
        assertEquals(24, new PointerSettings("Adwaita", 10).size());
        assertEquals(32, new PointerSettings("Adwaita", 30).size());
        assertEquals(64, new PointerSettings("Adwaita", 200).size());
        assertEquals(PointerSettings.CLASSIC, new PointerSettings("../etc", 24).theme(), "no paths as theme");
        assertEquals(PointerSettings.CLASSIC, new PointerSettings(" ", 24).theme());
    }

    @Test
    void storeRoundTripAndDefaults() {
        PointerStore store = new PointerStore(dir.resolve(PointerStore.FILE_NAME), dir.resolve("accessibility.conf"));
        assertFalse(store.chosen());
        assertEquals(PointerSettings.DEFAULTS, store.load());
        store.save(new PointerSettings("Bibata-Modern-Ice", 48));
        assertTrue(store.chosen());
        assertEquals(new PointerSettings("Bibata-Modern-Ice", 48), store.load());
    }

    @Test
    void thePointerOfTheOldAccessibilityPageIsTakenOver() throws Exception {
        Path old = dir.resolve("accessibility.conf");
        Files.writeString(old, "pointer=white\npointer.size=32\nkeys.sticky=true\n");
        PointerStore store = new PointerStore(dir.resolve(PointerStore.FILE_NAME), old);
        assertTrue(store.chosen());
        assertEquals(new PointerSettings("DMZ-White", 32), store.load());
        assertTrue(Files.isRegularFile(dir.resolve(PointerStore.FILE_NAME)), "written once");
        Files.writeString(old, "keys.sticky=true\n");
        assertEquals(new PointerSettings("DMZ-White", 32), store.load(), "survives Accessibility saving");
    }

    @Test
    void gtkSettingsKeepOtherLines() {
        PointerSettings p = new PointerSettings("Adwaita", 32);
        assertEquals("[Settings]\ngtk-cursor-theme-name=Adwaita\ngtk-cursor-theme-size=32\n",
                ToolkitPointerFiles.gtkSettings("", p));
        assertEquals("[Settings]\ngtk-cursor-theme-name=Adwaita\ngtk-theme-name=Foo\ngtk-cursor-theme-size=32\n"
                        + "gtk-application-prefer-dark-theme=1\n",
                ToolkitPointerFiles.gtkSettings("[Settings]\ngtk-theme-name=Foo\ngtk-cursor-theme-size = 48\n"
                        + "gtk-application-prefer-dark-theme=1\n", p));
        String other = ToolkitPointerFiles.gtkSettings("[Other]\na=b\n", p);
        assertEquals("[Other]\na=b\n\n[Settings]\ngtk-cursor-theme-name=Adwaita\ngtk-cursor-theme-size=32\n", other);
    }

    @Test
    void toolkitFilesAreWritten() throws Exception {
        Path home = dir.resolve("home");
        assertTrue(new ToolkitPointerFiles(home, home.resolve(".config")).write(new PointerSettings("DMZ-Black", 48)));
        assertTrue(Files.readString(home.resolve(".config/gtk-3.0/settings.ini")).contains("gtk-cursor-theme-name=DMZ-Black"));
        assertTrue(Files.readString(home.resolve(".config/gtk-4.0/settings.ini")).contains("gtk-cursor-theme-size=48"));
        assertTrue(Files.readString(home.resolve(".icons/default/index.theme")).contains("Inherits=DMZ-Black"));
    }

    @Test
    void themesAreFoundAndTheirCursorsRead() throws Exception {
        Path user = dir.resolve("user");
        Path system = dir.resolve("system");
        writeTheme(system.resolve("Zebra"), "Name=Zebra Stripes", 24, 48);
        writeTheme(system.resolve("amadeos-classic"), null, 24);
        writeTheme(user.resolve("Zebra"), "Name=My Zebra", 32);
        Files.createDirectories(system.resolve("default/cursors"));
        Files.writeString(system.resolve("default/cursors/left_ptr"), "x");
        Files.createDirectories(system.resolve("hicolor/48x48"));

        CursorThemes themes = new CursorThemes(List.of(user, system));
        List<CursorThemes.Theme> list = themes.list();
        assertEquals(List.of("amadeos-classic", "Zebra"), list.stream().map(CursorThemes.Theme::id).toList(),
                "classic first, default and icon themes left out");
        assertEquals("My Zebra", list.get(1).name(), "the user's theme wins");
        assertEquals(Set.of(32), CursorThemes.sizes(list.get(1)));
        assertEquals("amadeos classic", list.get(0).name());

        CursorThemes.Theme zebra = new CursorThemes.Theme("Zebra", "Zebra", system.resolve("Zebra"));
        assertEquals(Set.of(24, 48), CursorThemes.sizes(zebra));
        CursorThemes.CursorImage big = CursorThemes.cursor(zebra, "left_ptr", 64).orElseThrow();
        assertEquals(48, big.nominalSize());
        assertEquals(48, big.image().getWidth());
        assertEquals(3, big.xhot());
        assertEquals(0xff112233, big.image().getRGB(0, 0));
        assertTrue(CursorThemes.cursor(zebra, "watch", 24).isEmpty());
        assertTrue(CursorThemes.read(dir.resolve("missing")).isEmpty());
    }

    /** A theme whose left_ptr is a square of one colour per size, hot spot (3, 4). */
    private static void writeTheme(Path theme, String nameLine, int... sizes) throws Exception {
        Files.createDirectories(theme.resolve("cursors"));
        if (nameLine != null) Files.writeString(theme.resolve("index.theme"), "[Icon Theme]\n" + nameLine + "\n");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int header = 16 + 12 * sizes.length;
        ByteBuffer head = ByteBuffer.allocate(header).order(ByteOrder.LITTLE_ENDIAN);
        head.putInt(0x72756358).putInt(16).putInt(0x10000).putInt(sizes.length);
        int position = header;
        for (int size : sizes) {
            head.putInt(0xfffd0002).putInt(size).putInt(position);
            position += 36 + 4 * size * size;
        }
        out.write(head.array());
        for (int size : sizes) {
            ByteBuffer chunk = ByteBuffer.allocate(36 + 4 * size * size).order(ByteOrder.LITTLE_ENDIAN);
            chunk.putInt(36).putInt(0xfffd0002).putInt(size).putInt(1).putInt(size).putInt(size).putInt(3).putInt(4).putInt(0);
            for (int i = 0; i < size * size; i++) chunk.putInt(0xff112233);
            out.write(chunk.array());
        }
        Files.write(theme.resolve("cursors/left_ptr"), out.toByteArray());
    }
}
