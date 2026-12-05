package eu.amadeos.system.wm.decoration;

import java.awt.Graphics2D;

/**
 * A frame style drawn at a whole factor (Settings &gt; Display &gt; Scale at 175 or 200 %). The window manager draws
 * frames itself, with Xlib, in screen pixels, which Java's {@code sun.java2d.uiScale} does not reach; this wraps
 * the style, scales its measures and paints it into the frame's picture through a scaled {@link Graphics2D}, so
 * text and shapes stay sharp.
 */
final class ScaledDecorationTheme implements DecorationTheme {
    private final DecorationTheme base;
    private final int factor;
    private FrameMetrics baseMetrics;
    private ScaledFrameMetrics metrics;

    ScaledDecorationTheme(DecorationTheme base, int factor) {
        this.base = base;
        this.factor = factor;
    }

    @Override
    public String name() {
        return base.name();
    }

    @Override
    public synchronized FrameMetrics metrics() {
        FrameMetrics m = base.metrics();
        if (m != baseMetrics) {
            baseMetrics = m;
            metrics = new ScaledFrameMetrics(m, factor);
        }
        return metrics;
    }

    // --8<-- [start:paint]
    @Override
    public void paintFrame(Graphics2D g, int width, int height, String title, boolean active,
                           WindowButton hoveredButton, WindowButton pressedButton) {
        Graphics2D scaled = (Graphics2D) g.create();
        try {
            scaled.scale(factor, factor);
            base.paintFrame(scaled, units(width), units(height), title, active, hoveredButton, pressedButton);
        } finally {
            scaled.dispose();
        }
    }

    @Override
    public void paintFrame(Graphics2D g, FrameWindow frame, int width, int height, int radius) {
        Graphics2D scaled = (Graphics2D) g.create();
        try {
            scaled.scale(factor, factor);
            base.paintFrame(scaled, frame, units(width), units(height), radius / factor);
        } finally {
            scaled.dispose();
        }
    }
    // --8<-- [end:paint]

    @Override
    public int cornerRadius() {
        return base.cornerRadius() * factor;
    }

    private int units(int pixels) {
        return (pixels + factor - 1) / factor;
    }
}
