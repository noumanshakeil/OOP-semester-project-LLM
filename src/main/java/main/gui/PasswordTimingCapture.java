package main.gui;

import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.util.ArrayList;
import java.util.List;
import main.security.auth.KeystrokeSample;

/**
 * Records dwell and flight on the password field. The characters themselves
 * are not stored — only key codes and timestamps. A paste is flagged because
 * it carries no per-key timing.
 */
public final class PasswordTimingCapture implements KeyListener {

    private final List<long[]> events = new ArrayList<>();
    private final java.util.Map<Integer, Long> down = new java.util.HashMap<>();
    private boolean pasted;

    @Override public void keyTyped(KeyEvent e) { }

    @Override public void keyPressed(KeyEvent e) {
        if (isPaste(e)) pasted = true;
        if (isModifier(e.getKeyCode())) return;
        down.put(e.getKeyCode(), System.nanoTime());
    }

    @Override public void keyReleased(KeyEvent e) {
        if (isModifier(e.getKeyCode())) return;
        Long start = down.remove(e.getKeyCode());
        if (start == null) return;
        events.add(new long[] { e.getKeyCode(), start, System.nanoTime() });
    }

    public KeystrokeSample snapshot() {
        if (pasted || events.size() < 2) return KeystrokeSample.pasted();
        return KeystrokeSample.typed(new ArrayList<>(events));
    }

    public void reset() {
        events.clear();
        down.clear();
        pasted = false;
    }

    private static boolean isPaste(KeyEvent e) {
        return (e.getKeyCode() == KeyEvent.VK_V && (e.isControlDown() || e.isMetaDown()))
            || (e.getKeyCode() == KeyEvent.VK_INSERT && e.isShiftDown());
    }

    private static boolean isModifier(int code) {
        return code == KeyEvent.VK_SHIFT || code == KeyEvent.VK_CONTROL
            || code == KeyEvent.VK_ALT || code == KeyEvent.VK_META
            || code == KeyEvent.VK_WINDOWS;
    }
}
