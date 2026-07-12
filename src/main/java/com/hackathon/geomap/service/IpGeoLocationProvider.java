package com.hackathon.geomap.service;

import com.hackathon.geomap.model.GeoPoint;
import org.json.JSONObject;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Proveedor de ubicacion "real" en tiempo real: consulta periodicamente un
 * servicio publico de geolocalizacion por IP (ip-api.com) para obtener una
 * aproximacion de la ubicacion real de la maquina que corre la app.
 *
 * NOTA IMPORTANTE: la geolocalizacion por IP es de precision "a nivel de
 * ciudad" (puede tener error de varios kilometros), por lo que normalmente
 * NO caera dentro de un poligono de geocerca del tamano de un parque o una
 * plaza. Se incluye para cumplir con el requisito de "usar ubicacion en
 * tiempo real" y para mostrarla en pantalla como referencia, pero el
 * recorrido/demo de las geocercas se hace con {@link SimulatedLocationProvider}.
 *
 * Cuando esto se porte a una pagina web, esta clase se puede reemplazar
 * directamente por la API de Geolocation del navegador
 * (navigator.geolocation.watchPosition), que da precision de GPS real.
 */
public class IpGeoLocationProvider implements LocationProvider {

    private static final String ENDPOINT = "http://ip-api.com/json/";
    private static final int POLL_SECONDS = 20;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private final List<LocationListener> listeners = new ArrayList<>();
    private ScheduledExecutorService executor;
    private GeoPoint current;
    private String lastCityInfo = "";

    @Override
    public void start() {
        if (executor != null && !executor.isShutdown()) {
            return;
        }
        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "ip-geo-location-poller");
            t.setDaemon(true);
            return t;
        });
        executor.scheduleAtFixedRate(this::poll, 0, POLL_SECONDS, TimeUnit.SECONDS);
    }

    @Override
    public void stop() {
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    @Override
    public GeoPoint getCurrentLocation() {
        return current;
    }

    @Override
    public void addListener(LocationListener listener) {
        listeners.add(listener);
    }

    public String getLastCityInfo() {
        return lastCityInfo;
    }

    private void poll() {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(ENDPOINT))
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            JSONObject json = new JSONObject(response.body());

            if ("success".equalsIgnoreCase(json.optString("status", "fail"))) {
                double lat = json.getDouble("lat");
                double lon = json.getDouble("lon");
                String city = json.optString("city", "");
                String country = json.optString("country", "");
                lastCityInfo = (city.isEmpty() ? "" : city + ", ") + country;

                current = new GeoPoint(lat, lon);
                for (LocationListener l : listeners) {
                    l.onLocationChanged(current);
                }
            }
        } catch (Exception e) {
            // Falla silenciosa: sin internet, servicio caido, etc. No debe tumbar la demo.
            System.err.println("[IpGeoLocationProvider] No se pudo obtener ubicacion: " + e.getMessage());
        }
    }
}
