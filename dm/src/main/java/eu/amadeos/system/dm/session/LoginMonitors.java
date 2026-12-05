package eu.amadeos.system.dm.session;

import java.awt.Rectangle;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;

import eu.amadeos.system.display.DisplayApplier;
import eu.amadeos.system.display.DisplayScale;
import eu.amadeos.system.display.DisplaySettingsStore;
import eu.amadeos.system.display.Output;
import eu.amadeos.system.display.ScaleStore;

/**
 * The monitors of the login screen. Settings > Display keeps the user's monitor layout in
 * {@code ~/.config/amadeos/display.conf}, and the session sets it at login; before that the X server shows the
 * layout it starts with, so a laptop whose own screen was switched off greeted on that screen. The display
 * manager therefore sets the layout of the user it proposes (the last one who logged in) before the greeter
 * opens, and puts the login card on the primary monitor. It also takes that user's scale from Settings &gt;
 * Display ({@code scale.conf}), or the automatic one of the monitors, so the login screen of a screen with many
 * pixels is as large as the desktop after it.
 *
 * <p>The display manager runs as root, so it can read every user's file. It reads only a regular file, not a
 * link, and the store accepts only numbers and the names of the connected monitors, which go to xrandr as
 * arguments, never through a shell.
 */
public final class LoginMonitors {
    private static final Logger LOGGER = Logger.getLogger(LoginMonitors.class.getName());

    private final DisplayApplier applier;

    public LoginMonitors() {
        this(new DisplayApplier());
    }

    LoginMonitors(DisplayApplier applier) {
        this.applier = applier;
    }

    /** The layout file of a user with this home folder. */
    static Path layoutFile(Path home) {
        return home.resolve(".config").resolve("amadeos").resolve(DisplaySettingsStore.FILE_NAME);
    }

    /**
     * Sets the layout the user kept for the monitors connected now; does nothing if the user is unknown or kept
     * none for them.
     */
    public void applyLayoutOf(String user) {
        if (user == null || user.isBlank()) return;
        Optional<Path> home = UserAccount.lookup(user).map(a -> Path.of(a.home()));
        home.ifPresent(this::applyLayoutIn);
    }

    /** Sets the layout kept in the {@code display.conf} under this home folder, if there is one. */
    void applyLayoutIn(Path home) {
        Path file = layoutFile(home);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return;
        if (!applier.applySaved(new DisplaySettingsStore(file))) {
            LOGGER.warning("Cannot set the monitor layout of " + file + " for the login screen");
        }
    }

    /** The scale file of a user with this home folder. */
    static Path scaleFile(Path home) {
        return home.resolve(".config").resolve("amadeos").resolve(ScaleStore.FILE_NAME);
    }

    /**
     * The scale of the login screen: the one the user chose in Settings &gt; Display, else (Automatic, an unknown
     * user) the automatic one of the monitors connected now.
     */
    public DisplayScale scaleOf(String user) {
        Optional<Path> home = user == null || user.isBlank() ? Optional.empty()
                : UserAccount.lookup(user).map(a -> Path.of(a.home()));
        return scaleIn(home.orElse(null));
    }

    /** The scale kept in the {@code scale.conf} under this home folder (null: none), else the automatic one. */
    DisplayScale scaleIn(Path home) {
        Optional<DisplayScale> chosen = Optional.empty();
        if (home != null && Files.isRegularFile(scaleFile(home), LinkOption.NOFOLLOW_LINKS)) {
            chosen = new ScaleStore(scaleFile(home)).chosen();
        }
        return chosen.orElseGet(() -> DisplayScale.automatic(applier.query()));
    }

    // --8<-- [start:login-scale]
    /**
     * Makes Java draw the login screen at this scale: {@code sun.java2d.uiScale}, which AWT reads once, when it
     * starts, so this has to run before the first window. A value given on the command line wins.
     *
     * @return the whole factor Java draws with, 1 or 2 (X11 knows no fractions)
     */
    public static int useScale(DisplayScale scale) {
        if (System.getProperty("sun.java2d.uiScale") == null) {
            System.setProperty("sun.java2d.uiScale", Integer.toString(scale.factor()));
        }
        try {
            return Math.max(1, (int) Math.round(Double.parseDouble(System.getProperty("sun.java2d.uiScale"))));
        } catch (NumberFormatException e) {
            return 1;
        }
    }
    // --8<-- [end:login-scale]

    /** Where the login card goes: the primary monitor, else the leftmost one; empty if xrandr cannot tell. */
    public Optional<Rectangle> loginArea() {
        return loginArea(applier.query());
    }

    /**
     * {@link #loginArea()} in the units Java draws with at this factor: xrandr counts the screen's pixels, a
     * window at uiScale 2 is placed in half of them.
     */
    public Optional<Rectangle> loginArea(int factor) {
        return loginArea().map(r -> scaled(r, factor));
    }

    static Rectangle scaled(Rectangle device, int factor) {
        if (factor <= 1) return device;
        return new Rectangle(device.x / factor, device.y / factor, device.width / factor, device.height / factor);
    }

    static Optional<Rectangle> loginArea(List<Output> outputs) {
        List<Output> on = outputs.stream().filter(o -> o.enabled() && o.width() > 0 && o.height() > 0).toList();
        return on.stream().filter(Output::primary).findFirst()
                .or(() -> on.stream().min(Comparator.comparingInt(Output::x).thenComparingInt(Output::y)))
                .map(LoginMonitors::bounds);
    }

    private static Rectangle bounds(Output o) {
        boolean portrait = o.rotation().portrait();
        return new Rectangle(o.x(), o.y(), portrait ? o.height() : o.width(), portrait ? o.width() : o.height());
    }
}
