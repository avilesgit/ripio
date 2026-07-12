package com.hackathon.geomap.util;

import com.hackathon.geomap.model.GeoPoint;

import java.util.ArrayList;
import java.util.List;

/**
 * Utilidades geograficas puras (sin dependencias de UI), pensadas para que
 * este mismo algoritmo pueda reutilizarse tal cual si mas adelante se porta
 * la logica a una version web (por ejemplo en TypeScript), ya que no depende
 * de JavaFX.
 */
public final class GeoUtils {

    /** Radio medio de la Tierra en metros. */
    private static final double EARTH_RADIUS_M = 6_371_000.0;

    private GeoUtils() {
    }

    /**
     * Convierte un punto geografico a una posicion local en metros (x = este/oeste,
     * z = norte/sur) relativa a un punto de referencia, usando una proyeccion
     * equirectangular simple. Suficientemente precisa para distancias cortas
     * (cientos de metros / pocos kilometros), como las de este demo.
     *
     * @return arreglo {x, z} en metros
     */
    public static double[] toLocalMeters(GeoPoint reference, GeoPoint point) {
        double dLatRad = Math.toRadians(point.getLat() - reference.getLat());
        double dLonRad = Math.toRadians(point.getLon() - reference.getLon());
        double refLatRad = Math.toRadians(reference.getLat());

        double x = dLonRad * Math.cos(refLatRad) * EARTH_RADIUS_M;
        double z = dLatRad * EARTH_RADIUS_M;

        return new double[]{x, z};
    }

    /**
     * Distancia en metros entre dos puntos geograficos (formula de Haversine).
     */
    public static double distanceMeters(GeoPoint a, GeoPoint b) {
        double dLat = Math.toRadians(b.getLat() - a.getLat());
        double dLon = Math.toRadians(b.getLon() - a.getLon());
        double lat1 = Math.toRadians(a.getLat());
        double lat2 = Math.toRadians(b.getLat());

        double h = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.sin(dLon / 2) * Math.sin(dLon / 2) * Math.cos(lat1) * Math.cos(lat2);
        double c = 2 * Math.atan2(Math.sqrt(h), Math.sqrt(1 - h));
        return EARTH_RADIUS_M * c;
    }

    /**
     * Algoritmo de "ray casting" para saber si un punto esta dentro de un poligono
     * definido por una lista de vertices (lat/lon). Funciona directamente en
     * grados porque, para areas pequenas como las de este demo, la distorsion
     * es despreciable.
     */
    public static boolean pointInPolygon(GeoPoint point, List<GeoPoint> polygon) {
        boolean inside = false;
        int n = polygon.size();

        double x = point.getLon();
        double y = point.getLat();

        for (int i = 0, j = n - 1; i < n; j = i++) {
            double xi = polygon.get(i).getLon();
            double yi = polygon.get(i).getLat();
            double xj = polygon.get(j).getLon();
            double yj = polygon.get(j).getLat();

            boolean intersects = ((yi > y) != (yj > y))
                    && (x < (xj - xi) * (y - yi) / (yj - yi) + xi);
            if (intersects) {
                inside = !inside;
            }
        }
        return inside;
    }

    /**
     * Genera un poligono cuadrado (4 vertices) alrededor de un centro, dado un
     * medio-ancho en metros. Sirve para definir rapidamente el "borde" de una
     * zona sin tener que digitar manualmente coordenadas de cada esquina.
     */
    public static List<GeoPoint> buildSquareBoundary(GeoPoint center, double halfSizeMeters) {
        double latDelta = halfSizeMeters / 111_320.0;
        double lonDelta = halfSizeMeters / (111_320.0 * Math.cos(Math.toRadians(center.getLat())));

        List<GeoPoint> boundary = new ArrayList<>();
        boundary.add(new GeoPoint(center.getLat() + latDelta, center.getLon() - lonDelta));
        boundary.add(new GeoPoint(center.getLat() + latDelta, center.getLon() + lonDelta));
        boundary.add(new GeoPoint(center.getLat() - latDelta, center.getLon() + lonDelta));
        boundary.add(new GeoPoint(center.getLat() - latDelta, center.getLon() - lonDelta));
        return boundary;
    }

    /**
     * Genera un poligono circular (aproximado con segmentos) alrededor de un
     * centro, dado un radio en metros. A diferencia de buildSquareBoundary,
     * esto es solo para DIBUJAR en el mapa el radio real de activacion de un
     * RecyclePoint (por ejemplo, los 3 metros); la deteccion de "estoy
     * dentro" la sigue haciendo ProximityService con distanceMeters(), no
     * este poligono.
     */
    public static List<GeoPoint> buildCircleBoundary(GeoPoint center, double radiusMeters, int segments) {
        double latDeltaPerMeter = 1.0 / 111_320.0;
        double lonDeltaPerMeter = 1.0 / (111_320.0 * Math.cos(Math.toRadians(center.getLat())));

        List<GeoPoint> boundary = new ArrayList<>();
        for (int i = 0; i < segments; i++) {
            double angle = 2 * Math.PI * i / segments;
            double dLat = radiusMeters * Math.cos(angle) * latDeltaPerMeter;
            double dLon = radiusMeters * Math.sin(angle) * lonDeltaPerMeter;
            boundary.add(new GeoPoint(center.getLat() + dLat, center.getLon() + dLon));
        }
        return boundary;
    }
}
