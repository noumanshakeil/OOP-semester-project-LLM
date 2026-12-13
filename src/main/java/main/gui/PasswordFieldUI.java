package main.gui;

import com.formdev.flatlaf.ui.FlatPasswordFieldUI;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.geom.Rectangle2D;
import javax.swing.JComponent;
import javax.swing.JPasswordField;
import javax.swing.plaf.ComponentUI;
import javax.swing.text.BadLocationException;
import javax.swing.text.Element;
import javax.swing.text.PasswordView;
import javax.swing.text.Position;
import javax.swing.text.View;

/**
 * FlatLaf password field whose caret and echo glyphs share one advance.
 *
 * <p>Swing's password view paints with {@code Font.getStringBounds} on the
 * <em>graphics</em> font metrics and places the caret with
 * {@code FontMetrics.charWidth} on the <em>component</em>. At 150% display
 * scaling those two widths differ by about a pixel per dot, so the caret
 * walks off the last bullet. Both the painter and {@code modelToView2D}
 * use the component font's user-space bounds here, which is the same
 * context Swing uses to measure text inside a scaled window.
 */
public class PasswordFieldUI extends FlatPasswordFieldUI {

    public static ComponentUI createUI(JComponent c) {
        return new PasswordFieldUI();
    }

    @Override
    public View create(Element elem) {
        return new EchoPasswordView(elem);
    }

    /**
     * User-space width of one echo glyph. Not {@code Graphics.getFontMetrics}:
     * on a scaled Windows surface that context is a device-pixel width.
     */
    static float echoAdvance(JPasswordField field) {
        char echo = field.getEchoChar();
        Font font = field.getFont();
        FontRenderContext frc = field.getFontMetrics(font).getFontRenderContext();
        float width = (float) font.getStringBounds(Character.toString(echo), frc).getWidth();
        return width > 0f ? width : 1f;
    }

    static final class EchoPasswordView extends PasswordView {

        EchoPasswordView(Element elem) {
            super(elem);
        }

        @Override
        protected float drawEchoCharacter(Graphics2D g, float x, float y, char c) {
            super.drawEchoCharacter(g, x, y, c);
            JPasswordField field = (JPasswordField) getContainer();
            return x + echoAdvance(field);
        }

        @Override
        protected int drawEchoCharacter(Graphics g, int x, int y, char c) {
            super.drawEchoCharacter(g, x, y, c);
            return Math.round(x + echoAdvance((JPasswordField) getContainer()));
        }

        @Override
        public Shape modelToView(int pos, Shape a, Position.Bias b) throws BadLocationException {
            JPasswordField field = echoField();
            if (field == null) return super.modelToView(pos, a, b);
            Rectangle2D alloc = adjustAllocation(a).getBounds2D();
            float x = (float) (alloc.getX() + echoAdvance(field) * (pos - getStartOffset()));
            return new Rectangle2D.Float(x, (float) alloc.getY(), 1f, (float) alloc.getHeight());
        }

        @Override
        public int viewToModel(float x, float y, Shape a, Position.Bias[] bias) {
            if (bias != null && bias.length > 0) bias[0] = Position.Bias.Forward;
            JPasswordField field = echoField();
            if (field == null) return super.viewToModel(x, y, a, bias);
            Rectangle2D alloc = adjustAllocation(a).getBounds2D();
            float adv = echoAdvance(field);
            int n = adv <= 0f ? 0 : (int) ((x - alloc.getX()) / adv);
            int length = getDocument().getLength();
            if (n < 0) n = 0;
            if (n > length) n = length;
            return getStartOffset() + n;
        }

        @Override
        public float getPreferredSpan(int axis) {
            if (axis != X_AXIS) return super.getPreferredSpan(axis);
            JPasswordField field = echoField();
            if (field == null) return super.getPreferredSpan(axis);
            return echoAdvance(field) * getDocument().getLength();
        }

        private JPasswordField echoField() {
            if (getContainer() instanceof JPasswordField field && field.echoCharIsSet()) return field;
            return null;
        }
    }
}
