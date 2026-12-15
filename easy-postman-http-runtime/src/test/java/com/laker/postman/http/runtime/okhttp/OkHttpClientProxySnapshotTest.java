package com.laker.postman.http.runtime.okhttp;

import com.laker.postman.http.runtime.config.HttpRuntimeSettings;
import com.laker.postman.http.runtime.config.HttpRuntimeSettingsProvider;
import com.laker.postman.http.runtime.config.ProxyConfig;
import com.laker.postman.http.runtime.config.ProxyOverrideRuntimeSettings;
import com.laker.postman.request.model.HttpRequestProxyPolicy;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotSame;
import static org.testng.Assert.assertTrue;

public class OkHttpClientProxySnapshotTest {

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
    public void socksCredentialsShouldStayPinnedWhileCallConnects() throws Exception {
        ProxyConfig pinned = ProxyConfig.capture(socks("pinned.proxy", "pinned-user"));
        OkHttpClient client = OkHttpClientManager.getClient(
                "http://snapshot.test", true, HttpRequestProxyPolicy.DEFAULT, pinned);
        AtomicReference<String> userSeenDuringCall = new AtomicReference<>();
        OkHttpClient recordingClient = client.newBuilder()
                .addInterceptor(chain -> {
                    userSeenDuringCall.set(HttpRuntimeSettingsProvider.get().getProxyUsername());
                    return new Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(204)
                            .message("No Content")
                            .body(ResponseBody.create(new byte[0], null))
                            .build();
                })
                .build();

        HttpRuntimeSettingsProvider.set(socks("switched.proxy", "switched-user"));
        try (Response ignored = recordingClient.newCall(new Request.Builder().url("http://snapshot.test/").build()).execute()) {
            assertEquals(userSeenDuringCall.get(), "pinned-user");
        }
    }

    @Test
    public void explicitProxyConfigShouldNeverReadInstalledProxySettings() {
        HttpRuntimeSettingsProvider.set(new HttpRuntimeSettings() {
            @Override
            public boolean isProxyEnabled() {
                throw new AssertionError("Client build must use the explicit proxy configuration");
            }

            @Override
            public String getProxyHost() {
                throw new AssertionError("Client build must use the explicit proxy configuration");
            }
        });
        ProxyConfig explicit = ProxyConfig.capture(manual("explicit.proxy"));

        OkHttpClient client = OkHttpClientManager.getClient(
                "http://explicit.test", true, HttpRequestProxyPolicy.DEFAULT, explicit);
        String cacheKey = OkHttpClientManager.runtimeSettingsCacheKey(
                "http://explicit.test", HttpRequestProxyPolicy.DEFAULT, explicit);

        assertEquals(((InetSocketAddress) client.proxy().address()).getHostString(), "explicit.proxy");
        assertTrue(cacheKey.contains("explicit.proxy"));
        assertTrue(OkHttpClientManager.isProxyActiveForUrl("http://explicit.test/a", HttpRequestProxyPolicy.DEFAULT, explicit));
    }

    @Test
    public void implicitClientBuildShouldReadEachProxyValueOnce() {
        AtomicInteger hostReads = new AtomicInteger();
        HttpRuntimeSettingsProvider.set(new HttpRuntimeSettings() {
            @Override
            public boolean isProxyEnabled() {
                return true;
            }

            @Override
            public String getProxyHost() {
                hostReads.incrementAndGet();
                return "global.proxy";
            }

            @Override
            public int getProxyPort() {
                return 3128;
            }
        });

        OkHttpClientManager.getClient("http://implicit.test", true);

        assertEquals(hostReads.get(), 1);
    }

    @Test
    public void httpProxyWithoutSocksCredentialsShouldNotInstallThreadContextInterceptor() {
        OkHttpClient client = OkHttpClientManager.getClient(
                "http://plain.test", true, HttpRequestProxyPolicy.DEFAULT, ProxyConfig.capture(manual("plain.proxy")));

        assertTrue(client.interceptors().isEmpty());
    }

    @Test
    public void clientsWithDifferentProxyCredentialsShouldNotShareAnAuthenticator() {
        ProxyConfig first = ProxyConfig.capture(manual("shared.proxy")).toBuilder()
                .username("test-user").password("Aa").build();
        ProxyConfig second = first.toBuilder().password("BB").build();

        OkHttpClient firstClient = OkHttpClientManager.getClient(
                "http://credentials.test", true, HttpRequestProxyPolicy.DEFAULT, first);
        OkHttpClient secondClient = OkHttpClientManager.getClient(
                "http://credentials.test", true, HttpRequestProxyPolicy.DEFAULT, second);

        assertNotSame(firstClient, secondClient);
    }

    private static HttpRuntimeSettings manual(String host) {
        return ProxyOverrideRuntimeSettings.builder()
                .proxyEnabled(true)
                .proxyHost(host)
                .proxyPort(3128)
                .build();
    }

    private static HttpRuntimeSettings socks(String host, String username) {
        return ProxyOverrideRuntimeSettings.builder()
                .proxyEnabled(true)
                .proxyType(HttpRuntimeSettings.PROXY_TYPE_SOCKS)
                .proxyHost(host)
                .proxyPort(1080)
                .proxyUsername(username)
                .proxyPassword("secret")
                .build();
    }
}
