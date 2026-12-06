package com.uem.service;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** Tests del servicio de tipo de cambio contra un servidor HTTP local (sin depender de Internet). */
class ExchangeRateServiceTest {

    private static final String V2_JSON = "{\"date\":\"2026-12-04\",\"base\":\"EUR\",\"quote\":\"USD\",\"rate\":1.0842}";
    private static final String V1_JSON = "{\"amount\":1.0,\"base\":\"EUR\",\"date\":\"2026-12-04\",\"rates\":{\"USD\":1.1}}";

    private HttpServer server;
    private final AtomicInteger v2Calls = new AtomicInteger();
    private String baseUrl;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v2", ex -> {
            v2Calls.incrementAndGet();
            respond(ex, 200, V2_JSON);
        });
        server.createContext("/v1", ex -> respond(ex, 200, V1_JSON));
        server.createContext("/down", ex -> respond(ex, 503, "{}"));
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private static void respond(com.sun.net.httpserver.HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private ExchangeRateService service(List<String> paths, Clock clock) {
        List<String> urls = paths.stream().map(p -> baseUrl + p).toList();
        return new ExchangeRateService(HttpClient.newHttpClient(), urls, Duration.ofMinutes(30), clock);
    }

    @Test
    void parsesV2Format() throws Exception {
        ExchangeRate r = ExchangeRateService.parse(V2_JSON, "x");
        assertEquals(1.0842, r.rate(), 1e-9);
        assertEquals("2026-12-04", r.date());
    }

    @Test
    void parsesV1Format() throws Exception {
        assertEquals(1.1, ExchangeRateService.parse(V1_JSON, "x").rate(), 1e-9);
    }

    @Test
    void rejectsResponseWithoutRate() {
        assertThrows(ExchangeRateException.class, () -> ExchangeRateService.parse("{\"rates\":{}}", "x"));
        assertThrows(ExchangeRateException.class, () -> ExchangeRateService.parse("not json", "x"));
        assertThrows(ExchangeRateException.class, () -> ExchangeRateService.parse("{\"rate\":0}", "x"));
    }

    @Test
    void convertsEurToUsd() {
        assertEquals(108.42, new ExchangeRate(1.0842, null, "x").toUsd(100), 1e-9);
    }

    @Test
    void fallsBackToSecondEndpoint() throws Exception {
        ExchangeRate r = service(List.of("/down", "/v1"), Clock.systemUTC()).getEurToUsd();
        assertEquals(1.1, r.rate(), 1e-9);
    }

    @Test
    void cachesWithinTtl() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-07T10:00:00Z"));
        ExchangeRateService s = service(List.of("/v2"), clock);

        s.getEurToUsd();
        s.getEurToUsd();
        assertEquals(1, v2Calls.get(), "second call must be served from cache");

        clock.now = clock.now.plus(Duration.ofMinutes(31));
        s.getEurToUsd();
        assertEquals(2, v2Calls.get(), "expired cache must call the API again");
    }

    @Test
    void throwsWhenAllEndpointsFail() {
        assertThrows(ExchangeRateException.class,
                () -> service(List.of("/down"), Clock.systemUTC()).getEurToUsd());
    }

    /** Reloj controlable para probar la caducidad de la caché. */
    private static final class MutableClock extends Clock {
        Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
