package com.laker.postman.http.runtime.app;

import com.laker.postman.http.runtime.config.ProxyConfig;
import com.laker.postman.http.runtime.config.HttpRuntimeSettingsProvider;
import com.laker.postman.http.runtime.ssl.SSLConfigurationUtil;
import lombok.experimental.UtilityClass;

@UtilityClass
public class AppHttpRuntimeBootstrap {
    private static final RequestProxySettingsSource REQUEST_PROXY = new RequestProxySettingsSource();

    /**
     * Installs the global settings. HTTP features that do not opt in (toolboxes, workspace sync, plugins)
     * keep using the global proxy.
     */
    public static void configure() {
        HttpRuntimeSettingsProvider.set(new AppHttpRuntimeSettingsAdapter());
        SSLConfigurationUtil.setClientCertificateProvider(new AppClientCertificateProvider());
    }

    /**
     * Proxy configuration for an API request, attached to {@code PreparedRequest#proxyConfig} once preparation finishes.
     */
    public static ProxyConfig requestProxySnapshot() {
        return REQUEST_PROXY.snapshot();
    }
}
