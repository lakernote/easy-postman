package com.laker.postman.http.runtime.config;

import com.laker.postman.certificate.TrustedCertificateEntry;
import lombok.Builder;

import java.util.List;

/**
 * Runtime settings that replace only the proxy section of a base configuration.
 */
@Builder
public record ProxyOverrideRuntimeSettings(
        HttpRuntimeSettings base,
        boolean proxyEnabled,
        String proxyMode,
        String proxyType,
        String proxyHost,
        int proxyPort,
        String proxyUsername,
        String proxyPassword,
        boolean proxySslVerificationDisabled,
        String proxyConfigurationError
) implements HttpRuntimeSettings {

    /**
     * Copies every proxy value of {@code source} on top of {@code base}.
     */
    public static ProxyOverrideRuntimeSettings copyProxy(HttpRuntimeSettings source, HttpRuntimeSettings base) {
        return new ProxyOverrideRuntimeSettings(
                base,
                source.isProxyEnabled(),
                source.getProxyMode(),
                source.getProxyType(),
                source.getProxyHost(),
                source.getProxyPort(),
                source.getProxyUsername(),
                source.getProxyPassword(),
                source.isProxySslVerificationDisabled(),
                source.getProxyConfigurationError()
        );
    }

    private HttpRuntimeSettings delegate() {
        return base == null ? new HttpRuntimeSettings() {
        } : base;
    }

    @Override
    public int getMaxBodySize() {
        return delegate().getMaxBodySize();
    }

    @Override
    public int getMaxDownloadSize() {
        return delegate().getMaxDownloadSize();
    }

    @Override
    public int getRequestTimeout() {
        return delegate().getRequestTimeout();
    }

    @Override
    public boolean isFollowRedirects() {
        return delegate().isFollowRedirects();
    }

    @Override
    public boolean isRequestSslVerificationDisabled() {
        return delegate().isRequestSslVerificationDisabled();
    }

    @Override
    public boolean isCustomTrustMaterialEnabled() {
        return delegate().isCustomTrustMaterialEnabled();
    }

    @Override
    public List<TrustedCertificateEntry> getCustomTrustMaterialEntries() {
        return delegate().getCustomTrustMaterialEntries();
    }

    @Override
    public boolean isProxyEnabled() {
        return proxyEnabled;
    }

    @Override
    public String getProxyMode() {
        return proxyMode == null ? PROXY_MODE_MANUAL : proxyMode;
    }

    @Override
    public String getProxyType() {
        return proxyType == null ? PROXY_TYPE_HTTP : proxyType;
    }

    @Override
    public String getProxyHost() {
        return proxyHost == null ? "" : proxyHost;
    }

    @Override
    public int getProxyPort() {
        return proxyPort;
    }

    @Override
    public String getProxyUsername() {
        return proxyUsername == null ? "" : proxyUsername;
    }

    @Override
    public String getProxyPassword() {
        return proxyPassword == null ? "" : proxyPassword;
    }

    @Override
    public boolean isProxySslVerificationDisabled() {
        return proxySslVerificationDisabled;
    }

    @Override
    public String getProxyConfigurationError() {
        return proxyConfigurationError;
    }

    @Override
    public String toString() {
        return "ProxyOverrideRuntimeSettings[mode=" + getProxyMode() + ", type=" + getProxyType()
                + ", host=" + getProxyHost() + ", port=" + proxyPort + ", enabled=" + proxyEnabled + "]";
    }
}
