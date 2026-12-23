package br.com.ipboxmodelconverter.ui;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.text.NumberFormat;
import java.util.Locale;

/** Indicador numérico (ex.: "Registros gravados: 1.234") exibido após a conversão. */
public final class StatChip extends Card {

    private static final NumberFormat FORMAT = NumberFormat.getIntegerInstance(Locale.of("pt", "BR"));

    private final JLabel value = new JLabel("—");

    public StatChip(String caption, String iconName, String colorKey) {
        super(new BorderLayout(10, 0), 12, 14);
        JLabel icon = new JLabel(Icons.tinted(iconName, 22, colorKey));
        value.putClientProperty("FlatLaf.styleClass", "h3");
        JLabel text = new JLabel(caption);
        text.putClientProperty("FlatLaf.style", "foreground: $App.mutedForeground; font: -1");

        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        texts.add(value);
        texts.add(Box.createVerticalStrut(2));
        texts.add(text);

        add(icon, BorderLayout.WEST);
        add(texts, BorderLayout.CENTER);
        setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
    }

    public void setValue(long number) {
        value.setText(FORMAT.format(number));
    }

    public void clear() {
        value.setText("—");
    }
}
