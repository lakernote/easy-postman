package com.laker.postman.http.runtime.transport;

import com.laker.postman.http.runtime.config.HttpRuntimeSettings;
import com.laker.postman.http.runtime.config.HttpRuntimeSettingsProvider;
import com.laker.postman.http.runtime.error.ProxyConfigurationException;
import com.laker.postman.http.runtime.model.HttpCaptureProfile;
import com.laker.postman.http.runtime.model.HttpCaptureProfiles;
import com.laker.postman.http.runtime.model.PreparedRequest;
import com.laker.postman.http.runtime.observation.NetworkLogEvent;
import com.laker.postman.http.runtime.observation.NetworkLogEventStage;
import com.laker.postman.http.runtime.okhttp.OkHttpClientManager;
import com.laker.postman.request.model.HttpHeader;
import com.laker.postman.request.model.HttpRequestProxyPolicy;
import com.sun.net.httpserver.HttpServer;
import okhttp3.EventListener;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.testng.annotations.Test;

import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

public class HttpClientResolverTest {

    @Test
    public void requestTimeoutShouldApplyToWholeCallTimeout() {
        PreparedRequest request = new PreparedRequest();
        request.url = "https://api.example.com/data";
        request.requestTimeoutMs = 1000;
        HttpClientResolver resolver = new HttpClientResolver();

        OkHttpClient client = resolver.resolveClient(request, ignored -> new OkHttpClient());

        assertEquals(client.connectTimeoutMillis(), 1000);
        assertEquals(client.readTimeoutMillis(), 1000);
        assertEquals(client.writeTimeoutMillis(), 1000);
        assertEquals(client.callTimeoutMillis(), 1000);
    }

    @Test
    public void bareIpv6UrlShouldBeAcceptedByRequestBuilder() {
        PreparedRequest request = new PreparedRequest();
        request.url = "http://2001:db8::10/api";
        request.method = "GET";

        okhttp3.Request okRequest = PreparedOkHttpRequestFactory.build(request);

        assertEquals(okRequest.url().toString(), "http://[2001:db8::10]/api");
    }

    @Test
    public void websocketPingIntervalShouldApplyToResolvedClient() {
        PreparedRequest request = new PreparedRequest();
        request.url = "wss://api.example.com/socket";
        request.webSocketPingIntervalMs = 15000;
        HttpClientResolver resolver = new HttpClientResolver();

        OkHttpClient client = resolver.resolveClient(request, ignored -> new OkHttpClient());

        assertEquals(client.pingIntervalMillis(), 15000);
    }

    @Test
    public void websocketPingIntervalCanBeDisabled() {
        PreparedRequest request = new PreparedRequest();
        request.url = "wss://api.example.com/socket";
        request.webSocketPingIntervalMs = 0;
        HttpClientResolver resolver = new HttpClientResolver();

        OkHttpClient client = resolver.resolveClient(request, ignored -> new OkHttpClient.Builder()
                .pingInterval(30, TimeUnit.SECONDS)
                .build());

        assertEquals(client.pingIntervalMillis(), 0);
    }

    @Test
    public void requestNoProxyPolicyShouldForceDirectClientWhenGlobalProxyEnabled() {
        try {
            HttpRuntimeSettingsProvider.set(manualProxySettings(true));
            PreparedRequest request = requestWithProxyPolicy(HttpRequestProxyPolicy.NO_PROXY);

            OkHttpClient client = new HttpClientResolver().resolveDefaultBaseClient(request);

            assertEquals(client.proxy(), Proxy.NO_PROXY);
        } finally {
            HttpRuntimeSettingsProvider.reset();
            OkHttpClientManager.clearClientCache();
        }
    }

    @Test
    public void directClientProxyDiagnosticShouldShowJvmSocksBypass() {
        try {
            HttpRuntimeSettingsProvider.set(manualProxySettings(true));
            PreparedRequest request = requestWithProxyPolicy(HttpRequestProxyPolicy.NO_PROXY);

            String diagnostic = captureProxyDiagnostic(request);

            assertTrue(diagnostic.contains("requestPolicy=NO_PROXY"));
            assertTrue(diagnostic.contains("clientProxy=DIRECT"));
            assertTrue(diagnostic.contains("directHttpSocketFactoryJvmSocksBypass=true"));
            assertTrue(diagnostic.contains("manualProxyConfig=NOT_USED"));
        } finally {
            HttpRuntimeSettingsProvider.reset();
            OkHttpClientManager.clearClientCache();
        }
    }

    @Test
    public void manualProxyDiagnosticShouldShowEndpointWithoutCredentials() {
        try {
            HttpRuntimeSettingsProvider.set(new HttpRuntimeSettings() {
                @Override
                public boolean isProxyEnabled() {
                    return true;
                }

                @Override
                public String getProxyType() {
                    return PROXY_TYPE_HTTP;
                }

                @Override
                public String getProxyHost() {
                    return "127.0.0.1";
                }

                @Override
                public int getProxyPort() {
                    return 8080;
                }

                @Override
                public String getProxyUsername() {
                    return "proxy-secret-user";
                }

                @Override
                public String getProxyPassword() {
                    return "proxy-secret-password";
                }
            });
            PreparedRequest request = requestWithProxyPolicy(HttpRequestProxyPolicy.DEFAULT);

            String diagnostic = captureProxyDiagnostic(request);

            assertTrue(diagnostic.contains("clientProxy=HTTP:127.0.0.1:8080"));
            assertTrue(diagnostic.contains("manualProxyConfig=FIELDS_PRESENT"));
            assertFalse(diagnostic.contains("proxy-secret-user"));
            assertFalse(diagnostic.contains("proxy-secret-password"));
        } finally {
            HttpRuntimeSettingsProvider.reset();
            OkHttpClientManager.clearClientCache();
        }
    }

    @Test
    public void ipv6ManualProxyDiagnosticShouldBracketHost() {
        try {
            HttpRuntimeSettingsProvider.set(manualProxySettings(true, "::1"));
            String diagnostic = captureProxyDiagnostic(requestWithProxyPolicy(HttpRequestProxyPolicy.DEFAULT));

            assertTrue(diagnostic.contains("clientProxy=HTTP:["));
            assertTrue(diagnostic.contains("]:8080"));
        } finally {
            HttpRuntimeSettingsProvider.reset();
            OkHttpClientManager.clearClientCache();
        }
    }

    @Test
    public void manualProxyDiagnosticShouldHideUserInfoPastedIntoHost() {
        try {
            HttpRuntimeSettingsProvider.set(manualProxySettings(true, "user:password@proxy.example"));
            String diagnostic = captureProxyDiagnostic(requestWithProxyPolicy(HttpRequestProxyPolicy.DEFAULT));

            assertTrue(diagnostic.contains("clientProxy=HTTP:<invalid-host>:8080"));
            assertTrue(diagnostic.contains("manualProxyConfig=INVALID_HOST"));
            assertFalse(diagnostic.contains("password"));
        } finally {
            HttpRuntimeSettingsProvider.reset();
            OkHttpClientManager.clearClientCache();
        }
    }

    @Test
    public void manualProxyDiagnosticShouldExplainMissingHostFallback() {
        try {
            HttpRuntimeSettingsProvider.set(manualProxySettings(true, " "));
            String diagnostic = captureProxyDiagnostic(requestWithProxyPolicy(HttpRequestProxyPolicy.DEFAULT));

            assertTrue(diagnostic.contains("clientProxy=DIRECT"));
            assertTrue(diagnostic.contains("manualProxyConfig=MISSING_HOST"));
        } finally {
            HttpRuntimeSettingsProvider.reset();
            OkHttpClientManager.clearClientCache();
        }
    }

    @Test
    public void manualProxyDiagnosticShouldExplainInvalidPortFallback() {
        try {
            HttpRuntimeSettingsProvider.set(manualProxySettings(true, "127.0.0.1", 0));
            String diagnostic = captureProxyDiagnostic(requestWithProxyPolicy(HttpRequestProxyPolicy.DEFAULT));

            assertTrue(diagnostic.contains("clientProxy=DIRECT"));
            assertTrue(diagnostic.contains("manualProxyConfig=INVALID_PORT"));
        } finally {
            HttpRuntimeSettingsProvider.reset();
            OkHttpClientManager.clearClientCache();
        }
    }

    @Test
    public void unavailableProxyDiagnosticsShouldNotPreventClientResolution() {
        try {
            HttpRuntimeSettingsProvider.set(new HttpRuntimeSettings() {
                @Override
                public boolean isProxyEnabled() {
                    throw new IllegalStateException("settings unavailable");
                }
            });
            PreparedRequest request = requestWithProxyPolicy(HttpRequestProxyPolicy.DEFAULT);
            HttpCaptureProfiles.apply(request, HttpCaptureProfile.COLLECTION_DIAGNOSTIC);
            List<NetworkLogEvent> events = new ArrayList<>();
            request.networkLogSink = events::add;

            OkHttpClient client = new HttpClientResolver().resolveClient(request, ignored -> new OkHttpClient());

            assertNotNull(client);
            assertTrue(events.stream().anyMatch(event -> event.stage() == NetworkLogEventStage.PROXY_SELECT
                    && "proxy diagnostics unavailable".equals(event.message())));
        } finally {
            HttpRuntimeSettingsProvider.reset();
        }
    }

    @Test
    public void systemProxyDiagnosticShouldIdentifySelector() {
        ProxySelector originalSelector = ProxySelector.getDefault();
        try {
            ProxySelector.setDefault(fakeSystemProxySelector());
            HttpRuntimeSettingsProvider.set(new HttpRuntimeSettings() {
                @Override
                public boolean isProxyEnabled() {
                    return true;
                }

                @Override
                public String getProxyMode() {
                    return PROXY_MODE_SYSTEM;
                }
            });
            PreparedRequest request = requestWithProxyPolicy(HttpRequestProxyPolicy.DEFAULT);

            String diagnostic = captureProxyDiagnostic(request);

            assertTrue(diagnostic.contains("clientProxy=SYSTEM_SELECTOR"));
            assertTrue(diagnostic.contains("manualProxyConfig=NOT_USED"));
        } finally {
            ProxySelector.setDefault(originalSelector);
            HttpRuntimeSettingsProvider.reset();
            OkHttpClientManager.clearClientCache();
        }
    }

    @Test
    public void functionalDiagnosticShouldInstallRequestSnapshotInterceptorWithoutNetworkLog() {
        PreparedRequest request = requestWithProxyPolicy(HttpRequestProxyPolicy.DEFAULT);
        HttpCaptureProfiles.apply(request, HttpCaptureProfile.FUNCTIONAL_DIAGNOSTIC);

        OkHttpClient client = new HttpClientResolver().resolveClient(request, ignored -> new OkHttpClient());

        assertTrue(hasNetworkInterceptor(client, RequestSnapshotNetworkInterceptor.class));
        assertFalse(HttpCaptureProfiles.resolve(request).emitNetworkLog());
    }

    @Test
    public void diagnosticListenerShouldComposeWithBaseClientListener() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] body = "ok".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();

        AtomicInteger baseCallStarts = new AtomicInteger();
        OkHttpClient baseClient = new OkHttpClient.Builder()
                .eventListenerFactory(ignored -> new EventListener() {
                    @Override
                    public void callStart(okhttp3.Call call) {
                        baseCallStarts.incrementAndGet();
                    }
                })
                .build();
        PreparedRequest request = new PreparedRequest();
        request.method = "GET";
        request.url = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
        HttpCaptureProfiles.apply(request, HttpCaptureProfile.COLLECTION_DIAGNOSTIC);

        try {
            OkHttpClient resolved = new HttpClientResolver().resolveClient(request, ignored -> baseClient);
            Request okRequest = PreparedOkHttpRequestFactory.build(request);
            try (Response response = resolved.newCall(okRequest).execute()) {
                assertEquals(response.code(), 200);
            }
            assertEquals(baseCallStarts.get(), 1);
            assertTrue(request.exchangeEventInfo != null);
        } finally {
            server.stop(0);
        }
    }

    @Test
    public void acceptEventStreamShouldNotTurnRegularHttpCallIntoAsyncSse() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] body = "{\"status\":\"ok\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();

        PreparedRequest request = new PreparedRequest();
        request.method = "GET";
        request.url = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
        request.headersList = List.of(new HttpHeader(true, "Accept", "text/event-stream"));
        HttpCaptureProfiles.apply(request, HttpCaptureProfile.COLLECTION_DIAGNOSTIC);
        List<NetworkLogEvent> events = new ArrayList<>();
        request.networkLogSink = events::add;

        try {
            OkHttpClient client = new HttpClientResolver().resolveClient(request, ignored -> new OkHttpClient());
            Request okRequest = PreparedOkHttpRequestFactory.build(request);
            try (Response response = client.newCall(okRequest).execute()) {
                assertEquals(response.code(), 200);
                assertEquals(response.body().string(), "{\"status\":\"ok\"}");
            }

            String callStart = events.stream()
                    .filter(event -> event.stage() == NetworkLogEventStage.CALL_START)
                    .map(NetworkLogEvent::message)
                    .findFirst()
                    .orElseThrow();
            assertFalse(callStart.contains("SSE URL:"));
            assertTrue(events.stream().anyMatch(event -> event.stage() == NetworkLogEventStage.CALL_END));
            assertTrue(events.stream().anyMatch(event -> event.stage() == NetworkLogEventStage.RESPONSE_HEADERS_END));
        } finally {
            server.stop(0);
        }
    }

    @Test
    public void performanceMetricsShouldNotInstallRequestSnapshotInterceptor() {
        PreparedRequest request = requestWithProxyPolicy(HttpRequestProxyPolicy.DEFAULT);
        HttpCaptureProfiles.apply(request, HttpCaptureProfile.PERFORMANCE_METRICS);

        OkHttpClient client = new HttpClientResolver().resolveClient(request, ignored -> new OkHttpClient());

        assertFalse(hasNetworkInterceptor(client, RequestSnapshotNetworkInterceptor.class));
    }

    @Test
    public void requestUseProxyPolicyShouldUseConfiguredProxyWhenGlobalProxyDisabled() {
        try {
            HttpRuntimeSettingsProvider.set(manualProxySettings(false));
            PreparedRequest request = requestWithProxyPolicy(HttpRequestProxyPolicy.USE_PROXY);

            OkHttpClient client = new HttpClientResolver().resolveDefaultBaseClient(request);

            assertEquals(client.proxy().type(), Proxy.Type.HTTP);
        } finally {
            HttpRuntimeSettingsProvider.reset();
            OkHttpClientManager.clearClientCache();
        }
    }

    @Test
    public void requestUseProxyPolicyShouldFailWhenManualProxyIsIncomplete() {
        ProxySelector originalSelector = ProxySelector.getDefault();

        try {
            ProxySelector.setDefault(fakeSystemProxySelector());
            HttpRuntimeSettingsProvider.set(manualProxySettings(false, ""));
            PreparedRequest request = requestWithProxyPolicy(HttpRequestProxyPolicy.USE_PROXY);

            // Never fall back to the system proxy or a direct connection when a proxy was explicitly required.
            expectThrows(ProxyConfigurationException.class,
                    () -> new HttpClientResolver().resolveDefaultBaseClient(request));
        } finally {
            ProxySelector.setDefault(originalSelector);
            HttpRuntimeSettingsProvider.reset();
            OkHttpClientManager.clearClientCache();
        }
    }

    @Test
    public void requestUseProxyPolicyShouldFailWhenManualProxyPortIsInvalid() {
        ProxySelector originalSelector = ProxySelector.getDefault();

        try {
            ProxySelector.setDefault(fakeSystemProxySelector());
            HttpRuntimeSettingsProvider.set(manualProxySettings(false, "127.0.0.1", -1));
            PreparedRequest request = requestWithProxyPolicy(HttpRequestProxyPolicy.USE_PROXY);

            // Never fall back to the system proxy or a direct connection when a proxy was explicitly required.
            expectThrows(ProxyConfigurationException.class,
                    () -> new HttpClientResolver().resolveDefaultBaseClient(request));
        } finally {
            ProxySelector.setDefault(originalSelector);
            HttpRuntimeSettingsProvider.reset();
            OkHttpClientManager.clearClientCache();
        }
    }

    @Test
    public void unreadableProxySettingsShouldOnlyAllowDirectFallbackForDefaultPolicy() {
        ProxySelector originalSelector = ProxySelector.getDefault();

        try {
            ProxySelector.setDefault(fakeSystemProxySelector());
            HttpRuntimeSettingsProvider.set(new HttpRuntimeSettings() {
                @Override
                public boolean isProxyEnabled() {
                    return false;
                }

                @Override
                public String getProxyMode() {
                    return PROXY_MODE_MANUAL;
                }

                @Override
                public String getProxyHost() {
                    return "127.0.0.1";
                }

                @Override
                public int getProxyPort() {
                    throw new IllegalStateException("broken proxy port");
                }
            });

            HttpClientResolver resolver = new HttpClientResolver();
            PreparedRequest defaultRequest = requestWithProxyPolicy(HttpRequestProxyPolicy.DEFAULT);
            assertEquals(resolver.resolveDefaultBaseClient(defaultRequest).proxy(), Proxy.NO_PROXY);
            PreparedRequest forcedRequest = requestWithProxyPolicy(HttpRequestProxyPolicy.USE_PROXY);
            expectThrows(ProxyConfigurationException.class, () -> resolver.resolveDefaultBaseClient(forcedRequest));
        } finally {
            ProxySelector.setDefault(originalSelector);
            HttpRuntimeSettingsProvider.reset();
            OkHttpClientManager.clearClientCache();
        }
    }

    private static PreparedRequest requestWithProxyPolicy(HttpRequestProxyPolicy proxyPolicy) {
        PreparedRequest request = new PreparedRequest();
        request.url = "https://api.example.com/data";
        request.proxyPolicy = proxyPolicy;
        request.sslVerificationEnabled = true;
        return request;
    }

    private static String captureProxyDiagnostic(PreparedRequest request) {
        HttpCaptureProfiles.apply(request, HttpCaptureProfile.COLLECTION_DIAGNOSTIC);
        List<NetworkLogEvent> events = new ArrayList<>();
        request.networkLogSink = events::add;

        new HttpClientResolver().resolveClient(request, null);

        return events.stream()
                .filter(event -> event.stage() == NetworkLogEventStage.PROXY_SELECT)
                .map(NetworkLogEvent::message)
                .findFirst()
                .orElseThrow();
    }

    private static HttpRuntimeSettings manualProxySettings(boolean proxyEnabled) {
        return manualProxySettings(proxyEnabled, "127.0.0.1");
    }

    private static HttpRuntimeSettings manualProxySettings(boolean proxyEnabled, String proxyHost) {
        return manualProxySettings(proxyEnabled, proxyHost, 8080);
    }

    private static HttpRuntimeSettings manualProxySettings(boolean proxyEnabled, String proxyHost, int proxyPort) {
        return new HttpRuntimeSettings() {
            @Override
            public boolean isProxyEnabled() {
                return proxyEnabled;
            }

            @Override
            public String getProxyMode() {
                return PROXY_MODE_MANUAL;
            }

            @Override
            public String getProxyType() {
                return PROXY_TYPE_HTTP;
            }

            @Override
            public String getProxyHost() {
                return proxyHost;
            }

            @Override
            public int getProxyPort() {
                return proxyPort;
            }
        };
    }

    private static ProxySelector fakeSystemProxySelector() {
        return new ProxySelector() {
            @Override
            public List<Proxy> select(URI uri) {
                return List.of(new Proxy(
                        Proxy.Type.HTTP,
                        InetSocketAddress.createUnresolved("127.0.0.1", 8888)
                ));
            }

            @Override
            public void connectFailed(URI uri, java.net.SocketAddress sa, java.io.IOException ioe) {
            }
        };
    }

    private static boolean hasNetworkInterceptor(OkHttpClient client, Class<?> interceptorType) {
        return client.networkInterceptors().stream().anyMatch(interceptorType::isInstance);
    }
}
