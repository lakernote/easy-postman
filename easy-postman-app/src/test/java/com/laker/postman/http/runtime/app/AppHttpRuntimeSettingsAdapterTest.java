package com.laker.postman.http.runtime.app;

import com.laker.postman.model.Environment;
import com.laker.postman.model.EnvironmentProxySettings;
import com.laker.postman.service.setting.SettingManager;
import com.laker.postman.service.variable.RunScopedVariableContext;
import org.testng.annotations.Test;

import java.lang.reflect.Field;
import java.util.Properties;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class AppHttpRuntimeSettingsAdapterTest {

    @Test
    public void shouldExposeBlankProxyPortAsIncompleteManualProxy() throws Exception {
        Properties props = getSettingsProperties();
        Properties backup = new Properties();
        backup.putAll(props);

        try {
            props.clear();
            props.setProperty("proxy_port", "");

            assertEquals(new AppHttpRuntimeSettingsAdapter().getProxyPort(), 0);
        } finally {
            props.clear();
            props.putAll(backup);
        }
    }

    @Test
    public void shouldExposeInvalidProxyPortAsIncompleteManualProxy() throws Exception {
        Properties props = getSettingsProperties();
        Properties backup = new Properties();
        backup.putAll(props);

        try {
            props.clear();
            props.setProperty("proxy_port", "not-a-port");

            assertEquals(new AppHttpRuntimeSettingsAdapter().getProxyPort(), 0);
        } finally {
            props.clear();
            props.putAll(backup);
        }
    }

    @Test
    public void shouldUseRunScopedEnvironmentProxyInsteadOfGlobalSettings() {
        EnvironmentProxySettings proxy = new EnvironmentProxySettings();
        proxy.setEnabled(true);
        proxy.setMode(SettingManager.PROXY_MODE_MANUAL);
        proxy.setType(SettingManager.PROXY_TYPE_SOCKS);
        proxy.setHost("environment-proxy.example");
        proxy.setPort("1080");
        proxy.setUsername("environment-user");
        proxy.setPassword("environment-password");
        proxy.setSslVerificationDisabled(true);
        Environment environment = new Environment("External UAT");
        environment.setProxySettings(proxy);

        try (RunScopedVariableContext ignored = RunScopedVariableContext.open(environment, null)) {
            AppHttpRuntimeSettingsAdapter settings = new AppHttpRuntimeSettingsAdapter();
            assertTrue(settings.isProxyEnabled());
            assertEquals(settings.getProxyMode(), SettingManager.PROXY_MODE_MANUAL);
            assertEquals(settings.getProxyType(), SettingManager.PROXY_TYPE_SOCKS);
            assertEquals(settings.getProxyHost(), "environment-proxy.example");
            assertEquals(settings.getProxyPort(), 1080);
            assertEquals(settings.getProxyUsername(), "environment-user");
            assertEquals(settings.getProxyPassword(), "environment-password");
            assertTrue(settings.isProxySslVerificationDisabled());
        }
    }

    @Test
    public void shouldLetEnvironmentForceDirectConnection() throws Exception {
        Properties props = getSettingsProperties();
        Properties backup = new Properties();
        backup.putAll(props);
        try {
            props.setProperty("proxy_enabled", "true");
            props.setProperty("proxy_host", "global-proxy.example");
            props.setProperty("proxy_port", "3128");
            props.setProperty("proxy_username", "global-user");
            props.setProperty("proxy_password", "global-password");
            EnvironmentProxySettings proxy = new EnvironmentProxySettings();
            proxy.setEnabled(false);
            Environment environment = new Environment("Internal Dev");
            environment.setProxySettings(proxy);

            try (RunScopedVariableContext ignored = RunScopedVariableContext.open(environment, null)) {
                AppHttpRuntimeSettingsAdapter settings = new AppHttpRuntimeSettingsAdapter();
                assertFalse(settings.isProxyEnabled());
                assertEquals(settings.getProxyHost(), "");
                assertEquals(settings.getProxyPort(), 0);
                assertEquals(settings.getProxyUsername(), "");
                assertEquals(settings.getProxyPassword(), "");
            }
        } finally {
            props.clear();
            props.putAll(backup);
        }
    }

    @Test
    public void shouldInheritGlobalProxyWhenEnvironmentHasNoOverride() throws Exception {
        Properties props = getSettingsProperties();
        Properties backup = new Properties();
        backup.putAll(props);
        try {
            props.setProperty("proxy_enabled", "true");
            Environment environment = new Environment("Inherited");
            try (RunScopedVariableContext ignored = RunScopedVariableContext.open(environment, null)) {
                assertTrue(new AppHttpRuntimeSettingsAdapter().isProxyEnabled());
            }
            environment.setProxySettings(new EnvironmentProxySettings());
            try (RunScopedVariableContext ignored = RunScopedVariableContext.open(environment, null)) {
                assertTrue(new AppHttpRuntimeSettingsAdapter().isProxyEnabled());
            }
        } finally {
            props.clear();
            props.putAll(backup);
        }
    }

    private static Properties getSettingsProperties() throws Exception {
        Field propsField = SettingManager.class.getDeclaredField("props");
        propsField.setAccessible(true);
        return (Properties) propsField.get(null);
    }
}
