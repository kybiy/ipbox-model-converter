package br.com.ipboxmodelconverter.core;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CsvReaderTest {

    private static List<List<String>> readAll(String text, char delimiter) throws IOException {
        List<List<String>> rows = new ArrayList<>();
        try (CsvReader reader = new CsvReader(new StringReader(text), delimiter)) {
            List<String> row;
            while ((row = reader.readRecord()) != null) rows.add(row);
        }
        return rows;
    }

    @Test
    void handlesQuotesDelimitersAndLineBreaks() throws IOException {
        String csv = "a;\"b;c\";\"d \"\"x\"\"\"\r\n\"multi\nline\";2;3\n\"\";;\r";
        List<List<String>> rows = readAll(csv, ';');
        assertEquals(List.of(
                List.of("a", "b;c", "d \"x\""),
                List.of("multi\nline", "2", "3"),
                List.of("", "", "")), rows);
    }

    @Test
    void lastLineWithoutNewline() throws IOException {
        assertEquals(List.of(List.of("1", "2"), List.of("3", "")), readAll("1,2\n3,", ','));
    }

    @Test
    void emptyInputReturnsNull() throws IOException {
        try (CsvReader reader = new CsvReader(new StringReader(""), ';')) {
            assertNull(reader.readRecord());
        }
    }

    @Test
    void blankLineIsSingleEmptyField() throws IOException {
        assertEquals(List.of(List.of("a"), List.of(""), List.of("b")), readAll("a\n\nb\n", ';'));
    }

    @Test
    void unclosedQuoteFails() {
        IOException ex = assertThrows(IOException.class, () -> readAll("a;\"abc", ';'));
        assertEquals("CSV inválido: campo entre aspas não foi fechado.", ex.getMessage());
    }

    @Test
    void fieldsLargerThanBuffer() throws IOException {
        String big = "x".repeat(200_000);
        assertEquals(List.of(List.of(big, "z")), readAll(big + ";z\r\n", ';'));
    }

    @Test
    void escapedQuoteSplitAcrossBufferBoundary() throws IOException {
        // A primeira aspa do par "" é o último caractere do buffer de 64 KiB; a segunda vem na próxima leitura.
        String a = "a".repeat(64 * 1024 - 2);
        String csv = "\"" + a + "\"\"b\";c\n";
        assertEquals(List.of(List.of(a + "\"b", "c")), readAll(csv, ';'));
    }

    @Test
    void closingQuoteAtBufferBoundary() throws IOException {
        // A aspa de fechamento é o último caractere do buffer; o separador vem na próxima leitura.
        String a = "a".repeat(64 * 1024 - 2);
        String csv = "\"" + a + "\";c\n";
        assertEquals(List.of(List.of(a, "c")), readAll(csv, ';'));
    }

    @Test
    void crAtBufferBoundary() throws IOException {
        String a = "a".repeat(64 * 1024 - 1);
        assertEquals(List.of(List.of(a), List.of("b")), readAll(a + "\r\nb", ';'));
    }
}
