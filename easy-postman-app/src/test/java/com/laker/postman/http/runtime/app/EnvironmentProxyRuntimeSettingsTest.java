package com.laker.postman.http.runtime.app;

import cn.hutool.json.JSONUtil;
import com.laker.postman.http.request.PreparedRequestFinalizer;
import com.laker.postman.http.runtime.config.HttpRuntimeSettings;
import com.laker.postman.http.runtime.model.PreparedRequest;
import com.laker.postman.http.runtime.config.ProxyConfig;
import com.laker.postman.http.runtime.okhttp.OkHttpClientManager;
import com.laker.postman.model.Environment;
import com.laker.postman.model.EnvironmentProxySettings;
import com.laker.postman.service.setting.SettingManager;
import com.laker.postman.request.model.HttpRequestProxyPolicy;
import com.laker.postman.service.variable.EnvironmentVariableService;
import com.laker.postman.service.variable.RunScopedVariableContext;
import okhttp3.OkHttpClient;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.lang.reflect.Field;
import java.net.Proxy;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

public class EnvironmentProxyRuntimeSettingsTest {
    private final Properties backup = new Properties();
    private Properties props;

    @BeforeMethod
    public void setUpGlobalProxy() throws Exception {
        Field propsField = SettingManager.class.getDeclaredField("props");
        propsField.setAccessible(true);
        props = (Properties) propsField.get(null);
        backup.clear();
        backup.putAll(props);
        props.clear();
        props.setProperty("proxy_enabled", "true");
        props.setProperty("proxy_mode", "MANUAL");
        props.setProperty("proxy_type", "HTTP");
        props.setProperty("proxy_host", "global.proxy");
        props.setProperty("proxy_port", "8080");
    }

    @AfterMethod(alwaysRun = true)
    public void restoreSettings() {
        props.clear();
        props.putAll(backup);
    }

    @Test
    public void shouldUseGlobalProxyWhenEnvironmentInherits() {
        HttpRuntimeSettings adapter = settingsFor(environment(null));

        assertTrue(adapter.isProxyEnabled());
        assertEquals(adapter.getProxyHost(), "global.proxy");
        assertEquals(adapter.getProxyPort(), 8080);
    }

    @Test
    public void shouldDisableProxyForDirectEnvironment() {
        HttpRuntimeSettings adapter = settingsFor(environment(proxy(EnvironmentProxySettings.MODE_DISABLED)));

        assertFalse(adapter.isProxyEnabled());
        // Requests that force "use proxy" still fall back to the global proxy server.
        assertEquals(adapter.getProxyHost(), "global.proxy");
        assertEquals(adapter.getProxyPort(), 8080);
    }

    @Test
    public void shouldUseManualEnvironmentProxyWithResolvedVariables() {
        props.setProperty("proxy_enabled", "false");
        EnvironmentProxySettings proxy = proxy(EnvironmentProxySettings.MODE_MANUAL);
        proxy.setType(EnvironmentProxySettings.TYPE_SOCKS);
        proxy.setHost("{{proxyHost}}");
        proxy.setPort("{{ proxyPort }}");
        proxy.setUsername("u");
        proxy.setPassword("{{proxyPassword}}");
        Environment environment = environment(proxy);
        environment.addVariable("proxyHost", "uat.proxy");
        environment.addVariable("proxyPort", "1080");
        environment.addVariable("proxyPassword", "p@ss");

        HttpRuntimeSettings adapter = settingsFor(environment);

        assertTrue(adapter.isProxyEnabled());
        assertEquals(adapter.getProxyMode(), HttpRuntimeSettings.PROXY_MODE_MANUAL);
        assertEquals(adapter.getProxyType(), HttpRuntimeSettings.PROXY_TYPE_SOCKS);
        assertEquals(adapter.getProxyHost(), "uat.proxy");
        assertEquals(adapter.getProxyPort(), 1080);
        assertEquals(adapter.getProxyUsername(), "u");
        assertEquals(adapter.getProxyPassword(), "p@ss");
    }

    @Test
    public void shouldTreatUnresolvedManualProxyAsIncomplete() {
        EnvironmentProxySettings proxy = proxy(EnvironmentProxySettings.MODE_MANUAL);
        proxy.setHost("{{missingHost}}");
        proxy.setPort("{{missingPort}}");

        HttpRuntimeSettings adapter = settingsFor(environment(proxy));

        assertEquals(adapter.getProxyHost(), "");
        assertEquals(adapter.getProxyPort(), 0);
        assertTrue(adapter.getProxyConfigurationError().contains("{{missingHost}}"));
        assertTrue(adapter.getProxyConfigurationError().contains("{{missingPort}}"));
    }

    @Test
    public void shouldReportInvalidManualProxyPort() {
        EnvironmentProxySettings proxy = proxy(EnvironmentProxySettings.MODE_MANUAL);
        proxy.setHost("uat.proxy");
        proxy.setPort("{{proxyPort}}");
        Environment environment = environment(proxy);
        environment.addVariable("proxyPort", "99999");

        assertNotNull(settingsFor(environment).getProxyConfigurationError());
        environment.set("proxyPort", "3128");
        assertNull(settingsFor(environment).getProxyConfigurationError());
    }

    @Test
    public void shouldFailProxiedRequestInsteadOfConnectingDirectly() {
        EnvironmentProxySettings proxy = proxy(EnvironmentProxySettings.MODE_MANUAL);
        proxy.setHost("{{missingHost}}");
        proxy.setPort("3128");
        ProxyConfig config = RequestProxySettingsSource.snapshotFor(environment(proxy));

        IllegalStateException error = expectThrows(IllegalStateException.class,
                () -> OkHttpClientManager.getClient(
                        "http://invalid-env-proxy.test", true, HttpRequestProxyPolicy.DEFAULT, config));
        assertTrue(error.getMessage().contains("{{missingHost}}"));

        OkHttpClient direct = OkHttpClientManager.getClient(
                "http://invalid-env-proxy.test", true, HttpRequestProxyPolicy.NO_PROXY, config);
        assertEquals(direct.proxy(), Proxy.NO_PROXY);
    }

    @Test
    public void snapshotShouldKeepProxyValuesWhenActiveEnvironmentChanges() {
        EnvironmentProxySettings uatProxy = proxy(EnvironmentProxySettings.MODE_MANUAL);
        uatProxy.setHost("uat.proxy");
        uatProxy.setPort("3128");
        uatProxy.setUsername("uat-user");
        AtomicReference<Environment> active = new AtomicReference<>(environment(uatProxy));
        RequestProxySettingsSource source = new RequestProxySettingsSource(active::get);

        ProxyConfig snapshot = source.snapshot();
        active.set(environment(proxy(EnvironmentProxySettings.MODE_DISABLED)));

        assertFalse(source.snapshot().enabled());
        assertTrue(snapshot.enabled());
        assertEquals(snapshot.host(), "uat.proxy");
        assertEquals(snapshot.port(), 3128);
        assertEquals(snapshot.username(), "uat-user");
        assertNull(snapshot.configurationError());
    }

    @Test
    public void shouldUseSystemModeForSystemEnvironmentProxy() {
        props.setProperty("proxy_enabled", "false");

        HttpRuntimeSettings adapter = settingsFor(environment(proxy(EnvironmentProxySettings.MODE_SYSTEM)));

        assertTrue(adapter.isProxyEnabled());
        assertTrue(adapter.isSystemProxyMode());
    }

    @Test
    public void shouldUseSameEnvironmentAsEnvironmentVariables() {
        RequestProxySettingsSource source = new RequestProxySettingsSource();
        Environment scoped = environment(proxy(EnvironmentProxySettings.MODE_DISABLED));

        try (RunScopedVariableContext ignored = RunScopedVariableContext.open(scoped, null)) {
            assertSame(source.effectiveEnvironment(), EnvironmentVariableService.getInstance().activeEnvironment());
            assertSame(source.effectiveEnvironment(), scoped);
            assertFalse(source.snapshot().enabled());
        }
    }

    @Test
    public void shouldResolveProxyVariablesFromGlobalsWhenEnvironmentLacksThem() {
        EnvironmentProxySettings proxy = proxy(EnvironmentProxySettings.MODE_MANUAL);
        proxy.setHost("{{proxyHost}}");
        proxy.setPort("{{proxyPort}}");
        Environment scoped = environment(proxy);
        scoped.addVariable("proxyPort", "3128");
        Environment globals = new Environment("Globals");
        globals.addVariable("proxyHost", "global-var.proxy");
        globals.addVariable("proxyPort", "9999");

        try (RunScopedVariableContext ignored = RunScopedVariableContext.open(scoped, globals)) {
            HttpRuntimeSettings settings = settingsFor(scoped);
            assertEquals(settings.getProxyHost(), "global-var.proxy");
            // Environment variables take precedence over globals.
            assertEquals(settings.getProxyPort(), 3128);
            assertNull(settings.getProxyConfigurationError());
        }
    }

    @Test
    public void globalRuntimeSettingsShouldIgnoreEnvironmentOverride() {
        // Toolbox clients (Elasticsearch, InfluxDB, WebDAV) use the global runtime settings only.
        Environment scoped = environment(proxy(EnvironmentProxySettings.MODE_DISABLED));
        AppHttpRuntimeSettingsAdapter global = new AppHttpRuntimeSettingsAdapter();

        try (RunScopedVariableContext ignored = RunScopedVariableContext.open(scoped, null)) {
            assertTrue(global.isProxyEnabled());
            assertEquals(ProxyConfig.capture(global).host(), "global.proxy");
        }
    }

    @Test
    public void finalizedRequestShouldCarryEffectiveEnvironmentProxySnapshot() {
        EnvironmentProxySettings proxy = proxy(EnvironmentProxySettings.MODE_MANUAL);
        proxy.setHost("{{proxyHost}}");
        proxy.setPort("3128");
        Environment scoped = environment(proxy);
        scoped.addVariable("proxyHost", "run.proxy");
        PreparedRequest request = new PreparedRequest();
        request.url = "http://finalize.test/api";
        request.method = "GET";

        try (RunScopedVariableContext ignored = RunScopedVariableContext.open(scoped, null)) {
            PreparedRequestFinalizer.finalizeForSend(request);
        }

        ProxyConfig config = PreparedRequest.proxyConfigOf(request);
        assertNotNull(config);
        assertTrue(config.enabled());
        assertEquals(config.host(), "run.proxy");
        assertSame(PreparedRequest.proxyConfigOf(request.shallowCopy()), config);
    }

    @Test
    public void environmentJsonShouldOmitInheritedProxyAndRoundTripOverride() {
        Environment inherited = environment(null);
        assertFalse(JSONUtil.toJsonPrettyStr(List.of(inherited)).contains("proxy"));

        EnvironmentProxySettings proxy = proxy(EnvironmentProxySettings.MODE_MANUAL);
        proxy.setHost("uat.proxy");
        proxy.setPort("3128");
        Environment environment = environment(proxy);
        String json = JSONUtil.toJsonPrettyStr(List.of(environment));
        Environment loaded = JSONUtil.toList(JSONUtil.parseArray(json), Environment.class).get(0);

        assertEquals(loaded.getProxy().getMode(), EnvironmentProxySettings.MODE_MANUAL);
        assertEquals(loaded.getProxy().getHost(), "uat.proxy");
        assertEquals(loaded.getProxy().getPort(), "3128");
        assertNull(JSONUtil.toList(JSONUtil.parseArray(JSONUtil.toJsonPrettyStr(List.of(inherited))), Environment.class)
                .get(0).getProxy());
    }

    private static HttpRuntimeSettings settingsFor(Environment active) {
        return RequestProxySettingsSource.snapshotFor(active).overlay(null);
    }

    private static Environment environment(EnvironmentProxySettings proxy) {
        Environment environment = new Environment("UAT");
        environment.setId("env-uat");
        environment.setProxy(proxy);
        return environment;
    }

    private static EnvironmentProxySettings proxy(String mode) {
        EnvironmentProxySettings proxy = new EnvironmentProxySettings();
        proxy.setMode(mode);
        return proxy;
    }
}
