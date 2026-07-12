package com.hackathon.geomap.service;

import com.hackathon.geomap.model.GeoPoint;

/**
 * Abstraccion sobre "de donde viene la ubicacion actual del usuario".
 *
 * Esto permite tener varias implementaciones intercambiables:
 *  - {@link IpGeoLocationProvider}: ubicacion real aproximada (por IP), sirve
 *    como fuente "en tiempo real" real de datos.
 *  - {@link SimulatedLocationProvider}: control manual (teclado / teletransporte)
 *    para poder demostrar de forma confiable el ingreso a cada geocerca durante
 *    el hackathon, sin depender de estar fisicamente en El Salvador.
 *
 * Cuando se tenga GPS real (por ejemplo desde un navegador via la Geolocation
 * API al portar esto a web, o un modulo GPS por Bluetooth/Serial), basta con
 * escribir una nueva clase que implemente esta interfaz.
 */
public interface LocationProvider {

    void start();

    void stop();

    GeoPoint getCurrentLocation();

    void addListener(LocationListener listener);
}
