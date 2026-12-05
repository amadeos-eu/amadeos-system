package eu.amadeos.system.input;

/**
 * Settings &gt; Mouse &gt; Pointer: the Xcursor theme and the nominal size of the mouse pointer. Applied through the
 * X resources {@code Xcursor.theme} and {@code Xcursor.size} at every login, so the pointer no longer grows with
 * the screen's resolution when nobody chose a size.
 *
 * @param theme the directory name of an Xcursor theme ({@code amadeos-classic}, {@code Adwaita}, {@code DMZ-White}...)
 * @param size  the nominal size in pixels, one of {@link #SIZES}
 */
public record PointerSettings(String theme, int size) {

    /** Small, medium, large and extra large. A theme without a size draws the one nearest to it. */
    public static final int[] SIZES = {24, 32, 48, 64};

    /** X's own pointer, written as the theme amadeos-classic. */
    public static final String CLASSIC = "amadeos-classic";

    public static final PointerSettings DEFAULTS = new PointerSettings(CLASSIC, 24);

    public PointerSettings {
        if (theme == null || theme.isBlank() || theme.contains("/") || theme.contains("\n")) theme = CLASSIC;
        theme = theme.strip();
        size = nearestSize(size);
    }

    static int nearestSize(int size) {
        int best = SIZES[0];
        for (int s : SIZES) {
            if (Math.abs(s - size) < Math.abs(best - size)) best = s;
        }
        return best;
    }

    /** The pointer of the first Accessibility page (2026-11): classic, white or black. */
    static String legacyTheme(String pointer) {
        if (pointer == null) return CLASSIC;
        return switch (pointer.strip().toLowerCase(java.util.Locale.ROOT)) {
            case "white" -> "DMZ-White";
            case "black" -> "DMZ-Black";
            default -> CLASSIC;
        };
    }
}
