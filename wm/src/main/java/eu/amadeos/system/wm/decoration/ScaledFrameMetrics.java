package eu.amadeos.system.wm.decoration;

import java.awt.Rectangle;
import java.util.Optional;

/**
 * The measures of a frame style on a desktop scaled by a whole factor (Settings &gt; Display &gt; Scale): the
 * title bar, the border and the buttons are {@code factor} times as large in screen pixels. The style keeps
 * its layout in its own units; positions are divided by the factor before they go to it and its rectangles
 * multiplied after.
 */
final class ScaledFrameMetrics extends FrameMetrics {
    private final FrameMetrics base;
    private final int factor;

    ScaledFrameMetrics(FrameMetrics base, int factor) {
        super(base.titleBarHeight() * factor, base.borderWidth() * factor, base.buttonSize() * factor,
                base.buttonSize() * factor, base.buttonSpacing() * factor);
        this.base = base;
        this.factor = factor;
    }

    /** A width or height in screen pixels in the style's units, rounded up so the last pixel is painted too. */
    int units(int pixels) {
        return (pixels + factor - 1) / factor;
    }

    private Rectangle pixels(Rectangle r) {
        return new Rectangle(r.x * factor, r.y * factor, r.width * factor, r.height * factor);
    }

    @Override
    public Rectangle getTitleBarBounds(int frameWidth) {
        return pixels(base.getTitleBarBounds(units(frameWidth)));
    }

    @Override
    public Rectangle getButtonBounds(int frameWidth, WindowButton button) {
        return pixels(base.getButtonBounds(units(frameWidth), button));
    }

    @Override
    public Optional<WindowButton> hitTestButton(int frameWidth, int x, int y) {
        return base.hitTestButton(units(frameWidth), x / factor, y / factor);
    }

    @Override
    public boolean isTitleBarDragZone(int frameWidth, int x, int y) {
        return base.isTitleBarDragZone(units(frameWidth), x / factor, y / factor);
    }

    @Override
    public ResizeDirection hitTestBorder(int frameWidth, int frameHeight, int x, int y) {
        return base.hitTestBorder(units(frameWidth), units(frameHeight), x / factor, y / factor);
    }
}
