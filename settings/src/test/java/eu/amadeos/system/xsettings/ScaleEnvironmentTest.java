package eu.amadeos.system.xsettings;

import eu.amadeos.system.display.DisplayScale;
import eu.amadeos.system.input.PointerSettings;
import eu.amadeos.system.input.XCommands;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ScaleEnvironmentTest {
    @Test
    void javaGetsOnlyTheWholeFactor() {
        assertEquals("export AMADEOS_SCALE=150\n", ScaleEnvironment.exports(new DisplayScale(150)));
        assertEquals("export AMADEOS_SCALE=200\nexport JDK_JAVA_OPTIONS=\"${JDK_JAVA_OPTIONS:+$JDK_JAVA_OPTIONS }"
                + "-Dsun.java2d.uiScale=2\"\n", ScaleEnvironment.exports(new DisplayScale(200)));
        assertEquals("Xft.dpi: 144\n", ScaleEnvironment.resources(new DisplayScale(150)));
    }

    @Test
    void pointerGrowsWithTheFactor() {
        PointerSettings p = new PointerSettings("Adwaita", 24);
        assertTrue(XCommands.pointer(p, 2).getFirst().stdin().contains("Xcursor.size: 48"));
        assertTrue(XCommands.pointer(p).getFirst().stdin().contains("Xcursor.size: 24"));
    }
}
