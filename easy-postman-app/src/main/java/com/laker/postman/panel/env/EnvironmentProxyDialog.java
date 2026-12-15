package com.laker.postman.panel.env;

import com.laker.postman.common.component.EasyComboBox;
import com.laker.postman.common.component.EasyPasswordField;
import com.laker.postman.common.component.ToolWindowSurfaceStyle;
import com.laker.postman.common.component.button.ModernButtonFactory;
import com.laker.postman.common.constants.ModernColors;
import com.laker.postman.http.runtime.app.EnvironmentProxyResolver;
import com.laker.postman.http.runtime.config.ProxyConfig;
import com.laker.postman.model.Environment;
import com.laker.postman.model.EnvironmentProxySettings;
import com.laker.postman.util.CommonI18n;
import com.laker.postman.util.CommonMessageKeys;
import com.laker.postman.util.FontsUtil;
import com.laker.postman.util.I18nUtil;
import com.laker.postman.util.MessageKeys;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.util.List;

/**
 * Edits the proxy override of one environment.
 */
final class EnvironmentProxyDialog extends JDialog {
    private static final List<String> MODES = List.of(
            EnvironmentProxySettings.MODE_INHERIT,
            EnvironmentProxySettings.MODE_DISABLED,
            EnvironmentProxySettings.MODE_MANUAL,
            EnvironmentProxySettings.MODE_SYSTEM
    );

    private static final int MIN_WIDTH = 560;

    private final EasyComboBox<String> modeCombo = new EasyComboBox<>(new String[]{
            modeLabel(EnvironmentProxySettings.MODE_INHERIT),
            modeLabel(EnvironmentProxySettings.MODE_DISABLED),
            modeLabel(EnvironmentProxySettings.MODE_MANUAL),
            modeLabel(EnvironmentProxySettings.MODE_SYSTEM)
    }, EasyComboBox.WidthMode.FIXED_MAX);
    private final EasyComboBox<String> typeCombo = new EasyComboBox<>(new String[]{
            I18nUtil.getMessage(MessageKeys.SETTINGS_PROXY_TYPE_HTTP),
            I18nUtil.getMessage(MessageKeys.SETTINGS_PROXY_TYPE_SOCKS)
    }, EasyComboBox.WidthMode.FIXED_MAX);
    private final JTextField hostField = new JTextField();
    private final JTextField portField = new JTextField();
    private final JCheckBox authCheck = new JCheckBox(I18nUtil.getMessage(MessageKeys.SETTINGS_PROXY_AUTH_CHECKBOX));
    private final JTextField usernameField = new JTextField();
    private final EasyPasswordField passwordField = new EasyPasswordField();
    private final JCheckBox sslCheck = new JCheckBox(
            I18nUtil.getMessage(MessageKeys.SETTINGS_PROXY_SSL_VERIFICATION_CHECKBOX));
    private final JLabel validationLabel = new JLabel(" ");
    private final JLabel variableHint = new JLabel();
    private JLabel typeLabel;
    private JLabel hostLabel;
    private JLabel portLabel;
    private JLabel usernameLabel;
    private JLabel passwordLabel;
    private int fixedWidth;
    private boolean saved;
    private EnvironmentProxySettings result;

    private EnvironmentProxyDialog(Component owner, Environment environment) {
        super(resolveOwner(owner), I18nUtil.getMessage(MessageKeys.ENV_PROXY_DIALOG_TITLE), ModalityType.APPLICATION_MODAL);
        ToolWindowSurfaceStyle.applyDialogWindowChrome(this);
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout());
        add(createContent(environment), BorderLayout.CENTER);
        add(createFooter(), BorderLayout.SOUTH);
        getRootPane().registerKeyboardAction(
                event -> dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );
        // Size for the widest mode once, so switching modes only changes the height.
        setVisible(true, typeLabel, typeCombo, hostLabel, hostField, portLabel, portField, authCheck, sslCheck,
                variableHint, usernameLabel, usernameField, passwordLabel, passwordField);
        pack();
        fixedWidth = Math.max(MIN_WIDTH, getWidth());
        setMinimumSize(new Dimension(fixedWidth, 0));
        populate(environment.getProxy());
        fitHeight();
        setLocationRelativeTo(owner);
    }

    /**
     * @return {@code true} if the user saved; the new settings are then applied to {@code environment}.
     */
    static boolean showDialog(Component owner, Environment environment) {
        EnvironmentProxyDialog dialog = new EnvironmentProxyDialog(owner, environment);
        dialog.setVisible(true);
        if (dialog.saved) {
            environment.setProxy(dialog.result);
        }
        return dialog.saved;
    }

    static String modeLabel(String mode) {
        return switch (EnvironmentProxySettings.normalizeMode(mode)) {
            case EnvironmentProxySettings.MODE_DISABLED -> I18nUtil.getMessage(MessageKeys.ENV_PROXY_MODE_DISABLED);
            case EnvironmentProxySettings.MODE_MANUAL -> I18nUtil.getMessage(MessageKeys.ENV_PROXY_MODE_MANUAL);
            case EnvironmentProxySettings.MODE_SYSTEM -> I18nUtil.getMessage(MessageKeys.ENV_PROXY_MODE_SYSTEM);
            default -> I18nUtil.getMessage(MessageKeys.ENV_PROXY_MODE_INHERIT);
        };
    }

    private JPanel createContent(Environment environment) {
        JPanel outer = new JPanel(new BorderLayout());
        ToolWindowSurfaceStyle.applyDialogSurface(outer);

        JPanel header = new JPanel(new BorderLayout(0, 4));
        ToolWindowSurfaceStyle.applyDialogHeader(header, 14, 18, 12, 18);
        JLabel title = new JLabel(I18nUtil.getMessage(MessageKeys.ENV_PROXY_DIALOG_TITLE));
        title.setFont(FontsUtil.getDefaultFontWithOffset(Font.BOLD, 1));
        JLabel hint = new JLabel(htmlWrap(I18nUtil.getMessage(MessageKeys.ENV_PROXY_DIALOG_HINT, environment.getName())));
        hint.setFont(FontsUtil.getDefaultFontWithOffset(Font.PLAIN, -1));
        hint.setForeground(ModernColors.getTextSecondary());
        header.add(title, BorderLayout.NORTH);
        header.add(hint, BorderLayout.CENTER);
        outer.add(header, BorderLayout.NORTH);

        JPanel form = new JPanel(new MigLayout(
                "insets 16 18 18 18,fillx,wrap 2,gapx 14,gapy 9,novisualpadding,hidemode 3",
                "[right]14[grow,fill]", "[]"));
        ToolWindowSurfaceStyle.applyDialogSurface(form);

        JLabel modeLabel = new JLabel(I18nUtil.getMessage(MessageKeys.ENV_PROXY_MODE));
        form.add(modeLabel);
        form.add(modeCombo, "growx");
        typeLabel = new JLabel(I18nUtil.getMessage(MessageKeys.SETTINGS_PROXY_TYPE));
        form.add(typeLabel);
        form.add(typeCombo, "growx");
        hostLabel = new JLabel(I18nUtil.getMessage(MessageKeys.SETTINGS_PROXY_HOST));
        form.add(hostLabel);
        form.add(hostField, "growx");
        portLabel = new JLabel(I18nUtil.getMessage(MessageKeys.SETTINGS_PROXY_PORT));
        form.add(portLabel);
        form.add(portField, "growx");
        form.add(new JLabel());
        form.add(authCheck, "growx");
        usernameLabel = new JLabel(I18nUtil.getMessage(MessageKeys.SETTINGS_PROXY_USERNAME));
        form.add(usernameLabel);
        form.add(usernameField, "growx");
        passwordLabel = new JLabel(I18nUtil.getMessage(MessageKeys.SETTINGS_PROXY_PASSWORD));
        form.add(passwordLabel);
        form.add(passwordField, "growx");
        form.add(new JLabel());
        form.add(sslCheck, "growx");

        variableHint.setText(htmlWrap(I18nUtil.getMessage(MessageKeys.ENV_PROXY_VARIABLE_HINT)));
        variableHint.setFont(FontsUtil.getDefaultFontWithOffset(Font.PLAIN, -2));
        variableHint.setForeground(ModernColors.getTextSecondary());
        form.add(new JLabel());
        form.add(variableHint, "growx,wmin 0");

        validationLabel.setForeground(ModernColors.getError());
        validationLabel.setFont(FontsUtil.getDefaultFontWithOffset(Font.PLAIN, -1));
        form.add(new JLabel());
        form.add(validationLabel, "growx");
        // Pin the label column so hidden rows don't shift the fields horizontally.
        int labelWidth = maxPreferredWidth(modeLabel, typeLabel, hostLabel, portLabel, usernameLabel, passwordLabel);
        ((MigLayout) form.getLayout()).setColumnConstraints("[right," + labelWidth + "px!]14[grow,fill]");
        outer.add(form, BorderLayout.CENTER);

        modeCombo.addActionListener(event -> updateVisibility());
        authCheck.addActionListener(event -> updateVisibility());
        return outer;
    }

    private JPanel createFooter() {
        JPanel footer = new JPanel(new MigLayout(
                "insets 10 18 10 18,fillx,novisualpadding", "[grow][]8[]", "[]"));
        ToolWindowSurfaceStyle.applyDialogFooter(footer);
        JButton cancel = ModernButtonFactory.createCompactButton(
                CommonI18n.get(CommonMessageKeys.BUTTON_CANCEL), false, "icons/cancel.svg");
        JButton save = ModernButtonFactory.createCompactButton(
                CommonI18n.get(CommonMessageKeys.BUTTON_SAVE), true, "icons/save.svg");
        cancel.addActionListener(event -> dispose());
        save.addActionListener(event -> save());
        footer.add(new JLabel(), "growx");
        footer.add(cancel);
        footer.add(save);
        getRootPane().setDefaultButton(save);
        return footer;
    }

    private void populate(EnvironmentProxySettings settings) {
        EnvironmentProxySettings source = settings == null ? new EnvironmentProxySettings() : settings;
        modeCombo.setSelectedIndex(MODES.indexOf(EnvironmentProxySettings.normalizeMode(source.getMode())));
        typeCombo.setSelectedIndex(EnvironmentProxySettings.TYPE_SOCKS.equals(
                EnvironmentProxySettings.normalizeType(source.getType())) ? 1 : 0);
        hostField.setText(nullToEmpty(source.getHost()));
        portField.setText(nullToEmpty(source.getPort()));
        usernameField.setText(nullToEmpty(source.getUsername()));
        passwordField.setText(nullToEmpty(source.getPassword()));
        authCheck.setSelected(!nullToEmpty(source.getUsername()).isBlank());
        sslCheck.setSelected(source.isSslVerificationDisabled());
        updateVisibility();
    }

    private void updateVisibility() {
        String mode = selectedMode();
        boolean manual = EnvironmentProxySettings.MODE_MANUAL.equals(mode);
        boolean proxied = manual || EnvironmentProxySettings.MODE_SYSTEM.equals(mode);
        boolean auth = proxied && authCheck.isSelected();
        setVisible(manual, typeLabel, typeCombo, hostLabel, hostField, portLabel, portField);
        setVisible(proxied, authCheck, sslCheck, variableHint);
        setVisible(auth, usernameLabel, usernameField, passwordLabel, passwordField);
        validationLabel.setText(" ");
        if (isShowing()) {
            fitHeight();
        }
    }

    private void fitHeight() {
        setSize(fixedWidth, getPreferredSize().height);
    }

    private static int maxPreferredWidth(JComponent... components) {
        int max = 0;
        for (JComponent component : components) {
            max = Math.max(max, component.getPreferredSize().width);
        }
        return max;
    }

    private void save() {
        String mode = selectedMode();
        if (EnvironmentProxySettings.MODE_MANUAL.equals(mode)) {
            if (hostField.getText().trim().isEmpty()) {
                showValidation(MessageKeys.ENV_PROXY_VALIDATION_HOST, hostField);
                return;
            }
            String port = portField.getText().trim();
            if (!EnvironmentProxyResolver.containsUnresolvedPlaceholder(port)
                    && ProxyConfig.parsePort(port) == 0) {
                showValidation(MessageKeys.ENV_PROXY_VALIDATION_PORT, portField);
                return;
            }
        }
        // 切换模式时保留已填写的代理配置，便于在“跟随全局/直连/手动”之间来回切换
        EnvironmentProxySettings settings = new EnvironmentProxySettings();
        settings.setMode(mode);
        settings.setType(typeCombo.getSelectedIndex() == 1
                ? EnvironmentProxySettings.TYPE_SOCKS
                : EnvironmentProxySettings.TYPE_HTTP);
        settings.setHost(hostField.getText().trim());
        settings.setPort(portField.getText().trim());
        boolean auth = authCheck.isSelected();
        settings.setUsername(auth ? usernameField.getText().trim() : "");
        settings.setPassword(auth ? new String(passwordField.getPassword()) : "");
        settings.setSslVerificationDisabled(sslCheck.isSelected());
        result = EnvironmentProxySettings.MODE_INHERIT.equals(mode) && isBlank(settings) ? null : settings;
        saved = true;
        dispose();
    }

    private void showValidation(String key, JComponent focus) {
        validationLabel.setText(I18nUtil.getMessage(key));
        focus.requestFocusInWindow();
    }

    private String selectedMode() {
        int index = modeCombo.getSelectedIndex();
        return index < 0 ? EnvironmentProxySettings.MODE_INHERIT : MODES.get(index);
    }

    private static void setVisible(boolean visible, JComponent... components) {
        for (JComponent component : components) {
            component.setVisible(visible);
        }
    }

    private static boolean isBlank(EnvironmentProxySettings settings) {
        return settings.getHost().isEmpty()
                && settings.getPort().isEmpty()
                && settings.getUsername().isEmpty()
                && settings.getPassword().isEmpty()
                && !settings.isSslVerificationDisabled();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String htmlWrap(String text) {
        String escaped = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<html><div style='width:420px'>" + escaped + "</div></html>";
    }

    private static Window resolveOwner(Component component) {
        return component instanceof Window window ? window : SwingUtilities.getWindowAncestor(component);
    }
}
