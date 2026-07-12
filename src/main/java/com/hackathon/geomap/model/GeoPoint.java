package com.hackathon.geomap.model;

/**
 * Representa una coordenada geografica simple (latitud, longitud).
 */
public class GeoPoint {

    private final double lat;
    private final double lon;

    public GeoPoint(double lat, double lon) {
        this.lat = lat;
        this.lon = lon;
    }

    public double getLat() {
        return lat;
    }

    public double getLon() {
        return lon;
    }

    @Override
    public String toString() {
        return String.format("(%.6f, %.6f)", lat, lon);
    }
}
