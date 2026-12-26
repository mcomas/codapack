package coda.gui.menu;

import coda.util.RScriptEngine;
import java.awt.BorderLayout;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;

/** Checks actual painted frames while the installed native R engine is busy. */
public final class AnalysisProgressSmoke {
    static int fingerprint(JProgressBar bar) {
        BufferedImage image = new BufferedImage(bar.getWidth(), bar.getHeight(), BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try { bar.paint(graphics); }
        finally { graphics.dispose(); }
        return Arrays.hashCode(image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth()));
    }

    public static void run(RScriptEngine engine, Path evidence) throws Exception {
        JDialog[] window = new JDialog[1];
        AnalysisProgressBar[] bar = new AnalysisProgressBar[1];
        Timer[] observer = new Timer[1];
        LookAndFeel[] previous = new LookAndFeel[1];
        Set<Integer> frames = new HashSet<>();
        AtomicBoolean evaluating = new AtomicBoolean();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    previous[0] = UIManager.getLookAndFeel();
                    UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
                    window[0] = new JDialog();
                    bar[0] = new AnalysisProgressBar();
                    JPanel content = new JPanel(new BorderLayout(0, 10));
                    content.setBorder(BorderFactory.createEmptyBorder(15, 20, 15, 20));
                    content.add(new JLabel("Running progress animation check..."), BorderLayout.NORTH);
                    content.add(bar[0], BorderLayout.CENTER);
                    window[0].setContentPane(content);
                    window[0].pack();
                    window[0].setLocationRelativeTo(null);
                    window[0].setVisible(true);
                    observer[0] = new Timer(40, event -> {
                        if (evaluating.get()) frames.add(fingerprint(bar[0]));
                    });
                    observer[0].start();
                } catch (Exception error) { throw new RuntimeException(error); }
            });
            evaluating.set(true);
            try {
                synchronized (engine) {
                    if (engine.eval("local({deadline <- proc.time()[['elapsed']] + 1.5; "
                            + "while (proc.time()[['elapsed']] < deadline) invisible(sum(seq_len(10000L))); TRUE})") == null)
                        throw new AssertionError("Progress test R calculation failed");
                }
            } finally { evaluating.set(false); }
            SwingUtilities.invokeAndWait(() -> {
                try {
                    var image = new BufferedImage(window[0].getWidth(), window[0].getHeight(), BufferedImage.TYPE_INT_RGB);
                    var graphics = image.createGraphics();
                    try { window[0].paint(graphics); }
                    finally { graphics.dispose(); }
                    ImageIO.write(image, "png", evidence.resolve("analysis-progress.png").toFile());
                } catch (Exception error) { throw new RuntimeException(error); }
            });
            if (frames.size() < 2) throw new AssertionError("Progress animation froze while native R was busy: " + frames.size() + " distinct frames");
            System.out.println("PASS: progress animation paints " + frames.size() + " distinct frames while native R is busy.");
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                if (observer[0] != null) observer[0].stop();
                if (window[0] != null) window[0].dispose();
                try { if (previous[0] != null) UIManager.setLookAndFeel(previous[0]); }
                catch (Exception error) { throw new RuntimeException(error); }
            });
        }
    }
}
