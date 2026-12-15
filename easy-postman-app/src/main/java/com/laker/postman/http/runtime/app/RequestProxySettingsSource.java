package com.laker.postman.http.runtime.app;

import com.laker.postman.http.runtime.config.HttpRuntimeSettings;
import com.laker.postman.http.runtime.config.ProxyConfig;
import com.laker.postman.model.Environment;
import com.laker.postman.service.setting.SettingManager;
import com.laker.postman.service.variable.EnvironmentVariableService;
import lombok.extern.slf4j.Slf4j;

import java.util.function.Supplier;

/**
 * Resolves the proxy for API requests: the effective environment's override, falling back to the global proxy.
 * The environment comes from the same rule as environment variables, so proxy and {{variables}} never diverge.
 */
@Slf4j
public class RequestProxySettingsSource {
    private final Supplier<Environment> environmentSupplier;

    public RequestProxySettingsSource() {
        this(EnvironmentVariableService.getInstance()::activeEnvironment);
    }

    RequestProxySettingsSource(Supplier<Environment> environmentSupplier) {
        this.environmentSupplier = environmentSupplier;
    }

    public Environment effectiveEnvironment() {
        try {
            return environmentSupplier.get();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Proxy-only snapshot for one request send, including every redirect hop.
     */
    public ProxyConfig snapshot() {
        return snapshotFor(effectiveEnvironment());
    }

    public static ProxyConfig snapshotFor(Environment environment) {
        try {
            return buildSnapshot(environment);
        } catch (RuntimeException e) {
            log.warn("Failed to read request proxy settings: {}", e.getMessage());
            return ProxyConfig.UNAVAILABLE;
        }
    }

    private static ProxyConfig buildSnapshot(Environment environment) {
        EnvironmentProxyResolver.ResolvedProxy proxy = EnvironmentProxyResolver.resolve(environment);
        if (!proxy.overridesGlobal()) {
            return SettingManager.getProxyConfig();
        }
        if (!proxy.enabled()) {
            return SettingManager.getProxyConfig().toBuilder().enabled(false).build();
        }
        return ProxyConfig.builder()
                .enabled(true)
                .systemMode(HttpRuntimeSettings.PROXY_MODE_SYSTEM.equalsIgnoreCase(proxy.proxyMode()))
                .type(proxy.type())
                .host(proxy.host())
                .port(proxy.port())
                .username(proxy.username())
                .password(proxy.password())
                .sslVerificationDisabled(Boolean.TRUE.equals(proxy.sslVerificationDisabled()))
                .configurationError(proxy.error())
                .build();
    }
}
