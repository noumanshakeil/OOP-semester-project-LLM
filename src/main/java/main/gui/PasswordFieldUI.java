package main.gui;

import com.formdev.flatlaf.ui.FlatPasswordFieldUI;
import java.awt.Container;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import javax.swing.JComponent;
import javax.swing.JPasswordField;
import javax.swing.plaf.ComponentUI;
import javax.swing.text.BadLocationException;
import javax.swing.text.Element;
import javax.swing.text.PasswordView;
import javax.swing.text.Position;
import javax.swing.text.View;

/**
 * FlatLaf password field whose caret, hit testing, and preferred width
 * use the same advance as the painted echo glyph.
 *
 * <p>{@link PasswordView} paints with {@code Font.getStringBounds} (the
 * float path) but places the caret with {@code FontMetrics.charWidth}.
 * For the bullet those widths differ, and the error stacks until the caret
 * sits on the last glyph. This view records the advance the painter
 * actually returned and reuses it.
 */
public class PasswordFieldUI extends FlatPasswordFieldUI {

    public static ComponentUI createUI(JComponent c) {
        return new PasswordFieldUI();
    }

    @Override
    public View create(Element elem) {
        return new EchoPasswordView(elem);
    }

    static final class EchoPasswordView extends PasswordView {
        private float paintedAdvance = -1f;
        private char measuredEcho;

        EchoPasswordView(Element elem) {
            super(elem);
        }

        @Override
        protected float drawEchoCharacter(Graphics2D g, float x, float y, char c) {
            float next = super.drawEchoCharacter(g, x, y, c);
            float adv = next - x;
            if (adv > 0f) {
                paintedAdvance = adv;
                measuredEcho = c;
            }
            return next;
        }

        @Override
        protected int drawEchoCharacter(Graphics g, int x, int y, char c) {
            if (g instanceof Graphics2D g2) {
                return Math.round(drawEchoCharacter(g2, (float) x, (float) y, c));
            }
            return super.drawEchoCharacter(g, x, y, c);
        }

        @Override
        public Shape modelToView(int pos, Shape a, Position.Bias b) throws BadLocationException {
            JPasswordField field = echoField();
            if (field == null) return super.modelToView(pos, a, b);
            Rectangle r = bounds(adjustAllocation(a));
            int index = pos - getStartOffset();
            r.x = Math.round(r.x + advance(field) * index);
            r.width = 1;
            return r;
        }

        @Override
        public int viewToModel(float x, float y, Shape a, Position.Bias[] bias) {
            if (bias != null && bias.length > 0) bias[0] = Position.Bias.Forward;
            JPasswordField field = echoField();
            if (field == null) return super.viewToModel(x, y, a, bias);
            Rectangle alloc = bounds(adjustAllocation(a));
            float adv = advance(field);
            int n = adv <= 0f ? 0 : (int) ((x - alloc.x) / adv);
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
            return advance(field) * getDocument().getLength();
        }

        private JPasswordField echoField() {
            Container c = getContainer();
            if (c instanceof JPasswordField field && field.echoCharIsSet()) return field;
            return null;
        }

        private float advance(JPasswordField field) {
            char echo = field.getEchoChar();
            if (paintedAdvance > 0f && measuredEcho == echo) return paintedAdvance;
            Font font = field.getFont();
            FontRenderContext frc = field.getFontMetrics(font).getFontRenderContext();
            float w = (float) font.getStringBounds(Character.toString(echo), frc).getWidth();
            return w > 0f ? w : 1f;
        }

        private static Rectangle bounds(Shape shape) {
            if (shape instanceof Rectangle r) return new Rectangle(r);
            return shape.getBounds();
        }
    }
}
