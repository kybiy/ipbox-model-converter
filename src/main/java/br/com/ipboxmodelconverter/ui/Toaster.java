package br.com.ipboxmodelconverter.ui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.Timer;
import javax.swing.UIManager;
import java.awt.AlphaComposite;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * Notificações discretas ("toasts") no canto inferior direito da janela, com animação de
 * entrada/saída. Usa apenas um {@link Timer} por notificação, parado assim que termina.
 */
public final class Toaster {

    public enum Kind {
        SUCCESS("check-circle", "App.success", 4500),
        ERROR("alert-circle", "App.error", 8000),
        WARNING("alert-triangle", "App.warning", 6000),
        INFO("info", "App.info", 4000);

        final String icon;
        final String colorKey;
        final int durationMs;

        Kind(String icon, String colorKey, int durationMs) {
            this.icon = icon;
            this.colorKey = colorKey;
            this.durationMs = durationMs;
        }
    }

    private static final int MARGIN = 18;
    /** Espaço inferior para não cobrir a barra de botões. */
    private static final int BOTTOM_MARGIN = 72;
    private static final int GAP = 10;
    private static final int WIDTH = 360;
    private static final int MAX_VISIBLE = 4;

    private final JLayeredPane layer;
    private final List<Toast> toasts = new ArrayList<>();

    public Toaster(JRootPane rootPane) {
        this.layer = rootPane.getLayeredPane();
        layer.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                relayout();
            }
        });
    }

    public void show(Kind kind, String title, String message) {
        while (toasts.size() >= MAX_VISIBLE) toasts.getFirst().close(false);
        Toast toast = new Toast(kind, title, message);
        toasts.add(toast);
        layer.add(toast, JLayeredPane.POPUP_LAYER);
        relayout();
        toast.start();
    }

    private void relayout() {
        int y = layer.getHeight() - BOTTOM_MARGIN;
        for (int i = toasts.size() - 1; i >= 0; i--) {
            Toast t = toasts.get(i);
            int width = Math.min(WIDTH, Math.max(220, layer.getWidth() - 2 * MARGIN));
            int height = t.heightFor(width);
            y -= height;
            int slide = Math.round((1f - t.alpha) * 16);
            t.setBounds(layer.getWidth() - width - MARGIN, y + slide, width, height);
            y -= GAP;
        }
        layer.repaint();
    }

    private final class Toast extends JPanel {
        private final Kind kind;
        private final Timer timer;
        private float alpha;
        private long shownAt;
        private boolean closing;

        Toast(Kind kind, String title, String message) {
            super(new BorderLayout(12, 0));
            this.kind = kind;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 10));

            JLabel icon = new JLabel(Icons.tinted(kind.icon, 22, kind.colorKey));
            icon.setVerticalAlignment(JLabel.TOP);
            add(icon, BorderLayout.WEST);

            JLabel text = new JLabel("<html><b>" + escape(title) + "</b>"
                    + (message == null || message.isBlank() ? "" : "<br>" + escape(message).replace("\n", "<br>"))
                    + "</html>");
            text.setVerticalAlignment(JLabel.TOP);
            add(text, BorderLayout.CENTER);

            JButton close = new JButton(Icons.get("close", 14));
            close.putClientProperty("JButton.buttonType", "toolBarButton");
            close.setToolTipText("Fechar");
            close.setFocusable(false);
            close.addActionListener(e -> close(true));
            JPanel east = new JPanel(new BorderLayout());
            east.setOpaque(false);
            east.add(close, BorderLayout.NORTH);
            add(east, BorderLayout.EAST);

            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    close(true);
                }
            });

            timer = new Timer(15, e -> tick());
        }

        int heightFor(int width) {
            setSize(width, Short.MAX_VALUE);
            JLabel text = (JLabel) getComponent(1);
            int textWidth = width - 14 - 10 - 22 - 12 - 12 - 28;
            text.setSize(textWidth, Short.MAX_VALUE);
            javax.swing.text.View view = (javax.swing.text.View) text.getClientProperty("html");
            int textHeight;
            if (view != null) {
                view.setSize(textWidth, 0);
                textHeight = (int) Math.ceil(view.getPreferredSpan(javax.swing.text.View.Y_AXIS));
            } else {
                textHeight = text.getPreferredSize().height;
            }
            return Math.max(48, textHeight + 24);
        }

        void start() {
            shownAt = System.currentTimeMillis();
            timer.start();
        }

        private void tick() {
            long elapsed = System.currentTimeMillis() - shownAt;
            if (!closing) {
                alpha = Math.min(1f, alpha + 0.08f);
                if (elapsed > kind.durationMs && !getMousePositionInside()) closing = true;
            } else {
                alpha -= 0.08f;
                if (alpha <= 0f) {
                    remove();
                    return;
                }
            }
            relayout();
            if (!closing && alpha >= 1f && elapsed < kind.durationMs) {
                // Totalmente visível: reduz a frequência do timer até a hora de sair.
                timer.setDelay(250);
            } else {
                timer.setDelay(15);
            }
        }

        private boolean getMousePositionInside() {
            try {
                return getMousePosition(true) != null;
            } catch (Exception ex) {
                return false;
            }
        }

        void close(boolean animated) {
            if (animated) {
                closing = true;
                timer.setDelay(15);
                if (!timer.isRunning()) timer.start();
            } else {
                remove();
            }
        }

        private void remove() {
            timer.stop();
            toasts.remove(this);
            layer.remove(this);
            relayout();
        }

        @Override
        public void paint(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, alpha))));
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth(), h = getHeight();
                // Sombra suave
                g2.setColor(new Color(0, 0, 0, 28));
                g2.fillRoundRect(1, 3, w - 2, h - 3, 16, 16);
                Color bg = UIManager.getColor("App.toastBackground");
                Color border = UIManager.getColor("App.toastBorder");
                g2.setColor(bg != null ? bg : getBackground());
                g2.fillRoundRect(0, 0, w - 1, h - 3, 14, 14);
                if (border != null) {
                    g2.setColor(border);
                    g2.drawRoundRect(0, 0, w - 1, h - 3, 14, 14);
                }
                Color accent = UIManager.getColor(kind.colorKey);
                if (accent != null) {
                    g2.setColor(accent);
                    g2.fillRoundRect(0, 0, 4, h - 3, 4, 4);
                }
                super.paint(g2);
            } finally {
                g2.dispose();
            }
        }
    }

    static String escape(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

}
