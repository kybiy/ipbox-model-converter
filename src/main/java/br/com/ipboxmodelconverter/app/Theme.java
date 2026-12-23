package br.com.ipboxmodelconverter.app;

/** Tema visual escolhido pelo usuário. */
public enum Theme {
    SYSTEM("Seguir o Windows"),
    LIGHT("Claro"),
    DARK("Escuro");

    private final String label;

    Theme(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static Theme fromString(String value) {
        if (value != null) {
            for (Theme theme : values()) if (theme.name().equalsIgnoreCase(value)) return theme;
        }
        return SYSTEM;
    }
}
