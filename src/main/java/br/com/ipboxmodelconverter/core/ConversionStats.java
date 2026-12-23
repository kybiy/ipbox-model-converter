package br.com.ipboxmodelconverter.core;

import java.util.ArrayList;
import java.util.List;

/** Totais da conversão e uma amostra das primeiras linhas gravadas (para pré-visualização). */
public final class ConversionStats {

    /** Máximo de linhas guardadas para pré-visualização, para não consumir memória com arquivos grandes. */
    public static final int PREVIEW_LIMIT = 500;

    long inputRows;
    long writtenRows;
    long blankRows;
    long discardedEmptyNumber;
    long missingPhone;
    long fieldCountWarnings;
    String encoding;
    List<String> outputHeaders = List.of();
    final List<List<String>> preview = new ArrayList<>();

    public long inputRows() { return inputRows; }
    public long writtenRows() { return writtenRows; }
    public long blankRows() { return blankRows; }
    public long discardedEmptyNumber() { return discardedEmptyNumber; }
    public long missingPhone() { return missingPhone; }
    public long fieldCountWarnings() { return fieldCountWarnings; }
    public String encoding() { return encoding; }
    public List<String> outputHeaders() { return outputHeaders; }
    public List<List<String>> preview() { return preview; }
}
