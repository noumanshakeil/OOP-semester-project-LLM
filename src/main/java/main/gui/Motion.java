package main.gui;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.Properties;
import java.util.function.DoubleConsumer;
import javax.swing.Timer;
import main.security.AppHome;

/**
 * Short Swing animations at 30fps. A persisted "reduce motion" switch
 * skips them and jumps to the finished state.
 */
public final class Motion {

    public static final int FRAME_MS = 33;
    private static boolean reduced = load();

    private Motion() {}

    public static boolean reduced() { return reduced; }

    public static void setReduced(boolean value) {
        reduced = value;
        save();
    }

    /** Runs {@code tick} with an ease-out from 0 to 1. */
    public static Timer play(int durationMs, DoubleConsumer tick, Runnable done) {
        if (reduced || durationMs <= 0) {
            tick.accept(1);
            if (done != null) done.run();
            return null;
        }
        long start = System.currentTimeMillis();
        Timer timer = new Timer(FRAME_MS, null);
        timer.addActionListener(e -> {
            double t = Math.min(1, (System.currentTimeMillis() - start) / (double) durationMs);
            double eased = 1 - Math.pow(1 - t, 3);
            tick.accept(eased);
            if (t >= 1) {
                timer.stop();
                if (done != null) done.run();
            }
        });
        timer.start();
        return timer;
    }

    private static boolean load() {
        try {
            if (!Files.exists(AppHome.dir().resolve("ui.properties"))) return false;
            Properties props = new Properties();
            try (InputStream in = Files.newInputStream(AppHome.dir().resolve("ui.properties"))) {
                props.load(in);
            }
            return Boolean.parseBoolean(props.getProperty("reduceMotion", "false"));
        } catch (IOException e) {
            return false;
        }
    }

    private static void save() {
        try {
            Properties props = new Properties();
            props.setProperty("reduceMotion", Boolean.toString(reduced));
            try (OutputStream out = Files.newOutputStream(AppHome.dir().resolve("ui.properties"))) {
                props.store(out, "QuizSecureX interface");
            }
        } catch (IOException ignored) {}
    }
}
