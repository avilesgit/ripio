package com.hackathon.geomap.service;

import com.hackathon.geomap.model.GeoPoint;
import com.hackathon.geomap.model.RecyclePoint;
import com.hackathon.geomap.util.GeoUtils;

import java.util.List;
import java.util.function.Consumer;

/**
 * Servicio de proximidad: dado un listado de puntos de reciclaje, evalua si
 * la ubicacion actual cae dentro del radio de activacion de alguno de ellos
 * (en vez de "dentro de un poligono", como hacia el antiguo GeoFenceService
 * basado en AreaZone), y notifica cuando el usuario entra o sale del radio
 * de un punto (evitando disparar el mismo evento repetidamente mientras se
 * permanece dentro).
 *
 * Si la ubicacion cae dentro del radio de mas de un punto a la vez, se
 * queda con el mas cercano.
 */
public class ProximityService {

    private final List<RecyclePoint> points;
    private RecyclePoint currentPoint;

    private Consumer<RecyclePoint> onPointEnter;
    private Consumer<RecyclePoint> onPointExit;

    public ProximityService(List<RecyclePoint> points) {
        this.points = points;
    }

    public void setOnPointEnter(Consumer<RecyclePoint> onPointEnter) {
        this.onPointEnter = onPointEnter;
    }

    public void setOnPointExit(Consumer<RecyclePoint> onPointExit) {
        this.onPointExit = onPointExit;
    }

    public RecyclePoint getCurrentPoint() {
        return currentPoint;
    }

    /**
     * Evalua una nueva ubicacion contra todos los puntos y dispara los
     * callbacks de entrada/salida si corresponde.
     */
    public void evaluate(GeoPoint location) {
        RecyclePoint nearestMatch = null;
        double nearestDistance = Double.MAX_VALUE;

        for (RecyclePoint point : points) {
            double distance = GeoUtils.distanceMeters(location, point.getLocation());
            if (distance <= point.getActivationRadiusMeters() && distance < nearestDistance) {
                nearestMatch = point;
                nearestDistance = distance;
            }
        }

        if (nearestMatch != currentPoint) {
            if (currentPoint != null && onPointExit != null) {
                onPointExit.accept(currentPoint);
            }
            if (nearestMatch != null && onPointEnter != null) {
                onPointEnter.accept(nearestMatch);
            }
            currentPoint = nearestMatch;
        }
    }
}
