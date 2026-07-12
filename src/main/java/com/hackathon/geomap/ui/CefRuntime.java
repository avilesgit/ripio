package com.hackathon.geomap.ui;

import me.friwi.jcefmaven.CefAppBuilder;
import me.friwi.jcefmaven.CefInitializationException;
import me.friwi.jcefmaven.MavenCefAppHandlerAdapter;
import me.friwi.jcefmaven.EnumOS;
import me.friwi.jcefmaven.EnumPlatform;
import org.cef.CefApp;
import org.cef.CefClient;

import javax.swing.Timer;
import java.io.IOException;
import me.friwi.jcefmaven.UnsupportedPlatformException;

/**
 * Arranca y detiene UNA sola vez, para toda la aplicacion, el motor Chromium
 * embebido (JCEF: Java Chromium Embedded Framework).
 *
 * Por que JCEF y no un WebView "puro Java": ningun WebView de este tipo
 * soporto nunca WebGL (no hay planes de agregarlo). Sin WebGL no hay forma
 * de correr una libreria de mapas que soporte de verdad angulo de camara
 * (pitch/bearing) ni edificios/modelos 3D (MapLibre GL JS, Mapbox GL JS,
 * CesiumJS, etc. dependen todas de WebGL). JCEF, en cambio, embebe un
 * Chromium real con GPU/WebGL real.
 *
 * Se usa en modo "windowed" (NO offscreen-rendering): el navegador dibuja en
 * su propia superficie nativa acelerada por GPU, que se envuelve en un
 * java.awt.Canvas y se incrusta directo en un JLayeredPane de Swing (ver
 * MapView). Es el patron oficial y soportado por jcefmaven/java-cef: se
 * probo primero embeber ese mismo Canvas dentro de un SwingNode de JavaFX,
 * pero SwingNode no soporta de forma confiable componentes AWT pesados
 * (heavyweight) -- limitacion conocida y sin resolver de la libreria (ver
 * issue "Provide JavaFX node for JCEF" en chromiumembedded/java-cef,
 * abierto desde 2015) -- por lo que la app completa (ver App.java) ahora es
 * una ventana Swing (JFrame) en vez de una Application de JavaFX.
 */
public final class CefRuntime {

    private static CefRuntime instance;

    private final CefApp cefApp;
    private final CefClient cefClient;
    private Timer messagePumpTimer;

    private CefRuntime() throws IOException, InterruptedException, CefInitializationException, UnsupportedPlatformException {
        CefAppBuilder builder = new CefAppBuilder();

        // Modo "windowed" (no offscreen): el navegador usa su propia
        // ventana/superficie nativa con aceleracion GPU real. Su componente
        // (Canvas) se agrega directo a un JLayeredPane de Swing en MapView.
        builder.getCefSettings().windowless_rendering_enabled = false;

        // Requerido por jcefmaven: nunca usar CefApp.addAppHandler(...)
        // directamente (rompe macOS). Este adaptador vacio es el patron
        // documentado por jcefmaven para plataformas que no necesitan
        // manejo especial de argumentos de arranque.
        builder.setAppHandler(new MavenCefAppHandlerAdapter() {
        });

        // El mapa se carga desde un archivo temporal file://. Por defecto,
        // Chromium bloquea fetch()/XHR desde una pagina file:// hacia OTROS
        // archivos locales (los trata como origenes opacos / CORS). Esto rompe
        // a los loaders de three.js (OBJLoader/MTLLoader) que usan fetch()
        // para leer el .obj/.mtl/textura del modelo 3D. Este flag lo habilita.
        builder.addJcefArgs("--allow-file-access-from-files");

        this.cefApp = builder.build();
        this.cefClient = cefApp.createClient();

        // En Linux, si CEF no quedo configurado con
        // multi_threaded_message_loop (que es el default en Windows/macOS),
        // hay que "bombear" su loop de mensajes a mano o el navegador se
        // queda congelado. Es inofensivo dejarlo activo igual en otras
        // plataformas: si CEF ya tiene su propio hilo de mensajes, estas
        // llamadas adicionales no rompen nada.
        if (EnumPlatform.getCurrentPlatform().getOs() == EnumOS.LINUX) {
            messagePumpTimer = new Timer(10, e -> CefApp.getInstance().doMessageLoopWork(-1L));
            messagePumpTimer.start();
        }
    }

    public static synchronized CefRuntime getInstance() {
        if (instance == null) {
            try {
                instance = new CefRuntime();
            } catch (IOException | InterruptedException | CefInitializationException e) {
                throw new IllegalStateException(
                        "No se pudo inicializar el motor Chromium embebido (JCEF). "
                                + "La primera ejecucion necesita conexion a internet para "
                                + "descargar los binarios nativos de Chromium (unos cientos de MB).",
                        e);
            } catch (Throwable t) {
                // jcefmaven declara varias excepciones chequeadas segun version;
                // este catch generico evita que un cambio de firma rompa el build,
                // pero relanzamos con contexto util para depurar.
                throw new IllegalStateException("Fallo inesperado inicializando JCEF.", t);
            }
        }
        return instance;
    }

    public CefClient getClient() {
        return cefClient;
    }

    /** Debe llamarse una sola vez, al cerrar la aplicacion (ver App.stop()). */
    public synchronized void shutdown() {
        if (messagePumpTimer != null) {
            messagePumpTimer.stop();
        }
        cefClient.dispose();
        cefApp.dispose();
    }
}
