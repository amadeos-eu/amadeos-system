package eu.amadeos.system.software.ui;

import com.google.inject.Inject;
import eu.amadeos.commons.i18n.Messages;
import eu.amadeos.commons.desktop.DesktopLauncher;
import eu.amadeos.commons.i18n.Mnemonics;
import eu.amadeos.commons.swing.EdtExecutor;
import eu.amadeos.system.packages.CatalogEntry;
import eu.amadeos.system.packages.Category;
import eu.amadeos.system.packages.Change;
import eu.amadeos.system.packages.ChangeSet;
import eu.amadeos.system.packages.PackageService;
import eu.amadeos.system.packages.Progress;
import eu.amadeos.system.packages.ProgressListener;
import eu.amadeos.system.packages.Result;
import eu.amadeos.system.software.appstream.AppData;
import eu.amadeos.system.software.appstream.AppStreamSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The Software window: the Updates tab while updates wait, then the catalog in tabs (Applications, Command
 * line, Other, and Libraries when asked for), with one search and an All / Installed filter over all of them.
 * apt is asked on the background executor through {@link PackageService}; one operation runs at a time and
 * shows its progress in the bar at the bottom. The check boxes of all tabs mark packages to install, update
 * or remove ({@link Marks}); Apply changes does all of them in one apt run, behind one password prompt.
 */
public final class MainWindow extends JFrame {
    private static final Logger LOG = LoggerFactory.getLogger(MainWindow.class);
    static final Color RESTART_BACKGROUND = new Color(0xF4, 0xE2, 0x8C);
    /** At most this many package names in a confirmation. */
    private static final int LISTED = 12;
    private static final Map<Category, String> TAB_KEYS = Map.of(Category.APPLICATION, "tab.applications",
            Category.COMMAND_LINE, "tab.command-line", Category.OTHER, "tab.other", Category.LIBRARY, "tab.libraries");

    private final PackageService packages;
    private final Messages msg;
    private final ExecutorService executor;
    private final EdtExecutor edt;
    private final DesktopLauncher launcher;
    private final AppStreamSource appStream;
    private final ScreenshotCache screenshots;

    private final JTabbedPane tabs = new JTabbedPane();
    private final UpdatesTab updatesTab;
    private final Map<Category, CatalogTab> catalogTabs = new EnumMap<>(Category.class);
    private final OperationBar operation;
    private final Marks marks = new Marks();
    private final MarksBar marksBar;
    private final JPanel restartBar = new JPanel(new BorderLayout(8, 0));
    private final JPanel reloginBar = new JPanel(new BorderLayout(8, 0));
    private JavaRuntimeWatch javaRuntime = JavaRuntimeWatch.current();
    private final JTextField search = new JTextField(24);
    private final JComboBox<String> show;
    private final JCheckBox libraries;
    private final Timer searchDelay;
    private final Action check;
    private final Action settings;
    private final Action applyMarks;
    private final Action clearMarks;
    private boolean busy;
    private boolean catalogRead;
    private List<CatalogEntry> catalog = List.of();
    /** The package lists were fetched once already because there were none (a new image ships without them). */
    private boolean listsFetched;
    private Map<String, AppData> apps = Map.of();
    /** Asks OK or Cancel before applying the marks; tests answer without a dialog. */
    private Asker asker = (question, type) -> JOptionPane.showConfirmDialog(this, question, getTitle(),
            JOptionPane.OK_CANCEL_OPTION, type) == JOptionPane.OK_OPTION;

    /** The user's own settings; tests use a file of their own. */
    private SoftwareSettings userSettings = SoftwareSettings.user();

    interface Asker {
        boolean ok(String question, int messageType);
    }

    @Inject
    public MainWindow(PackageService packages, Messages msg, ExecutorService executor, EdtExecutor edt,
                      DesktopLauncher launcher, AppStreamSource appStream, ScreenshotCache screenshots) {
        super(msg.get("app.title"));
        this.packages = packages;
        this.msg = msg;
        this.executor = executor;
        this.edt = edt;
        this.launcher = launcher;
        this.appStream = appStream;
        this.screenshots = screenshots;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        updatesTab = new UpdatesTab(msg, marks, this::loadDetails, this::installUpdates,
                this::installSecurityUpdates);
        for (Category category : List.of(Category.APPLICATION, Category.COMMAND_LINE, Category.OTHER,
                Category.LIBRARY)) {
            catalogTabs.put(category, new CatalogTab(msg, marks, category, this::loadScreenshot, this::browse,
                    this::loadDetails, this::install, this::remove, this::update));
        }
        operation = new OperationBar(msg);
        marksBar = new MarksBar(msg, marks, this::applyMarks);

        check = action("action.check", KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), this::checkNow);
        settings = action("action.settings", null, this::openSettings);
        applyMarks = action("action.apply", KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, KeyEvent.CTRL_DOWN_MASK),
                this::applyMarks);
        clearMarks = action("action.clear-marks", null, marks::clear);
        marks.addListener(this::updateMarkActions);
        updateMarkActions();
        Action exit = action("action.exit", KeyStroke.getKeyStroke(KeyEvent.VK_Q, KeyEvent.CTRL_DOWN_MASK),
                this::dispose);
        Action find = action("action.search", KeyStroke.getKeyStroke(KeyEvent.VK_F, KeyEvent.CTRL_DOWN_MASK),
                () -> {
                    search.requestFocusInWindow();
                    search.selectAll();
                });
        JMenuBar bar = new JMenuBar();
        JMenu software = Mnemonics.apply(new JMenu(), msg.get("menu.software"));
        software.add(check);
        software.add(find);
        software.add(applyMarks);
        software.add(clearMarks);
        software.addSeparator();
        software.add(settings);
        software.addSeparator();
        software.add(exit);
        bar.add(software);
        setJMenuBar(bar);

        restartBar.setBackground(RESTART_BACKGROUND);
        restartBar.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        JLabel restartText = new JLabel(msg.get("restart.needed"));
        restartText.setForeground(Color.BLACK);
        JButton restartNow = new JButton(msg.get("action.restart"));
        restartNow.addActionListener(e -> restart());
        restartBar.add(restartText, BorderLayout.CENTER);
        restartBar.add(restartNow, BorderLayout.EAST);
        restartBar.setVisible(false);

        // After an upgrade of Java the desktop keeps running on the old version until the next login.
        reloginBar.setBackground(RESTART_BACKGROUND);
        reloginBar.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        JLabel reloginText = new JLabel(msg.get("relogin.needed"));
        reloginText.setForeground(Color.BLACK);
        reloginBar.add(reloginText, BorderLayout.CENTER);
        reloginBar.setVisible(false);

        // One search and filter for all catalog tabs.
        show = new JComboBox<>(new String[]{msg.get("filter.all"), msg.get("filter.installed")});
        show.addActionListener(e -> applyFilter());
        libraries = new JCheckBox(msg.get("filter.libraries"));
        libraries.setToolTipText(msg.get("filter.libraries.tip"));
        libraries.addActionListener(e -> updateTabs());
        searchDelay = new Timer(250, e -> applyFilter());
        searchDelay.setRepeats(false);
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                searchDelay.restart();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                searchDelay.restart();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                searchDelay.restart();
            }
        });
        search.addActionListener(e -> applyFilter());
        JLabel searchLabel = new JLabel(msg.get("filter.search"));
        searchLabel.setLabelFor(search);
        JPanel filterBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        filterBar.add(searchLabel);
        filterBar.add(search);
        filterBar.add(show);
        filterBar.add(libraries);

        JPanel bars = new JPanel(new BorderLayout());
        bars.add(restartBar, BorderLayout.NORTH);
        bars.add(reloginBar, BorderLayout.SOUTH);
        JPanel north = new JPanel(new BorderLayout());
        north.add(bars, BorderLayout.NORTH);
        north.add(filterBar, BorderLayout.SOUTH);
        add(north, BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);
        JPanel south = new JPanel(new BorderLayout());
        south.add(marksBar, BorderLayout.NORTH);
        south.add(operation, BorderLayout.SOUTH);
        add(south, BorderLayout.SOUTH);
        updateTabs();

        setSize(new Dimension(1080, 660));
        setLocationRelativeTo(null);
    }

    /**
     * Reads the waiting updates and the catalog. {@code updates} opens the Updates tab even when nothing waits
     * (it then says so), {@code openSettings} the settings dialog as well.
     */
    public void start(boolean updates, boolean openSettings) {
        if (updates) {
            showUpdatesTab(true);
            tabs.setSelectedComponent(updatesTab);
        }
        reload();
        readAppStream();
        if (openSettings) openSettings();
    }

    /**
     * Another start while this window is open: {@code updates} shows the Updates tab, {@code openSettings} the
     * settings dialog. The lists are not read again.
     */
    public void startedAgain(boolean updates, boolean openSettings) {
        if (updates) {
            showUpdatesTab(true);
            tabs.setSelectedComponent(updatesTab);
        }
        if (openSettings) openSettings();
    }

    /**
     * Fills the search, as {@code --search=TEXT} does when another program sends the user here (the Font
     * Viewer's Get More Fonts with {@code fonts-}).
     */
    public void search(String text) {
        search.setText(text);
        search.requestFocusInWindow();
    }

    /** Names, icons, descriptions and screenshots of the applications; read after the catalog, as it takes a while. */
    void readAppStream() {
        background(appStream::applications, read -> {
            apps = read;
            showItems();
        }, error -> LOG.warn("Cannot read the AppStream data", error));
    }

    /** Reads the waiting updates, the time of the last check and the catalog again. */
    void reload() {
        background(() -> new Snapshot(packages.upgrades(), packages.lastRefresh(), deferred()), this::showUpdates,
                error -> operation.end(msg.format("error.read", message(error))));
        if (!catalogRead) operation.begin(msg.get("progress.reading"));
        background(packages::catalog, this::showCatalog, error -> {
            operation.end(msg.format("error.catalog", message(error)));
            LOG.warn("Cannot read the catalog", error);
        });
    }

    /** The upgrades held back by a phased rollout; reading them must not hide the updates that can be installed. */
    private List<String> deferred() {
        try {
            return packages.deferredUpgrades();
        } catch (PackageService.PackageException e) {
            LOG.warn("Cannot read the deferred updates", e);
            return List.of();
        }
    }

    /** @param deferred the upgrades the distribution holds back for now (Ubuntu's phased updates) */
    record Snapshot(List<Change> updates, Optional<Instant> lastRefresh, List<String> deferred) {
        Snapshot(List<Change> updates, Optional<Instant> lastRefresh) {
            this(updates, lastRefresh, List.of());
        }
    }

    void showUpdates(Snapshot snapshot) {
        updatesTab.setUpdates(snapshot.updates(), snapshot.lastRefresh(), snapshot.deferred());
        if (snapshot.lastRefresh().isEmpty() && !listsFetched && !busy) {
            // Without lists the catalog holds only the installed packages; fetching needs no password.
            listsFetched = true;
            perform(msg.get("progress.lists"), packages::refresh, msg.get("outcome.done"));
        }
        int count = snapshot.updates().size();
        // The tab stays while it is looked at, so "up to date" is seen after installing.
        // Held-back updates keep the tab too, so that it can say why apt counts more than amadeOS offers.
        showUpdatesTab(count > 0 || !snapshot.deferred().isEmpty() || tabs.getSelectedComponent() == updatesTab);
        int index = tabs.indexOfComponent(updatesTab);
        if (index >= 0) {
            tabs.setTitleAt(index, count == 0 ? msg.get("tab.updates") : msg.format("tab.updates.count", count));
        }
    }

    void showCatalog(List<CatalogEntry> read) {
        catalog = read;
        marks.catalogRead(read);
        if (!catalogRead && !busy) operation.end(" ");
        catalogRead = true;
        showItems();
    }

    /** The catalog in its tabs, each package with its application's AppStream data, sorted by name. */
    private void showItems() {
        Map<Category, List<Item>> byCategory = new EnumMap<>(Category.class);
        for (Category category : Category.values()) byCategory.put(category, new ArrayList<>());
        for (CatalogEntry entry : catalog) {
            byCategory.get(entry.category()).add(new Item(entry, Optional.ofNullable(apps.get(entry.name()))));
        }
        Comparator<Item> byTitle = Comparator.comparing((Item i) -> i.title().toLowerCase(Locale.ROOT))
                .thenComparing(Item::name);
        catalogTabs.forEach((category, tab) -> tab.setItems(byCategory.get(category).stream().sorted(byTitle).toList()));
        updateTabTitles();
    }

    private void loadScreenshot(java.net.URI image, Consumer<java.nio.file.Path> done, Consumer<Throwable> failed) {
        background(() -> screenshots.get(image), done, error -> {
            LOG.info("No screenshot {}: {}", image, error.toString());
            failed.accept(error);
        });
    }

    /** A link in the details: the home page, in the web browser. */
    private void browse(String uri) {
        if (!uri.startsWith("https://") && !uri.startsWith("http://")) return;
        try {
            launcher.browse(uri);
        } catch (IOException e) {
            operation.end(msg.format("error.browse", e.getMessage()));
        }
    }

    private void showUpdatesTab(boolean shown) {
        int index = tabs.indexOfComponent(updatesTab);
        if (shown && index < 0) {
            tabs.insertTab(msg.get("tab.updates"), null, updatesTab, null, 0);
        } else if (!shown && index >= 0) {
            tabs.removeTabAt(index);
        }
    }

    /** The catalog tabs in their order; Libraries only with the switch. */
    private void updateTabs() {
        for (CatalogTab tab : catalogTabs.values()) {
            boolean wanted = tab.category() != Category.LIBRARY || libraries.isSelected();
            int index = tabs.indexOfComponent(tab);
            if (wanted && index < 0) {
                tabs.addTab(msg.get(TAB_KEYS.get(tab.category())), tab);
            } else if (!wanted && index >= 0) {
                tabs.removeTabAt(index);
            }
        }
        if (libraries.isSelected()) tabs.setSelectedComponent(catalogTabs.get(Category.LIBRARY));
        updateTabTitles();
    }

    private void applyFilter() {
        searchDelay.stop();
        CatalogFilter filter = CatalogFilter.of(search.getText(), show.getSelectedIndex() == 1);
        catalogTabs.values().forEach(tab -> tab.setFilter(filter));
        updateTabTitles();
        // A search shows the first tab with hits, unless the current one has some.
        if (!filter.words().isEmpty() && tabs.getSelectedComponent() instanceof CatalogTab current
                && current.shown() == 0) {
            for (int i = 0; i < tabs.getTabCount(); i++) {
                if (tabs.getComponentAt(i) instanceof CatalogTab tab && tab.shown() > 0) {
                    tabs.setSelectedIndex(i);
                    break;
                }
            }
        }
    }

    /** With a search or the Installed filter, each title says how many packages it shows. */
    private void updateTabTitles() {
        boolean filtered = !search.getText().isBlank() || show.getSelectedIndex() == 1;
        for (CatalogTab tab : catalogTabs.values()) {
            int index = tabs.indexOfComponent(tab);
            if (index < 0) continue;
            String name = msg.get(TAB_KEYS.get(tab.category()));
            tabs.setTitleAt(index, filtered && catalogRead ? msg.format("tab.count", name, tab.shown()) : name);
        }
    }

    private void loadDetails(Change update) {
        background(() -> packages.details(update.name()), info -> updatesTab.showDetails(update, info),
                error -> LOG.debug("No details for {}", update.name(), error));
    }

    private void loadDetails(CatalogEntry entry) {
        background(() -> packages.details(entry.name()),
                info -> catalogTabs.get(entry.category()).showDetails(entry, info),
                error -> LOG.debug("No details for {}", entry.name(), error));
    }

    private void installUpdates(List<String> names) {
        perform(msg.get("progress.installing"), listener -> packages.upgrade(names, false, listener),
                msg.get("outcome.installed"));
    }

    private void installSecurityUpdates() {
        perform(msg.get("progress.installing"), listener -> packages.upgrade(List.of(), true, listener),
                msg.get("outcome.installed"));
    }

    // --8<-- [start:install]
    /**
     * Installs a package once the user has agreed to what else it brings (or removes): its dependencies and,
     * unless switched off in the settings, the packages it recommends.
     */
    void install(CatalogEntry entry) {
        ChangeSet install = new ChangeSet(List.of(entry.name()), List.of(), List.of())
                .withRecommends(userSettings.installRecommends());
        background(() -> packages.simulate(install), changes -> {
            String others = confirmation(entry.name(), changes, false);
            if (!others.isEmpty() && JOptionPane.showConfirmDialog(this,
                    others + "\n\n" + msg.format("confirm.install", entry.name()), getTitle(),
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE) != JOptionPane.OK_OPTION) {
                return;
            }
            perform(msg.format("progress.installing-package", entry.name()),
                    listener -> packages.apply(install, listener),
                    msg.format("outcome.package-installed", entry.name()));
        }, error -> operation.end(msg.format("error.simulate", message(error))));
    }
    // --8<-- [end:install]

    /** Removes a package once the user has agreed, having seen what else goes with it. */
    void remove(CatalogEntry entry) {
        background(() -> packages.simulateRemove(List.of(entry.name())), changes -> {
            String question = msg.format("confirm.remove", entry.name());
            String others = confirmation(entry.name(), changes, true);
            if (!others.isEmpty()) question += "\n\n" + others;
            if (JOptionPane.showConfirmDialog(this, question, getTitle(), JOptionPane.OK_CANCEL_OPTION,
                    JOptionPane.WARNING_MESSAGE) != JOptionPane.OK_OPTION) {
                return;
            }
            perform(msg.format("progress.removing", entry.name()),
                    listener -> packages.remove(List.of(entry.name()), listener),
                    msg.format("outcome.removed", entry.name()));
        }, error -> operation.end(msg.format("error.simulate", message(error))));
    }

    void update(CatalogEntry entry) {
        perform(msg.format("progress.updating", entry.name()),
                listener -> packages.upgrade(List.of(entry.name()), false, listener),
                msg.format("outcome.updated", entry.name()));
    }

    // --8<-- [start:apply-marks]
    /**
     * Applies everything marked in all tabs in one apt run, once the user has agreed to the list and to what
     * else apt would install or remove with it. Only updates, and all waiting ones: the plain upgrade, as
     * "Install selected" does it, without a question.
     */
    void applyMarks() {
        if (busy || marks.isEmpty()) return;
        ChangeSet changes = marks.changeSet().withRecommends(userSettings.installRecommends());
        List<String> waiting = updatesTab.model().updates().stream().map(Change::name).sorted().toList();
        if (changes.install().isEmpty() && changes.remove().isEmpty() && changes.upgrade().equals(waiting)) {
            perform(msg.get("progress.installing"), listener -> packages.upgrade(List.of(), false, listener),
                    msg.get("outcome.installed"), () -> marks.forget(changes.names()));
            return;
        }
        background(() -> packages.simulate(changes), simulated -> {
            String question = applyConfirmation(changes, simulated);
            boolean removes = !changes.remove().isEmpty()
                    || simulated.stream().anyMatch(c -> c.kind() == Change.Kind.REMOVE);
            if (!asker.ok(question, removes ? JOptionPane.WARNING_MESSAGE : JOptionPane.QUESTION_MESSAGE)) return;
            perform(msg.get("progress.applying"), listener -> packages.apply(changes, listener),
                    msg.get("outcome.applied"), () -> marks.forget(changes.names()));
        }, error -> operation.end(msg.format("error.simulate", message(error))));
    }
    // --8<-- [end:apply-marks]

    /**
     * The question before applying the marks: what will be installed, updated and removed, then what apt
     * installs or removes besides (dependencies, packages that need a removed one).
     */
    String applyConfirmation(ChangeSet changes, List<Change> simulated) {
        List<String> lines = new ArrayList<>();
        if (!changes.install().isEmpty()) lines.add(msg.format("confirm.apply.install", names(changes.install())));
        if (!changes.upgrade().isEmpty()) lines.add(msg.format("confirm.apply.update", names(changes.upgrade())));
        if (!changes.remove().isEmpty()) lines.add(msg.format("confirm.apply.remove", names(changes.remove())));
        List<String> marked = changes.names();
        List<String> installs = new ArrayList<>();
        List<String> removes = new ArrayList<>();
        for (Change c : simulated) {
            String plain = c.name().contains(":") ? c.name().substring(0, c.name().indexOf(':')) : c.name();
            if (marked.contains(plain) || marked.contains(c.name())) continue;
            if (c.kind() == Change.Kind.INSTALL) installs.add(plain);
            if (c.kind() == Change.Kind.REMOVE) removes.add(plain);
        }
        List<String> blocks = new ArrayList<>();
        blocks.add(String.join("\n", lines));
        if (!installs.isEmpty()) {
            blocks.add(msg.format("confirm.apply.more-installs", installs.size(), names(installs)));
        }
        if (!removes.isEmpty()) {
            blocks.add(msg.format("confirm.apply.more-removes", removes.size(), names(removes)));
        }
        blocks.add(msg.get("confirm.apply"));
        return String.join("\n\n", blocks);
    }

    private void updateMarkActions() {
        applyMarks.setEnabled(!busy && !marks.isEmpty());
        clearMarks.setEnabled(!busy && !marks.isEmpty());
    }

    /**
     * What a change does besides the package itself, as lines for a confirmation: the other packages it
     * installs and those it removes. Empty when it touches nothing else.
     */
    String confirmation(String name, List<Change> changes, boolean removing) {
        List<String> installs = new ArrayList<>();
        List<String> removes = new ArrayList<>();
        for (Change c : changes) {
            String plain = c.name().contains(":") ? c.name().substring(0, c.name().indexOf(':')) : c.name();
            if (plain.equals(name)) continue;
            if (c.kind() == Change.Kind.REMOVE) {
                removes.add(plain);
            } else if (c.kind() == Change.Kind.INSTALL) {
                installs.add(plain);
            }
        }
        List<String> lines = new ArrayList<>();
        if (!installs.isEmpty()) {
            lines.add(msg.format("confirm.installs-too", name, installs.size(), names(installs)));
        }
        if (!removes.isEmpty()) {
            lines.add(msg.format(removing ? "confirm.removes-too" : "confirm.install-removes", removes.size(),
                    names(removes)));
        }
        return String.join("\n\n", lines);
    }

    private String names(List<String> names) {
        if (names.size() <= LISTED) return String.join(", ", names);
        return String.join(", ", names.subList(0, LISTED)) + ", " + msg.format("confirm.more", names.size() - LISTED);
    }

    private void checkNow() {
        if (busy) return;
        perform(msg.get("progress.checking"), packages::refresh, msg.get("outcome.done"));
    }

    private void openSettings() {
        background(packages::automaticSecurityUpdates, automatic -> settingsDialog(automatic).setVisible(true),
                error -> operation.end(msg.format("error.read", message(error))));
    }

    SettingsDialog settingsDialog(boolean automatic) {
        return new SettingsDialog(this, msg, automatic,
                on -> perform(msg.get("progress.settings"),
                        listener -> packages.setAutomaticSecurityUpdates(on, listener), msg.get("outcome.done")),
                userSettings.installRecommends(), userSettings::setInstallRecommends);
    }

    void settings(SoftwareSettings settings) {
        this.userSettings = settings;
    }

    // --8<-- [start:perform]
    /**
     * Runs one change through the helper: progress and apt's messages in the bar, the outcome in its status
     * line (and in a dialog when it failed), the updates and the catalog read again afterwards.
     */
    void perform(String title, Function<ProgressListener, Result> work, String doneText) {
        perform(title, work, doneText, () -> {
        });
    }

    /** @param succeeded run on the event dispatch thread when the change was done */
    void perform(String title, Function<ProgressListener, Result> work, String doneText, Runnable succeeded) {
        if (busy) return;
        setBusy(true);
        operation.begin(title);
        ProgressListener listener = new ProgressListener() {
            @Override
            public void progress(Progress progress) {
                edt.execute(() -> operation.progress(progress));
            }

            @Override
            public void message(String line) {
                edt.execute(() -> operation.message(line));
            }
        };
        background(() -> work.apply(listener), result -> {
                    if (result.success()) succeeded.run();
                    finished(result, doneText);
                },
                error -> finished(new Result(Result.Status.FAILED, message(error), false), doneText));
    }
    // --8<-- [end:perform]

    private void finished(Result result, String doneText) {
        setBusy(false);
        // New package lists bring new AppStream data, an installed package its desktop entry and metainfo.
        readAppStream();
        operation.end(outcome(msg, result, doneText));
        if (result.rebootRequired()) restartBar.setVisible(true);
        // A restart includes a new login, so one bar is enough.
        reloginBar.setVisible(!restartBar.isVisible() && (reloginBar.isVisible() || javaRuntime.replaced()));
        if (result.status() == Result.Status.FAILED) {
            operation.showLog(true);
            JOptionPane.showMessageDialog(this, outcome(msg, result, doneText), getTitle(),
                    JOptionPane.ERROR_MESSAGE);
        }
        reload();
    }

    /** The status line after an operation. */
    static String outcome(Messages msg, Result result, String doneText) {
        return switch (result.status()) {
            case DONE -> doneText;
            case LOCKED -> msg.get("outcome.locked");
            case NOT_AUTHORIZED -> msg.get("outcome.not-authorized");
            case FAILED -> msg.format("outcome.failed", result.message());
        };
    }

    private void setBusy(boolean busy) {
        this.busy = busy;
        updatesTab.setBusy(busy);
        catalogTabs.values().forEach(tab -> tab.setBusy(busy));
        check.setEnabled(!busy);
        settings.setEnabled(!busy);
        marksBar.setBusy(busy);
        updateMarkActions();
    }

    /** Restarts the computer through logind, which lets the user of the active session do it. */
    private void restart() {
        if (JOptionPane.showConfirmDialog(this, msg.get("restart.confirm"), getTitle(), JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.WARNING_MESSAGE) != JOptionPane.OK_OPTION) {
            return;
        }
        try {
            new ProcessBuilder("systemctl", "reboot").inheritIO().start();
        } catch (IOException e) {
            LOG.warn("Cannot restart", e);
            JOptionPane.showMessageDialog(this, msg.format("restart.failed", e.getMessage()), getTitle(),
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    boolean restartBarShown() {
        return restartBar.isVisible();
    }

    boolean reloginBarShown() {
        return reloginBar.isVisible();
    }

    /** For tests: the runtime whose replacement asks for a new login. */
    void watchJavaRuntime(JavaRuntimeWatch watch) {
        this.javaRuntime = watch;
    }

    UpdatesTab updatesTab() {
        return updatesTab;
    }

    CatalogTab catalogTab(Category category) {
        return catalogTabs.get(category);
    }

    void setAsker(Asker asker) {
        this.asker = asker;
    }

    MarksBar marksBar() {
        return marksBar;
    }

    Marks marks() {
        return marks;
    }

    OperationBar operation() {
        return operation;
    }

    JTextField searchField() {
        return search;
    }

    JCheckBox librariesSwitch() {
        return libraries;
    }

    JComboBox<String> showFilter() {
        return show;
    }

    /** The titles of the tabs as shown. */
    List<String> tabTitles() {
        List<String> titles = new ArrayList<>();
        for (int i = 0; i < tabs.getTabCount(); i++) titles.add(tabs.getTitleAt(i));
        return titles;
    }

    void selectTab(java.awt.Component tab) {
        tabs.setSelectedComponent(tab);
    }

    String updatesTabTitle() {
        int index = tabs.indexOfComponent(updatesTab);
        return index < 0 ? null : tabs.getTitleAt(index);
    }

    private static String message(Throwable error) {
        return error.getMessage() != null ? error.getMessage() : error.toString();
    }

    // --8<-- [start:background]
    private <T> void background(Callable<T> work, Consumer<T> done, Consumer<Throwable> failed) {
        CompletableFuture.supplyAsync(() -> {
            try {
                return work.call();
            } catch (Exception e) {
                throw new CompletionException(e);
            }
        }, executor).whenCompleteAsync((result, error) -> {
            if (error == null) {
                done.accept(result);
            } else {
                failed.accept(error instanceof CompletionException && error.getCause() != null ? error.getCause() : error);
            }
        }, edt);
    }
    // --8<-- [end:background]

    private Action action(String key, KeyStroke accelerator, Runnable run) {
        Mnemonics.Text text = Mnemonics.parse(msg.get(key));
        Action action = new AbstractAction(text.text()) {
            @Override
            public void actionPerformed(ActionEvent e) {
                run.run();
            }
        };
        if (text.index() >= 0) {
            action.putValue(Action.MNEMONIC_KEY, text.keyCode());
            action.putValue(Action.DISPLAYED_MNEMONIC_INDEX_KEY, text.index());
        }
        if (accelerator != null) action.putValue(Action.ACCELERATOR_KEY, accelerator);
        return action;
    }
}
