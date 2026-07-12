package com.hackathon.geomap;

import com.hackathon.geomap.config.RecyclePointData;
import com.hackathon.geomap.model.RecyclePoint;
import com.hackathon.geomap.persistence.GeoMapDatabase;
import com.hackathon.geomap.service.ProximityService;
import com.hackathon.geomap.service.IpGeoLocationProvider;
import com.hackathon.geomap.service.SimulatedLocationProvider;
import com.hackathon.geomap.ui.CefRuntime;
import com.hackathon.geomap.ui.MapView;

import javax.swing.JFrame;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;

/**
 * Punto de entrada de la demo.
 *
 * Es una aplicacion Swing (JFrame) y no JavaFX: ver la nota en
 * MapView/CefRuntime sobre por que JCEF no se puede embeber de forma
 * confiable dentro de un SwingNode de JavaFX.
 *
 * Controles:
 *  - Flechas / WASD: mueve el marcador (modo manual / simulado).
 *  - Combo + boton "Ir": teletransporta el marcador a un punto de reciclaje
 *    (util para demostrar la activacion de la camara al instante, sin tener
 *    que caminar los 3 metros reales).
 *  - Checkbox "Usar ubicacion real": activa un proveedor de ubicacion real
 *    aproximada por IP, que se muestra en el HUD (no mueve el marcador,
 *    ya que su precision -- tipicamente kilometros -- no alcanza ni de
 *    lejos para caer dentro del radio de 3m de un punto de reciclaje;
 *    ver IpGeoLocationProvider para el detalle).
 */
public class App {

    private static final double MOVE_STEP_DEGREES = 0.00006; // ~ 6-7 metros por pulsacion

    private IpGeoLocationProvider ipGeoLocationProvider;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new App().start());
    }

    private void start() {
        // XAMPP/MySQL es la fuente de verdad para puntos, recompensas,
        // historial de selfies y canjes.
        GeoMapDatabase database = new GeoMapDatabase();
        database.initialize(RecyclePointData.defaultPoints());
        List<RecyclePoint> points = database.loadPoints();

        MapView mapView = new MapView(points, database);
        ProximityService proximityService = new ProximityService(points);
        SimulatedLocationProvider simulatedProvider = new SimulatedLocationProvider(points.get(0).getLocation());
        ipGeoLocationProvider = new IpGeoLocationProvider();

        // Ubicacion inicial: centrado en el primer punto para que la demo
        // arranque mostrando algo relevante en pantalla.
        mapView.centerOn(points.get(0).getLocation());
        mapView.updatePlayerPosition(simulatedProvider.getCurrentLocation());
        proximityService.evaluate(simulatedProvider.getCurrentLocation());

        simulatedProvider.addListener(location -> {
            SwingUtilities.invokeLater(() -> mapView.updatePlayerPosition(location));
            proximityService.evaluate(location);
        });

        proximityService.setOnPointEnter(point -> SwingUtilities.invokeLater(() -> mapView.showPointEnteredOverlay(point)));
        proximityService.setOnPointExit(point -> SwingUtilities.invokeLater(mapView::hidePointOverlay));

        mapView.setTeleportHandler(point -> {
            simulatedProvider.teleportTo(point.getLocation());
            mapView.centerOn(point.getLocation());
        });

        ipGeoLocationProvider.addListener(location ->
                SwingUtilities.invokeLater(() -> mapView.updateRealLocationDisplay(location)));

        mapView.setUseRealLocationChangeHandler(isSelected -> {
            if (isSelected) {
                ipGeoLocationProvider.start();
            } else {
                ipGeoLocationProvider.stop();
            }
        });

        // WASD / flechas mientras el foco esta sobre el mapa embebido
        // (el 99% del tiempo): el navegador de JCEF es una ventana nativa
        // pesada, asi que las teclas nunca llegan a la cola de eventos de
        // AWT/Swing. MapView las captura con un CefKeyboardHandler y las
        // reenvia aca.
        mapView.setMovementHandler(simulatedProvider::nudge);

        // Respaldo por si el foco de teclado esta sobre algun control Swing
        // del HUD (por ejemplo justo despues de tocar el checkbox o un
        // boton) en vez de sobre el navegador embebido.
        bindMovementKey(mapView, KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0), () -> simulatedProvider.nudge(MOVE_STEP_DEGREES, 0));
        bindMovementKey(mapView, KeyStroke.getKeyStroke(KeyEvent.VK_W, 0), () -> simulatedProvider.nudge(MOVE_STEP_DEGREES, 0));
        bindMovementKey(mapView, KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), () -> simulatedProvider.nudge(-MOVE_STEP_DEGREES, 0));
        bindMovementKey(mapView, KeyStroke.getKeyStroke(KeyEvent.VK_S, 0), () -> simulatedProvider.nudge(-MOVE_STEP_DEGREES, 0));
        bindMovementKey(mapView, KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, 0), () -> simulatedProvider.nudge(0, -MOVE_STEP_DEGREES));
        bindMovementKey(mapView, KeyStroke.getKeyStroke(KeyEvent.VK_A, 0), () -> simulatedProvider.nudge(0, -MOVE_STEP_DEGREES));
        bindMovementKey(mapView, KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, 0), () -> simulatedProvider.nudge(0, MOVE_STEP_DEGREES));
        bindMovementKey(mapView, KeyStroke.getKeyStroke(KeyEvent.VK_D, 0), () -> simulatedProvider.nudge(0, MOVE_STEP_DEGREES));

        JFrame frame = new JFrame("GeoMap Demo - El Salvador (Hackathon)");
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                stop();
                frame.dispose();
                System.exit(0);
            }
        });
        frame.add(mapView);
        frame.setSize(1100, 750);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);

        mapView.requestFocusInWindow();
    }

    private void bindMovementKey(MapView mapView, KeyStroke keyStroke, Runnable action) {
        String actionKey = "move-" + keyStroke;
        mapView.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(keyStroke, actionKey);
        mapView.getActionMap().put(actionKey, new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                action.run();
            }
        });
    }

    private void stop() {
        if (ipGeoLocationProvider != null) {
            ipGeoLocationProvider.stop();
        }
        // Cierra ordenadamente el Chromium embebido (JCEF).
        CefRuntime.getInstance().shutdown();
    }
}
