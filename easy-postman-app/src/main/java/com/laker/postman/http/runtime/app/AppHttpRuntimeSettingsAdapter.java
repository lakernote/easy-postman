package com.laker.postman.http.runtime.app;

import com.laker.postman.certificate.TrustedCertificateEntry;
import com.laker.postman.http.runtime.config.HttpRuntimeSettings;
import com.laker.postman.model.Environment;
import com.laker.postman.model.EnvironmentProxySettings;
import com.laker.postman.service.EnvironmentService;
import com.laker.postman.service.setting.SettingManager;
import com.laker.postman.service.variable.RunScopedVariableContext;

import java.util.List;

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
        EnvironmentProxySettings proxy = environmentProxy();
        return proxy != null && proxy.getEnabled() != null
                ? proxy.getEnabled()
                : SettingManager.isProxyEnabled();
    }

    @Override
    public String getProxyMode() {
        EnvironmentProxySettings proxy = environmentProxy();
        if (hasProxyOverride(proxy)) {
            return proxy.getMode() == null ? PROXY_MODE_MANUAL : proxy.getMode();
        }
        return SettingManager.getProxyMode();
    }

    @Override
    public String getProxyType() {
        EnvironmentProxySettings proxy = environmentProxy();
        if (hasProxyOverride(proxy)) {
            return proxy.getType() == null ? PROXY_TYPE_HTTP : proxy.getType();
        }
        return SettingManager.getProxyType();
    }

    @Override
    public String getProxyHost() {
        EnvironmentProxySettings proxy = environmentProxy();
        if (hasProxyOverride(proxy)) {
            return proxy.getHost() == null ? "" : proxy.getHost();
        }
        return SettingManager.getProxyHost();
    }

    @Override
    public int getProxyPort() {
        EnvironmentProxySettings proxy = environmentProxy();
        String value = hasProxyOverride(proxy)
                ? proxy.getPort()
                : SettingManager.getProxyPortText();
        return parseRuntimeProxyPort(value);
    }

    @Override
    public String getProxyUsername() {
        EnvironmentProxySettings proxy = environmentProxy();
        if (hasProxyOverride(proxy)) {
            return proxy.getUsername() == null ? "" : proxy.getUsername();
        }
        return SettingManager.getProxyUsername();
    }

    @Override
    public String getProxyPassword() {
        EnvironmentProxySettings proxy = environmentProxy();
        if (hasProxyOverride(proxy)) {
            return proxy.getPassword() == null ? "" : proxy.getPassword();
        }
        return SettingManager.getProxyPassword();
    }

    @Override
    public boolean isProxySslVerificationDisabled() {
        EnvironmentProxySettings proxy = environmentProxy();
        return hasProxyOverride(proxy)
                ? proxy.isSslVerificationDisabled()
                : SettingManager.isProxySslVerificationDisabled();
    }

    @Override
    public boolean isCustomTrustMaterialEnabled() {
        return SettingManager.isCustomTrustMaterialEnabled();
    }

    @Override
    public List<TrustedCertificateEntry> getCustomTrustMaterialEntries() {
        return SettingManager.getCustomTrustMaterialEntries();
    }

    private int parseRuntimeProxyPort(String value) {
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

    private EnvironmentProxySettings environmentProxy() {
        Environment environment = RunScopedVariableContext.currentEnvironment();
        if (environment == null) {
            environment = EnvironmentService.getActiveEnvironment();
        }
        return environment == null ? null : environment.getProxySettings();
    }

    private boolean hasProxyOverride(EnvironmentProxySettings proxy) {
        return proxy != null && proxy.getEnabled() != null;
    }
}
