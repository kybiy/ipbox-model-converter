package br.com.ipboxmodelconverter.ui;

import com.formdev.flatlaf.extras.FlatSVGIcon;

import javax.swing.Icon;
import javax.swing.UIManager;
import java.awt.Color;

/**
 * Ícones vetoriais (SVG) do aplicativo. A cor é resolvida no momento da pintura a partir do
 * tema atual, então os ícones acompanham a troca entre claro e escuro sem precisar ser recriados.
 */
public final class Icons {

    private static final String BASE = "br/com/ipboxmodelconverter/icons/";

    private Icons() {
    }

    /** Ícone com a cor padrão de ícones do tema. */
    public static Icon get(String name, int size) {
        return tinted(name, size, "App.iconForeground");
    }

    /** Ícone pintado com uma cor do tema ({@code UIManager} key), por exemplo {@code App.success}. */
    public static Icon tinted(String name, int size, String colorKey) {
        FlatSVGIcon icon = new FlatSVGIcon(BASE + name + ".svg", size, size, Icons.class.getClassLoader());
        icon.setColorFilter(new FlatSVGIcon.ColorFilter(c -> {
            Color color = UIManager.getColor(colorKey);
            return color != null ? color : UIManager.getColor("Label.foreground");
        }));
        return icon;
    }

    /** Ícone com cor fixa (por exemplo branco, em botões de destaque). */
    public static Icon fixed(String name, int size, Color color) {
        FlatSVGIcon icon = new FlatSVGIcon(BASE + name + ".svg", size, size, Icons.class.getClassLoader());
        icon.setColorFilter(new FlatSVGIcon.ColorFilter(c -> color));
        return icon;
    }
}
