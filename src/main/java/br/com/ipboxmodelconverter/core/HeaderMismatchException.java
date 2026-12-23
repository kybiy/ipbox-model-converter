package br.com.ipboxmodelconverter.core;

import java.io.IOException;

/**
 * Indica que as colunas obrigatórias não foram encontradas nos cabeçalhos.
 * No modo automático, faz o conversor tentar a próxima codificação.
 */
public class HeaderMismatchException extends IOException {
    public HeaderMismatchException(String message) {
        super(message);
    }
}
