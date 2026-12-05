package eu.amadeos.system.display;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class DisplayScaleTest {
    @TempDir
    Path dir;

    private static Output monitor(String name, boolean primary, int w, int h, int mmW, int mmH) {
        return new Output(name, true, primary, true, 0, 0, w, h, 60, Rotation.NORMAL, mmW, mmH, List.of());
    }

    @Test
    void stepsAndParts() {
        assertEquals(150, new DisplayScale(140).percent());
        assertEquals(200, new DisplayScale(300).percent());
        assertEquals(100, new DisplayScale(50).percent());
        assertEquals(1, new DisplayScale(150).factor());
        assertEquals(144, new DisplayScale(150).xftDpi());
        assertEquals(144, new DisplayScale(150).gtkUnscaledDpi());
        assertEquals(2, new DisplayScale(175).factor());
        assertEquals(168, new DisplayScale(175).xftDpi());
        assertEquals(84, new DisplayScale(175).gtkUnscaledDpi());
        assertEquals(96, new DisplayScale(200).gtkUnscaledDpi());
    }

    @Test
    void automaticFollowsThePixelsPerInch() {
        // 16 inch laptop with 2560 x 1600: 189 dpi
        assertEquals(200, DisplayScale.automatic(List.of(monitor("eDP-1", true, 2560, 1600, 344, 215))).percent());
        // 15.6 inch Full HD laptop: 141 dpi
        assertEquals(150, DisplayScale.automatic(List.of(monitor("eDP-1", true, 1920, 1080, 344, 194))).percent());
        // 24 inch Full HD monitor: 92 dpi
        assertEquals(100, DisplayScale.automatic(List.of(monitor("HDMI-1", true, 1920, 1080, 527, 296))).percent());
        // 27 inch 4K monitor: 163 dpi
        assertEquals(175, DisplayScale.automatic(List.of(monitor("DP-1", true, 3840, 2160, 597, 336))).percent());
        // Unknown size (virtual machine) and no monitor
        assertEquals(100, DisplayScale.automatic(List.of(monitor("Virtual-1", true, 2560, 1600, 0, 0))).percent());
        assertEquals(100, DisplayScale.automatic(List.of()).percent());
        // The primary monitor decides
        assertEquals(100, DisplayScale.automatic(List.of(monitor("eDP-1", false, 2560, 1600, 344, 215),
                monitor("HDMI-1", true, 1920, 1080, 527, 296))).percent());
    }

    @Test
    void storeKeepsAutomaticOrAPercentage() throws Exception {
        ScaleStore store = new ScaleStore(dir.resolve("scale.conf"));
        assertTrue(store.chosen().isEmpty());
        List<Output> laptop = List.of(monitor("eDP-1", true, 2560, 1600, 344, 215));
        assertEquals(200, store.effective(() -> laptop).percent());
        store.save(Optional.of(new DisplayScale(150)));
        assertEquals(150, store.effective(() -> laptop).percent());
        assertTrue(Files.readString(dir.resolve("scale.conf")).contains("scale=150"));
        store.save(Optional.empty());
        assertTrue(store.chosen().isEmpty());
        Files.writeString(dir.resolve("scale.conf"), "scale=nonsense\n");
        assertTrue(store.chosen().isEmpty());
    }
}
