package br.com.ipboxmodelconverter.core;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Opções de codificação do CSV do IPBox oferecidas na interface. */
public enum EncodingOption {
    AUTO("Automático (recomendado)"),
    UTF_8("UTF-8"),
    WINDOWS_1252("Windows-1252"),
    CP850("CP850");

    private final String label;

    EncodingOption(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** Codificações tentadas, em ordem. No modo automático: UTF-8, Windows-1252 e CP850. */
    public List<Charset> charsets() {
        return switch (this) {
            case UTF_8 -> List.of(StandardCharsets.UTF_8);
            case WINDOWS_1252 -> List.of(Charset.forName("windows-1252"));
            case CP850 -> List.of(Charset.forName("IBM850"));
            case AUTO -> List.of(StandardCharsets.UTF_8, Charset.forName("windows-1252"), Charset.forName("IBM850"));
        };
    }

    /** Converte o nome salvo nas preferências (ou o rótulo da v1.x) em uma opção; usa AUTO como padrão. */
    public static EncodingOption fromString(String value) {
        if (value != null) {
            for (EncodingOption option : values()) {
                if (option.name().equalsIgnoreCase(value) || option.label.equalsIgnoreCase(value)) return option;
            }
        }
        return AUTO;
    }

    @Override
    public String toString() {
        return label;
    }
}
