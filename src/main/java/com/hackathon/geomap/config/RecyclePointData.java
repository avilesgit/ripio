package com.hackathon.geomap.config;

import com.hackathon.geomap.model.GeoPoint;
import com.hackathon.geomap.model.RecyclePoint;
import java.awt.Color;
import java.util.List;

/**
 * Define los puntos de reciclaje (basureros) usados en el demo.
 *
 * IMPORTANTE - coordenadas APROXIMADAS: estas coordenadas se estimaron
 * triangulando, a partir de las 2 capturas de mapa que se compartieron, la
 * posicion de cada circulo (amarillo/rojo) respecto a lugares de referencia
 * con coordenadas conocidas (Mercado Central de San Salvador, Biblioteca
 * Nacional BINAES, El Tunco Beach, La Bonita Beach Club, Villa Toscana 503).
 * Una captura de pantalla sin cuadricula de coordenadas no permite ubicar un
 * punto con precision de metros (el margen de error real puede ser de
 * decenas de metros) -- para un radio de activacion de 3 metros, estas
 * coordenadas deben verificarse en campo (con GPS del telefono parado sobre
 * el basurero real) y ajustarse aca antes de usarse en produccion.
 */
public final class RecyclePointData {

    private RecyclePointData() {
    }

    private static final Color MARKER_COLOR = new Color(46, 204, 113); // verde reciclaje

    public static List<RecyclePoint> defaultPoints() {
        return List.of(
                // ---- Centro Historico, San Salvador (imagen 1) ----
                new RecyclePoint(
                        "Basurero Mercado Central",
                        new GeoPoint(13.695113, -89.195770),
                        3.0,
                        MARKER_COLOR
                ),
                new RecyclePoint(
                        "Basurero 12a Avenida Norte",
                        new GeoPoint(13.694292, -89.197204),
                        3.0,
                        MARKER_COLOR
                ),

                // ---- Surf City / El Tunco, La Libertad (imagen 2) ----
                new RecyclePoint(
                        "Basurero Calle IB-16S",
                        new GeoPoint(13.495803, -89.382314),
                        3.0,
                        MARKER_COLOR
                ),
                new RecyclePoint(
                        "Basurero La Bonita Beach Club",
                        new GeoPoint(13.493515, -89.383818),
                        3.0,
                        MARKER_COLOR
                ),
                new RecyclePoint(
                        "Basurero Playa El Tunco",
                        new GeoPoint(13.492389, -89.381697),
                        3.0,
                        MARKER_COLOR
                )
        );
    }
}
