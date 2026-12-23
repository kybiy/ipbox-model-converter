package br.com.ipboxmodelconverter.ui;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.UIManager;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.RenderingHints;

/** Painel em forma de cartão, com cantos arredondados e borda suave, que acompanha o tema. */
public class Card extends JPanel {

    private final int arc;

    public Card(LayoutManager layout) {
        this(layout, 16, 16);
    }

    @SuppressWarnings("this-escape")
    public Card(LayoutManager layout, int padding, int arc) {
        super(layout);
        this.arc = arc;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(padding, padding, padding, padding));
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color background = UIManager.getColor("App.cardBackground");
            Color border = UIManager.getColor("App.cardBorder");
            int w = getWidth(), h = getHeight();
            g2.setColor(background != null ? background : getBackground());
            g2.fillRoundRect(0, 0, w - 1, h - 1, arc, arc);
            if (border != null) {
                g2.setColor(border);
                g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
            }
        } finally {
            g2.dispose();
        }
        super.paintComponent(g);
    }
}
