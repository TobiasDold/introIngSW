package com.uem.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Obtiene el tipo de cambio EUR/USD en tiempo real desde un servicio externo.
 *
 * <h2>Solución elegida</h2>
 * <ul>
 *   <li><b>Proveedor:</b> <a href="https://frankfurter.dev">Frankfurter</a>, API REST pública y gratuita
 *       que publica los tipos de referencia del Banco Central Europeo (BCE). No requiere API key,
 *       así que no hay secretos que guardar en el repositorio.</li>
 *   <li><b>Cliente HTTP:</b> {@link HttpClient} del JDK (Java 11+), sin dependencias nuevas.
 *       El JSON se parsea con Jackson, que ya usa el proyecto.</li>
 *   <li><b>Endpoints:</b> primero {@code /v2/rate/EUR/USD}; si falla se prueba el endpoint
 *       {@code /v1/latest} (deprecado pero mantenido). El parser acepta ambos formatos.</li>
 *   <li><b>Caché:</b> el BCE actualiza el tipo una vez al día laborable (~16:00 CET), por lo que se
 *       guarda en memoria durante {@link #DEFAULT_TTL}. Así no se llama a la API en cada búsqueda.</li>
 *   <li><b>Fallos:</b> timeouts cortos; si no hay conexión se lanza {@link ExchangeRateException}
 *       y la vista muestra solo euros. Si había un valor en caché caducado, se reutiliza.</li>
 * </ul>
 */
public class ExchangeRateService {

    private static final Logger log = LoggerFactory.getLogger(ExchangeRateService.class);

    public static final List<String> DEFAULT_ENDPOINTS = List.of(
            "https://api.frankfurter.dev/v2/rate/EUR/USD",
            "https://api.frankfurter.dev/v1/latest?base=EUR&symbols=USD"
    );

    public static final Duration DEFAULT_TTL = Duration.ofMinutes(30);
    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final HttpClient client;
    private final List<String> endpoints;
    private final Duration ttl;
    private final Clock clock;

    private ExchangeRate cached;
    private Instant cachedAt;

    public ExchangeRateService() {
        this(HttpClient.newBuilder()
                        .connectTimeout(TIMEOUT)
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .build(),
                DEFAULT_ENDPOINTS, DEFAULT_TTL, Clock.systemUTC());
    }

    /** Constructor para tests: permite inyectar cliente, endpoints, TTL y reloj. */
    public ExchangeRateService(HttpClient client, List<String> endpoints, Duration ttl, Clock clock) {
        this.client = client;
        this.endpoints = List.copyOf(endpoints);
        this.ttl = ttl;
        this.clock = clock;
    }

    /**
     * Devuelve el tipo EUR/USD actual (de caché si no ha caducado).
     * Es bloqueante: llamarlo fuera del hilo de Swing (EDT).
     *
     * @throws ExchangeRateException si ningún endpoint responde y no hay valor previo en caché
     */
    public synchronized ExchangeRate getEurToUsd() throws ExchangeRateException {
        Instant now = clock.instant();
        if (cached != null && now.isBefore(cachedAt.plus(ttl))) {
            return cached;
        }

        ExchangeRateException lastError = null;
        for (String url : endpoints) {
            try {
                ExchangeRate fresh = fetch(url);
                cached = fresh;
                cachedAt = now;
                log.info("EUR/USD = {} ({}) from {}", fresh.rate(), fresh.date(), url);
                return fresh;
            } catch (ExchangeRateException e) {
                log.warn("Exchange rate endpoint failed: {} -> {}", url, e.getMessage());
                lastError = e;
            }
        }

        if (cached != null) { // mejor un tipo algo antiguo que ninguno
            log.warn("Using stale exchange rate from {}", cachedAt);
            return cached;
        }
        throw new ExchangeRateException("No exchange rate service available", lastError);
    }

    private ExchangeRate fetch(String url) throws ExchangeRateException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(TIMEOUT)
                .header("Accept", "application/json")
                .GET()
                .build();
        try {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new ExchangeRateException("HTTP " + response.statusCode());
            }
            return parse(response.body(), url);
        } catch (IOException e) {
            throw new ExchangeRateException("I/O error: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ExchangeRateException("Interrupted", e);
        }
    }

    /**
     * Extrae el tipo de cambio del JSON. Admite los dos formatos de Frankfurter:
     * <pre>
     * v2: {"date":"2026-12-04","base":"EUR","quote":"USD","rate":1.0842}
     * v1: {"amount":1.0,"base":"EUR","date":"2026-12-04","rates":{"USD":1.0842}}
     * </pre>
     */
    static ExchangeRate parse(String json, String source) throws ExchangeRateException {
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode rateNode = root.has("rate") ? root.get("rate") : root.path("rates").path("USD");
            if (!rateNode.isNumber()) {
                throw new ExchangeRateException("USD rate not found in response");
            }
            String date = root.hasNonNull("date") ? root.get("date").asText() : null;
            return new ExchangeRate(rateNode.asDouble(), date, source);
        } catch (IOException e) {
            throw new ExchangeRateException("Invalid JSON: " + e.getMessage(), e);
        } catch (IllegalArgumentException e) {
            throw new ExchangeRateException(e.getMessage(), e);
        }
    }
}
