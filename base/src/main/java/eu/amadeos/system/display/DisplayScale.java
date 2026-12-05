package eu.amadeos.system.display;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Settings &gt; Display &gt; Scale: how large the desktop draws everything, in percent of the classic 96 dpi.
 * On X11 the toolkits (Java's AWT, GTK) and the window manager scale only by whole numbers, so a scale has two
 * parts: the whole {@link #factor()} that windows, frames, panels and pictures are drawn at, and the font
 * resolution {@link #xftDpi()} that carries the rest: at 150 % the factor stays 1 and text is drawn at 144 dpi,
 * at 175 % the factor is 2 and GTK draws its text at 84 dpi per scaled pixel ({@link #gtkUnscaledDpi()}).
 * Chromium, Electron, Firefox and Qt take the whole scale from {@code Xft.dpi}. Pure, so it can be tested.
 *
 * @param percent 100 to 200 in steps of 25
 */
public record DisplayScale(int percent) {
    public static final int MIN = 100;
    public static final int MAX = 200;
    public static final int STEP = 25;
    /** The steps the Display page offers. */
    public static final List<Integer> STEPS = List.of(100, 125, 150, 175, 200);
    public static final DisplayScale NORMAL = new DisplayScale(100);

    public DisplayScale {
        percent = Math.clamp(Math.round(percent / (float) STEP) * STEP, MIN, MAX);
    }

    // --8<-- [start:factor]
    /** The whole factor of the toolkits and the window manager: 1 up to 150 %, 2 from 175 %. */
    public int factor() {
        return percent >= 175 ? 2 : 1;
    }

    /** The font resolution for {@code Xft.dpi} and {@code Xft/DPI}: 96 dpi times the scale. */
    public int xftDpi() {
        return Math.round(96f * percent / 100);
    }

    /** The font resolution GTK uses inside a window scaled by {@link #factor()} ({@code Gdk/UnscaledDPI}). */
    public int gtkUnscaledDpi() {
        return Math.round(96f * percent / 100 / factor());
    }
    // --8<-- [end:factor]

    // --8<-- [start:automatic]
    /**
     * The scale that suits the monitors: the pixels per inch of the primary monitor (else the first one that is
     * on) divided by 96, to the nearest 25 %. A monitor whose size xrandr does not know (projectors, virtual
     * machines) or reports implausibly small gets 100 %.
     */
    public static DisplayScale automatic(List<Output> outputs) {
        Optional<Output> monitor = outputs.stream().filter(Output::enabled)
                .min(Comparator.comparing((Output o) -> !o.primary()));
        return monitor.map(DisplayScale::forMonitor).orElse(NORMAL);
    }

    static DisplayScale forMonitor(Output o) {
        int pixels = Math.max(o.width(), o.height());
        int mm = Math.max(o.widthMm(), o.heightMm());
        if (pixels <= 0 || mm < 150) return NORMAL;
        double dpi = pixels / (mm / 25.4);
        return new DisplayScale((int) Math.round(dpi / 96 * 100));
    }
    // --8<-- [end:automatic]

    /** The percentage as the Display page shows it, e.g. {@code 150 %}. */
    @Override
    public String toString() {
        return percent + " %";
    }
}
