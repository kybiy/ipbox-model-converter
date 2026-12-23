package br.com.ipboxmodelconverter.core;

import java.util.concurrent.CancellationException;

/** Lançada quando o usuário cancela a conversão. O arquivo de destino não é alterado. */
public class ConversionCancelledException extends CancellationException {
    public ConversionCancelledException() {
        super("Conversão cancelada pelo usuário.");
    }
}
