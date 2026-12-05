package eu.amadeos.system.software.ui;

import eu.amadeos.commons.config.PropertiesFile;

import java.nio.file.Path;
import java.util.Properties;

/**
 * The user's own settings of Software in {@code ~/.config/amadeos/software.conf}: whether installing a package
 * also installs the packages it recommends. The system-wide settings (automatic security updates) belong to
 * the helper and live in apt's configuration instead.
 */
final class SoftwareSettings {
    static final String FILE_NAME = "software.conf";
    private static final String RECOMMENDS = "install.recommends";

    private final Path file;

    SoftwareSettings(Path file) {
        this.file = file;
    }

    static SoftwareSettings user() {
        String config = System.getenv("XDG_CONFIG_HOME");
        Path home = config != null && config.startsWith("/") ? Path.of(config)
                : Path.of(System.getProperty("user.home", "/tmp"), ".config");
        return new SoftwareSettings(home.resolve("amadeos").resolve(FILE_NAME));
    }

    /**
     * Whether recommended packages are installed too. On unless switched off: amadeOS builds its image without
     * them, but what the user installs later should come complete (amadeos-games recommends every game).
     */
    boolean installRecommends() {
        try {
            String value = PropertiesFile.load(file).getProperty(RECOMMENDS);
            return value == null || Boolean.parseBoolean(value.strip());
        } catch (RuntimeException e) {
            return true;
        }
    }

    void setInstallRecommends(boolean on) {
        Properties p;
        try {
            p = PropertiesFile.load(file);
        } catch (RuntimeException e) {
            p = new Properties();
        }
        p.setProperty(RECOMMENDS, Boolean.toString(on));
        PropertiesFile.store(file, p, "amadeOS Software (Software > Settings)");
    }
}
