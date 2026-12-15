package com.laker.postman.http.runtime.config;

import lombok.Builder;
import lombok.extern.slf4j.Slf4j;

/**
 * Immutable proxy configuration captured once and passed explicitly into client construction,
 * so a client never mixes proxy values read at different moments.
 *
 * @param unavailable true when the source settings could not be read
 */
@Slf4j
@Builder(toBuilder = true)
public record ProxyConfig(
        boolean unavailable,
        boolean enabled,
        boolean systemMode,
        String type,
        String host,
        int port,
        String username,
        String password,
        boolean sslVerificationDisabled,
        String configurationError
) {
    public static final ProxyConfig UNAVAILABLE =
            new ProxyConfig(true, false, false, null, null, 0, null, null, false, null);

    public ProxyConfig {
        type = HttpRuntimeSettings.PROXY_TYPE_SOCKS.equalsIgnoreCase(type)
                ? HttpRuntimeSettings.PROXY_TYPE_SOCKS
                : HttpRuntimeSettings.PROXY_TYPE_HTTP;
        host = host == null ? "" : host;
        username = username == null ? "" : username;
        password = password == null ? "" : password;
        configurationError = configurationError == null || configurationError.isBlank() ? null : configurationError;
    }

    /**
     * Reads every proxy value of {@code settings} exactly once.
     */
    public static ProxyConfig capture(HttpRuntimeSettings settings) {
        if (settings == null) {
            return UNAVAILABLE;
        }
        try {
            return new ProxyConfig(
                    false,
                    settings.isProxyEnabled(),
                    settings.isSystemProxyMode(),
                    settings.getProxyType(),
                    settings.getProxyHost(),
                    settings.getProxyPort(),
                    settings.getProxyUsername(),
                    settings.getProxyPassword(),
                    settings.isProxySslVerificationDisabled(),
                    settings.getProxyConfigurationError()
            );
        } catch (RuntimeException e) {
            log.warn("Failed to read proxy settings: {}", e.getMessage());
            return UNAVAILABLE;
        }
    }

    /**
     * Captures the proxy of the currently installed runtime settings.
     */
    public static ProxyConfig current() {
        return HttpRuntimeSettingsProvider.get().readProxyConfig();
    }

    public static int parsePort(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        try {
            int port = Integer.parseInt(value.trim());
            return port > 0 && port <= 65535 ? port : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public boolean socks() {
        return HttpRuntimeSettings.PROXY_TYPE_SOCKS.equals(type);
    }

    public boolean hasUsername() {
        return !username.isBlank();
    }

    /**
     * Exposes these proxy values as runtime settings on top of {@code base}, for readers that only see settings.
     */
    public HttpRuntimeSettings overlay(HttpRuntimeSettings base) {
        return new ProxyOverrideRuntimeSettings(
                base,
                enabled,
                systemMode ? HttpRuntimeSettings.PROXY_MODE_SYSTEM : HttpRuntimeSettings.PROXY_MODE_MANUAL,
                type,
                host,
                port,
                username,
                password,
                sslVerificationDisabled,
                configurationError
        );
    }

    @Override
    public String toString() {
        if (unavailable) {
            return "ProxyConfig[unavailable]";
        }
        return "ProxyConfig[enabled=" + enabled + ", mode=" + (systemMode ? "SYSTEM" : "MANUAL")
                + ", type=" + type + ", host=" + host + ", port=" + port
                + ", user=" + (hasUsername() ? "***" : "") + ", error=" + (configurationError != null) + "]";
    }
}
