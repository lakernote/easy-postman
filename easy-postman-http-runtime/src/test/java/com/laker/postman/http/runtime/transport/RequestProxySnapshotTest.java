package com.laker.postman.http.runtime.transport;

import com.laker.postman.http.runtime.config.HttpRuntimeSettings;
import com.laker.postman.http.runtime.config.HttpRuntimeSettingsProvider;
import com.laker.postman.http.runtime.config.ProxyConfig;
import com.laker.postman.http.runtime.config.ProxyOverrideRuntimeSettings;
import com.laker.postman.http.runtime.error.ProxyConfigurationException;
import com.laker.postman.http.runtime.model.PreparedRequest;
import com.laker.postman.http.runtime.okhttp.OkHttpClientManager;
import com.laker.postman.request.model.HttpRequestProxyPolicy;
import okhttp3.OkHttpClient;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.net.InetSocketAddress;
import java.net.Proxy;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.expectThrows;

public class RequestProxySnapshotTest {

    @BeforeMethod
    public void setUp() {
        OkHttpClientManager.clearClientCache();
    }

    @AfterMethod(alwaysRun = true)
    public void tearDown() {
        OkHttpClientManager.clearClientCache();
        HttpRuntimeSettingsProvider.reset();
    }

    @Test
    public void redirectCopyShouldKeepRequestProxySnapshotAfterGlobalSettingsChange() {
        HttpRuntimeSettingsProvider.set(manual(false, "", 0));
        PreparedRequest request = request("http://first-hop.test/start", HttpRequestProxyPolicy.DEFAULT);
        PreparedRequest.setProxyConfig(request, ProxyConfig.capture(manual(true, "pinned.proxy", 3128)));

        PreparedRequest nextHop = request.shallowCopy();
        nextHop.url = "http://second-hop.test/landing";
        HttpRuntimeSettingsProvider.set(manual(true, "switched.proxy", 9999));

        assertSame(PreparedRequest.proxyConfigOf(nextHop), PreparedRequest.proxyConfigOf(request));
        OkHttpClient client = new HttpClientResolver().resolveClient(nextHop, null);
        InetSocketAddress address = (InetSocketAddress) client.proxy().address();
        assertEquals(address.getHostString(), "pinned.proxy");
        assertEquals(address.getPort(), 3128);
    }

    @Test
    public void directSnapshotShouldStayDirectWhenGlobalProxyIsEnabledLater() {
        HttpRuntimeSettingsProvider.set(manual(true, "global.proxy", 8080));
        PreparedRequest request = request("http://direct-hop.test/", HttpRequestProxyPolicy.DEFAULT);
        PreparedRequest.setProxyConfig(request, ProxyConfig.capture(manual(false, "global.proxy", 8080)));

        OkHttpClient client = new HttpClientResolver().resolveClient(request.shallowCopy(), null);

        assertEquals(client.proxy(), Proxy.NO_PROXY);
    }

    @Test
    public void useProxyPolicyShouldFailWhenManualProxyIsIncomplete() {
        PreparedRequest forced = request("http://forced-proxy.test/", HttpRequestProxyPolicy.USE_PROXY);
        PreparedRequest.setProxyConfig(forced, ProxyConfig.capture(manual(false, "", 0)));
        PreparedRequest followDefault = request("http://forced-proxy.test/", HttpRequestProxyPolicy.DEFAULT);
        PreparedRequest.setProxyConfig(followDefault, ProxyConfig.capture(manual(true, "", 0)));

        // DEFAULT keeps the historical direct fallback for an incomplete global proxy.
        assertEquals(new HttpClientResolver().resolveClient(followDefault, null).proxy(), Proxy.NO_PROXY);
        expectThrows(ProxyConfigurationException.class, () -> new HttpClientResolver().resolveClient(forced, null));
    }

    @Test
    public void unpinnedRequestShouldPinCurrentProxyOnFirstResolve() {
        HttpRuntimeSettingsProvider.set(manual(true, "first.proxy", 3128));
        PreparedRequest request = request("http://unpinned.test/", HttpRequestProxyPolicy.DEFAULT);

        new HttpClientResolver().resolveClient(request, null);
        HttpRuntimeSettingsProvider.set(manual(true, "second.proxy", 3128));
        OkHttpClient nextHop = new HttpClientResolver().resolveClient(request.shallowCopy(), null);

        assertEquals(((InetSocketAddress) nextHop.proxy().address()).getHostString(), "first.proxy");
    }

    @Test
    public void simplifiedHistoryRequestShouldDropProxyCredentials() {
        PreparedRequest request = request("http://history.test/", HttpRequestProxyPolicy.DEFAULT);
        PreparedRequest.setProxyConfig(request, ProxyConfig.capture(manual(true, "pinned.proxy", 3128)));

        request.simplify();

        assertNull(PreparedRequest.proxyConfigOf(request));
    }

    private static PreparedRequest request(String url, HttpRequestProxyPolicy policy) {
        PreparedRequest request = new PreparedRequest();
        request.url = url;
        request.method = "GET";
        request.proxyPolicy = policy;
        return request;
    }

    private static HttpRuntimeSettings manual(boolean enabled, String host, int port) {
        return ProxyOverrideRuntimeSettings.builder()
                .proxyEnabled(enabled)
                .proxyMode(HttpRuntimeSettings.PROXY_MODE_MANUAL)
                .proxyType(HttpRuntimeSettings.PROXY_TYPE_HTTP)
                .proxyHost(host)
                .proxyPort(port)
                .build();
    }
}
