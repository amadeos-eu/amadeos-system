package eu.amadeos.system.software.ui;

import eu.amadeos.commons.i18n.Messages;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.util.function.Consumer;

/**
 * Settings: whether security updates are installed automatically, and whether installing a package also
 * installs the packages it recommends. Checking needs no setting: Debian's apt-daily timer fetches the package
 * lists once a day and the front panel shows what they offer.
 */
final class SettingsDialog extends JDialog {
    private final JCheckBox automatic;
    private final JCheckBox recommends;
    private final JButton ok;

    /**
     * @param apply           called with the new value when it was changed and confirmed
     * @param applyRecommends the same for the recommended packages
     */
    SettingsDialog(JFrame owner, Messages msg, boolean automaticNow, Consumer<Boolean> apply,
                   boolean recommendsNow, Consumer<Boolean> applyRecommends) {
        super(owner, msg.get("settings.title"), true);
        automatic = new JCheckBox(msg.get("settings.automatic"), automaticNow);
        recommends = new JCheckBox(msg.get("settings.recommends"), recommendsNow);
        JPanel body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setBorder(BorderFactory.createEmptyBorder(12, 12, 8, 12));
        JLabel explain = new JLabel("<html><body style='width:360px'>" + msg.get("settings.automatic.explain")
                + "</body></html>");
        JLabel checking = new JLabel("<html><body style='width:360px'>" + msg.get("settings.checking")
                + "</body></html>");
        JLabel recommendsExplain = new JLabel("<html><body style='width:360px'>"
                + msg.get("settings.recommends.explain") + "</body></html>");
        for (JComponent c : new JComponent[]{automatic, explain, recommends, recommendsExplain, checking}) {
            c.setAlignmentX(Component.LEFT_ALIGNMENT);
        }
        explain.setBorder(BorderFactory.createEmptyBorder(2, 24, 12, 0));
        recommendsExplain.setBorder(BorderFactory.createEmptyBorder(2, 24, 12, 0));
        body.add(automatic);
        body.add(explain);
        body.add(recommends);
        body.add(recommendsExplain);
        body.add(checking);

        ok = new JButton(msg.get("action.ok"));
        JButton cancel = new JButton(msg.get("action.cancel"));
        ok.addActionListener(e -> {
            dispose();
            if (recommends.isSelected() != recommendsNow) applyRecommends.accept(recommends.isSelected());
            if (automatic.isSelected() != automaticNow) apply.accept(automatic.isSelected());
        });
        cancel.addActionListener(e -> dispose());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(ok);
        buttons.add(cancel);
        getRootPane().setDefaultButton(ok);

        add(body, BorderLayout.CENTER);
        add(buttons, BorderLayout.SOUTH);
        pack();
        setLocationRelativeTo(owner);
    }

    JCheckBox automaticBox() {
        return automatic;
    }

    JCheckBox recommendsBox() {
        return recommends;
    }

    JButton okButton() {
        return ok;
    }
}
