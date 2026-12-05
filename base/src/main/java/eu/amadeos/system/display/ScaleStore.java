package eu.amadeos.system.display;

import eu.amadeos.commons.config.PropertiesFile;
import eu.amadeos.system.base.xdg.XdgDirectories;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.function.Supplier;

/**
 * {@code ~/.config/amadeos/scale.conf}: the scale of Settings &gt; Display, {@code scale=auto} (the default) or a
 * percentage such as {@code scale=150}. The session reads it at login ({@code amadeos-settings scale-env}).
 */
public final class ScaleStore {
    public static final String FILE_NAME = "scale.conf";

    private final Path file;

    public ScaleStore(Path file) {
        this.file = file;
    }

    public static ScaleStore user() {
        return new ScaleStore(XdgDirectories.amadeosConfigDir().resolve(FILE_NAME));
    }

    /** The chosen scale; empty for Automatic. */
    public Optional<DisplayScale> chosen() {
        try {
            String value = PropertiesFile.load(file).getProperty("scale", "auto").strip();
            return Optional.of(new DisplayScale(Integer.parseInt(value.replace("%", "").strip())));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /** The scale in effect: the chosen one, else the automatic one of the monitors. */
    public DisplayScale effective(Supplier<List<Output>> monitors) {
        return chosen().orElseGet(() -> DisplayScale.automatic(monitors.get()));
    }

    /** Saves a scale, or Automatic for an empty one. */
    public void save(Optional<DisplayScale> scale) {
        Properties p = new Properties();
        p.setProperty("scale", scale.map(s -> Integer.toString(s.percent())).orElse("auto"));
        PropertiesFile.store(file, p, "Settings > Display > Scale: auto or a percentage (100 to 200); applies at the next login");
    }
}
