package br.com.ipboxmodelconverter.legacy;

import br.com.ipboxmodelconverter.core.CsvConverter;
import br.com.ipboxmodelconverter.core.EncodingOption;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Garante que a v2 gera exatamente os mesmos bytes que a v1 (código original preservado em
 * {@link LegacyConverterV1}) para centenas de arquivos gerados aleatoriamente.
 */
class LegacyParityTest {

    private static final String[] NUMBERS = {"12", "45-B", "SN", "S/N", "1200A", "", " 7 ", "88", "nº 10", "s.n."};
    private static final String[] DDDS = {"11", "(21)", "055 31", "", "5511", "011", "0055 41", "+55 (61)"};
    private static final String[] PHONES = {"98765-4321", "5511987654321", "3333-4444", "", "11 98765-4321",
            "005521987654321", "(48) 3222-1111", "abc"};
    private static final String[][] SOURCE_HEADER_SETS = {
            {"CNPJ", "Razão Social", "Número", "CEP", "DDD Celular 1", "Num Celular 1"},
            {"cnpj_empresa", "Nome", "numero do endereco", "Código Postal", "ddd", "telefone"},
            {"Documento", "CEP", "Nro", "Celular"},
            {"CNPJ Matriz", "CEP", "Número do Imóvel", "Cod Area", "Fone"},
    };
    private static final String[][] MODEL_HEADER_SETS = {
            {"DOCUMENTO", "CEP", "NUMERO", "TELEFONE"},
            {"NOME", "CNPJ", "CEP", "NÚMERO", "TEL", "OBS"},
            {"TELEFONE", "NRO", "DOCUMENTO", "CEP"},
    };

    @TempDir
    Path dir;

    private static ConvertFn legacy() throws NoSuchMethodException {
        Method m = LegacyConverterV1.class.getDeclaredMethod("convert",
                Path.class, Path.class, Path.class, String.class, Consumer.class);
        m.setAccessible(true);
        return (s, mo, o, enc) -> {
            try {
                m.invoke(null, s, mo, o, enc.label(), (Consumer<String>) x -> { });
            } catch (InvocationTargetException ex) {
                throw ex.getCause() instanceof Exception e ? e : new RuntimeException(ex.getCause());
            }
        };
    }

    interface ConvertFn {
        void convert(Path source, Path model, Path output, EncodingOption encoding) throws Exception;
    }

    @Test
    void outputIsByteIdenticalToVersion1() throws Exception {
        ConvertFn v1 = legacy();
        Random random = new Random(20261215L);
        Charset[] charsets = {StandardCharsets.UTF_8, Charset.forName("windows-1252"), Charset.forName("IBM850")};
        char[] delimiters = {';', ',', '\t', '|'};
        int compared = 0;
        int bothFailed = 0;
        int fixedInV2 = 0;

        for (int round = 0; round < 240; round++) {
            Charset charset = charsets[round % charsets.length];
            char delimiter = delimiters[random.nextInt(delimiters.length)];
            char modelDelimiter = delimiters[random.nextInt(delimiters.length)];
            String[] headers = SOURCE_HEADER_SETS[random.nextInt(SOURCE_HEADER_SETS.length)];
            String[] modelHeaders = MODEL_HEADER_SETS[random.nextInt(MODEL_HEADER_SETS.length)];

            StringBuilder src = new StringBuilder();
            boolean bom = charset == StandardCharsets.UTF_8 && random.nextBoolean();
            if (bom) src.append('\uFEFF');
            src.append(String.join(String.valueOf(delimiter), headers)).append(newline(random));
            int rows = 1 + random.nextInt(60);
            for (int r = 0; r < rows; r++) {
                if (random.nextInt(15) == 0) {
                    src.append(newline(random));
                    continue;
                }
                List<String> fields = new ArrayList<>();
                for (String h : headers) fields.add(valueFor(h, random));
                if (random.nextInt(20) == 0) fields.removeLast();
                if (random.nextInt(25) == 0) fields.add("extra");
                for (int i = 0; i < fields.size(); i++) {
                    if (i > 0) src.append(delimiter);
                    src.append(quoteMaybe(fields.get(i), delimiter, random));
                }
                src.append(newline(random));
            }
            if (random.nextBoolean()) src.setLength(src.length() - 1); // sem quebra de linha final

            String model = String.join(String.valueOf(modelDelimiter), modelHeaders) + "\r\nexemplo\r\n";
            Path source = dir.resolve("src" + round + ".csv");
            Path modelFile = dir.resolve("model" + round + ".csv");
            Files.writeString(source, src.toString(), charset);
            Files.writeString(modelFile, model, charset);

            for (EncodingOption encoding : EncodingOption.values()) {
                Path out1 = dir.resolve("v1-" + round + "-" + encoding + ".csv");
                Path out2 = dir.resolve("v2-" + round + "-" + encoding + ".csv");
                Exception e1 = null, e2 = null;
                try {
                    v1.convert(source, modelFile, out1, encoding);
                } catch (Exception ex) {
                    e1 = ex;
                }
                try {
                    CsvConverter.convert(source, modelFile, out2, encoding);
                } catch (Exception ex) {
                    e2 = ex;
                }
                String context = "rodada " + round + ", " + charset + ", " + encoding;
                if (e1 != null && e2 == null && bom && encoding == EncodingOption.WINDOWS_1252) {
                    // Correção intencional da v2: o BOM UTF-8 lido como Windows-1252 ("ï»¿") não
                    // impede mais reconhecer a primeira coluna. A v1 falhava nesse caso.
                    fixedInV2++;
                    continue;
                }
                if (e1 != null || e2 != null) {
                    assertNotNull(e1, context + ": só a v2 falhou: " + e2);
                    assertNotNull(e2, context + ": só a v1 falhou: " + e1);
                    assertEquals(e1.getMessage(), e2.getMessage(), context);
                    bothFailed++;
                } else {
                    assertArrayEquals(Files.readAllBytes(out1), Files.readAllBytes(out2), context);
                    compared++;
                }
            }
        }
        // Garante que o teste realmente comparou saídas (e não apenas erros).
        org.junit.jupiter.api.Assertions.assertTrue(compared > 300, "comparações: " + compared + ", falhas: " + bothFailed + ", corrigidos: " + fixedInV2);
        System.out.println("Paridade v1/v2: " + compared + " saídas idênticas, " + bothFailed
                + " erros idênticos, " + fixedInV2 + " casos corrigidos na v2");
    }

    private static String valueFor(String header, Random random) {
        String h = header.toLowerCase();
        if (h.contains("cnpj") || h.contains("documento")) {
            return String.format("%02d.%03d.%03d/0001-%02d", random.nextInt(100), random.nextInt(1000), random.nextInt(1000), random.nextInt(100));
        }
        if (h.contains("cep") || h.contains("postal")) return String.format("%05d-%03d", random.nextInt(100000), random.nextInt(1000));
        if (h.contains("mero") || h.equals("nro")) return NUMBERS[random.nextInt(NUMBERS.length)];
        if (h.contains("ddd") || h.contains("area")) return DDDS[random.nextInt(DDDS.length)];
        if (h.contains("celular") || h.contains("fone")) return PHONES[random.nextInt(PHONES.length)];
        return random.nextBoolean() ? "Empresa \"X\"; Ltda" : "Comércio São João";
    }

    private static String quoteMaybe(String value, char delimiter, Random random) {
        boolean mustQuote = value.indexOf(delimiter) >= 0 || value.indexOf('"') >= 0;
        if (mustQuote || random.nextInt(6) == 0) return "\"" + value.replace("\"", "\"\"") + "\"";
        return value;
    }

    private static String newline(Random random) {
        return switch (random.nextInt(3)) {
            case 0 -> "\n";
            case 1 -> "\r\n";
            default -> "\r";
        };
    }

    @Test
    void sanityCheckLegacyIsReachable() throws IOException, NoSuchMethodException {
        assertNotNull(legacy());
    }
}
