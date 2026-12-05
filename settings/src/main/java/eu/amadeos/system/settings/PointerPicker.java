package eu.amadeos.system.settings;

import eu.amadeos.commons.swing.AmadeUI;
import eu.amadeos.system.input.CursorThemes;
import eu.amadeos.system.input.CursorThemes.CursorImage;
import eu.amadeos.system.input.CursorThemes.Theme;
import eu.amadeos.system.input.PointerSettings;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The pointer part of the Mouse page: the installed cursor themes, each with its arrow, hand and text cursor, a
 * preview of the chosen theme at the chosen size on a light and a dark ground, and the four sizes.
 */
final class PointerPicker extends JPanel {
    /** The cursors the preview shows, each with the other names themes give it. */
    static final List<List<String>> PREVIEW = List.of(
            List.of("left_ptr", "default", "arrow"),
            List.of("hand2", "pointer", "hand1"),
            List.of("xterm", "text", "ibeam"),
            List.of("watch", "wait", "left_ptr_watch"),
            List.of("fleur", "move", "all-scroll"));

    private static final int ROW_ICON = 24;

    private final DefaultListModel<Theme> model = new DefaultListModel<>();
    private final JList<Theme> list = new JList<>(model);
    private final Map<Integer, JRadioButton> sizes = new LinkedHashMap<>();
    private final Map<String, Optional<CursorImage>> cache = new HashMap<>();
    private final JLabel available = new JLabel(" ");
    private final Preview preview = new Preview();
    /** The saved theme when it is not installed (any more), so Apply does not change it unasked. */
    private String missingTheme;

    PointerPicker(CursorThemes themes, PointerSettings current) {
        super(new BorderLayout(10, 6));
        themes.list().forEach(model::addElement);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new ThemeRenderer());
        list.setVisibleRowCount(7);
        list.addListSelectionListener(e -> changed());
        JScrollPane scroll = new JScrollPane(list, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setPreferredSize(new Dimension(Math.round(AmadeUI.scaled(300f)), scroll.getPreferredSize().height));

        ButtonGroup group = new ButtonGroup();
        JPanel sizeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        sizeRow.add(new JLabel(SettingsTexts.get("mouse.pointer.size")));
        for (int size : PointerSettings.SIZES) {
            JRadioButton button = new JRadioButton(SettingsTexts.format("mouse.pointer.size." + size, size));
            button.addActionListener(e -> changed());
            group.add(button);
            sizes.put(size, button);
            sizeRow.add(button);
        }
        JPanel right = new JPanel(new BorderLayout(0, 4));
        right.add(preview, BorderLayout.CENTER);
        right.add(available, BorderLayout.SOUTH);
        add(scroll, BorderLayout.WEST);
        add(right, BorderLayout.CENTER);
        add(sizeRow, BorderLayout.SOUTH);
        show(current);
    }

    void show(PointerSettings p) {
        missingTheme = null;
        list.clearSelection();
        for (int i = 0; i < model.size(); i++) {
            if (model.get(i).id().equals(p.theme())) {
                list.setSelectedIndex(i);
                list.ensureIndexIsVisible(i);
            }
        }
        if (list.isSelectionEmpty()) missingTheme = p.theme();
        sizes.get(p.size()).setSelected(true);
        changed();
    }

    PointerSettings settings() {
        Theme theme = list.getSelectedValue();
        String id = theme != null ? theme.id() : missingTheme != null ? missingTheme : PointerSettings.CLASSIC;
        int size = sizes.entrySet().stream().filter(e -> e.getValue().isSelected()).map(Map.Entry::getKey)
                .findFirst().orElse(PointerSettings.DEFAULTS.size());
        return new PointerSettings(id, size);
    }

    private void changed() {
        if (list.getSelectedValue() != null) missingTheme = null;
        Theme theme = list.getSelectedValue();
        if (theme == null) {
            available.setText(missingTheme == null ? " " : SettingsTexts.format("mouse.pointer.missing", missingTheme));
        } else {
            Set<Integer> themeSizes = CursorThemes.sizes(theme);
            int size = settings().size();
            String text = themeSizes.contains(size) ? " " : SettingsTexts.format("mouse.pointer.nearest",
                    themeSizes.stream().map(String::valueOf).collect(Collectors.joining(", ")));
            available.setText(text);
        }
        preview.repaint();
    }

    /** The theme's own name, the classic theme by its translated name. */
    static String name(Theme theme) {
        if (theme.id().equals(PointerSettings.CLASSIC)) return SettingsTexts.get("mouse.pointer.classic");
        String name = theme.name();
        return name.isEmpty() ? theme.id() : Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private Optional<CursorImage> cursor(Theme theme, List<String> names, int size) {
        return cache.computeIfAbsent(theme.id() + "/" + names.getFirst() + "/" + size, key -> {
            for (String name : names) {
                Optional<CursorImage> image = CursorThemes.cursor(theme, name, size);
                if (image.isPresent()) return image;
            }
            return Optional.empty();
        });
    }

    /** A cursor drawn with its hot spot at (x, y), as large as the theme made it. */
    private static void draw(Graphics2D g, CursorImage c, int x, int y) {
        g.drawImage(c.image(), x - c.xhot(), y - c.yhot(), null);
    }

    private final class ThemeRenderer extends JPanel implements ListCellRenderer<Theme> {
        private final JLabel label = new JLabel();
        private final JComponent icons = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                if (theme == null) return;
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                int x = 2;
                for (List<String> names : PREVIEW.subList(0, 3)) {
                    Optional<CursorImage> c = cursor(theme, names, ROW_ICON);
                    if (c.isPresent()) {
                        CursorImage img = c.get();
                        double scale = Math.min(1.0, (double) ROW_ICON / Math.max(img.image().getWidth(), img.image().getHeight()));
                        int w = (int) Math.round(img.image().getWidth() * scale);
                        int h = (int) Math.round(img.image().getHeight() * scale);
                        g2.drawImage(img.image(), x + (ROW_ICON - w) / 2, (getHeight() - h) / 2, w, h, null);
                    }
                    x += ROW_ICON + 4;
                }
                g2.dispose();
            }
        };
        private Theme theme;

        ThemeRenderer() {
            super(new BorderLayout(8, 0));
            icons.setPreferredSize(new Dimension(3 * (ROW_ICON + 4) + 2, ROW_ICON + 6));
            add(icons, BorderLayout.WEST);
            add(label, BorderLayout.CENTER);
            setBorder(BorderFactory.createEmptyBorder(1, 4, 1, 4));
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends Theme> l, Theme value, int index,
                                                      boolean selected, boolean focus) {
            theme = value;
            label.setText(value == null ? "" : name(value));
            label.setFont(l.getFont());
            setBackground(selected ? l.getSelectionBackground() : l.getBackground());
            label.setForeground(selected ? l.getSelectionForeground() : l.getForeground());
            setOpaque(true);
            return this;
        }
    }

    /** The chosen theme's cursors at the chosen size, on white and on dark grey, as they will look on screen. */
    private final class Preview extends JComponent {
        Preview() {
            setPreferredSize(new Dimension(Math.round(AmadeUI.scaled(260f)), 2 * 84));
            setToolTipText(SettingsTexts.get("mouse.pointer.preview"));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            int w = getWidth();
            int h = getHeight();
            g2.setColor(new Color(0xf4f4f2));
            g2.fillRect(0, 0, w, h / 2);
            g2.setColor(new Color(0x2e3238));
            g2.fillRect(0, h / 2, w, h - h / 2);
            g2.setColor(AmadeUI.theme().textActive().darker());
            g2.drawRect(0, 0, w - 1, h - 1);
            Theme theme = list.getSelectedValue();
            if (theme != null) {
                int size = settings().size();
                int step = w / PREVIEW.size();
                for (int half = 0; half < 2; half++) {
                    int top = half * (h / 2);
                    for (int i = 0; i < PREVIEW.size(); i++) {
                        Optional<CursorImage> c = cursor(theme, PREVIEW.get(i), size);
                        if (c.isEmpty()) continue;
                        CursorImage img = c.get();
                        int cx = step * i + (step - img.image().getWidth()) / 2 + img.xhot();
                        int cy = top + (h / 2 - img.image().getHeight()) / 2 + img.yhot();
                        draw(g2, img, cx, cy);
                    }
                }
            }
            g2.dispose();
        }
    }
}
