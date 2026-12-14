package com.laker.postman.model;

import cn.hutool.json.JSONUtil;
import org.testng.annotations.Test;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.assertEquals;

public class EnvironmentProxySettingsTest {

    @Test
    public void shouldRoundTripEnvironmentProxySettings() {
        EnvironmentProxySettings proxy = new EnvironmentProxySettings();
        proxy.setEnabled(true);
        proxy.setMode("MANUAL");
        proxy.setType("SOCKS");
        proxy.setHost("127.0.0.1");
        proxy.setPort("1080");
        proxy.setUsername("user");
        proxy.setPassword("secret");
        proxy.setSslVerificationDisabled(true);
        Environment environment = new Environment("UAT");
        environment.setProxySettings(proxy);

        Environment restored = JSONUtil.toBean(JSONUtil.toJsonStr(environment), Environment.class);

        assertTrue(restored.getProxySettings().getEnabled());
        assertEquals(restored.getProxySettings().getMode(), "MANUAL");
        assertEquals(restored.getProxySettings().getType(), "SOCKS");
        assertEquals(restored.getProxySettings().getHost(), "127.0.0.1");
        assertEquals(restored.getProxySettings().getPort(), "1080");
        assertEquals(restored.getProxySettings().getUsername(), "user");
        assertEquals(restored.getProxySettings().getPassword(), "secret");
        assertTrue(restored.getProxySettings().isSslVerificationDisabled());
    }

    @Test
    public void shouldKeepLegacyEnvironmentOnGlobalProxySettings() {
        Environment restored = JSONUtil.toBean("{\"id\":\"legacy\",\"name\":\"Legacy\"}", Environment.class);

        assertNull(restored.getProxySettings());
        assertFalse(restored.isActive());
    }
}
