package com.laker.postman.http.runtime.app;

import com.laker.postman.certificate.TrustedCertificateEntry;
import com.laker.postman.http.runtime.config.HttpRuntimeSettings;
import com.laker.postman.http.runtime.config.ProxyConfig;
import com.laker.postman.service.setting.SettingManager;

import java.util.List;

/**
 * Exposes global app settings to the HTTP runtime. Environment proxy overrides are not applied here;
 * the API request chain carries them on each {@code PreparedRequest} instead.
 */
public class AppHttpRuntimeSettingsAdapter implements HttpRuntimeSettings {

    @Override
    public int getMaxBodySize() {
        return SettingManager.getMaxBodySize();
    }

    @Override
    public int getMaxDownloadSize() {
        return SettingManager.getMaxDownloadSize();
    }

    @Override
    public int getRequestTimeout() {
        return SettingManager.getRequestTimeout();
    }

    @Override
    public boolean isFollowRedirects() {
        return SettingManager.isFollowRedirects();
    }

    @Override
    public boolean isRequestSslVerificationDisabled() {
        return SettingManager.isRequestSslVerificationDisabled();
    }

    @Override
    public boolean isProxyEnabled() {
        return SettingManager.isProxyEnabled();
    }

    @Override
    public String getProxyMode() {
        return SettingManager.getProxyMode();
    }

    @Override
    public String getProxyType() {
        return SettingManager.getProxyType();
    }

    @Override
    public String getProxyHost() {
        return SettingManager.getProxyHost();
    }

    @Override
    public int getProxyPort() {
        return ProxyConfig.parsePort(SettingManager.getProxyPortText());
    }

    @Override
    public String getProxyUsername() {
        return SettingManager.getProxyUsername();
    }

    @Override
    public String getProxyPassword() {
        return SettingManager.getProxyPassword();
    }

    @Override
    public boolean isProxySslVerificationDisabled() {
        return SettingManager.isProxySslVerificationDisabled();
    }

    @Override
    public ProxyConfig readProxyConfig() {
        return SettingManager.getProxyConfig();
    }

    @Override
    public boolean isCustomTrustMaterialEnabled() {
        return SettingManager.isCustomTrustMaterialEnabled();
    }

    @Override
    public List<TrustedCertificateEntry> getCustomTrustMaterialEntries() {
        return SettingManager.getCustomTrustMaterialEntries();
    }
}
