package eu.amadeos.system.wm.decoration;

import eu.amadeos.commons.theme.HorizonThemes;
import org.junit.jupiter.api.Test;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.Optional;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

class ScaledDecorationThemeTest {
    private final HorizonDecorationTheme horizon =
            new HorizonDecorationTheme(HorizonThemes.find(HorizonThemes.id(new Properties())).orElseThrow());
    private final ScaledDecorationTheme scaled = new ScaledDecorationTheme(horizon, 2);

    @Test
    void measuresDoubleAtFactorTwo() {
        FrameMetrics m = scaled.metrics();
        assertEquals(2 * HorizonFrameMetrics.TITLE_BAR_HEIGHT, m.titleBarHeight());
        assertEquals(2 * HorizonFrameMetrics.BORDER, m.borderWidth());
        assertEquals(1000 + 4 * HorizonFrameMetrics.BORDER, m.frameWidth(1000));
        assertEquals(1000, m.clientWidth(m.frameWidth(1000)));
        assertEquals(2 * HorizonFrameMetrics.TITLE_BAR_HEIGHT, m.clientOffsetY());
        Rectangle close = m.getButtonBounds(1200, WindowButton.CLOSE);
        Rectangle plain = horizon.metrics().getButtonBounds(600, WindowButton.CLOSE);
        assertEquals(new Rectangle(plain.x * 2, plain.y * 2, plain.width * 2, plain.height * 2), close);
        assertEquals(Optional.of(WindowButton.CLOSE), m.hitTestButton(1200, close.x + 3, close.y + 3));
        assertEquals(ResizeDirection.E, m.hitTestBorder(1200, 800, 1199, 400));
        assertEquals(ResizeDirection.NONE, m.hitTestBorder(1200, 800, 600, 400));
        assertTrue(m.isTitleBarDragZone(1200, 600, 30));
        assertSame(m, scaled.metrics());
        assertEquals(2 * horizon.cornerRadius(), scaled.cornerRadius());
    }

    @Test
    void paintsTheWholePicture() {
        BufferedImage image = new BufferedImage(1201, 801, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        scaled.paintFrame(g, 1201, 801, "Title", true, null, null);
        g.dispose();
        // The title bar is painted to the last column and down to twice its height.
        assertNotEquals(0, image.getRGB(1195, 10) >>> 24);
        assertNotEquals(0, image.getRGB(600, 2 * HorizonFrameMetrics.TITLE_BAR_HEIGHT - 4) >>> 24);
    }
}
