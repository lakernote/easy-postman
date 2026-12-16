package com.laker.postman.http.runtime.okhttp;

import com.laker.postman.certificate.TrustedCertificateEntry;
import com.laker.postman.http.runtime.config.HttpRuntimeSettings;
import com.laker.postman.http.runtime.config.HttpRuntimeSettingsProvider;
import com.laker.postman.http.runtime.config.ProxyConfig;
import com.laker.postman.http.runtime.error.ProxyConfigurationException;
import com.laker.postman.http.runtime.observation.SafeSocketAddressFormatter;
import com.laker.postman.http.runtime.ssl.SSLConfigurationUtil;
import com.laker.postman.request.model.HttpRequestProxyPolicy;
import com.laker.postman.util.I18nUtil;
import com.laker.postman.util.MessageKeys;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import okhttp3.Authenticator;

import java.io.File;
import java.io.IOException;
import java.net.*;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import static com.laker.postman.request.util.HttpUrlUtil.extractBaseUri;

/**
 * OkHttpClient 管理器，按传输配置共享连接池和 OkHttpClient。
 * OkHttp 的连接池会按 Address 隔离不同目标，Client 无需再按 host 重复创建；
 * mTLS、代理和 SSL 模式仍通过缓存 key 隔离。
 */
@Slf4j
public class OkHttpClientManager {
    // 相同传输配置共享 Client，避免访问大量域名后无限累积 Dispatcher/ConnectionPool。
    private static final Map<ClientProfileKey, OkHttpClient> clientMap = new ConcurrentHashMap<>();
    // 连接池参数
    private static final int MAX_IDLE_CONNECTIONS = 6;
    private static final long KEEP_ALIVE_DURATION = 90L;

    // Dispatcher 并发参数（OkHttp默认：maxRequests=64, maxRequestsPerHost=5）
    private static final int DEFAULT_MAX_REQUESTS = 64;
    private static final int DEFAULT_MAX_REQUESTS_PER_HOST = 5;

    private static final String PROXY_AUTHORIZATION_HEADER = "Proxy-Authorization";
    // OkHttp sends a synthetic challenge with this scheme before opening an HTTPS tunnel.
    private static final String PREEMPTIVE_CHALLENGE_SCHEME = "OkHttp-Preemptive";

    // 全局 CookieManager，支持标准 CookiePolicy
    private static final CookieManager GLOBAL_COOKIE_MANAGER = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    private static final JavaNetCookieJar GLOBAL_COOKIE_JAR = new JavaNetCookieJar(GLOBAL_COOKIE_MANAGER);

    public record ProxyInspection(boolean resolved, Proxy proxy) {
        public boolean active() {
            return resolved && !isDirectProxy(proxy);
        }

        public String description() {
            return OkHttpClientManager.describeProxyForDisplay(proxy);
        }
    }

    /**
     * 清理所有客户端缓存，用于代理设置更改后强制重新创建客户端
     */
    public static void clearClientCache() {
        for (OkHttpClient client : clientMap.values()) {
            shutdownClient(client);
        }
        clientMap.clear();
        SocksProxyAuthenticatorSupport.clearAllowedEndpoints();
    }

    public static boolean bypassesJvmSocketProxySelector(OkHttpClient client) {
        return client != null && client.socketFactory() == JvmProxyBypassingSocketFactory.INSTANCE;
    }

    private static void shutdownClient(OkHttpClient client) {
        client.dispatcher().cancelAll();
        client.dispatcher().executorService().shutdownNow();
        client.connectionPool().evictAll();
    }

    /**
     * 获取或创建指定 baseUri 的 OkHttpClient 实例
     */
    public static OkHttpClient getClient(String baseUri, boolean followRedirects) {
        return getClient(baseUri, followRedirects, HttpRequestProxyPolicy.DEFAULT);
    }

    public static OkHttpClient getClient(String baseUri, boolean followRedirects, HttpRequestProxyPolicy proxyPolicy) {
        return getClient(baseUri, followRedirects, proxyPolicy, null);
    }

    /**
     * @param proxy proxy configuration for this client; {@code null} captures the current global proxy once
     */
    public static OkHttpClient getClient(String baseUri,
                                         boolean followRedirects,
                                         HttpRequestProxyPolicy proxyPolicy,
                                         ProxyConfig proxy) {
        HttpRequestProxyPolicy resolvedProxyPolicy = HttpRequestProxyPolicy.normalize(proxyPolicy);
        ProxyConfig resolvedProxy = resolveProxy(proxy);
        return getOrCreateClient(
                baseUri,
                followRedirects,
                resolveSslVerificationMode(baseUri, resolvedProxyPolicy, resolvedProxy),
                resolvedProxyPolicy,
                resolvedProxy
        );
    }

    public static OkHttpClient getClientForSslMode(String baseUri,
                                                   boolean followRedirects,
                                                   SSLConfigurationUtil.SSLVerificationMode sslMode,
                                                   HttpRequestProxyPolicy proxyPolicy,
                                                   ProxyConfig proxy) {
        HttpRequestProxyPolicy resolvedProxyPolicy = HttpRequestProxyPolicy.normalize(proxyPolicy);
        ProxyConfig resolvedProxy = resolveProxy(proxy);
        OkHttpClient baseClient = getClient(baseUri, followRedirects, resolvedProxyPolicy, resolvedProxy);
        ClientProfileKey key = buildClientProfileKey(baseUri, followRedirects, sslMode, resolvedProxyPolicy, resolvedProxy);
        return clientMap.computeIfAbsent(key,
                ignored -> createClient(
                        baseUri,
                        followRedirects,
                        sslMode,
                        baseClient.dispatcher(),
                        resolvedProxyPolicy,
                        resolvedProxy
                ));
    }

    private static OkHttpClient getOrCreateClient(String baseUri,
                                                  boolean followRedirects,
                                                  SSLConfigurationUtil.SSLVerificationMode sslMode,
                                                  HttpRequestProxyPolicy proxyPolicy,
                                                  ProxyConfig proxy) {
        ClientProfileKey key = buildClientProfileKey(baseUri, followRedirects, sslMode, proxyPolicy, proxy);
        return clientMap.computeIfAbsent(key,
                ignored -> createClient(baseUri, followRedirects, sslMode, proxyPolicy, proxy));
    }

    private static ClientProfileKey buildClientProfileKey(String baseUri,
                                                          boolean followRedirects,
                                                          SSLConfigurationUtil.SSLVerificationMode sslMode,
                                                          HttpRequestProxyPolicy proxyPolicy,
                                                          ProxyConfig proxy) {
        URI uri = tryParseUri(baseUri, "HTTP client cache key");
        String transport = uri != null && isSecureScheme(uri.getScheme()) ? "secure" : "plain";
        ProxyConfig activeProxy = !proxy.unavailable() && proxyPolicy != HttpRequestProxyPolicy.NO_PROXY
                && isProxyEnabledForPolicy(proxyPolicy, proxy) ? proxy : null;
        return new ClientProfileKey(
                transport, followRedirects, sslMode, getProxyConfigKey(baseUri, proxyPolicy, proxy), activeProxy);
    }

    private record ClientProfileKey(String transport, boolean followRedirects,
                                    SSLConfigurationUtil.SSLVerificationMode sslMode,
                                    String runtimeSettings, ProxyConfig activeProxy) {
    }

    /**
     * 基于目标 URL 获取已应用全局代理/SSL 配置的客户端，并按需覆盖超时参数。
     */
    public static OkHttpClient getClientForUrl(String url,
                                               boolean followRedirects,
                                               int connectTimeoutMs,
                                               int readTimeoutMs,
                                               int writeTimeoutMs) {
        OkHttpClient baseClient = getClient(extractBaseUri(url), followRedirects);
        return baseClient.newBuilder()
                .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
                .writeTimeout(writeTimeoutMs, TimeUnit.MILLISECONDS)
                .build();
    }

    /**
     * Creates an isolated client for protocol integrations that must not reuse the
     * general request client's connection pool or cookie jar.
     *
     * <p>The client still uses the global proxy and SSL settings, but owns its
     * dispatcher, connection pool, and protocol selection.</p>
     */
    public static OkHttpClient createDedicatedClientForUrl(String url,
                                                           boolean followRedirects,
                                                           int connectTimeoutMs,
                                                           int readTimeoutMs,
                                                           int writeTimeoutMs,
                                                           List<Protocol> protocols) {
        return createDedicatedClientForUrl(url, followRedirects, connectTimeoutMs, readTimeoutMs, writeTimeoutMs,
                protocols, null);
    }

    public static OkHttpClient createDedicatedClientForUrl(String url,
                                                           boolean followRedirects,
                                                           int connectTimeoutMs,
                                                           int readTimeoutMs,
                                                           int writeTimeoutMs,
                                                           List<Protocol> protocols,
                                                           ProxyConfig proxy) {
        String baseUri = extractBaseUri(url);
        ProxyConfig resolvedProxy = resolveProxy(proxy);
        Dispatcher dispatcher = new Dispatcher();
        dispatcher.setMaxRequests(DEFAULT_MAX_REQUESTS);
        dispatcher.setMaxRequestsPerHost(DEFAULT_MAX_REQUESTS_PER_HOST);

        OkHttpClient client = createClient(
                baseUri,
                followRedirects,
                resolveSslVerificationMode(baseUri, HttpRequestProxyPolicy.DEFAULT, resolvedProxy),
                dispatcher,
                1,
                30L,
                true,
                CookieJar.NO_COOKIES,
                HttpRequestProxyPolicy.DEFAULT,
                resolvedProxy
        );
        OkHttpClient.Builder builder = client.newBuilder()
                .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
                .writeTimeout(writeTimeoutMs, TimeUnit.MILLISECONDS);
        if (protocols != null && !protocols.isEmpty()) {
            builder.protocols(protocols);
        }
        return builder.build();
    }

    /**
     * 配置网络代理
     */
    private static void configureProxy(OkHttpClient.Builder builder,
                                       String baseUri,
                                       HttpRequestProxyPolicy proxyPolicy,
                                       ProxyConfig proxy) {
        HttpRequestProxyPolicy resolvedProxyPolicy = HttpRequestProxyPolicy.normalize(proxyPolicy);
        if (proxy.unavailable() && resolvedProxyPolicy == HttpRequestProxyPolicy.USE_PROXY) {
            throw new ProxyConfigurationException(I18nUtil.getMessage(MessageKeys.REQUEST_PROXY_ERROR_UNAVAILABLE));
        }
        if (proxy.unavailable()
                || resolvedProxyPolicy == HttpRequestProxyPolicy.NO_PROXY
                || !isProxyEnabledForPolicy(resolvedProxyPolicy, proxy)) {
            // The JVM may still expose OS proxy settings via the default ProxySelector.
            // Force direct connections when the in-app proxy toggle is off or the settings are unreadable.
            builder.proxy(Proxy.NO_PROXY);
            return;
        }

        if (proxy.configurationError() != null) {
            // Never fall back to a direct connection when the user explicitly configured a proxy.
            throw new ProxyConfigurationException(proxy.configurationError());
        }

        if (proxy.systemMode()) {
            configureSystemProxy(builder, baseUri, resolvedProxyPolicy, proxy);
            return;
        }

        Proxy manualProxy = createManualProxy(proxy);
        if (manualProxy == null) {
            if (resolvedProxyPolicy == HttpRequestProxyPolicy.USE_PROXY) {
                // The request explicitly asked for a proxy; connecting directly would silently bypass it.
                throw new ProxyConfigurationException(I18nUtil.getMessage(MessageKeys.REQUEST_PROXY_ERROR_INCOMPLETE));
            }
            builder.proxy(Proxy.NO_PROXY);
            return;
        }

        try {
            builder.proxy(manualProxy);
            SocksProxyAuthenticatorSupport.configureFor(manualProxy, proxy.hasUsername(),
                    shouldAllowSocksAuthenticationWhenGlobalProxyDisabled(resolvedProxyPolicy, proxy));
            configureProxyAuthenticator(builder, proxy);
        } catch (RuntimeException e) {
            log.error("Failed to configure proxy for {}: {}", baseUri, e.getMessage(), e);
            if (resolvedProxyPolicy == HttpRequestProxyPolicy.USE_PROXY) {
                throw new ProxyConfigurationException(I18nUtil.getMessage(MessageKeys.REQUEST_PROXY_ERROR_UNAVAILABLE));
            }
            builder.proxy(Proxy.NO_PROXY);
        }
    }

    private static Proxy createManualProxy(ProxyConfig proxy) {
        String proxyHost = proxy.host().trim();
        if (proxyHost.isEmpty()) {
            return null;
        }

        int proxyPort = proxy.port();
        if (proxyPort <= 0 || proxyPort > 65535) {
            return null;
        }
        Proxy.Type type = proxy.socks() ? Proxy.Type.SOCKS : Proxy.Type.HTTP;
        return new Proxy(type, new InetSocketAddress(proxyHost, proxyPort));
    }

    private static void configureSystemProxy(OkHttpClient.Builder builder,
                                             String baseUri,
                                             HttpRequestProxyPolicy proxyPolicy,
                                             ProxyConfig proxy) {
        ProxySelector selector = getSystemProxySelector();
        if (selector == null) {
            log.debug("System proxy auto-detection is unavailable, using direct connection");
            return;
        }

        builder.proxySelector(selector);
        configureSystemSocksProxyAuthentication(selector, baseUri, proxy.hasUsername(),
                shouldAllowSocksAuthenticationWhenGlobalProxyDisabled(proxyPolicy, proxy));
        configureProxyAuthenticator(builder, proxy);
    }

    private static void configureSystemSocksProxyAuthentication(ProxySelector selector,
                                                                String baseUri,
                                                                boolean hasUsername,
                                                                boolean allowWhenGlobalProxyDisabled) {
        URI uri = tryParseUri(baseUri, "system SOCKS proxy authentication");
        if (uri == null) {
            return;
        }
        List<Proxy> proxies = selectProxyCandidates(selector, uri, baseUri);
        if (proxies == null || proxies.isEmpty()) {
            return;
        }
        for (Proxy proxy : proxies) {
            SocksProxyAuthenticatorSupport.configureFor(proxy, hasUsername, allowWhenGlobalProxyDisabled);
        }
    }

    private static boolean shouldAllowSocksAuthenticationWhenGlobalProxyDisabled(HttpRequestProxyPolicy proxyPolicy,
                                                                                 ProxyConfig proxy) {
        return proxyPolicy == HttpRequestProxyPolicy.USE_PROXY && !proxy.enabled();
    }

    private static void configureProxyAuthenticator(OkHttpClient.Builder builder, ProxyConfig proxy) {
        String proxyUsername = proxy.username();
        String proxyPassword = proxy.password();

        if (proxyUsername.trim().isEmpty() || proxyPassword.trim().isEmpty()) {
            return;
        }

        // Auto-detected proxies only receive credentials after an explicit Basic challenge.
        boolean allowPreemptive = !proxy.systemMode();
        String credential = Credentials.basic(proxyUsername.trim(), proxyPassword);
        Authenticator proxyAuthenticator = (route, response) ->
                buildProxyAuthorizationRequest(response, credential, allowPreemptive);
        builder.proxyAuthenticator(proxyAuthenticator);
    }

    static Request buildProxyAuthorizationRequest(Response response, String credential, boolean allowPreemptive) {
        if (response.request().header(PROXY_AUTHORIZATION_HEADER) != null) {
            // Credentials were already rejected; surface the 407 instead of retrying until OkHttp's follow-up limit.
            return null;
        }
        boolean challengeSupported = false;
        for (Challenge challenge : response.challenges()) {
            String scheme = challenge.scheme();
            if ("Basic".equalsIgnoreCase(scheme)
                    || (allowPreemptive && PREEMPTIVE_CHALLENGE_SCHEME.equalsIgnoreCase(scheme))) {
                challengeSupported = true;
                break;
            }
        }
        if (!challengeSupported) {
            return null;
        }
        return response.request().newBuilder()
                .header(PROXY_AUTHORIZATION_HEADER, credential)
                .build();
    }

    /**
     * 配置SSL设置（统一处理所有HTTPS连接的SSL配置）
     */
    private static OkHttpClient createClient(String baseUri,
                                             boolean followRedirects,
                                             SSLConfigurationUtil.SSLVerificationMode sslMode,
                                             HttpRequestProxyPolicy proxyPolicy,
                                             ProxyConfig proxy) {
        Dispatcher dispatcher = new Dispatcher();
        dispatcher.setMaxRequests(DEFAULT_MAX_REQUESTS);
        dispatcher.setMaxRequestsPerHost(DEFAULT_MAX_REQUESTS_PER_HOST);
        return createClient(
                baseUri,
                followRedirects,
                sslMode,
                dispatcher,
                MAX_IDLE_CONNECTIONS,
                KEEP_ALIVE_DURATION,
                true,
                GLOBAL_COOKIE_JAR,
                proxyPolicy,
                proxy
        );
    }

    public static OkHttpClient createClientForRuntimeConfig(String baseUri,
                                                            boolean followRedirects,
                                                            SSLConfigurationUtil.SSLVerificationMode sslMode,
                                                            HttpClientRuntimeConfig config,
                                                            CookieJar cookieJar,
                                                            HttpRequestProxyPolicy proxyPolicy,
                                                            ProxyConfig proxy) {
        HttpClientRuntimeConfig resolvedConfig = config == null ? HttpClientRuntimeConfig.defaults() : config;
        Dispatcher dispatcher = new Dispatcher();
        dispatcher.setMaxRequests(resolvedConfig.maxRequests());
        dispatcher.setMaxRequestsPerHost(resolvedConfig.maxRequestsPerHost());
        return createClient(
                baseUri,
                followRedirects,
                sslMode,
                dispatcher,
                resolvedConfig.maxIdleConnections(),
                resolvedConfig.keepAliveDurationSeconds(),
                false,
                cookieJar,
                proxyPolicy,
                resolveProxy(proxy)
        );
    }

    private static OkHttpClient createClient(String baseUri,
                                             boolean followRedirects,
                                             SSLConfigurationUtil.SSLVerificationMode sslMode,
                                             Dispatcher dispatcher,
                                             HttpRequestProxyPolicy proxyPolicy,
                                             ProxyConfig proxy) {
        return createClient(
                baseUri,
                followRedirects,
                sslMode,
                dispatcher,
                MAX_IDLE_CONNECTIONS,
                KEEP_ALIVE_DURATION,
                true,
                GLOBAL_COOKIE_JAR,
                proxyPolicy,
                proxy
        );
    }

    private static OkHttpClient createClient(String baseUri,
                                             boolean followRedirects,
                                             SSLConfigurationUtil.SSLVerificationMode sslMode,
                                             Dispatcher dispatcher,
                                             int poolMaxIdleConnections,
                                             long poolKeepAliveDurationSeconds,
                                             boolean sslConsoleLoggingEnabled,
                                             CookieJar cookieJar,
                                             HttpRequestProxyPolicy proxyPolicy,
                                             ProxyConfig proxy) {
        OkHttpClient.Builder builder = new OkHttpClient.Builder()
                .socketFactory(JvmProxyBypassingSocketFactory.INSTANCE)
                .connectTimeout(0, TimeUnit.MILLISECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .writeTimeout(0, TimeUnit.MILLISECONDS)
                .dispatcher(dispatcher)
                .connectionPool(new ConnectionPool(
                        poolMaxIdleConnections,
                        poolKeepAliveDurationSeconds,
                        TimeUnit.SECONDS
                ))
                .retryOnConnectionFailure(true)
                // Prefer IPv6 on dual-stack hosts while quickly falling back to IPv4
                // when the IPv6 path is unavailable (Happy Eyeballs / RFC 8305).
                .fastFallback(true)
                .followRedirects(followRedirects)
                .cache(null)
                // Ordinary HTTP/2 calls should not keep idle connections alive forever.
                // Realtime requests apply their own ping policy in HttpClientResolver.
                .pingInterval(0, TimeUnit.SECONDS);

        builder.cookieJar(cookieJar == null ? GLOBAL_COOKIE_JAR : cookieJar);
        if (needsConnectTimeSocksCredentials(proxy)) {
            builder.addInterceptor(new SocksCredentialsInterceptor(proxy));
        }
        configureProxy(builder, baseUri, proxyPolicy, proxy);
        configureSSLSettings(builder, baseUri, sslMode, sslConsoleLoggingEnabled);
        return builder.build();
    }

    private static void configureSSLSettings(OkHttpClient.Builder builder,
                                             String baseUri,
                                             SSLConfigurationUtil.SSLVerificationMode mode,
                                             boolean sslConsoleLoggingEnabled) {
        URI uri = tryParseUri(baseUri, "SSL configuration");
        if (uri == null || !isSecureScheme(uri.getScheme())) {
            return;
        }

        if (mode == SSLConfigurationUtil.SSLVerificationMode.LENIENT) {
            log.warn("SSL verification disabled by user settings");
        }

        SSLConfigurationUtil.configureSSL(builder, mode, uri.getHost(), resolveSecurePort(uri), sslConsoleLoggingEnabled);
    }

    public static String runtimeSettingsCacheKey(String baseUri) {
        return runtimeSettingsCacheKey(baseUri, HttpRequestProxyPolicy.DEFAULT, null);
    }

    public static String runtimeSettingsCacheKey(String baseUri, HttpRequestProxyPolicy proxyPolicy, ProxyConfig proxy) {
        return getProxyConfigKey(baseUri, proxyPolicy, resolveProxy(proxy));
    }

    private static String getProxyConfigKey(String baseUri, HttpRequestProxyPolicy proxyPolicy, ProxyConfig proxy) {
        HttpRequestProxyPolicy resolvedProxyPolicy = HttpRequestProxyPolicy.normalize(proxyPolicy);
        String proxyPart = buildProxyConfigKeyPart(baseUri, resolvedProxyPolicy, proxy);

        HttpRuntimeSettings settings = settings();
        StringBuilder trustPart = new StringBuilder();
        for (TrustedCertificateEntry entry : settings.getCustomTrustMaterialEntries()) {
            String trustPath = entry.getPath();
            File trustFile = (trustPath == null || trustPath.isBlank()) ? null : new File(trustPath);
            long trustLastModified = (trustFile != null && trustFile.exists()) ? trustFile.lastModified() : -1L;
            long trustFileLength = (trustFile != null && trustFile.exists()) ? trustFile.length() : -1L;
            trustPart.append(entry.isEnabled())
                    .append(':')
                    .append(trustPath)
                    .append(':')
                    .append(trustLastModified)
                    .append(':')
                    .append(trustFileLength)
                    .append(':')
                    .append(entry.getPassword() == null ? 0 : entry.getPassword().hashCode())
                    .append(';');
        }
        boolean effectiveProxySslDisabled = isProxyActiveForBaseUri(baseUri, resolvedProxyPolicy, proxy)
                && proxy.sslVerificationDisabled();
        return String.format("%s|ssl:%b:%b|customTrust:%b:%s|%s",
                proxyPart,
                effectiveProxySslDisabled,
                settings.isRequestSslVerificationDisabled(),
                settings.isCustomTrustMaterialEnabled(),
                trustPart,
                buildClientCertificateCachePart(baseUri));
    }

    private static String buildProxyConfigKeyPart(String baseUri, HttpRequestProxyPolicy proxyPolicy, ProxyConfig proxy) {
        if (proxy.unavailable()) {
            return proxyPolicy == HttpRequestProxyPolicy.USE_PROXY
                    ? "proxy:unavailable:explicit" : "proxy:unavailable";
        }
        if (proxyPolicy == HttpRequestProxyPolicy.NO_PROXY) {
            return "proxy:request-disabled";
        }
        if (!isProxyEnabledForPolicy(proxyPolicy, proxy)) {
            return "proxy:disabled";
        }
        String part = buildProxyConfigPart(baseUri, proxy);
        // An incomplete manual proxy goes direct for DEFAULT but fails for USE_PROXY; keep them apart in the cache.
        return proxyPolicy == HttpRequestProxyPolicy.USE_PROXY ? part + ":explicit" : part;
    }

    private static String buildProxyConfigPart(String baseUri, ProxyConfig proxy) {
        if (proxy.configurationError() != null) {
            return "proxy:invalid:" + proxy.configurationError();
        }
        String credentials = proxy.username() + ":" + proxy.password().hashCode();
        if (proxy.systemMode()) {
            return "proxy:system:" + describeProxy(selectSystemProxy(baseUri)) + ":" + credentials;
        }

        return String.format("proxy:manual:%s:%s:%d:%s", proxy.type(), proxy.host(), proxy.port(), credentials);
    }

    private static String buildClientCertificateCachePart(String baseUri) {
        URI uri = tryParseUri(baseUri, "client certificate cache key");
        if (uri == null || !isSecureScheme(uri.getScheme())) {
            return "clientCert:none";
        }
        return SSLConfigurationUtil.clientCertificateCacheKey(uri.getHost(), resolveSecurePort(uri));
    }

    private static ProxySelector getSystemProxySelector() {
        return ProxySelector.getDefault();
    }

    static Proxy selectSystemProxy(String baseUri) {
        ProxySelector selector = getSystemProxySelector();
        if (selector == null) {
            return Proxy.NO_PROXY;
        }

        URI uri = tryParseUri(baseUri, "system proxy selection");
        if (uri == null) {
            return Proxy.NO_PROXY;
        }

        List<Proxy> proxies = selectProxyCandidates(selector, uri, baseUri);
        if (proxies == null || proxies.isEmpty()) {
            return Proxy.NO_PROXY;
        }

        for (Proxy proxy : proxies) {
            if (proxy == null) {
                continue;
            }
            if (isDirectProxy(proxy)) {
                return Proxy.NO_PROXY;
            }
            if (proxy.address() instanceof InetSocketAddress) {
                return proxy;
            }
        }
        return Proxy.NO_PROXY;
    }

    public static ProxyInspection inspectSystemProxyForUrl(String url) {
        if (url == null || url.isBlank()) {
            return new ProxyInspection(false, Proxy.NO_PROXY);
        }

        String baseUri = extractBaseUriSafely(url, "system proxy inspection");
        if (baseUri == null) {
            return new ProxyInspection(false, Proxy.NO_PROXY);
        }

        return new ProxyInspection(true, selectSystemProxy(baseUri));
    }

    /**
     * Resolves the proxy the default request policy would use for the URL under {@code proxy}.
     */
    public static ProxyInspection inspectEffectiveProxyForUrl(String url, ProxyConfig proxy) {
        ProxyConfig resolvedProxy = resolveProxy(proxy);
        String baseUri = extractBaseUriSafely(url, "effective proxy inspection");
        if (baseUri == null) {
            return new ProxyInspection(false, Proxy.NO_PROXY);
        }
        if (!isProxyActiveForBaseUri(baseUri, HttpRequestProxyPolicy.DEFAULT, resolvedProxy)) {
            return new ProxyInspection(true, Proxy.NO_PROXY);
        }
        Proxy selected = resolvedProxy.systemMode() ? selectSystemProxy(baseUri) : createManualProxy(resolvedProxy);
        return new ProxyInspection(true, selected == null ? Proxy.NO_PROXY : selected);
    }

    public static boolean isProxyActiveForUrl(String url, HttpRequestProxyPolicy proxyPolicy, ProxyConfig proxy) {
        String baseUri = extractBaseUriSafely(url, "proxy check");
        if (baseUri == null) {
            return false;
        }

        return isProxyActiveForBaseUri(baseUri, proxyPolicy, resolveProxy(proxy));
    }

    private static boolean isProxyActiveForBaseUri(String baseUri, HttpRequestProxyPolicy proxyPolicy, ProxyConfig proxy) {
        try {
            return resolveProxyActiveForBaseUri(baseUri, proxyPolicy, proxy);
        } catch (Exception e) {
            log.warn("Failed to resolve proxy activity for {}, treating proxy as inactive", baseUri, e);
            return false;
        }
    }

    private static boolean resolveProxyActiveForBaseUri(String baseUri,
                                                        HttpRequestProxyPolicy proxyPolicy,
                                                        ProxyConfig proxy) {
        HttpRequestProxyPolicy resolvedProxyPolicy = HttpRequestProxyPolicy.normalize(proxyPolicy);
        if (proxy.unavailable()
                || resolvedProxyPolicy == HttpRequestProxyPolicy.NO_PROXY
                || !isProxyEnabledForPolicy(resolvedProxyPolicy, proxy)) {
            return false;
        }
        if (!proxy.systemMode()) {
            return createManualProxy(proxy) != null;
        }

        return !isDirectProxy(selectSystemProxy(baseUri));
    }

    private static String describeProxy(Proxy proxy) {
        if (isDirectProxy(proxy)) {
            return "direct";
        }

        SocketAddress address = proxy.address();
        if (address instanceof InetSocketAddress socketAddress) {
            return proxy.type() + ":" + socketAddress.getHostString() + ":" + socketAddress.getPort();
        }
        return proxy.type() + ":unknown";
    }

    private static String describeProxyForDisplay(Proxy proxy) {
        if (isDirectProxy(proxy)) {
            return "direct";
        }
        if (proxy.address() instanceof InetSocketAddress socketAddress) {
            return proxy.type() + ":" + SafeSocketAddressFormatter.hostPort(socketAddress);
        }
        return proxy.type() + ":unknown";
    }

    public static CookieManager getGlobalCookieManager() {
        return GLOBAL_COOKIE_MANAGER;
    }

    private static SSLConfigurationUtil.SSLVerificationMode resolveSslVerificationMode(String baseUri,
                                                                                       HttpRequestProxyPolicy proxyPolicy,
                                                                                       ProxyConfig proxy) {
        boolean proxySslDisabled = isProxyActiveForBaseUri(baseUri, proxyPolicy, proxy)
                && proxy.sslVerificationDisabled();
        if (settings().isRequestSslVerificationDisabled() || proxySslDisabled) {
            return SSLConfigurationUtil.SSLVerificationMode.LENIENT;
        }
        return SSLConfigurationUtil.SSLVerificationMode.STRICT;
    }

    private static int resolveSecurePort(URI uri) {
        int port = uri.getPort();
        return port == -1 ? 443 : port;
    }

    private static boolean isSecureScheme(String scheme) {
        return "https".equalsIgnoreCase(scheme) || "wss".equalsIgnoreCase(scheme);
    }

    private static URI tryParseUri(String value, String context) {
        try {
            return URI.create(value);
        } catch (Exception e) {
            log.debug("Failed to parse URI for {}: {}", context, value, e);
            return null;
        }
    }

    private static List<Proxy> selectProxyCandidates(ProxySelector selector, URI uri, String rawTarget) {
        try {
            return selector.select(uri);
        } catch (Exception e) {
            log.warn("Failed to auto-detect system proxy for {}", rawTarget, e);
            return null;
        }
    }

    private static String extractBaseUriSafely(String url, String context) {
        try {
            return extractBaseUri(url);
        } catch (Exception e) {
            log.debug("Failed to extract baseUri for {}: {}", context, url, e);
            return null;
        }
    }

    private static boolean isDirectProxy(Proxy proxy) {
        return proxy == null || proxy == Proxy.NO_PROXY || proxy.type() == Proxy.Type.DIRECT;
    }

    private static boolean isProxyEnabledForPolicy(HttpRequestProxyPolicy proxyPolicy, ProxyConfig proxy) {
        return proxyPolicy == HttpRequestProxyPolicy.USE_PROXY || proxy.enabled();
    }

    private static ProxyConfig resolveProxy(ProxyConfig proxy) {
        return proxy != null ? proxy : ProxyConfig.current();
    }

    private static HttpRuntimeSettings settings() {
        return HttpRuntimeSettingsProvider.get();
    }

    /**
     * SOCKS credentials go through the JVM-wide {@link java.net.Authenticator}, which OkHttp consults during connect
     * and which can only see thread-local settings. Every other proxy value is fixed on the client builder.
     */
    private static boolean needsConnectTimeSocksCredentials(ProxyConfig proxy) {
        return !proxy.unavailable() && proxy.hasUsername() && (proxy.systemMode() || proxy.socks());
    }

    /**
     * Exposes this client's SOCKS credentials to the JVM authenticator while a call connects, so a proxy switch
     * mid-call cannot hand the old endpoint someone else's credentials.
     */
    private record SocksCredentialsInterceptor(ProxyConfig proxy) implements Interceptor {
        @Override
        public Response intercept(Chain chain) throws IOException {
            HttpRuntimeSettings pinned = proxy.overlay(HttpRuntimeSettingsProvider.get());
            return HttpRuntimeSettingsProvider.callWithThreadOverrideChecked(pinned, () -> chain.proceed(chain.request()));
        }
    }
}
