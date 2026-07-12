package com.hackathon.geomap.service;

import com.hackathon.geomap.model.GeoPoint;

/**
 * Se invoca cada vez que la ubicacion actual cambia.
 */
@FunctionalInterface
public interface LocationListener {
    void onLocationChanged(GeoPoint newLocation);
}
