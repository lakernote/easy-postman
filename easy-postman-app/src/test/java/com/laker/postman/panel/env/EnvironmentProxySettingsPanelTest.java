package com.laker.postman.panel.env;

import com.laker.postman.model.EnvironmentProxySettings;
import org.testng.annotations.Test;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

public class EnvironmentProxySettingsPanelTest {

    @Test
    public void shouldPersistOnlyDirectPolicyForDirectOverride() {
        EnvironmentProxySettings settings = EnvironmentProxySettingsPanel.buildDirectOverride();

        assertFalse(settings.getEnabled());
        assertNull(settings.getMode());
        assertNull(settings.getType());
        assertNull(settings.getHost());
        assertNull(settings.getPort());
        assertNull(settings.getUsername());
        assertNull(settings.getPassword());
    }

    @Test
    public void shouldRejectIncompleteOrInvalidManualProxyValues() {
        assertFalse(EnvironmentProxySettingsPanel.isValidHost(null));
        assertFalse(EnvironmentProxySettingsPanel.isValidHost("  "));
        assertTrue(EnvironmentProxySettingsPanel.isValidHost("proxy.example.com"));

        assertFalse(EnvironmentProxySettingsPanel.isValidPort(""));
        assertFalse(EnvironmentProxySettingsPanel.isValidPort("not-a-number"));
        assertFalse(EnvironmentProxySettingsPanel.isValidPort("0"));
        assertFalse(EnvironmentProxySettingsPanel.isValidPort("65536"));
        assertTrue(EnvironmentProxySettingsPanel.isValidPort("8080"));
    }

    @Test
    public void shouldRejectBlankProxyCredentials() {
        assertFalse(EnvironmentProxySettingsPanel.isValidCredential(null));
        assertFalse(EnvironmentProxySettingsPanel.isValidCredential(""));
        assertFalse(EnvironmentProxySettingsPanel.isValidCredential("  "));
        assertTrue(EnvironmentProxySettingsPanel.isValidCredential("credential"));
    }
}
