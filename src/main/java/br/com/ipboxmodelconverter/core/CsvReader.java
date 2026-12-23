package br.com.ipboxmodelconverter.core;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;

/**
 * Leitor de CSV que respeita delimitadores e aspas (inclusive aspas duplicadas e quebras de linha
 * dentro de campos entre aspas). Usa um buffer próprio para evitar o custo de leitura caractere
 * a caractere de um {@code PushbackReader} sincronizado.
 */
public final class CsvReader implements AutoCloseable {

    private static final int BUFFER_SIZE = 64 * 1024;

    private final Reader reader;
    private final char delimiter;
    private final char[] buffer = new char[BUFFER_SIZE];
    private int position;
    private int limit;
    private int lastFieldCount = 8;

    public CsvReader(Reader reader, char delimiter) {
        this.reader = reader;
        this.delimiter = delimiter;
    }

    private int read() throws IOException {
        if (position >= limit) {
            int n;
            do {
                n = reader.read(buffer, 0, buffer.length);
            } while (n == 0);
            if (n < 0) return -1;
            position = 0;
            limit = n;
        }
        return buffer[position++];
    }

    /** Devolve o último caractere lido (sempre existe no buffer após {@link #read()}). */
    private void unread() {
        position--;
    }

    /**
     * Lê o próximo registro.
     *
     * @return os campos do registro, ou {@code null} no fim do arquivo
     */
    public List<String> readRecord() throws IOException {
        List<String> fields = new ArrayList<>(lastFieldCount);
        StringBuilder field = new StringBuilder(32);
        boolean quoted = false;
        boolean started = false;

        while (true) {
            int next = read();
            if (next == -1) {
                if (quoted) throw new IOException("CSV inválido: campo entre aspas não foi fechado.");
                if (!started && fields.isEmpty() && field.isEmpty()) return null;
                fields.add(field.toString());
                return finish(fields);
            }
            char c = (char) next;
            started = true;

            if (quoted) {
                if (c == '"') {
                    int after = read();
                    if (after == '"') {
                        field.append('"');
                    } else {
                        quoted = false;
                        if (after != -1) unread();
                    }
                } else {
                    field.append(c);
                }
            } else if (c == '"' && field.isEmpty()) {
                quoted = true;
            } else if (c == delimiter) {
                fields.add(field.toString());
                field.setLength(0);
            } else if (c == '\n') {
                fields.add(field.toString());
                return finish(fields);
            } else if (c == '\r') {
                int after = read();
                if (after != '\n' && after != -1) unread();
                fields.add(field.toString());
                return finish(fields);
            } else {
                field.append(c);
            }
        }
    }

    private List<String> finish(List<String> fields) {
        lastFieldCount = Math.max(1, fields.size());
        return fields;
    }

    @Override
    public void close() throws IOException {
        reader.close();
    }
}
