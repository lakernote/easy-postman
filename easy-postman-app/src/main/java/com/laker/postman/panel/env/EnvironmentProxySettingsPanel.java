package com.laker.postman.panel.env;

import com.formdev.flatlaf.FlatClientProperties;
import com.laker.postman.common.component.EasyPasswordField;
import com.laker.postman.common.component.ToolWindowSurfaceStyle;
import com.laker.postman.common.constants.ModernColors;
import com.laker.postman.model.Environment;
import com.laker.postman.model.EnvironmentProxySettings;
import com.laker.postman.service.setting.SettingManager;
import com.laker.postman.util.I18nUtil;
import com.laker.postman.util.MessageKeys;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.util.function.Consumer;

final class EnvironmentProxySettingsPanel extends JPanel {
    private static final int INHERIT_INDEX = 0;
    private static final int DIRECT_INDEX = 1;
    private static final int OVERRIDE_INDEX = 2;

    private final Consumer<Environment> environmentChangedConsumer;
    private final JComboBox<String> behaviorCombo;
    private final JComboBox<String> modeCombo;
    private final JComboBox<String> typeCombo;
    private final JTextField hostField;
    private final JTextField portField;
    private final JCheckBox authCheckBox;
    private final JTextField usernameField;
    private final EasyPasswordField passwordField;
    private final JCheckBox sslVerificationDisabledCheckBox;
    private final JLabel validationLabel;

    private Environment environment;
    private boolean loading;

    EnvironmentProxySettingsPanel(Consumer<Environment> environmentChangedConsumer) {
        this.environmentChangedConsumer = environmentChangedConsumer;
        setLayout(new BorderLayout());
        ToolWindowSurfaceStyle.applyCard(this);

        behaviorCombo = new JComboBox<>(new String[]{
                I18nUtil.getMessage(MessageKeys.ENV_PROXY_POLICY_INHERIT),
                I18nUtil.getMessage(MessageKeys.ENV_PROXY_POLICY_DIRECT),
                I18nUtil.getMessage(MessageKeys.ENV_PROXY_POLICY_OVERRIDE)
        });
        modeCombo = new JComboBox<>(new String[]{
                I18nUtil.getMessage(MessageKeys.SETTINGS_PROXY_MODE_MANUAL),
                I18nUtil.getMessage(MessageKeys.SETTINGS_PROXY_MODE_SYSTEM)
        });
        typeCombo = new JComboBox<>(new String[]{
                I18nUtil.getMessage(MessageKeys.SETTINGS_PROXY_TYPE_HTTP),
                I18nUtil.getMessage(MessageKeys.SETTINGS_PROXY_TYPE_SOCKS)
        });
        hostField = new JTextField();
        portField = new JTextField();
        authCheckBox = new JCheckBox(I18nUtil.getMessage(MessageKeys.SETTINGS_PROXY_AUTH_CHECKBOX));
        usernameField = new JTextField();
        passwordField = new EasyPasswordField();
        sslVerificationDisabledCheckBox = new JCheckBox(
                I18nUtil.getMessage(MessageKeys.SETTINGS_PROXY_SSL_VERIFICATION_CHECKBOX)
        );
        validationLabel = createHint(MessageKeys.ENV_PROXY_VALIDATION_NOT_SAVED);
        validationLabel.setForeground(ModernColors.getError());
        validationLabel.setVisible(false);

        JPanel form = new JPanel(new MigLayout(
                "insets 10 12 12 12, fillx, novisualpadding, gapy 8",
                "[right,shrink]8[grow,fill]",
                ""
        ));
        ToolWindowSurfaceStyle.applyCard(form);
        form.add(createHint(MessageKeys.ENV_PROXY_POLICY_HINT), "span 2, growx, wrap");
        addRow(form, MessageKeys.ENV_PROXY_POLICY, behaviorCombo);
        form.add(createSeparator(), "span 2, growx, gaptop 2, gapbottom 2, wrap");
        form.add(createHint(MessageKeys.ENV_PROXY_CONFIGURATION_HINT), "span 2, growx, wrap");
        addRow(form, MessageKeys.SETTINGS_PROXY_MODE, modeCombo);
        addRow(form, MessageKeys.SETTINGS_PROXY_TYPE, typeCombo);
        addRow(form, MessageKeys.SETTINGS_PROXY_HOST, hostField);
        addRow(form, MessageKeys.SETTINGS_PROXY_PORT, portField);
        form.add(authCheckBox, "span 2, growx, wrap");
        addRow(form, MessageKeys.SETTINGS_PROXY_USERNAME, usernameField);
        addRow(form, MessageKeys.SETTINGS_PROXY_PASSWORD, passwordField);
        form.add(sslVerificationDisabledCheckBox, "span 2, growx, wrap");
        form.add(validationLabel, "span 2, growx, wrap");

        JScrollPane scrollPane = new JScrollPane(form);
        scrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        ToolWindowSurfaceStyle.applyScrollPaneCard(scrollPane);
        add(scrollPane, BorderLayout.CENTER);
        registerListeners();
    }

    void setEnvironment(Environment environment) {
        this.environment = environment;
        loading = true;
        try {
            EnvironmentProxySettings settings = effectiveSettings(environment);
            Boolean enabled = environment == null || environment.getProxySettings() == null
                    ? null
                    : environment.getProxySettings().getEnabled();
            behaviorCombo.setSelectedIndex(enabled == null ? INHERIT_INDEX : enabled ? OVERRIDE_INDEX : DIRECT_INDEX);
            modeCombo.setSelectedIndex(SettingManager.PROXY_MODE_SYSTEM.equalsIgnoreCase(settings.getMode()) ? 1 : 0);
            typeCombo.setSelectedIndex(SettingManager.PROXY_TYPE_SOCKS.equalsIgnoreCase(settings.getType()) ? 1 : 0);
            hostField.setText(settings.getHost());
            portField.setText(settings.getPort());
            authCheckBox.setSelected(settings.getUsername() != null && !settings.getUsername().isBlank());
            usernameField.setText(settings.getUsername());
            passwordField.setText(settings.getPassword());
            sslVerificationDisabledCheckBox.setSelected(settings.isSslVerificationDisabled());
            updateInputState();
            clearValidationState();
        } finally {
            loading = false;
        }
    }

    private void registerListeners() {
        behaviorCombo.addItemListener(e -> onStateChanged());
        modeCombo.addItemListener(e -> onStateChanged());
        typeCombo.addItemListener(e -> saveIfReady());
        authCheckBox.addItemListener(e -> onStateChanged());
        sslVerificationDisabledCheckBox.addItemListener(e -> saveIfReady());
        DocumentListener documentListener = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                saveIfReady();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                saveIfReady();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                saveIfReady();
            }
        };
        hostField.getDocument().addDocumentListener(documentListener);
        portField.getDocument().addDocumentListener(documentListener);
        usernameField.getDocument().addDocumentListener(documentListener);
        passwordField.getDocument().addDocumentListener(documentListener);
    }

    private void onStateChanged() {
        if (loading) {
            return;
        }
        updateInputState();
        saveIfReady();
    }

    private void updateInputState() {
        boolean overridden = behaviorCombo.getSelectedIndex() == OVERRIDE_INDEX;
        boolean manual = modeCombo.getSelectedIndex() == 0;
        boolean authEnabled = authCheckBox.isSelected();
        modeCombo.setEnabled(overridden);
        typeCombo.setEnabled(overridden && manual);
        hostField.setEnabled(overridden && manual);
        portField.setEnabled(overridden && manual);
        authCheckBox.setEnabled(overridden);
        usernameField.setEnabled(overridden && authEnabled);
        passwordField.setEnabled(overridden && authEnabled);
        sslVerificationDisabledCheckBox.setEnabled(overridden);
    }

    private void saveIfReady() {
        if (loading || environment == null) {
            return;
        }
        if (behaviorCombo.getSelectedIndex() == INHERIT_INDEX) {
            environment.setProxySettings(null);
            clearValidationState();
        } else if (behaviorCombo.getSelectedIndex() == DIRECT_INDEX) {
            environment.setProxySettings(buildDirectOverride());
            clearValidationState();
        } else {
            if (!validateOverride()) {
                return;
            }
            EnvironmentProxySettings settings = new EnvironmentProxySettings();
            settings.setEnabled(true);
            settings.setMode(modeCombo.getSelectedIndex() == 1
                    ? SettingManager.PROXY_MODE_SYSTEM
                    : SettingManager.PROXY_MODE_MANUAL);
            settings.setType(typeCombo.getSelectedIndex() == 1
                    ? SettingManager.PROXY_TYPE_SOCKS
                    : SettingManager.PROXY_TYPE_HTTP);
            settings.setHost(hostField.getText().trim());
            settings.setPort(portField.getText().trim());
            settings.setUsername(authCheckBox.isSelected() ? usernameField.getText().trim() : "");
            settings.setPassword(authCheckBox.isSelected() ? new String(passwordField.getPassword()) : "");
            settings.setSslVerificationDisabled(sslVerificationDisabledCheckBox.isSelected());
            environment.setProxySettings(settings);
            clearValidationState();
        }
        if (environmentChangedConsumer != null) {
            environmentChangedConsumer.accept(environment);
        }
    }

    private static EnvironmentProxySettings effectiveSettings(Environment environment) {
        if (environment != null && environment.getProxySettings() != null) {
            return new EnvironmentProxySettings(environment.getProxySettings());
        }
        EnvironmentProxySettings settings = new EnvironmentProxySettings();
        settings.setMode(SettingManager.getProxyMode());
        settings.setType(SettingManager.getProxyType());
        settings.setSslVerificationDisabled(SettingManager.isProxySslVerificationDisabled());
        return settings;
    }

    private boolean validateOverride() {
        boolean manual = modeCombo.getSelectedIndex() == 0;
        boolean authEnabled = authCheckBox.isSelected();
        boolean hostValid = !manual || isValidHost(hostField.getText());
        boolean portValid = !manual || isValidPort(portField.getText());
        boolean usernameValid = !authEnabled || isValidCredential(usernameField.getText());
        boolean passwordValid = !authEnabled || isValidCredential(new String(passwordField.getPassword()));
        setValidation(hostField, hostValid, MessageKeys.ENV_PROXY_VALIDATION_HOST_REQUIRED);
        setValidation(portField, portValid, MessageKeys.SETTINGS_VALIDATION_PORT_ERROR);
        setValidation(usernameField, usernameValid, MessageKeys.SETTINGS_PROXY_AUTH_REQUIRED);
        setValidation(passwordField, passwordValid, MessageKeys.SETTINGS_PROXY_AUTH_REQUIRED);
        boolean valid = hostValid && portValid && usernameValid && passwordValid;
        validationLabel.setVisible(!valid);
        return valid;
    }

    private void clearValidationState() {
        hostField.putClientProperty(FlatClientProperties.OUTLINE, null);
        portField.putClientProperty(FlatClientProperties.OUTLINE, null);
        usernameField.putClientProperty(FlatClientProperties.OUTLINE, null);
        passwordField.putClientProperty(FlatClientProperties.OUTLINE, null);
        hostField.setToolTipText(null);
        portField.setToolTipText(null);
        usernameField.setToolTipText(null);
        passwordField.setToolTipText(null);
        validationLabel.setVisible(false);
    }

    private static void setValidation(JTextField field, boolean valid, String messageKey) {
        field.putClientProperty(
                FlatClientProperties.OUTLINE,
                valid ? null : FlatClientProperties.OUTLINE_ERROR
        );
        field.setToolTipText(valid ? null : I18nUtil.getMessage(messageKey));
    }

    static boolean isValidHost(String host) {
        return host != null && !host.trim().isEmpty();
    }

    static boolean isValidPort(String port) {
        if (port == null || port.trim().isEmpty()) {
            return false;
        }
        try {
            int value = Integer.parseInt(port.trim());
            return value > 0 && value <= 65535;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    static boolean isValidCredential(String value) {
        return value != null && !value.trim().isEmpty();
    }

    static EnvironmentProxySettings buildDirectOverride() {
        EnvironmentProxySettings settings = new EnvironmentProxySettings();
        settings.setEnabled(false);
        settings.setMode(null);
        settings.setType(null);
        settings.setHost(null);
        settings.setPort(null);
        settings.setUsername(null);
        settings.setPassword(null);
        return settings;
    }

    private static void addRow(JPanel form, String labelKey, JComponent component) {
        form.add(new JLabel(I18nUtil.getMessage(labelKey)), "aligny center");
        form.add(component, "growx, wrap");
    }

    private static JLabel createHint(String key) {
        JLabel label = new JLabel(I18nUtil.getMessage(key));
        label.setForeground(ModernColors.getTextSecondary());
        return label;
    }

    private static JSeparator createSeparator() {
        JSeparator separator = new JSeparator();
        separator.setForeground(ModernColors.getTabSeparatorColor());
        return separator;
    }
}
