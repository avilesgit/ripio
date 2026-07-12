package com.hackathon.geomap.model;

import java.awt.Color;

/**
 * Representa un punto de reciclaje en el mapa: una coordenada exacta (no un
 * area/poligono) y un radio de activacion en metros. Cuando el jugador esta
 * a una distancia menor o igual a {@code activationRadiusMeters} de
 * {@code location}, se considera que esta "en" el punto (ver
 * ProximityService), lo cual dispara el HUD y habilita la camara.
 */
public class RecyclePoint {

    private final String name;
    private final GeoPoint location;
    private final double activationRadiusMeters;
    private final Color color;

    public RecyclePoint(String name, GeoPoint location, double activationRadiusMeters, Color color) {
        this.name = name;
        this.location = location;
        this.activationRadiusMeters = activationRadiusMeters;
        this.color = color;
    }

    public String getName() {
        return name;
    }

    public GeoPoint getLocation() {
        return location;
    }

    /** Radio de activacion en metros (distancia a la que la camara se habilita). */
    public double getActivationRadiusMeters() {
        return activationRadiusMeters;
    }

    public Color getColor() {
        return color;
    }

    @Override
    public String toString() {
        return name;
    }
}
