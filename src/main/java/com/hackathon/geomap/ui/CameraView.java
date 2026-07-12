package com.hackathon.geomap.ui;

import com.github.sarxos.webcam.Webcam;
import com.github.sarxos.webcam.WebcamPanel;
import com.github.sarxos.webcam.WebcamResolution;

import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

/**
 * Abre una ventana con el feed en vivo de la camara web del dispositivo.
 * Se muestra cuando el usuario esta dentro de una zona y presiona
 * "Activar Camara".
 *
 * Nota: usa Swing (via la libreria webcam-capture) en una ventana aparte
 * en vez de incrustar el video dentro de la escena JavaFX, para mantener
 * el codigo simple y robusto para la demo del hackathon.
 */
public final class CameraView {

    private CameraView() {
    }

    public static void openCamera(String zoneName) {
        SwingUtilities.invokeLater(() -> {
            Webcam webcam = Webcam.getDefault();

            if (webcam == null) {
                JOptionPane.showMessageDialog(
                        null,
                        "No se detecto ninguna camara conectada.",
                        "Camara no disponible",
                        JOptionPane.WARNING_MESSAGE
                );
                return;
            }

            try {
                webcam.setViewSize(WebcamResolution.VGA.getSize());
            } catch (IllegalStateException ex) {
                // La camara ya podria estar abierta con otra resolucion; se ignora
                // y se usa la resolucion por defecto.
            }

            JFrame frame = new JFrame("Camara activada - " + zoneName);
            WebcamPanel panel = new WebcamPanel(webcam);
            panel.setFPSDisplayed(true);
            panel.setDisplayDebugInfo(false);
            panel.setImageSizeDisplayed(false);
            panel.setMirrored(true);

            frame.add(panel);
            frame.pack();
            frame.setLocationRelativeTo(null);
            frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
            frame.setResizable(false);
            frame.setVisible(true);
        });
    }
}
