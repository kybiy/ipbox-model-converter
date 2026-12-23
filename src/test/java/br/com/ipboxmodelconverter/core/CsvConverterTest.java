package br.com.ipboxmodelconverter.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CsvConverterTest {

    private static final Charset CP850 = Charset.forName("IBM850");
    private static final Charset WIN1252 = Charset.forName("windows-1252");

    @TempDir
    Path dir;

    private Path write(String name, String content, Charset charset) throws IOException {
        Path file = dir.resolve(name);
        Files.writeString(file, content, charset);
        return file;
    }

    private static String read(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    @Test
    void convertsAccordingToBusinessRules() throws IOException {
        Path source = write("ipbox.csv", """
                CNPJ;Razão Social;Número;CEP;DDD Celular 1;Num Celular 1
                12.345.678/0001-90;"Empresa A; Ltda";12A;01310-100;11;98765-4321
                98.765.432/0001-10;Empresa B;SN;22000-000;21;3333-4444
                11.111.111/0001-11;Empresa C;45-B;30130-010;;

                22.222.222/0001-22;Empresa D;S/N;40000-000;71;999999999
                33.333.333/0001-33;Empresa E;7;50000-000;(055) 81;5581987654321
                """, StandardCharsets.UTF_8);
        Path model = write("modelo.csv", "DOCUMENTO;CEP;NUMERO;TELEFONE\n1;2;3;4\n", StandardCharsets.UTF_8);
        Path output = dir.resolve("saida.csv");
        byte[] originalSource = Files.readAllBytes(source);

        ConversionStats stats = CsvConverter.convert(source, model, output, EncodingOption.AUTO);

        assertEquals("\uFEFFDOCUMENTO;CEP;NUMERO;TELEFONE\r\n"
                + "12345678000190;01310100;12;11987654321\r\n"
                + "11111111000111;30130010;45;\r\n"
                + "33333333000133;50000000;7;81987654321\r\n", read(output));
        assertEquals(5, stats.inputRows());
        assertEquals(3, stats.writtenRows());
        assertEquals(1, stats.blankRows());
        assertEquals(2, stats.discardedEmptyNumber());
        assertEquals(1, stats.missingPhone());
        assertEquals("UTF-8", stats.encoding());
        assertEquals(List.of("DOCUMENTO", "CEP", "NUMERO", "TELEFONE"), stats.outputHeaders());
        assertEquals(3, stats.preview().size());
        assertArrayEquals(originalSource, Files.readAllBytes(source), "a origem nunca deve ser alterada");
    }

    @Test
    void usesModelDelimiterAndKeepsExtraModelColumnsEmpty() throws IOException {
        Path source = write("ipbox.csv", "cnpj,cep,numero,telefone\n1,2,3,4\n", StandardCharsets.UTF_8);
        Path model = write("modelo.csv", "NOME|DOCUMENTO|CEP|NUMERO|TELEFONE|OBS\n", StandardCharsets.UTF_8);
        Path output = dir.resolve("saida.csv");
        CsvConverter.convert(source, model, output, EncodingOption.AUTO);
        assertEquals("\uFEFFNOME|DOCUMENTO|CEP|NUMERO|TELEFONE|OBS\r\n|1|2|3|4|\r\n", read(output));
    }

    @Test
    void autoDetectsCp850Headers() throws IOException {
        Path source = write("ipbox.csv", "CNPJ;Número;CEP;Telefone\n1;10;2;3\n", CP850);
        Path model = write("modelo.csv", "DOCUMENTO;CEP;NÚMERO;TELEFONE\n", CP850);
        Path output = dir.resolve("saida.csv");
        List<String> log = new ArrayList<>();
        ConversionStats stats = CsvConverter.convert(source, model, output, EncodingOption.AUTO, log::add, () -> false);
        assertEquals("IBM850", stats.encoding());
        assertTrue(log.stream().anyMatch(l -> l.contains("tentando outra")));
        assertEquals("\uFEFFDOCUMENTO;CEP;NÚMERO;TELEFONE\r\n1;2;10;3\r\n", read(output));
    }

    @Test
    void explicitWindows1252() throws IOException {
        Path source = write("ipbox.csv", "CNPJ;Número;CEP;Telefone\n1;10;2;3\n", WIN1252);
        Path model = write("modelo.csv", "DOCUMENTO;CEP;NUMERO;TELEFONE\n", WIN1252);
        Path output = dir.resolve("saida.csv");
        ConversionStats stats = CsvConverter.convert(source, model, output, EncodingOption.WINDOWS_1252);
        assertEquals("windows-1252", stats.encoding());
        assertEquals(1, stats.writtenRows());
    }

    @Test
    void utf8BomFileReadAsWindows1252StillFindsFirstColumn() throws IOException {
        // Correção v2: o BOM lido com a codificação errada ("ï»¿") não impede reconhecer o 1º cabeçalho.
        Path source = write("ipbox.csv", "\uFEFFCEP;CNPJ;Numero;Telefone\n2;1;10;3\n", StandardCharsets.UTF_8);
        Path model = write("modelo.csv", "DOCUMENTO;CEP;NUMERO;TELEFONE\n", StandardCharsets.UTF_8);
        Path output = dir.resolve("saida.csv");
        CsvConverter.convert(source, model, output, EncodingOption.WINDOWS_1252);
        assertEquals("\uFEFFDOCUMENTO;CEP;NUMERO;TELEFONE\r\n1;2;10;3\r\n", read(output));
    }

    @Test
    void missingSourceColumnsReportsHeaders() throws IOException {
        Path source = write("ipbox.csv", "CNPJ;Nome\n1;x\n", StandardCharsets.UTF_8);
        Path model = write("modelo.csv", "DOCUMENTO;CEP;NUMERO;TELEFONE\n", StandardCharsets.UTF_8);
        Path output = dir.resolve("saida.csv");
        HeaderMismatchException ex = assertThrows(HeaderMismatchException.class,
                () -> CsvConverter.convert(source, model, output, EncodingOption.UTF_8));
        assertTrue(ex.getMessage().startsWith("Não encontrei estas colunas no CSV do IPBox: CEP, NUMERO"), ex.getMessage());
        assertTrue(ex.getMessage().contains("Cabeçalhos lidos: [\"CNPJ\", \"Nome\"]"), ex.getMessage());
        assertFalse(Files.exists(output));
    }

    @Test
    void missingModelColumns() throws IOException {
        Path source = write("ipbox.csv", "CNPJ;CEP;NUMERO;TELEFONE\n1;2;3;4\n", StandardCharsets.UTF_8);
        Path model = write("modelo.csv", "DOCUMENTO;CEP\n", StandardCharsets.UTF_8);
        HeaderMismatchException ex = assertThrows(HeaderMismatchException.class,
                () -> CsvConverter.convert(source, model, dir.resolve("saida.csv"), EncodingOption.AUTO));
        assertTrue(ex.getMessage().endsWith("Faltando: NUMERO, TELEFONE"), ex.getMessage());
    }

    @Test
    void cancellationKeepsExistingOutputAndRemovesTempFile() throws IOException {
        StringBuilder sb = new StringBuilder("CNPJ;CEP;NUMERO;TELEFONE\n");
        for (int i = 0; i < 50_000; i++) sb.append(i).append(";1;2;3\n");
        Path source = write("ipbox.csv", sb.toString(), StandardCharsets.UTF_8);
        Path model = write("modelo.csv", "DOCUMENTO;CEP;NUMERO;TELEFONE\n", StandardCharsets.UTF_8);
        Path output = write("saida.csv", "conteúdo anterior", StandardCharsets.UTF_8);

        AtomicInteger checks = new AtomicInteger();
        assertThrows(ConversionCancelledException.class, () -> CsvConverter.convert(
                source, model, output, EncodingOption.UTF_8, ConversionListener.NONE, () -> checks.incrementAndGet() > 10));

        assertEquals("conteúdo anterior", read(output));
        try (Stream<Path> files = Files.list(dir)) {
            assertTrue(files.noneMatch(p -> p.getFileName().toString().endsWith(".tmp")), "arquivo temporário não removido");
        }
    }

    @Test
    void reportsProgressAndLimitsPreview() throws IOException {
        StringBuilder sb = new StringBuilder("CNPJ;CEP;NUMERO;TELEFONE\n");
        int rows = ConversionStats.PREVIEW_LIMIT + 250;
        for (int i = 0; i < rows; i++) sb.append(i).append(";1;2;3\n");
        Path source = write("ipbox.csv", sb.toString(), StandardCharsets.UTF_8);
        Path model = write("modelo.csv", "DOCUMENTO;CEP;NUMERO;TELEFONE\n", StandardCharsets.UTF_8);
        List<long[]> progress = new ArrayList<>();
        ConversionListener listener = new ConversionListener() {
            @Override
            public void log(String message) {
            }

            @Override
            public void progress(long bytesRead, long totalBytes, long rowCount) {
                progress.add(new long[]{bytesRead, totalBytes, rowCount});
            }
        };
        ConversionStats stats = CsvConverter.convert(source, model, dir.resolve("saida.csv"), EncodingOption.AUTO, listener, () -> false);
        assertEquals(rows, stats.writtenRows());
        assertEquals(ConversionStats.PREVIEW_LIMIT, stats.preview().size());
        long[] last = progress.getLast();
        assertEquals(last[1], last[0], "o progresso final deve ser 100%");
        assertEquals(rows, last[2]);
    }

    @Test
    void emptySourceFails() throws IOException {
        Path source = write("ipbox.csv", "", StandardCharsets.UTF_8);
        Path model = write("modelo.csv", "DOCUMENTO;CEP;NUMERO;TELEFONE\n", StandardCharsets.UTF_8);
        IOException ex = assertThrows(IOException.class,
                () -> CsvConverter.convert(source, model, dir.resolve("saida.csv"), EncodingOption.UTF_8));
        assertEquals("Arquivo sem cabeçalho: ipbox.csv", ex.getMessage());
    }

    @Test
    void sameFileDetection() throws IOException {
        Path a = write("A.csv", "x", StandardCharsets.UTF_8);
        assertTrue(CsvConverter.isSameFile(a, dir.resolve("sub/../A.csv")));
        assertFalse(CsvConverter.isSameFile(a, dir.resolve("B.csv")));
        assertFalse(CsvConverter.isSameFile(a, null));
        if (System.getProperty("os.name").toLowerCase().contains("win")) {
            assertTrue(CsvConverter.isSameFile(a, dir.resolve("a.CSV")));
        }
    }
}
