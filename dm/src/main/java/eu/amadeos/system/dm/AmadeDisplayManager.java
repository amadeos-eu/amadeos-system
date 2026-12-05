package eu.amadeos.system.dm;

import java.awt.AWTError;
import java.awt.Rectangle;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TimeZone;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.SwingUtilities;
import eu.amadeos.commons.i18n.Language;
import eu.amadeos.system.display.DisplayScale;
import eu.amadeos.system.dm.session.SessionType;
import eu.amadeos.system.dm.session.SessionWorkerClient;
import eu.amadeos.system.dm.session.LastUser;
import eu.amadeos.system.dm.session.LoginMonitors;
import eu.amadeos.system.dm.session.UserAccount;
import eu.amadeos.system.dm.ui.AmadeLoginGreeter;

public final class AmadeDisplayManager {
    private static final Logger LOGGER = Logger.getLogger(AmadeDisplayManager.class.getName());
    private static final String XORG_LOG = "/var/log/amadeos-xorg.log";

    private final String display;
    private final SessionWorkerClient sessionWorkers;
    private final LoginMonitors monitors = new LoginMonitors();
    private AmadeLoginGreeter greeter;
    private Process xorgProcess;
    /** The factor Java draws the greeter with; fixed for the life of the process (AWT reads it once). */
    private int scaleFactor = 1;

    public static void main(String[] args) {
        String display = args.length > 0 ? args[0] : System.getenv().getOrDefault("DISPLAY", ":0");
        AmadeDisplayManager dm = new AmadeDisplayManager(display);
        dm.start();
    }

    public AmadeDisplayManager(String display) {
        this(display, new SessionWorkerClient());
    }

    public AmadeDisplayManager(String display, SessionWorkerClient sessionWorkers) {
        this.display = display;
        this.sessionWorkers = sessionWorkers;
    }

    public void start() {
        LOGGER.info("Starting amadeOS Display Manager on display " + display);

        // Ensure Xorg is running if display :0 and not running
        if (!ensureXServer()) {
            LOGGER.severe("No X server answers on " + display + "; see /var/log/Xorg.0.log and "
                    + XORG_LOG + ". Exiting.");
            System.exit(1);
        }

        // The monitors as the proposed user arranged them in Settings > Display, before AWT reads the screen,
        // and that user's scale (or the automatic one), before AWT starts and reads sun.java2d.uiScale
        String proposed = LastUser.SYSTEM.propose();
        monitors.applyLayoutOf(proposed);
        DisplayScale scale = monitors.scaleOf(proposed);
        scaleFactor = LoginMonitors.useScale(scale);
        LOGGER.info("Login screen scale " + scale + ", Java draws at factor " + scaleFactor);
        Rectangle loginArea = monitors.loginArea(scaleFactor).orElse(null);

        try {
            SwingUtilities.invokeLater(() -> {
                greeter = new AmadeLoginGreeter(this::handleLogin, this::handlePowerAction);
                greeter.showOn(loginArea);
                greeter.setVisible(true);
            });
        } catch (AWTError e) {
            // The X server went away between the check and here (a crashing graphics driver):
            // one clear line instead of a stack trace; systemd decides about a restart.
            LOGGER.severe("Cannot connect to the X server on " + display + ": " + e.getMessage()
                    + "; see /var/log/Xorg.0.log and " + XORG_LOG);
            System.exit(1);
        }
    }

    /**
     * Makes sure an X server runs on the display. When /usr/bin/amadeos-dm started it
     * ({@code AMADEOS_DM_XORG_MANAGED}), or another Xorg holds the display's lock file, this only waits for
     * the socket; otherwise (the jar started on its own) it starts Xorg itself.
     *
     * @return whether the display's socket exists
     */
    private boolean ensureXServer() {
        String dispNum = display.startsWith(":") ? display.substring(1) : display;
        File xSocket = new File("/tmp/.X11-unix/X" + dispNum);
        if (xSocket.exists()) {
            return true;
        }
        boolean managed = "1".equals(System.getenv("AMADEOS_DM_XORG_MANAGED"));
        boolean locked = new File("/tmp/.X" + dispNum + "-lock").exists();
        if (managed || locked || !":0".equals(display)) {
            LOGGER.info("Waiting for the X server on " + display + " started elsewhere...");
            return waitForSocket(xSocket, 10_000);
        }
        LOGGER.info("X server not detected on " + display + ". Launching Xorg on vt7...");
        try {
            List<String> command = new ArrayList<>(List.of(
                    "Xorg", ":0", "vt7", "-novtswitch", "-nolisten", "tcp", "-background", "none"));
            String authority = System.getenv("XAUTHORITY");
            if (authority != null && !authority.isBlank()) {
                // amadeos-dm creates the cookie; without -auth the server would accept anyone.
                command.add("-auth");
                command.add(authority);
            } else {
                LOGGER.warning("XAUTHORITY is not set; starting Xorg without access control");
            }
            ProcessBuilder pb = new ProcessBuilder(command);
            // Appends, so the output of an earlier attempt stays readable
            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(new File(XORG_LOG)));
            pb.redirectErrorStream(true);
            xorgProcess = pb.start();
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Failed to start Xorg: " + e.getMessage(), e);
            return false;
        }
        // Graphics chips that wake up slowly (laptops with two GPUs) need more than a few seconds
        boolean ready = waitForSocket(xSocket, 30_000);
        if (ready) {
            LOGGER.info("X server socket is up on " + display);
        } else if (!xorgProcess.isAlive()) {
            LOGGER.warning("Xorg exited with status " + xorgProcess.exitValue());
        }
        return ready;
    }

    private boolean waitForSocket(File socket, long timeoutMillis) {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        try {
            while (!socket.exists()) {
                if (System.currentTimeMillis() >= deadline
                        || (xorgProcess != null && !xorgProcess.isAlive())) {
                    return false;
                }
                Thread.sleep(100);
            }
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** Runs on the greeter's authentication thread. */
    private void handleLogin(String username, String password, String sessionLabel, Language language,
                             String timeZone) {
        SessionType type = SessionType.from(sessionLabel);
        LOGGER.info(() -> "Login attempt (session: " + type.id() + ", language: " + language
                + ", time zone: " + timeZone + ")");

        // PAM and the session run in a separate root worker process (see SessionWorker).
        SessionWorkerClient.Result result = sessionWorkers.login(display, username, password, type,
                Optional.ofNullable(language), Optional.ofNullable(timeZone));
        if (result instanceof SessionWorkerClient.Failed failed) {
            greeter.setStatus(failed.message(), true);
            return;
        }
        if (timeZone != null) {
            // The worker has set the system's zone by now; this JVM read it at start, so follow by hand
            // for the clock of the greeter, which comes back when the session ends.
            try {
                TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.of(timeZone)));
            } catch (DateTimeException e) {
                LOGGER.fine(() -> "Unknown time zone for the greeter clock: " + timeZone);
            }
        }
        Process worker = ((SessionWorkerClient.Started) result).worker();
        LastUser.SYSTEM.remember(username);
        greeter.setStatus("Starting session...", false);
        SwingUtilities.invokeLater(() -> greeter.setVisible(false));
        new Thread(() -> superviseSession(username, worker), "amadeOS-Session-Supervisor").start();
    }

    private void superviseSession(String username, Process worker) {
        long startTime = System.currentTimeMillis();
        int exitCode = -1;
        try {
            exitCode = worker.waitFor();
            LOGGER.info("User session for " + username + " exited with code " + exitCode);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            // Check if user requested system power actions via session control dialog
            checkSessionActionFile(username);

            long duration = System.currentTimeMillis() - startTime;
            if (duration < 2000 || exitCode != 0) {
                LOGGER.warning("Session ended quickly (" + duration + "ms) with exit code " + exitCode
                        + "; see /var/log/amadeos-session-runner.log");
            }

            // Re-arm the login greeter, on the primary monitor of the layout the session left behind
            Rectangle loginArea = monitors.loginArea(scaleFactor).orElse(null);
            SwingUtilities.invokeLater(() -> {
                greeter.showOn(loginArea);
                greeter.resetFields();
                greeter.setVisible(true);
            });
        }
    }

    private void checkSessionActionFile(String username) {
        String home = UserAccount.lookup(username).map(UserAccount::home).orElse("/home/" + username);
        File actionFile = new File(home, ".amadeos-session-action");
        if (actionFile.exists()) {
            try {
                String action = Files.readString(actionFile.toPath(), StandardCharsets.UTF_8).trim();
                actionFile.delete();
                LOGGER.info("Session action requested: " + action);
                if ("poweroff".equalsIgnoreCase(action)) {
                    handlePowerAction("poweroff");
                } else if ("reboot".equalsIgnoreCase(action)) {
                    handlePowerAction("reboot");
                } else if ("shell".equalsIgnoreCase(action)) {
                    switchToTextConsole();
                }
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Error processing session action file: " + e.getMessage());
            }
        }
    }

    /**
     * "Exit to Shell" of the session dialog: the session has ended, so switch the screen to the text
     * console on tty1 (its login prompt); the greeter stays on its own virtual terminal, Ctrl+Alt+F7.
     */
    private void switchToTextConsole() {
        LOGGER.info("Switching to the text console on tty1");
        try {
            new ProcessBuilder("chvt", "1").start();
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Failed to switch to tty1: " + e.getMessage());
        }
    }

    private void handlePowerAction(String action) {
        LOGGER.info("Executing power action: " + action);
        try {
            if ("poweroff".equalsIgnoreCase(action)) {
                new ProcessBuilder("systemctl", "poweroff").start();
            } else if ("reboot".equalsIgnoreCase(action)) {
                new ProcessBuilder("systemctl", "reboot").start();
            }
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Failed to execute power action: " + e.getMessage());
        }
    }
}

