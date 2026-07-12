package com.hackathon.geomap.ui;

import com.hackathon.geomap.model.RecyclePoint;
import com.hackathon.geomap.model.Reward;
import com.hackathon.geomap.persistence.GeoMapDatabase;
import com.hackathon.geomap.model.GeoPoint;
import com.hackathon.geomap.util.GeoUtils;

import org.cef.CefClient;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.browser.CefMessageRouter;
import org.cef.callback.CefQueryCallback;
import org.cef.handler.CefKeyboardHandler;
import org.cef.handler.CefLoadHandlerAdapter;
import org.cef.handler.CefMessageRouterHandlerAdapter;
import org.cef.misc.BoolRef;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Image;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.geom.Area;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import java.awt.event.KeyEvent;

/**
 * Vista principal del mapa: un mapa real (OpenStreetMap, renderizado con
 * MapLibre GL JS sobre vector tiles de OpenFreeMap) con los puntos de
 * reciclaje dibujados como marcadores + un circulo a escala real con su
 * radio de activacion (ver RecyclePoint / ProximityService), edificios
 * reales en 3D, un marcador para el jugador, y un HUD en Swing superpuesto
 * (mision, boton de camara, contador de puntos y menu) sobre el navegador.
 *
 * ==================== De donde sale la pagina que se carga en JCEF ====================
 * El HTML del mapa YA NO se arma con un String gigante en Java: vive como
 * archivo estatico en src/main/resources/web/index.html (ver esa carpeta
 * tambien para las imagenes del HUD en web/images y el modelo 3D en
 * web/models). writeMapHtmlToTempFile() simplemente:
 *   1. Lee index.html del classpath tal cual.
 *   2. Reemplaza SOLO dos variables dentro de ese texto: los datos de los
 *      puntos de reciclaje (__RECYCLE_DATA_JSON__) y el modelo 3D en base64
 *      (__GLB_BASE64__) -- el resto de la pagina (estilo del mapa, zoom,
 *      logica de three.js, etc.) es fijo y vive en el propio index.html.
 *   3. Escribe el resultado a un archivo temporal y lo carga en JCEF.
 * El archivo temporal sigue siendo necesario porque esas dos variables
 * cambian en tiempo de ejecucion (los puntos vienen de RecyclePointData /
 * App.java) y porque JCEF necesita una URL real (file://) para cargar.
 *
 * ==================== Por que JCEF (Chromium real) en vez de WebView ====================
 * Ningun WebView "puro Java" (WebKit propio de Oracle en JavaFX, o su
 * equivalente) soporta WebGL, y no hay planes de agregarlo. Sin WebGL no
 * existe forma de correr una libreria de mapas que soporte de verdad angulo
 * de camara (pitch/bearing) ni modelos/edificios 3D: MapLibre GL JS, Mapbox
 * GL JS y CesiumJS dependen todas de WebGL para renderizar. Por eso el mapa
 * corre dentro de un Chromium real embebido via JCEF (ver CefRuntime).
 *
 * ==================== Por que esta vista es Swing puro (JPanel) y no JavaFX ====================
 * Se intento embeber el navegador JCEF (tanto en modo "windowed" como en
 * modo OSR con el renderer por defecto) dentro de un SwingNode de JavaFX, y
 * en ambos casos el navegador no llegaba a pintarse. La razon: el
 * componente que expone JCEF (browser.getUIComponent()) es SIEMPRE un
 * componente AWT pesado (heavyweight) -- un java.awt.Canvas en modo
 * windowed, o un GLCanvas via JOGL en modo OSR con su renderer por defecto
 * -- y SwingNode NO soporta de forma confiable componentes heavyweight. Esta
 * es una limitacion conocida y sin resolver de la libreria (ver el issue
 * "Provide JavaFX node for JCEF" en chromiumembedded/java-cef, abierto
 * desde 2015). Ademas, la API PUBLICA de jcefmaven no expone forma alguna
 * de reemplazar ese renderer por uno propio (CefClient no tiene
 * addRenderHandler, y CefBrowser no expone sendMouseEvent/wasResized fuera
 * de clases internas package-private) -- solo el fork de JetBrains lo
 * permite, y solo parchando el codigo fuente se puede cambiar a un
 * GLJPanel (lightweight) en modo OSR.
 *
 * La solucion soportada y usada por TODOS los ejemplos oficiales de
 * jcefmaven es: nada de SwingNode, nada de JavaFX. El navegador (modo
 * "windowed", el mas simple y con mejor rendimiento) se agrega directo a
 * un JLayeredPane de Swing junto con el HUD, y todo ese JLayeredPane ES la
 * ventana de la aplicacion (ver App.java, que ahora es un JFrame en vez de
 * una Application de JavaFX).
 *
 * Cada RecyclePoint se dibuja como un marcador (circulo de color, igual que
 * los circulos pintados a mano sobre las capturas de referencia) mas un
 * circulo GeoJSON a escala real con su radio de activacion, directamente
 * sobre la fuente vectorial del mapa: al ser una capa MAS del mismo mapa (no
 * un overlay 2D dibujado aparte encima), se "moldea" con el mapa
 * automaticamente bajo cualquier pan/zoom/rotacion/inclinacion. La deteccion
 * real de "el jugador esta a menos de 3m" la hace ProximityService en Java
 * (GeoUtils.distanceMeters), no este dibujo -- el circulo es solo visual.
 *
 * ==================== HUD: posicion y funcion de cada boton ====================
 *  - mission_button (arriba a la izquierda): etiqueta con la mision actual de
 *    reciclaje; se rellena con la siguiente al completarse (ver setMission).
 *  - camara_button (arriba en medio): SOLO visible cuando el jugador esta a
 *    menos de 3m de un punto de reciclaje (ver showPointEnteredOverlay /
 *    hidePointOverlay); al presionarlo abre la camara para la selfie y
 *    otorga los puntos de ese punto de reciclaje.
 *  - coin (arriba a la derecha): a su izquierda muestra el contador de
 *    puntos ganados por reciclar.
 *  - logo3.0 (abajo en medio): abre/cierra el menu (fondo menu.png) con 3
 *    pestanas -- Registro (historial de puntos ganados por selfie), Mapa
 *    (mirar/teletransportar la camara a los puntos de reciclaje) y Tienda
 *    (con el grafico shop_button, para canjear puntos por descuentos).
 */
public class MapView extends JPanel {

    // ~ 6-7 metros por pulsacion (mismo valor que usaba App.java para los
    // key bindings de Swing que este handler de teclado a nivel de CEF reemplaza).
    private static final double MOVE_STEP_DEGREES = 0.00006;

    private final List<RecyclePoint> points;
    private final GeoMapDatabase database;
    private final List<Reward> rewards;

    private volatile CefBrowser browser;
    private volatile boolean mapReady = false;
    private final List<Runnable> pendingActions = new ArrayList<>();

    private GeoPoint referencePoint;
    private GeoPoint lastKnownLocation;

    // Handler que App.java conecta a SimulatedLocationProvider.nudge(...), para
    // que WASD siga pasando por el flujo normal (ProximityService.evaluate, HUD, etc).
    private BiConsumer<Double, Double> movementHandler = (deltaLat, deltaLon) -> {
    };

    // ---- HUD (Swing, superpuesto sobre el navegador dentro del mismo
    // JLayeredPane) ----
    private JPanel missionPanel;
    private JLabel missionTextLabel;

    private JButton cameraHudButton;
    private RecyclePoint currentPoint;

    private JPanel coinPanel;
    private JLabel coinCountLabel;
    private int earnedPoints = 0;

    private JButton menuButton;
    private JPanel menuOverlay;

    private JTextArea registroArea;
    private final List<String> visitLog = new ArrayList<>();

    private JLabel realLocationLabel;

    private Runnable relayoutHud = () -> {
    };

    private Consumer<RecyclePoint> teleportHandler = point -> {
    };
    private Consumer<Boolean> useRealLocationChangeHandler = selected -> {
    };

    public MapView(List<RecyclePoint> points, GeoMapDatabase database) {
        super(new BorderLayout());
        this.points = points;
        this.database = database;
        this.rewards = database.loadRewards();
        this.visitLog.addAll(database.loadActivityLog());
        this.earnedPoints = database.getBalance();
        buildContent();
        setFocusable(true);
    }

    // navegador + HUD, todo Swing

    private void buildContent() {
        CefClient client = CefRuntime.getInstance().getClient();

        String fileUrl = writeMapHtmlToTempFile();
        CefBrowser cefBrowser = client.createBrowser(fileUrl, false, false);
        this.browser = cefBrowser;

        CefMessageRouter router = CefMessageRouter.create();
        router.addHandler(new CefMessageRouterHandlerAdapter() {
            @Override
            public boolean onQuery(CefBrowser br, CefFrame frame, long queryId,
                                   String request, boolean persistent, CefQueryCallback callback) {
                if (br != cefBrowser) {
                    return false;
                }
                handleHtmlHudAction(request);
                callback.success("");
                return true;
            }
        }, true);
        client.addMessageRouter(router);

        client.addLoadHandler(new CefLoadHandlerAdapter() {
            @Override
            public void onLoadingStateChange(CefBrowser br, boolean isLoading, boolean canGoBack, boolean canGoForward) {
                if (br == cefBrowser && !isLoading) {
                    mapReady = true;
                    List<Runnable> toRun;
                    synchronized (pendingActions) {
                        toRun = new ArrayList<>(pendingActions);
                        pendingActions.clear();
                    }
                    toRun.forEach(Runnable::run);
                    cefBrowser.executeJavaScript(
                            "window.geoHud.setPoints(" + earnedPoints + ");"
                            + "window.geoHud.setLog(\"" + escapeJs(String.join("\n", visitLog)) + "\");",
                            cefBrowser.getURL(), 0);
                }
            }
        });

        // ==================== Por que WASD se captura aca, y no con KeyboardFocusManager/Swing key bindings ====================
        // El navegador de JCEF corre en modo "windowed": su componente
        // (browser.getUIComponent()) es una ventana nativa PESADA propia
        // (un Canvas/HWND/X11 window real de Chromium), no un componente
        // Swing dibujado por el toolkit de Java. En cuanto el usuario hace
        // click sobre el mapa, el foco de teclado del sistema operativo
        // queda en ESA ventana nativa, y Chromium le entrega las teclas
        // directo al SO -- nunca pasan por la cola de eventos de AWT. Por
        // eso ni un KeyEventDispatcher global de KeyboardFocusManager ni un
        // key binding de Swing (WHEN_IN_FOCUSED_WINDOW) llegan a dispararse
        // mientras el foco esta sobre el mapa (que es el 99% del tiempo).
        // La forma correcta y soportada de leer teclado con JCEF en modo
        // windowed es CefKeyboardHandler: CEF intercepta el evento nativo
        // ANTES de que Chromium lo procese y se lo reporta a Java igual.
        client.addKeyboardHandler(new CefKeyboardHandler() {
            @Override
            public boolean onPreKeyEvent(CefBrowser br, CefKeyEvent event, BoolRef isKeyboardShortcut) {
                return false;
            }

            @Override
            public boolean onKeyEvent(CefBrowser br, CefKeyEvent event) {
                if (event.type != CefKeyEvent.EventType.KEYEVENT_KEYDOWN
                        && event.type != CefKeyEvent.EventType.KEYEVENT_RAWKEYDOWN) {
                    return false;
                }
                switch (event.windows_key_code) {
                    case KeyEvent.VK_W:
                    case KeyEvent.VK_UP:
                        movementHandler.accept(MOVE_STEP_DEGREES, 0.0);
                        return true;
                    case KeyEvent.VK_S:
                    case KeyEvent.VK_DOWN:
                        movementHandler.accept(-MOVE_STEP_DEGREES, 0.0);
                        return true;
                    case KeyEvent.VK_A:
                    case KeyEvent.VK_LEFT:
                        movementHandler.accept(0.0, -MOVE_STEP_DEGREES);
                        return true;
                    case KeyEvent.VK_D:
                    case KeyEvent.VK_RIGHT:
                        movementHandler.accept(0.0, MOVE_STEP_DEGREES);
                        return true;
                    default:
                        return false;
                }
            }
        });

        Component browserComponent = cefBrowser.getUIComponent();

        JLayeredPane layeredPane = new JLayeredPane();
        layeredPane.setLayout(null);
        layeredPane.add(browserComponent, JLayeredPane.DEFAULT_LAYER);

        missionPanel = buildMissionPanel();
        layeredPane.add(missionPanel, JLayeredPane.PALETTE_LAYER);

        coinPanel = buildCoinPanel();
        layeredPane.add(coinPanel, JLayeredPane.PALETTE_LAYER);

        cameraHudButton = buildCameraButton();
        cameraHudButton.setVisible(false);
        layeredPane.add(cameraHudButton, JLayeredPane.PALETTE_LAYER);

        menuButton = buildMenuButton();
        layeredPane.add(menuButton, JLayeredPane.PALETTE_LAYER);

        menuOverlay = buildMenuOverlay();
        menuOverlay.setVisible(false);
        layeredPane.add(menuOverlay, JLayeredPane.MODAL_LAYER);

        // El HUD funcional esta dentro de index.html. Mantener estos controles
        // Swing ocultos evita mezclar componentes ligeros con Chromium.
        missionPanel.setVisible(false);
        coinPanel.setVisible(false);
        cameraHudButton.setVisible(false);
        menuButton.setVisible(false);

        Runnable relayout = () -> {
            int w = layeredPane.getWidth();
            int h = layeredPane.getHeight();
            browserComponent.setBounds(0, 0, w, h);

            missionPanel.setSize(missionPanel.getPreferredSize());
            missionPanel.setLocation(12, 12);

            coinPanel.setSize(coinPanel.getPreferredSize());
            coinPanel.setLocation(w - coinPanel.getWidth() - 12, 12);

            cameraHudButton.setSize(cameraHudButton.getPreferredSize());
            cameraHudButton.setLocation((w - cameraHudButton.getWidth()) / 2, 12);

            menuButton.setSize(menuButton.getPreferredSize());
            menuButton.setLocation((w - menuButton.getWidth()) / 2, h - menuButton.getHeight() - 12);

            menuOverlay.setSize(menuOverlay.getPreferredSize());
            menuOverlay.setLocation(Math.max(0, (w - menuOverlay.getWidth()) / 2),
                    Math.max(0, (h - menuOverlay.getHeight()) / 2));

            // El navegador es un Canvas heavyweight. Reservarle huecos para el
            // HUD evita que el compositor nativo de Chromium pueda redibujar
            // encima de los componentes Swing aunque actualice el mapa.
            updateBrowserHudCutout(browserComponent);
        };
        this.relayoutHud = relayout;
        layeredPane.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                relayout.run();
            }
        });

        add(layeredPane, BorderLayout.CENTER);

        // El JLayeredPane recien tiene tamano una vez que Swing hace layout;
        // forzamos un primer acomodo cuando ya tenga dimensiones.
        SwingUtilities.invokeLater(relayout);

        // Chromium puede cambiar el z-order de su Canvas mientras recompone
        // un frame. Conservamos el HUD al frente y renovamos el recorte para
        // cualquier cambio de visibilidad (por ejemplo, el botón de cámara).
        Timer hudAntiFlickerTimer = new Timer(200, e -> {
            updateBrowserHudCutout(browserComponent);
            layeredPane.moveToFront(missionPanel);
            missionPanel.repaint();
            layeredPane.moveToFront(coinPanel);
            coinPanel.repaint();
            if (cameraHudButton.isVisible()) {
                layeredPane.moveToFront(cameraHudButton);
                cameraHudButton.repaint();
            }
            layeredPane.moveToFront(menuButton);
            menuButton.repaint();
            if (menuOverlay.isVisible()) {
                layeredPane.moveToFront(menuOverlay);
                menuOverlay.repaint();
            }
        });
        // No se inicia: el repintado forzado cada 200 ms era la causa del
        // parpadeo al combinar Swing con el Canvas nativo de Chromium.
    }

    /**
     * Impide físicamente que el Canvas nativo del navegador pinte en las
     * zonas ocupadas por el HUD. JLayeredPane por sí solo no basta cuando se
     * mezclan componentes heavyweight (JCEF) y lightweight (Swing).
     */
    private void updateBrowserHudCutout(Component browserComponent) {
        Area cutout = new Area();
        addVisibleHudBounds(cutout, missionPanel);
        addVisibleHudBounds(cutout, coinPanel);
        addVisibleHudBounds(cutout, cameraHudButton);
        addVisibleHudBounds(cutout, menuButton);
        addVisibleHudBounds(cutout, menuOverlay);
        Shape shape = cutout.isEmpty() ? null : cutout;
        browserComponent.setMixingCutoutShape(shape);
    }

    private static void addVisibleHudBounds(Area cutout, JComponent component) {
        if (component != null && component.isVisible() && component.getWidth() > 0 && component.getHeight() > 0) {
            cutout.add(new Area(new Rectangle(component.getX(), component.getY(),
                    component.getWidth(), component.getHeight())));
        }
    }

    // ==================== Carga de imagenes del HUD (src/main/resources/web/images) ====================

    private static final String IMAGES_RESOURCE_DIR = "/web/images";

    private static ImageIcon loadIcon(String fileName) {
        URL url = MapView.class.getResource(IMAGES_RESOURCE_DIR + "/" + fileName);
        if (url == null) {
            throw new IllegalStateException("No se encontro la imagen del HUD en el classpath: "
                    + IMAGES_RESOURCE_DIR + "/" + fileName);
        }
        return new ImageIcon(url);
    }

    private static ImageIcon loadIcon(String fileName, int width, int height) {
        Image scaled = loadIcon(fileName).getImage().getScaledInstance(width, height, Image.SCALE_SMOOTH);
        return new ImageIcon(scaled);
    }

    private static JButton buildIconButton(ImageIcon icon) {
        JButton button = new JButton(icon);
        button.setBorderPainted(false);
        button.setContentAreaFilled(false);
        button.setFocusPainted(false);
        button.setOpaque(false);
        button.setMargin(new java.awt.Insets(0, 0, 0, 0));
        return button;
    }

    // ==================== mission_button: arriba a la izquierda ====================

    private JPanel buildMissionPanel() {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.X_AXIS));

        JLabel icon = new JLabel(loadIcon("mission_button.png", 48, 48));

        missionTextLabel = new JLabel(missionHtml("Acercate a un punto de reciclaje"));
        missionTextLabel.setForeground(Color.WHITE);
        missionTextLabel.setOpaque(true);
        missionTextLabel.setBackground(new Color(0, 0, 0, 140));
        missionTextLabel.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));

        panel.add(icon);
        panel.add(Box.createHorizontalStrut(6));
        panel.add(missionTextLabel);
        panel.setSize(panel.getPreferredSize());
        return panel;
    }

    private static String missionHtml(String text) {
        return "<html><div style='width:190px;'>" + text + "</div></html>";
    }

    /** Reemplaza la mision mostrada en el HUD (ver mission_button en la nota de clase). */
    public void setMission(String missionText) {
        SwingUtilities.invokeLater(() -> {
            missionTextLabel.setText(missionHtml(missionText));
            missionPanel.setSize(missionPanel.getPreferredSize());
        });
        updateHtmlHud("window.geoHud.setMission(\"" + escapeJs(missionText) + "\");");
    }

    // ==================== camara_button: arriba en medio ====================

    private JButton buildCameraButton() {
        JButton button = buildIconButton(loadIcon("camara_button.png", 64, 64));
        button.setToolTipText("Tomar selfie de reciclaje");
        button.addActionListener(e -> {
            if (currentPoint != null) {
                CameraView.openCamera(currentPoint.getName());
                awardPoints(currentPoint.getName(), 10);
            }
        });
        button.setSize(button.getPreferredSize());
        return button;
    }

    // ==================== coin: arriba a la derecha ====================

    private JPanel buildCoinPanel() {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.X_AXIS));

        JLabel icon = new JLabel(loadIcon("coin.png", 32, 32));

        coinCountLabel = new JLabel(String.valueOf(earnedPoints));
        coinCountLabel.setForeground(Color.WHITE);
        coinCountLabel.setFont(coinCountLabel.getFont().deriveFont(Font.BOLD, 18f));
        coinCountLabel.setOpaque(true);
        coinCountLabel.setBackground(new Color(0, 0, 0, 140));
        coinCountLabel.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));

        panel.add(coinCountLabel);
        panel.add(Box.createHorizontalStrut(4));
        panel.add(icon);
        panel.setSize(panel.getPreferredSize());
        return panel;
    }

    /** Suma puntos por reciclar en un punto y lo registra en la pestana "Registro" del menu. */
    private void awardPoints(String pointName, int amount) {
        database.recordSelfie(pointName, amount);
        refreshPersistentActivity();
        updateHtmlHud("window.geoHud.setPoints(" + earnedPoints + ");"
                + "window.geoHud.setLog(\"" + escapeJs(String.join("\n", visitLog)) + "\");");
        SwingUtilities.invokeLater(() -> {
            coinCountLabel.setText(String.valueOf(earnedPoints));
            coinPanel.setSize(coinPanel.getPreferredSize());
            relayoutHud.run();
            registroArea.setText(String.join("\n", visitLog));
        });
    }

    // ==================== logo3.0: abajo en medio (abre el menu) ====================

    private JButton buildMenuButton() {
        JButton button = buildIconButton(loadIcon("logo3.0.png", 64, 64));
        button.setToolTipText("Menu");
        button.addActionListener(e -> toggleMenuOverlay());
        button.setSize(button.getPreferredSize());
        return button;
    }

    private void toggleMenuOverlay() {
        menuOverlay.setVisible(!menuOverlay.isVisible());
        relayoutHud.run();
    }

    /** JPanel que dibuja menu.png como fondo, escalado a su tamano. */
    private static final class MenuBackgroundPanel extends JPanel {
        private final Image background;

        MenuBackgroundPanel(Image background) {
            this.background = background;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (background != null) {
                g.drawImage(background, 0, 0, getWidth(), getHeight(), this);
            }
            g.setColor(new Color(0, 12, 7, 150));
            g.fillRect(0, 0, getWidth(), getHeight());
        }
    }

    private JPanel buildMenuOverlay() {
        MenuBackgroundPanel panel = new MenuBackgroundPanel(loadIcon("menu.png").getImage());
        panel.setLayout(new BorderLayout(0, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(14, 18, 14, 18));
        panel.setPreferredSize(new Dimension(680, 460));

        CardLayout cardLayout = new CardLayout();
        JPanel content = new JPanel(cardLayout);
        content.setOpaque(false);
        content.add(buildRegistroTab(), "registro");
        content.add(buildMapaTab(), "mapa");
        content.add(buildTiendaTab(), "tienda");

        JPanel tabs = new JPanel();
        tabs.setOpaque(false);
        tabs.setLayout(new BoxLayout(tabs, BoxLayout.X_AXIS));

        JButton registroTab = new JButton("Registro");
        registroTab.addActionListener(e -> cardLayout.show(content, "registro"));

        JButton mapaTab = new JButton("Mapa");
        mapaTab.addActionListener(e -> cardLayout.show(content, "mapa"));

        JButton tiendaTab = buildIconButton(loadIcon("shop_button.png", 26, 26));
        tiendaTab.setText("Tienda");
        tiendaTab.setHorizontalTextPosition(JButton.RIGHT);
        tiendaTab.addActionListener(e -> cardLayout.show(content, "tienda"));

        JButton closeButton = new JButton("Cerrar");
        closeButton.addActionListener(e -> toggleMenuOverlay());

        tabs.add(registroTab);
        tabs.add(Box.createHorizontalStrut(6));
        tabs.add(mapaTab);
        tabs.add(Box.createHorizontalStrut(6));
        tabs.add(tiendaTab);
        tabs.add(Box.createHorizontalGlue());
        tabs.add(closeButton);

        panel.add(tabs, BorderLayout.NORTH);
        panel.add(content, BorderLayout.CENTER);
        return panel;
    }

    /** Pestana "Registro": historial de puntos ganados por selfie en puntos de reciclaje. */
    private JComponent buildRegistroTab() {
        registroArea = new JTextArea("Aun no reciclaste en ningun punto. Acercate a uno y usa la camara.");
        registroArea.setEditable(false);
        registroArea.setOpaque(false);
        registroArea.setForeground(Color.WHITE);
        registroArea.setLineWrap(true);
        registroArea.setWrapStyleWord(true);
        registroArea.setFont(registroArea.getFont().deriveFont(14f));

        JScrollPane scroll = new JScrollPane(registroArea);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        return scroll;
    }

    /**
     * Pestana "Mapa": mirar/teletransportar la camara a los puntos de reciclaje
     * (incluye tambien el toggle de ubicacion real, que antes vivia siempre visible
     * en el HUD y ahora esta aca por ser una opcion mas de depuracion/ubicacion).
     */
    private JComponent buildMapaTab() {
        JPanel wrapper = new JPanel();
        wrapper.setOpaque(false);
        wrapper.setLayout(new BoxLayout(wrapper, BoxLayout.Y_AXIS));

        JComboBox<RecyclePoint> teleportCombo = new JComboBox<>(points.toArray(new RecyclePoint[0]));
        JButton teleportButton = new JButton("Ir");
        teleportButton.addActionListener(e -> {
            RecyclePoint selected = (RecyclePoint) teleportCombo.getSelectedItem();
            if (selected != null) {
                teleportHandler.accept(selected);
            }
        });

        JPanel teleportRow = new JPanel();
        teleportRow.setOpaque(false);
        teleportRow.setLayout(new BoxLayout(teleportRow, BoxLayout.X_AXIS));
        teleportRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        teleportRow.add(teleportCombo);
        teleportRow.add(Box.createHorizontalStrut(6));
        teleportRow.add(teleportButton);

        realLocationLabel = new JLabel("Ubicacion real: sin datos");
        realLocationLabel.setForeground(Color.WHITE);
        realLocationLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JCheckBox useRealLocationToggle = new JCheckBox("Usar ubicacion real (IP, aprox.)");
        useRealLocationToggle.setOpaque(false);
        useRealLocationToggle.setForeground(Color.WHITE);
        useRealLocationToggle.setAlignmentX(Component.LEFT_ALIGNMENT);
        useRealLocationToggle.addActionListener(e ->
                useRealLocationChangeHandler.accept(useRealLocationToggle.isSelected()));

        wrapper.add(teleportRow);
        wrapper.add(Box.createVerticalStrut(10));
        wrapper.add(useRealLocationToggle);
        wrapper.add(Box.createVerticalStrut(4));
        wrapper.add(realLocationLabel);
        return wrapper;
    }

    /** Pestana "Tienda": canjear los puntos ganados por descuentos. */
    private JComponent buildTiendaTab() {
        JPanel wrapper = new JPanel();
        wrapper.setOpaque(false);
        wrapper.setLayout(new BoxLayout(wrapper, BoxLayout.Y_AXIS));

        JLabel icon = new JLabel(loadIcon("shop_button.png", 56, 56));
        icon.setAlignmentX(Component.CENTER_ALIGNMENT);
        wrapper.add(icon);
        wrapper.add(Box.createVerticalStrut(8));

        for (Reward reward : rewards) {
            wrapper.add(buildRewardRow(reward));
            wrapper.add(Box.createVerticalStrut(6));
        }
        return wrapper;
    }

    private JPanel buildRewardRow(Reward reward) {
        JPanel row = new JPanel();
        row.setOpaque(false);
        row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel text = new JLabel(reward.name() + " (" + reward.cost() + " pts)");
        text.setForeground(Color.WHITE);

        JButton redeemButton = new JButton("Canjear");
        redeemButton.addActionListener(e -> {
            if (redeemReward(reward)) {
                JOptionPane.showMessageDialog(this, "Canjeaste: " + reward.name());
            } else {
                JOptionPane.showMessageDialog(this, "No tenes suficientes puntos todavia.");
            }
        });

        row.add(text);
        row.add(Box.createHorizontalGlue());
        row.add(redeemButton);
        return row;
    }

    // ==================== Preparacion del HTML (lee index.html, reemplaza variables) ====================

    // Recursos empaquetados en el classpath (src/main/resources/web/...).
    private static final String INDEX_HTML_RESOURCE = "/web/index.html";
    private static final String MODEL_RESOURCE_DIR = "/web/models";
    // Nombre del archivo .glb dentro de MODEL_RESOURCE_DIR. Un .glb (glTF binario) trae
    // mallas, materiales Y texturas empacados en un solo archivo.
    private static final String MODEL_GLB_FILE = "PAJARO.glb";

    // Placeholders dentro de index.html; deben coincidir EXACTAMENTE con los
    // que aparecen en ese archivo.
    private static final String RECYCLE_DATA_PLACEHOLDER = "__RECYCLE_DATA_JSON__";
    private static final String REWARDS_PLACEHOLDER = "__REWARDS_JSON__";
    private static final String GLB_BASE64_PLACEHOLDER = "__GLB_BASE64__";

    private String writeMapHtmlToTempFile() {
        try {
            String template = readClasspathResourceAsString(INDEX_HTML_RESOURCE);
            String recycleDataJson = buildRecycleDataJson();
            // ==================== Por que el .glb va INCRUSTADO como base64, y NO se pide con fetch() ====================
            // Desde three.js r134, los loaders (GLTFLoader/FileLoader) usan la Fetch API en
            // vez de XMLHttpRequest. La especificacion de Fetch directamente NO soporta el
            // esquema "file://" (no es un tema de CORS, ningun flag de Chromium lo arregla):
            // el error tipico es "Fetch API cannot load file:///... URL scheme 'file' is not
            // supported". Como esta pagina se sirve siempre desde un archivo temporal
            // file://, cualquier .load('models/PAJARO.glb') fallaria en silencio. La
            // solucion: leer el .glb en Java, codificarlo en base64 y pegarlo como texto
            // dentro del HTML; en el navegador se decodifica de vuelta a un ArrayBuffer y
            // se le pasa a GLTFLoader.parse(arrayBuffer, ...).
            String glbBase64 = readClasspathResourceAsBase64(MODEL_RESOURCE_DIR + "/" + MODEL_GLB_FILE);

            String html = template
                    .replace(RECYCLE_DATA_PLACEHOLDER, recycleDataJson)
                    .replace(REWARDS_PLACEHOLDER, buildRewardsJson())
                    .replace(GLB_BASE64_PLACEHOLDER, glbBase64);
            // El HTML se carga desde un directorio temporal. Por eso las rutas
            // relativas images/*.png no existen junto a index.html; incrustamos
            // los iconos como data URI para que siempre se vean en JCEF.
            html = inlineHudImages(html);

            Path tempDir = Files.createTempDirectory("geomap-demo-");
            tempDir.toFile().deleteOnExit();

            Path htmlFile = tempDir.resolve("index.html");
            Files.writeString(htmlFile, html, StandardCharsets.UTF_8);
            htmlFile.toFile().deleteOnExit();
            return htmlFile.toUri().toString();
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo preparar el archivo del mapa (index.html)", e);
        }
    }

    /** Lee un recurso de texto del classpath completo (UTF-8). */
    private static String readClasspathResourceAsString(String classpathPath) throws IOException {
        try (var in = MapView.class.getResourceAsStream(classpathPath)) {
            if (in == null) {
                throw new IOException("No se encontro el recurso en el classpath: " + classpathPath);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** Lee un recurso binario del classpath completo y lo devuelve codificado en base64. */
    private static String readClasspathResourceAsBase64(String classpathPath) throws IOException {
        try (var in = MapView.class.getResourceAsStream(classpathPath)) {
            if (in == null) {
                throw new IOException("No se encontro el recurso en el classpath: " + classpathPath);
            }
            return java.util.Base64.getEncoder().encodeToString(in.readAllBytes());
        }
    }

    private static String inlineHudImages(String html) throws IOException {
        String[] imageNames = {
            "camara_button.png", "coin.png", "logo3.0.png",
            "menu.png", "mission_button.png", "shop_button.png"
        };
        for (String imageName : imageNames) {
            String path = IMAGES_RESOURCE_DIR + "/" + imageName;
            String dataUri = "data:image/png;base64," + readClasspathResourceAsBase64(path);
            html = html.replace("images/" + imageName, dataUri);
        }
        return html;
    }

    /** Anillo de un poligono en formato GeoJSON ([lon,lat], cerrado repitiendo el primer punto). */
    private static String ringToGeoJson(List<GeoPoint> boundary) {
        StringBuilder sb = new StringBuilder("[");
        for (GeoPoint p : boundary) {
            sb.append(String.format(Locale.US, "[%f,%f],", p.getLon(), p.getLat()));
        }
        GeoPoint first = boundary.get(0);
        sb.append(String.format(Locale.US, "[%f,%f]", first.getLon(), first.getLat()));
        sb.append("]");
        return sb.toString();
    }

    // Cuantos segmentos usar para aproximar el circulo del radio de activacion
    // de cada RecyclePoint al dibujarlo en el mapa (ver GeoUtils.buildCircleBoundary).
    private static final int RADIUS_CIRCLE_SEGMENTS = 32;

    /**
     * Arma un unico objeto JSON con dos colecciones de features GeoJSON: los
     * puntos de reciclaje en si (geometria Point, para el marcador y la
     * etiqueta con el nombre) y el circulo a escala real de cada radio de
     * activacion (geometria Polygon, solo para visualizarlo en el mapa).
     */
    private String buildRecycleDataJson() {
        StringBuilder pointsJson = new StringBuilder("[");
        StringBuilder radiusJson = new StringBuilder("[");

        for (RecyclePoint point : points) {
            if (pointsJson.length() > 1) {
                pointsJson.append(",");
            }
            pointsJson.append("{")
                    .append("\"type\":\"Feature\",")
                    .append("\"properties\":{")
                    .append("\"name\":\"").append(escapeJs(point.getName())).append("\",")
                    .append("\"color\":\"").append(toRgbaCss(point.getColor())).append("\"")
                    .append("},")
                    .append("\"geometry\":{\"type\":\"Point\",\"coordinates\":")
                    .append(String.format(Locale.US, "[%f,%f]",
                            point.getLocation().getLon(), point.getLocation().getLat()))
                    .append("}")
                    .append("}");

            if (radiusJson.length() > 1) {
                radiusJson.append(",");
            }
            List<GeoPoint> circleBoundary = GeoUtils.buildCircleBoundary(
                    point.getLocation(), point.getActivationRadiusMeters(), RADIUS_CIRCLE_SEGMENTS);
            radiusJson.append("{")
                    .append("\"type\":\"Feature\",")
                    .append("\"properties\":{")
                    .append("\"color\":\"").append(toRgbaCss(point.getColor())).append("\"")
                    .append("},")
                    .append("\"geometry\":{\"type\":\"Polygon\",\"coordinates\":[")
                    .append(ringToGeoJson(circleBoundary))
                    .append("]}")
                    .append("}");
        }

        pointsJson.append("]");
        radiusJson.append("]");
        return "{\"points\":" + pointsJson + ",\"radius\":" + radiusJson + "}";
    }

    private String buildRewardsJson() {
        StringBuilder json = new StringBuilder("[");
        for (Reward reward : rewards) {
            if (json.length() > 1) json.append(',');
            json.append("{\"id\":").append(reward.id())
                    .append(",\"name\":\"").append(escapeJs(reward.name()))
                    .append("\",\"cost\":").append(reward.cost()).append('}');
        }
        return json.append(']').toString();
    }

    private void refreshPersistentActivity() {
        earnedPoints = database.getBalance();
        visitLog.clear();
        visitLog.addAll(database.loadActivityLog());
    }

    private boolean redeemReward(Reward reward) {
        if (!database.redeem(reward)) return false;
        refreshPersistentActivity();
        updateHtmlHud("window.geoHud.setPoints(" + earnedPoints + ");"
                + "window.geoHud.setLog(\"" + escapeJs(String.join("\n", visitLog)) + "\");");
        SwingUtilities.invokeLater(() -> {
            coinCountLabel.setText(String.valueOf(earnedPoints));
            registroArea.setText(String.join("\n", visitLog));
        });
        return true;
    }

    private static String toRgbaCss(Color c) {
        return String.format(Locale.US, "rgba(%d,%d,%d,%.2f)",
                c.getRed(), c.getGreen(), c.getBlue(), c.getAlpha() / 255.0);
    }

    private static String escapeJs(String text) {
        return text.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\r", "\\r")
                .replace("\n", "\\n");
    }

    /** Ejecuta una accion de inmediato si el mapa ya cargo, o la encola si no. */
    private void runOnMapReady(Runnable action) {
        if (mapReady) {
            action.run();
        } else {
            synchronized (pendingActions) {
                pendingActions.add(action);
            }
        }
    }

    /** Recibe las acciones de los controles que ahora viven dentro de index.html. */
    private void handleHtmlHudAction(String request) {
        SwingUtilities.invokeLater(() -> {
            if ("camera".equals(request) && currentPoint != null) {
                CameraView.openCamera(currentPoint.getName());
                awardPoints(currentPoint.getName(), 10);
            } else if (request.startsWith("teleport:")) {
                String pointName = request.substring("teleport:".length());
                for (RecyclePoint point : points) {
                    if (point.getName().equals(pointName)) {
                        teleportHandler.accept(point);
                        break;
                    }
                }
            } else if (request.startsWith("real-location:")) {
                useRealLocationChangeHandler.accept(Boolean.parseBoolean(
                        request.substring("real-location:".length())));
            } else if (request.startsWith("redeem:")) {
                int rewardId = Integer.parseInt(request.substring("redeem:".length()));
                Reward reward = rewards.stream().filter(item -> item.id() == rewardId).findFirst().orElse(null);
                if (reward != null && redeemReward(reward)) {
                    JOptionPane.showMessageDialog(this, "Canje realizado.");
                } else {
                    JOptionPane.showMessageDialog(this, "No tenes suficientes puntos todavia.");
                }
            }
        });
    }

    private void updateHtmlHud(String script) {
        runOnMapReady(() -> browser.executeJavaScript(script, browser.getURL(), 0));
    }

    // ==================== API publica usada por App.java ====================

    private static final double DEFAULT_ZOOM = 17.0;

    /** Centra el mapa real sobre un punto de referencia (p. ej. el centro de una zona). */
    public void centerOn(GeoPoint newReference) {
        this.referencePoint = newReference;
        runOnMapReady(() -> browser.executeJavaScript(
                String.format(Locale.US, "flyToPoint(%f,%f,%f)",
                        newReference.getLat(), newReference.getLon(), DEFAULT_ZOOM),
                browser.getURL(), 0));
        if (lastKnownLocation != null) {
            updatePlayerPosition(lastKnownLocation);
        }
    }

    /** Actualiza la posicion del marcador del jugador en el mapa. */
    public void updatePlayerPosition(GeoPoint location) {
        this.lastKnownLocation = location;
        if (referencePoint == null) {
            centerOn(location);
            return;
        }
        runOnMapReady(() -> browser.executeJavaScript(
                String.format(Locale.US, "setPlayerPosition(%f,%f)", location.getLat(), location.getLon()),
                browser.getURL(), 0));
    }

    /** Muestra el boton de camara al llegar a (menos de 3m de) un punto de reciclaje. */
    public void showPointEnteredOverlay(RecyclePoint point) {
        SwingUtilities.invokeLater(() -> {
            this.currentPoint = point;
            setMission("Toma una selfie en " + point.getName());
            updateHtmlHud("window.geoHud.setCameraVisible(true);");
        });
    }

    /** Oculta el boton de camara al alejarse mas de 3m del punto de reciclaje. */
    public void hidePointOverlay() {
        SwingUtilities.invokeLater(() -> {
            this.currentPoint = null;
            setMission("Acercate a un punto de reciclaje");
            updateHtmlHud("window.geoHud.setCameraVisible(false);");
        });
    }

    public void updateRealLocationDisplay(GeoPoint location) {
        String locationText = String.format(Locale.US, "Ubicacion real (IP, aprox.): %.4f, %.4f",
                location.getLat(), location.getLon());
        updateHtmlHud("window.geoHud.setLocation(\"" + locationText + "\");");
        SwingUtilities.invokeLater(() -> realLocationLabel.setText(
                locationText));
    }

    public void setTeleportHandler(Consumer<RecyclePoint> teleportHandler) {
        this.teleportHandler = teleportHandler;
    }

    public void setUseRealLocationChangeHandler(Consumer<Boolean> handler) {
        this.useRealLocationChangeHandler = handler;
    }

    /**
     * Conecta el movimiento por teclado (WASD / flechas, capturado por el
     * CefKeyboardHandler registrado en buildContent()) a la fuente de verdad
     * de la posicion del jugador. App.java pasa aca
     * {@code simulatedProvider::nudge} para que el movimiento dispare el
     * mismo flujo que ya usan los botones de teletransporte (notifica a los
     * listeners, evalua geocercas, etc.) en vez de tocar el mapa directo.
     */
    public void setMovementHandler(BiConsumer<Double, Double> movementHandler) {
        this.movementHandler = movementHandler;
    }
}
