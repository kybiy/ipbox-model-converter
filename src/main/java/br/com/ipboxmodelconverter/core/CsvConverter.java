package br.com.ipboxmodelconverter.core;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Writer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

/**
 * Converte um CSV do IPBox para o formato do arquivo-modelo.
 * O modelo é usado apenas para obter a primeira linha (os cabeçalhos).
 *
 * <p>O arquivo é processado em fluxo (streaming): o consumo de memória não depende do
 * tamanho do CSV. O resultado é escrito em um arquivo temporário e só substitui o destino
 * quando a conversão termina com sucesso.</p>
 */
public final class CsvConverter {

    private static final int IO_BUFFER = 64 * 1024;
    private static final long PROGRESS_INTERVAL_NANOS = 100_000_000L; // 100 ms

    /** Tipo de dado de cada coluna do arquivo-modelo. */
    private enum Field { DOCUMENTO, CEP, NUMERO, TELEFONE, EMPTY }

    private CsvConverter() {
    }

    /** Converte sem relatório e sem possibilidade de cancelamento. */
    public static ConversionStats convert(Path source, Path model, Path output, EncodingOption encoding) throws IOException {
        return convert(source, model, output, encoding, ConversionListener.NONE, () -> false);
    }

    /**
     * Converte o CSV de origem.
     *
     * @param cancelled consultado periodicamente; quando verdadeiro a conversão é interrompida com
     *                  {@link ConversionCancelledException} e o destino não é alterado
     */
    public static ConversionStats convert(Path source, Path model, Path output, EncodingOption encoding,
                                          ConversionListener listener, BooleanSupplier cancelled) throws IOException {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(output, "output");
        List<Charset> candidates = (encoding == null ? EncodingOption.AUTO : encoding).charsets();
        IOException lastDecodingError = null;
        IOException lastHeaderError = null;
        for (Charset charset : candidates) {
            checkCancelled(cancelled);
            try {
                ConversionStats stats = convertWithCharset(source, model, output, charset, listener, cancelled);
                stats.encoding = charset.name();
                listener.log("Codificação utilizada: " + charset.name());
                return stats;
            } catch (HeaderMismatchException ex) {
                // Um arquivo CP850 pode ser lido sem erro como Windows-1252,
                // mas cabeçalhos como NÚMERO viram NéMERO e deixam de ser reconhecidos.
                // Se os cabeçalhos obrigatórios não forem encontrados, tentamos as outras codificações.
                if (candidates.size() > 1) {
                    lastHeaderError = ex;
                    listener.log("Os cabeçalhos não foram reconhecidos com " + charset.name() + "; tentando outra codificação...");
                    continue;
                }
                throw ex;
            } catch (IOException ex) {
                if (isDecodingError(ex) && candidates.size() > 1) {
                    lastDecodingError = ex;
                    listener.log("A codificação " + charset.name() + " não corresponde ao arquivo; tentando outra...");
                    continue;
                }
                throw ex;
            }
        }
        if (lastHeaderError != null) throw lastHeaderError;
        throw new IOException("Não consegui identificar a codificação do CSV. Tente selecionar Windows-1252 ou CP850.", lastDecodingError);
    }

    /**
     * Verdadeiro se os dois caminhos apontam para o mesmo arquivo. No Windows a comparação
     * ignora maiúsculas/minúsculas, e arquivos existentes são comparados com {@link Files#isSameFile}.
     */
    public static boolean isSameFile(Path a, Path b) {
        if (a == null || b == null) return false;
        Path na = a.toAbsolutePath().normalize();
        Path nb = b.toAbsolutePath().normalize();
        if (na.equals(nb)) return true;
        if (na.toString().equalsIgnoreCase(nb.toString())
                && System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) {
            return true;
        }
        try {
            return Files.exists(na) && Files.exists(nb) && Files.isSameFile(na, nb);
        } catch (IOException ex) {
            return false;
        }
    }

    private static ConversionStats convertWithCharset(Path source, Path model, Path output, Charset charset,
                                                      ConversionListener log, BooleanSupplier cancelled) throws IOException {
        List<String> modelHeaders = readHeaders(model, charset);
        int outDocumento = TextRules.findExact(modelHeaders, "documento", "cnpj");
        int outCep = TextRules.findExact(modelHeaders, "cep");
        int outNumero = TextRules.findExact(modelHeaders, "numero", "nro");
        int outTelefone = TextRules.findExact(modelHeaders, "telefone", "tel");
        List<String> missing = new ArrayList<>();
        if (outDocumento < 0) missing.add("DOCUMENTO");
        if (outCep < 0) missing.add("CEP");
        if (outNumero < 0) missing.add("NUMERO");
        if (outTelefone < 0) missing.add("TELEFONE");
        if (!missing.isEmpty()) {
            throw new HeaderMismatchException("O cabeçalho do arquivo-modelo precisa conter as colunas DOCUMENTO, CEP, NUMERO e TELEFONE. Faltando: "
                    + String.join(", ", missing));
        }

        char sourceDelimiter = detectDelimiter(source, charset);
        char modelDelimiter = detectDelimiter(model, charset);
        List<String> sourceHeaders = readHeaders(source, charset, sourceDelimiter);

        int cnpjIndex = TextRules.findCnpj(sourceHeaders);
        int cepIndex = TextRules.findExact(sourceHeaders, "cep", "codigopostal", "codigo postal");
        int numeroIndex = TextRules.findExact(sourceHeaders, "numero", "nmero", "numerodoendereco", "nmerodoendereco",
                "numeroendereco", "nmeroendereco", "numendereco", "numerodoimovel", "nmerodoimovel",
                "numeroimovel", "nro", "num");
        int dddIndex = TextRules.findExact(sourceHeaders, "dddcelular1", "dddcelular", "dddtelefone1",
                "dddtelefone", "ddd1", "ddd", "codigodearea", "codarea");
        int phoneIndex = TextRules.findExact(sourceHeaders, "numcelular1", "numerocelular1", "numcelular",
                "numerocelular", "telefonecelular", "numerodotelefone", "numtelefone",
                "telefone1", "telefone", "celular1", "celular", "fone", "numfone");

        List<String> missingSource = new ArrayList<>();
        if (cnpjIndex < 0) missingSource.add("CNPJ/DOCUMENTO");
        if (cepIndex < 0) missingSource.add("CEP");
        if (numeroIndex < 0) missingSource.add("NUMERO (número do endereço)");
        if (phoneIndex < 0) missingSource.add("NUM CELULAR/TELEFONE");
        if (!missingSource.isEmpty()) {
            String detectedHeaders = sourceHeaders.stream()
                    .map(h -> "\"" + h + "\"")
                    .collect(Collectors.joining(", "));
            throw new HeaderMismatchException("Não encontrei estas colunas no CSV do IPBox: " + String.join(", ", missingSource)
                    + ". Confira os cabeçalhos do arquivo de origem. Cabeçalhos lidos: ["
                    + detectedHeaders + "].");
        }

        log.log("Separador da origem: " + printableDelimiter(sourceDelimiter));
        log.log("Separador do modelo/saída: " + printableDelimiter(modelDelimiter));
        log.log("CNPJ/DOCUMENTO encontrado na coluna: " + sourceHeaders.get(cnpjIndex));
        log.log("CEP encontrado na coluna: " + sourceHeaders.get(cepIndex));
        log.log("NUMERO encontrado na coluna: " + sourceHeaders.get(numeroIndex));
        log.log("DDD encontrado na coluna: " + (dddIndex < 0 ? "não existe (será usado o telefone como estiver)" : sourceHeaders.get(dddIndex)));
        log.log("Telefone encontrado na coluna: " + sourceHeaders.get(phoneIndex));

        // O mapeamento das colunas de saída é calculado uma única vez (antes era recalculado a cada linha).
        Field[] layout = new Field[modelHeaders.size()];
        for (int i = 0; i < layout.length; i++) {
            String normalized = TextRules.normalizeHeader(modelHeaders.get(i));
            layout[i] = switch (normalized) {
                case "documento", "cnpj" -> Field.DOCUMENTO;
                case "cep" -> Field.CEP;
                case "numero", "nro" -> Field.NUMERO;
                case "telefone", "tel" -> Field.TELEFONE;
                default -> Field.EMPTY;
            };
        }

        Path absoluteOutput = output.toAbsolutePath().normalize();
        Path parent = absoluteOutput.getParent();
        if (parent == null) parent = Path.of(".").toAbsolutePath().normalize();
        Files.createDirectories(parent);
        Path temp = Files.createTempFile(parent, "ipbox-convert-", ".tmp");
        ConversionStats stats = new ConversionStats();
        stats.outputHeaders = List.copyOf(modelHeaders);
        long totalBytes = Math.max(1L, Files.size(source));
        boolean completed = false;
        try {
            CountingInputStream counting = new CountingInputStream(Files.newInputStream(source));
            try (CsvReader csv = new CsvReader(newDecodingReader(counting, charset), sourceDelimiter);
                 BufferedWriter writer = new BufferedWriter(
                         Files.newBufferedWriter(temp, StandardCharsets.UTF_8), IO_BUFFER)) {

                // BOM ajuda o Excel a interpretar corretamente o UTF-8.
                writer.write('\uFEFF');
                writeCsvRecord(writer, modelHeaders, modelDelimiter);

                List<String> readHeaders = nextNonEmptyRecord(csv);
                if (readHeaders == null) throw new IOException("O CSV do IPBox está vazio.");
                // O cabeçalho de origem já foi analisado separadamente; ignora-o aqui.
                log.progress(0, totalBytes, 0);
                long lastProgress = System.nanoTime();
                String[] outputRow = new String[layout.length];
                List<String> row;
                while ((row = csv.readRecord()) != null) {
                    if ((stats.inputRows & 0xFF) == 0) {
                        checkCancelled(cancelled);
                        long now = System.nanoTime();
                        if (now - lastProgress >= PROGRESS_INTERVAL_NANOS) {
                            lastProgress = now;
                            log.progress(counting.count(), totalBytes, stats.inputRows);
                        }
                    }
                    if (TextRules.isEmptyRecord(row)) {
                        stats.blankRows++;
                        continue;
                    }
                    stats.inputRows++;
                    if (row.size() != sourceHeaders.size()) stats.fieldCountWarnings++;

                    // Remove letras e demais caracteres não numéricos do número do endereço.
                    // Ex.: "12A" vira "12"; "SN" ou "S/N" fica vazio e a linha é descartada.
                    String numero = TextRules.digitsOnly(get(row, numeroIndex).trim());
                    if (numero.isEmpty()) {
                        stats.discardedEmptyNumber++;
                        continue;
                    }

                    String cnpj = TextRules.digitsOnly(get(row, cnpjIndex));
                    String cep = TextRules.digitsOnly(get(row, cepIndex));
                    String phone = TextRules.combinePhone(get(row, dddIndex), get(row, phoneIndex));
                    if (phone.isEmpty()) stats.missingPhone++;

                    for (int i = 0; i < layout.length; i++) {
                        outputRow[i] = switch (layout[i]) {
                            case DOCUMENTO -> cnpj;
                            case CEP -> cep;
                            case NUMERO -> numero;
                            case TELEFONE -> phone;
                            case EMPTY -> "";
                        };
                    }
                    writeCsvRecord(writer, outputRow, modelDelimiter);
                    if (stats.preview.size() < ConversionStats.PREVIEW_LIMIT) stats.preview.add(List.of(outputRow));
                    stats.writtenRows++;
                }
                log.progress(totalBytes, totalBytes, stats.inputRows);
            }
            checkCancelled(cancelled);
            try {
                Files.move(temp, absoluteOutput, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp, absoluteOutput, StandardCopyOption.REPLACE_EXISTING);
            }
            completed = true;
        } finally {
            if (!completed) Files.deleteIfExists(temp);
        }

        log.log("Linhas de dados lidas: " + stats.inputRows);
        log.log("Linhas totalmente vazias ignoradas: " + stats.blankRows);
        log.log("Linhas removidas porque NUMERO ficou vazio após limpeza: " + stats.discardedEmptyNumber);
        log.log("Linhas mantidas sem telefone: " + stats.missingPhone);
        if (stats.fieldCountWarnings > 0) {
            log.log("Aviso: " + stats.fieldCountWarnings + " linha(s) tinham quantidade de campos diferente do cabeçalho; os campos necessários foram lidos quando disponíveis.");
        }
        return stats;
    }

    private static void checkCancelled(BooleanSupplier cancelled) {
        if (cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) {
            throw new ConversionCancelledException();
        }
    }

    static List<String> readHeaders(Path file, Charset charset) throws IOException {
        return readHeaders(file, charset, detectDelimiter(file, charset));
    }

    private static List<String> readHeaders(Path file, Charset charset, char delimiter) throws IOException {
        try (CsvReader csv = new CsvReader(openReader(file, charset), delimiter)) {
            List<String> headers = nextNonEmptyRecord(csv);
            if (headers == null || headers.isEmpty()) throw new IOException("Arquivo sem cabeçalho: " + file.getFileName());
            List<String> cleaned = new ArrayList<>(headers.size());
            for (int i = 0; i < headers.size(); i++) {
                String header = headers.get(i);
                if (i == 0) {
                    header = header.replace("\uFEFF", "");
                    // BOM UTF-8 lido como Windows-1252 aparece como "ï»¿".
                    if (header.startsWith("\u00EF\u00BB\u00BF")) header = header.substring(3);
                }
                cleaned.add(header.trim());
            }
            return cleaned;
        }
    }

    private static List<String> nextNonEmptyRecord(CsvReader reader) throws IOException {
        List<String> row;
        while ((row = reader.readRecord()) != null) {
            if (!TextRules.isEmptyRecord(row)) return row;
        }
        return null;
    }

    private static String get(List<String> row, int index) {
        if (index < 0 || index >= row.size()) return "";
        String value = row.get(index);
        return value == null ? "" : value;
    }

    private static BufferedReader openReader(Path path, Charset charset) throws IOException {
        return newDecodingReader(Files.newInputStream(path), charset);
    }

    private static BufferedReader newDecodingReader(InputStream in, Charset charset) {
        var decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        return new BufferedReader(new InputStreamReader(in, decoder), IO_BUFFER);
    }

    private static boolean isDecodingError(Throwable ex) {
        Throwable current = ex;
        while (current != null) {
            if (current instanceof CharacterCodingException) return true;
            current = current.getCause();
        }
        return false;
    }

    /** Detecta o separador pela primeira linha não vazia (; , TAB ou |), ignorando o que está entre aspas. */
    static char detectDelimiter(Path path, Charset charset) throws IOException {
        try (BufferedReader reader = openReader(path, charset)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.trim().isEmpty()) continue;
                line = line.replace("\uFEFF", "");
                int semicolons = 0, commas = 0, tabs = 0, pipes = 0;
                boolean quoted = false;
                for (int i = 0; i < line.length(); i++) {
                    char c = line.charAt(i);
                    if (c == '"') {
                        if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') i++;
                        else quoted = !quoted;
                    } else if (!quoted) {
                        if (c == ';') semicolons++;
                        else if (c == ',') commas++;
                        else if (c == '\t') tabs++;
                        else if (c == '|') pipes++;
                    }
                }
                int max = Math.max(Math.max(semicolons, commas), Math.max(tabs, pipes));
                if (max == 0) return ';';
                if (semicolons == max) return ';';
                if (commas == max) return ',';
                if (tabs == max) return '\t';
                return '|';
            }
            return ';';
        }
    }

    static String printableDelimiter(char delimiter) {
        return delimiter == '\t' ? "TAB" : "'" + delimiter + "'";
    }

    static void writeCsvRecord(Writer writer, List<String> fields, char delimiter) throws IOException {
        writeCsvRecord(writer, fields.toArray(String[]::new), delimiter);
    }

    static void writeCsvRecord(Writer writer, String[] fields, char delimiter) throws IOException {
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) writer.write(delimiter);
            String value = fields[i] == null ? "" : fields[i];
            boolean quote = value.indexOf(delimiter) >= 0 || value.indexOf('"') >= 0
                    || value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0;
            if (quote) {
                writer.write('"');
                writer.write(value.replace("\"", "\"\""));
                writer.write('"');
            } else {
                writer.write(value);
            }
        }
        writer.write("\r\n");
    }

    /** Conta os bytes lidos, para calcular o progresso. */
    private static final class CountingInputStream extends FilterInputStream {
        private volatile long count;

        CountingInputStream(InputStream in) {
            super(in);
        }

        long count() {
            return count;
        }

        @Override
        public int read() throws IOException {
            int b = super.read();
            if (b >= 0) count++;
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int n = super.read(b, off, len);
            if (n > 0) count += n;
            return n;
        }

        @Override
        public long skip(long n) throws IOException {
            long skipped = super.skip(n);
            count += skipped;
            return skipped;
        }
    }
}
