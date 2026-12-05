package eu.amadeos.system.input;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * The Xcursor themes installed on the computer, found where libXcursor looks for them ({@code ~/.local/share/icons},
 * {@code ~/.icons}, {@code /usr/share/icons}, {@code /usr/share/pixmaps}), and the pictures of their cursors for
 * the preview on Settings &gt; Mouse. A theme is a folder with a {@code cursors} folder holding {@code left_ptr};
 * the system default ({@code default}) is only a link to another theme and is left out.
 */
public final class CursorThemes {

    /** An installed theme: its folder name (what Xcursor.theme names), the name it gives itself, its folder. */
    public record Theme(String id, String name, Path dir) {
    }

    /** One picture of a cursor at one nominal size, with its hot spot. */
    public record CursorImage(int nominalSize, BufferedImage image, int xhot, int yhot) {
    }

    private final List<Path> roots;

    public CursorThemes(List<Path> roots) {
        this.roots = List.copyOf(roots);
    }

    public static CursorThemes system() {
        Path home = Path.of(System.getProperty("user.home"));
        String dataHome = System.getenv("XDG_DATA_HOME");
        Path data = dataHome == null || dataHome.isBlank() ? home.resolve(".local/share") : Path.of(dataHome);
        return new CursorThemes(List.of(data.resolve("icons"), home.resolve(".icons"), Path.of("/usr/share/icons"),
                Path.of("/usr/share/pixmaps")));
    }

    /** The themes by name, the first folder winning when two have the same theme, as libXcursor does. */
    public List<Theme> list() {
        Map<String, Theme> found = new LinkedHashMap<>();
        for (Path root : roots) {
            if (!Files.isDirectory(root)) continue;
            try (Stream<Path> dirs = Files.list(root)) {
                dirs.filter(d -> Files.isRegularFile(d.resolve("cursors/left_ptr")))
                        .forEach(d -> {
                            String id = d.getFileName().toString();
                            if (!id.equals("default") && !found.containsKey(id)) {
                                found.put(id, new Theme(id, displayName(d), d));
                            }
                        });
            } catch (IOException e) {
                // an unreadable folder has no themes for us
            }
        }
        List<Theme> themes = new ArrayList<>(found.values());
        themes.sort(Comparator.comparing((Theme t) -> !t.id().equals(PointerSettings.CLASSIC))
                .thenComparing(t -> t.name().toLowerCase(java.util.Locale.ROOT)));
        return themes;
    }

    public Optional<Theme> find(String id) {
        return list().stream().filter(t -> t.id().equals(id)).findFirst();
    }

    /** {@code Name=} of the theme's index.theme, else the folder name with dashes and underscores as spaces. */
    static String displayName(Path themeDir) {
        Path index = themeDir.resolve("index.theme");
        if (Files.isRegularFile(index)) {
            try {
                for (String line : Files.readAllLines(index)) {
                    String l = line.strip();
                    if (l.startsWith("Name") && l.indexOf('=') > 0
                            && l.substring(0, l.indexOf('=')).strip().equals("Name")) {
                        String name = l.substring(l.indexOf('=') + 1).strip();
                        if (!name.isEmpty()) return name;
                    }
                }
            } catch (IOException | RuntimeException e) {
                // fall back to the folder name
            }
        }
        return themeDir.getFileName().toString().replace('_', ' ').replace('-', ' ');
    }

    /** The nominal sizes the theme's normal pointer comes in. */
    public static Set<Integer> sizes(Theme theme) {
        Set<Integer> sizes = new TreeSet<>();
        for (CursorImage image : read(theme.dir().resolve("cursors/left_ptr"))) sizes.add(image.nominalSize());
        return sizes;
    }

    /**
     * The picture of one cursor ({@code left_ptr}, {@code hand2}, {@code xterm}, {@code watch}) at the theme's
     * size nearest to {@code size}, the first of an animation; empty when the theme does not have it.
     */
    public static Optional<CursorImage> cursor(Theme theme, String name, int size) {
        List<CursorImage> images = read(theme.dir().resolve("cursors").resolve(name));
        return images.stream().min(Comparator.comparingInt((CursorImage i) -> Math.abs(i.nominalSize() - size))
                .thenComparingInt(i -> -i.nominalSize()));
    }

    // --8<-- [start:xcursor-file]
    /**
     * Reads an Xcursor file: "Xcur", the header length, a version and the number of table entries, then per entry
     * its type ({@code 0xfffd0002} for an image), the nominal size and where the chunk starts. An image chunk has
     * nine 32-bit fields (header length, type, size, version, width, height, hot spot x and y, delay) and then the
     * pixels as premultiplied ARGB. Only the first picture per size is kept.
     */
    static List<CursorImage> read(Path file) {
        List<CursorImage> images = new ArrayList<>();
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(file);
        } catch (IOException e) {
            return images;
        }
        try {
            ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            if (bytes.length < 16 || b.getInt(0) != 0x72756358) return images; // "Xcur"
            int entries = b.getInt(12);
            Set<Integer> seen = new TreeSet<>();
            for (int i = 0; i < entries && i < 1024; i++) {
                int at = 16 + i * 12;
                int type = b.getInt(at);
                int nominal = b.getInt(at + 4);
                int position = b.getInt(at + 8);
                if (type != 0xfffd0002 || !seen.add(nominal)) continue;
                int width = b.getInt(position + 16);
                int height = b.getInt(position + 20);
                if (width <= 0 || height <= 0 || width > 0x7fff || height > 0x7fff) continue;
                int xhot = b.getInt(position + 24);
                int yhot = b.getInt(position + 28);
                BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB_PRE);
                int pixels = position + 36;
                for (int y = 0; y < height; y++) {
                    for (int x = 0; x < width; x++) {
                        image.setRGB(x, y, unpremultiply(b.getInt(pixels + 4 * (y * width + x))));
                    }
                }
                images.add(new CursorImage(nominal, image, xhot, yhot));
            }
        } catch (IndexOutOfBoundsException e) {
            // a cut-off file: keep the pictures read so far
        }
        return images;
    }
    // --8<-- [end:xcursor-file]

    /** setRGB takes straight ARGB, the file has premultiplied colours. */
    private static int unpremultiply(int argb) {
        int a = argb >>> 24;
        if (a == 0) return 0;
        if (a == 255) return argb;
        int r = Math.min(255, ((argb >> 16) & 0xff) * 255 / a);
        int g = Math.min(255, ((argb >> 8) & 0xff) * 255 / a);
        int bl = Math.min(255, (argb & 0xff) * 255 / a);
        return a << 24 | r << 16 | g << 8 | bl;
    }
}
