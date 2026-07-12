package com.hackathon.geomap.service;

import com.hackathon.geomap.model.GeoPoint;

import java.util.ArrayList;
import java.util.List;

/**
 * Proveedor de ubicacion controlado manualmente: se mueve con las teclas de
 * flecha / WASD (ver App.java) o se "teletransporta" al centro de una zona
 * con los botones del panel. Es el que impulsa al marcador del jugador en
 * el mapa 3D, para poder demostrar de forma 100% confiable el ingreso y
 * salida de cada geocerca durante la presentacion, sin depender de la
 * precision real del GPS/IP.
 */
public class SimulatedLocationProvider implements LocationProvider {

    private GeoPoint current;
    private final List<LocationListener> listeners = new ArrayList<>();

    public SimulatedLocationProvider(GeoPoint initial) {
        this.current = initial;
    }

    @Override
    public void start() {
        // No requiere hilo de fondo: el movimiento lo dispara la UI (teclado/botones).
    }

    @Override
    public void stop() {
        // No-op
    }

    @Override
    public GeoPoint getCurrentLocation() {
        return current;
    }

    @Override
    public void addListener(LocationListener listener) {
        listeners.add(listener);
    }

    /**
     * Mueve la ubicacion actual sumando pequenos deltas de grados (usado por
     * las teclas de movimiento).
     */
    public void nudge(double deltaLatDeg, double deltaLonDeg) {
        current = new GeoPoint(current.getLat() + deltaLatDeg, current.getLon() + deltaLonDeg);
        notifyListeners();
    }

    /**
     * Salta directamente a una coordenada (usado por los botones "Ir a la zona X").
     */
    public void teleportTo(GeoPoint point) {
        current = point;
        notifyListeners();
    }

    private void notifyListeners() {
        for (LocationListener l : listeners) {
            l.onLocationChanged(current);
        }
    }
}
