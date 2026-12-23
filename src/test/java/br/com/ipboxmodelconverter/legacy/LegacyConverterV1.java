package br.com.ipboxmodelconverter.legacy;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PushbackReader;
import java.nio.charset.Charset;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * CÓPIA INALTERADA DA VERSÃO 1.0.0 (apenas pacote e nome da classe mudaram).
 * Usada somente nos testes, como referência para garantir que a v2 gera exatamente a mesma saída.
 *
 * --- documentação original ---
 * Converte um CSV do IPBox para o formato do arquivo-modelo.
 * O modelo é usado apenas para obter a primeira linha (os cabeçalhos).
 * Não utiliza bibliotecas externas.
 */
public class LegacyConverterV1 extends JFrame {

    private final JTextField sourceField = createPathField();
    private final JTextField modelField = createPathField();
    private final JTextField outputField = createPathField();
    private final JComboBox<String> encodingCombo = new JComboBox<>(new String[]{
            "Automático (recomendado)", "UTF-8", "Windows-1252", "CP850"
    });
    private final JTextArea logArea = new JTextArea();
    private final JButton runButton = new JButton("Converter CSV");

    private Path sourcePath;
    private Path modelPath;
    private Path outputPath;

    public LegacyConverterV1() {
        super("IPBox → Arquivo Modelo");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(780, 590));
        setLocationRelativeTo(null);
        buildUi();
    }

    private static JTextField createPathField() {
        JTextField field = new JTextField();
        field.setEditable(false);
        field.setColumns(42);
        return field;
    }

    private void buildUi() {
        JPanel root = new JPanel(new BorderLayout(12, 12));
        root.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));

        JLabel title = new JLabel("Converter IPBox para o arquivo-modelo");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 19f));
        JLabel subtitle = new JLabel("Limpa CNPJ e CEP, remove letras do NUMERO e descarta a linha apenas se não sobrar nenhum dígito; une DDD + telefone.");

        JPanel north = new JPanel(new BorderLayout(0, 6));
        north.add(title, BorderLayout.NORTH);
        north.add(subtitle, BorderLayout.SOUTH);
        root.add(north, BorderLayout.NORTH);

        JPanel files = new JPanel(new GridBagLayout());
        files.setBorder(BorderFactory.createTitledBorder("Arquivos"));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(7, 7, 7, 7);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 0;
        gbc.gridx = 0;
        gbc.gridy = 0;
        files.add(new JLabel("CSV do IPBox:"), gbc);
        gbc.gridx = 1;
        gbc.weightx = 1;
        files.add(sourceField, gbc);
        gbc.gridx = 2;
        gbc.weightx = 0;
        JButton sourceButton = new JButton("Selecionar...");
        sourceButton.addActionListener(e -> chooseSource());
        files.add(sourceButton, gbc);

        gbc.gridx = 0;
        gbc.gridy++;
        gbc.weightx = 0;
        files.add(new JLabel("Arquivo-modelo:"), gbc);
        gbc.gridx = 1;
        gbc.weightx = 1;
        files.add(modelField, gbc);
        gbc.gridx = 2;
        gbc.weightx = 0;
        JButton modelButton = new JButton("Selecionar...");
        modelButton.addActionListener(e -> chooseModel());
        files.add(modelButton, gbc);

        gbc.gridx = 0;
        gbc.gridy++;
        gbc.weightx = 0;
        files.add(new JLabel("Salvar resultado em:"), gbc);
        gbc.gridx = 1;
        gbc.weightx = 1;
        files.add(outputField, gbc);
        gbc.gridx = 2;
        gbc.weightx = 0;
        JButton outputButton = new JButton("Escolher...");
        outputButton.addActionListener(e -> chooseOutput());
        files.add(outputButton, gbc);

        gbc.gridx = 0;
        gbc.gridy++;
        gbc.weightx = 0;
        files.add(new JLabel("Codificação do IPBox:"), gbc);
        gbc.gridx = 1;
        gbc.gridwidth = 2;
        gbc.weightx = 1;
        files.add(encodingCombo, gbc);
        gbc.gridwidth = 1;

        JPanel middle = new JPanel(new BorderLayout(0, 8));
        middle.add(files, BorderLayout.NORTH);
        logArea.setEditable(false);
        logArea.setLineWrap(false);
        logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        logArea.setText("Selecione o CSV do IPBox e o arquivo-modelo.\n"
                + "O arquivo-modelo serve somente para copiar os cabeçalhos; as linhas de exemplo dele não serão copiadas.\n");
        JScrollPane scroll = new JScrollPane(logArea);
        scroll.setBorder(BorderFactory.createTitledBorder("Relatório da conversão"));
        middle.add(scroll, BorderLayout.CENTER);
        root.add(middle, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton clearButton = new JButton("Limpar relatório");
        clearButton.addActionListener(e -> logArea.setText(""));
        runButton.setFont(runButton.getFont().deriveFont(Font.BOLD));
        runButton.addActionListener(e -> startConversion());
        bottom.add(clearButton);
        bottom.add(runButton);
        root.add(bottom, BorderLayout.SOUTH);

        setContentPane(root);
        pack();
        setMinimumSize(new Dimension(800, 600));
        setLocationRelativeTo(null);
    }

    private void chooseSource() {
        Path chosen = chooseCsv("Selecione o CSV gerado pelo IPBox", false, sourcePath);
        if (chosen != null) {
            sourcePath = chosen;
            sourceField.setText(chosen.toString());
            if (outputPath == null) {
                outputPath = chosen.resolveSibling("ipbox_convertido.csv");
                outputField.setText(outputPath.toString());
            }
        }
    }

    private void chooseModel() {
        Path chosen = chooseCsv("Selecione o arquivo-modelo", false, modelPath);
        if (chosen != null) {
            modelPath = chosen;
            modelField.setText(chosen.toString());
        }
    }

    private void chooseOutput() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Salvar CSV convertido");
        chooser.setSelectedFile(outputPath == null
                ? new java.io.File("ipbox_convertido.csv") : outputPath.toFile());
        chooser.setFileFilter(new FileNameExtensionFilter("Arquivos CSV (*.csv)", "csv"));
        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            Path selected = chooser.getSelectedFile().toPath();
            if (!selected.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".csv")) {
                selected = selected.resolveSibling(selected.getFileName() + ".csv");
            }
            outputPath = selected.toAbsolutePath().normalize();
            outputField.setText(outputPath.toString());
        }
    }

    private Path chooseCsv(String title, boolean save, Path current) {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle(title);
        chooser.setFileFilter(new FileNameExtensionFilter("Arquivos CSV (*.csv)", "csv"));
        if (current != null) chooser.setSelectedFile(current.toFile());
        int result = save ? chooser.showSaveDialog(this) : chooser.showOpenDialog(this);
        return result == JFileChooser.APPROVE_OPTION
                ? chooser.getSelectedFile().toPath().toAbsolutePath().normalize() : null;
    }

    private void startConversion() {
        if (sourcePath == null || modelPath == null || outputPath == null) {
            JOptionPane.showMessageDialog(this,
                    "Selecione o CSV do IPBox, o arquivo-modelo e o destino do resultado.",
                    "Arquivos não selecionados", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (!Files.isRegularFile(sourcePath)) {
            showError("O CSV do IPBox não foi encontrado.");
            return;
        }
        if (!Files.isRegularFile(modelPath)) {
            showError("O arquivo-modelo não foi encontrado.");
            return;
        }
        if (sourcePath.equals(outputPath) || modelPath.equals(outputPath)) {
            showError("O resultado não pode sobrescrever o CSV de origem nem o arquivo-modelo.");
            return;
        }

        String encodingChoice = Objects.toString(encodingCombo.getSelectedItem(), "Automático (recomendado)");
        runButton.setEnabled(false);
        appendLog("\n============================================================\n");
        appendLog("Iniciando conversão...\nOrigem: " + sourcePath + "\nModelo: " + modelPath + "\nDestino: " + outputPath + "\n");

        new SwingWorker<Stats, String>() {
            @Override
            protected Stats doInBackground() throws Exception {
                return convert(sourcePath, modelPath, outputPath, encodingChoice,
                        message -> publish(message));
            }

            @Override
            protected void process(List<String> chunks) {
                for (String line : chunks) appendLog(line + "\n");
            }

            @Override
            protected void done() {
                runButton.setEnabled(true);
                try {
                    Stats stats = get();
                    appendLog("\nCONCLUÍDO: " + stats.writtenRows + " registros gravados em:\n" + outputPath + "\n");
                    JOptionPane.showMessageDialog(LegacyConverterV1.this,
                            "Conversão concluída!\nRegistros gravados: " + stats.writtenRows
                                    + "\nLinhas removidas porque NUMERO ficou vazio após limpeza: " + stats.discardedEmptyNumber
                                    + "\n\nArquivo: " + outputPath,
                            "Conversão concluída", JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                    appendLog("\nERRO: " + cause.getMessage() + "\n");
                    JOptionPane.showMessageDialog(LegacyConverterV1.this,
                            "Não foi possível converter o arquivo:\n" + cause.getMessage(),
                            "Erro na conversão", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void appendLog(String text) {
        logArea.append(text);
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(this, message, "Erro", JOptionPane.ERROR_MESSAGE);
    }

    private static Stats convert(Path source, Path model, Path output,
                                 String encodingChoice, Consumer<String> log) throws Exception {
        List<Charset> candidates = selectedCharsets(encodingChoice);
        IOException lastDecodingError = null;
        IOException lastHeaderError = null;
        for (Charset charset : candidates) {
            try {
                Stats stats = convertWithCharset(source, model, output, charset, log);
                stats.encoding = charset.name();
                log.accept("Codificação utilizada: " + charset.name());
                return stats;
            } catch (IOException ex) {
                // Um arquivo CP850 pode ser lido sem erro como Windows-1252,
                // mas cabeçalhos como NÚMERO viram NéMERO e deixam de ser reconhecidos.
                // Se os cabeçalhos obrigatórios não forem encontrados, tentamos as outras codificações.
                if (candidates.size() > 1 && isHeaderMismatch(ex)) {
                    lastHeaderError = ex;
                    log.accept("Os cabeçalhos não foram reconhecidos com " + charset.name() + "; tentando outra codificação...");
                    continue;
                }
                if (isDecodingError(ex) && candidates.size() > 1) {
                    lastDecodingError = ex;
                    log.accept("A codificação " + charset.name() + " não corresponde ao arquivo; tentando outra...");
                    continue;
                }
                throw ex;
            }
        }
        if (lastHeaderError != null) throw lastHeaderError;
        throw new IOException("Não consegui identificar a codificação do CSV. Tente selecionar Windows-1252 ou CP850.", lastDecodingError);
    }

    private static boolean isHeaderMismatch(IOException ex) {
        String message = ex.getMessage();
        return message != null && (message.contains("Não encontrei estas colunas no CSV do IPBox")
                || message.contains("O cabeçalho do arquivo-modelo precisa conter"));
    }

    private static List<Charset> selectedCharsets(String choice) {
        if (choice.startsWith("UTF-8")) return List.of(StandardCharsets.UTF_8);
        if (choice.startsWith("Windows-1252")) return List.of(Charset.forName("windows-1252"));
        if (choice.startsWith("CP850")) return List.of(Charset.forName("IBM850"));
        return Arrays.asList(StandardCharsets.UTF_8, Charset.forName("windows-1252"), Charset.forName("IBM850"));
    }

    private static Stats convertWithCharset(Path source, Path model, Path output,
                                            Charset charset, Consumer<String> log) throws IOException {
        List<String> modelHeaders = readHeaders(model, charset);
        int outDocumento = findExact(modelHeaders, "documento", "cnpj");
        int outCep = findExact(modelHeaders, "cep");
        int outNumero = findExact(modelHeaders, "numero", "nro");
        int outTelefone = findExact(modelHeaders, "telefone", "tel");
        List<String> missing = new ArrayList<>();
        if (outDocumento < 0) missing.add("DOCUMENTO");
        if (outCep < 0) missing.add("CEP");
        if (outNumero < 0) missing.add("NUMERO");
        if (outTelefone < 0) missing.add("TELEFONE");
        if (!missing.isEmpty()) {
            throw new IOException("O cabeçalho do arquivo-modelo precisa conter as colunas DOCUMENTO, CEP, NUMERO e TELEFONE. Faltando: "
                    + String.join(", ", missing));
        }

        char sourceDelimiter = detectDelimiter(source, charset);
        char modelDelimiter = detectDelimiter(model, charset);
        List<String> sourceHeaders = readHeaders(source, charset);

        int cnpjIndex = findCnpj(sourceHeaders);
        int cepIndex = findExact(sourceHeaders, "cep", "codigopostal", "codigo postal");
        int numeroIndex = findExact(sourceHeaders, "numero", "nmero", "numerodoendereco", "nmerodoendereco",
                "numeroendereco", "nmeroendereco", "numendereco", "numerodoimovel", "nmerodoimovel",
                "numeroimovel", "nro", "num");
        int dddIndex = findExact(sourceHeaders, "dddcelular1", "dddcelular", "dddtelefone1",
                "dddtelefone", "ddd1", "ddd", "codigodearea", "codarea");
        int phoneIndex = findExact(sourceHeaders, "numcelular1", "numerocelular1", "numcelular",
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
                    .collect(java.util.stream.Collectors.joining(", "));
            throw new IOException("Não encontrei estas colunas no CSV do IPBox: " + String.join(", ", missingSource)
                    + ". Confira os cabeçalhos do arquivo de origem. Cabeçalhos lidos: ["
                    + detectedHeaders + "].");
        }

        log.accept("Separador da origem: " + printableDelimiter(sourceDelimiter));
        log.accept("Separador do modelo/saída: " + printableDelimiter(modelDelimiter));
        log.accept("CNPJ/DOCUMENTO encontrado na coluna: " + sourceHeaders.get(cnpjIndex));
        log.accept("CEP encontrado na coluna: " + sourceHeaders.get(cepIndex));
        log.accept("NUMERO encontrado na coluna: " + sourceHeaders.get(numeroIndex));
        log.accept("DDD encontrado na coluna: " + (dddIndex < 0 ? "não existe (será usado o telefone como estiver)" : sourceHeaders.get(dddIndex)));
        log.accept("Telefone encontrado na coluna: " + sourceHeaders.get(phoneIndex));

        Path absoluteOutput = output.toAbsolutePath().normalize();
        Path parent = absoluteOutput.getParent();
        if (parent == null) parent = Paths.get(".").toAbsolutePath().normalize();
        Files.createDirectories(parent);
        Path temp = Files.createTempFile(parent, "ipbox-convert-", ".tmp");
        Stats stats = new Stats();
        boolean completed = false;
        try {
            try (BufferedReader reader = openReader(source, charset);
                 CsvReader csv = new CsvReader(reader, sourceDelimiter);
                 BufferedWriter writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {

                // BOM ajuda o Excel a interpretar corretamente o UTF-8.
                writer.write('\uFEFF');
                writeCsvRecord(writer, modelHeaders, modelDelimiter);

                List<String> readHeaders = nextNonEmptyRecord(csv);
                if (readHeaders == null) throw new IOException("O CSV do IPBox está vazio.");
                // O cabeçalho de origem já foi analisado separadamente; ignora-o aqui.
                List<String> row;
                while ((row = csv.readRecord()) != null) {
                    if (isEmptyRecord(row)) {
                        stats.blankRows++;
                        continue;
                    }
                    stats.inputRows++;
                    if (row.size() != sourceHeaders.size()) stats.fieldCountWarnings++;

                    String rawNumero = get(row, numeroIndex).trim();
                    // Remove letras e demais caracteres não numéricos do número do endereço.
                    // Ex.: "12A" vira "12"; "SN" ou "S/N" fica vazio e a linha é descartada.
                    String numero = digitsOnly(rawNumero);
                    if (numero.isEmpty()) {
                        stats.discardedEmptyNumber++;
                        continue;
                    }

                    String cnpj = digitsOnly(get(row, cnpjIndex));
                    String cep = digitsOnly(get(row, cepIndex));
                    String phone = combinePhone(get(row, dddIndex), get(row, phoneIndex));
                    if (phone.isEmpty()) stats.missingPhone++;

                    List<String> outputRow = new ArrayList<>(modelHeaders.size());
                    for (String header : modelHeaders) {
                        String normalized = normalizeHeader(header);
                        if (normalized.equals("documento") || normalized.equals("cnpj")) outputRow.add(cnpj);
                        else if (normalized.equals("cep")) outputRow.add(cep);
                        else if (normalized.equals("numero") || normalized.equals("nro")) outputRow.add(numero);
                        else if (normalized.equals("telefone") || normalized.equals("tel")) outputRow.add(phone);
                        else outputRow.add("");
                    }
                    writeCsvRecord(writer, outputRow, modelDelimiter);
                    stats.writtenRows++;
                }
            }
            try {
                Files.move(temp, absoluteOutput, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp, absoluteOutput, StandardCopyOption.REPLACE_EXISTING);
            }
            completed = true;
        } finally {
            if (!completed) Files.deleteIfExists(temp);
        }

        log.accept("Linhas de dados lidas: " + stats.inputRows);
        log.accept("Linhas totalmente vazias ignoradas: " + stats.blankRows);
        log.accept("Linhas removidas porque NUMERO ficou vazio após limpeza: " + stats.discardedEmptyNumber);
        log.accept("Linhas mantidas sem telefone: " + stats.missingPhone);
        if (stats.fieldCountWarnings > 0) {
            log.accept("Aviso: " + stats.fieldCountWarnings + " linha(s) tinham quantidade de campos diferente do cabeçalho; os campos necessários foram lidos quando disponíveis.");
        }
        return stats;
    }

    private static List<String> readHeaders(Path file, Charset charset) throws IOException {
        char delimiter = detectDelimiter(file, charset);
        try (CsvReader csv = new CsvReader(openReader(file, charset), delimiter)) {
            List<String> headers = nextNonEmptyRecord(csv);
            if (headers == null || headers.isEmpty()) throw new IOException("Arquivo sem cabeçalho: " + file.getFileName());
            List<String> cleaned = new ArrayList<>(headers.size());
            for (int i = 0; i < headers.size(); i++) {
                String header = headers.get(i);
                if (i == 0) header = header.replace("\uFEFF", "");
                cleaned.add(header.trim());
            }
            return cleaned;
        }
    }

    private static List<String> nextNonEmptyRecord(CsvReader reader) throws IOException {
        List<String> row;
        while ((row = reader.readRecord()) != null) {
            if (!isEmptyRecord(row)) return row;
        }
        return null;
    }

    private static int findCnpj(List<String> headers) {
        int index = findExact(headers, "cnpj", "cnpjempresa", "cnpjestabelecimento", "cnpjraiz", "documento");
        if (index >= 0) return index;
        for (int i = 0; i < headers.size(); i++) {
            String h = normalizeHeader(headers.get(i));
            if (h.contains("cnpj") && !h.contains("cpf") && !h.contains("socio")) return i;
        }
        return -1;
    }

    private static int findExact(List<String> headers, String... aliases) {
        for (String alias : aliases) {
            String expected = normalizeHeader(alias);
            for (int i = 0; i < headers.size(); i++) {
                if (normalizeHeader(headers.get(i)).equals(expected)) return i;
            }
        }
        return -1;
    }

    private static String normalizeHeader(String value) {
        if (value == null) return "";
        String repaired = value.replace("\uFEFF", "").trim();

        // Corrige caracteres frequentes de CSVs exportados com CP850 e depois
        // interpretados como Windows-1252. Ex.: "N£mero" deve ser "Numero".
        repaired = repaired
                .replace("£", "u")
                .replace("Æ", "a").replace("æ", "a")
                .replace("‡", "c")
                .replace("¢", "o")
                .replace("¡", "i")
                .replace("Ãº", "u").replace("Ãš", "u")
                .replace("Ã£", "a").replace("Ãµ", "o")
                .replace("Ã¡", "a").replace("Ã¢", "a")
                .replace("Ã©", "e").replace("Ãª", "e")
                .replace("Ã­", "i")
                .replace("Ã³", "o").replace("Ã´", "o")
                .replace("Ã§", "c");

        String decomposed = Normalizer.normalize(repaired, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return decomposed.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static String digitsOnly(String value) {
        return value == null ? "" : value.replaceAll("[^0-9]", "");
    }

    private static String combinePhone(String rawDdd, String rawPhone) {
        String ddd = digitsOnly(rawDdd);
        String phone = digitsOnly(rawPhone);

        // Remove prefixo internacional quando ele aparece junto do DDD.
        if (ddd.startsWith("0055") && ddd.length() > 4) ddd = ddd.substring(4);
        else if (ddd.startsWith("55") && ddd.length() > 2) ddd = ddd.substring(2);
        if (ddd.length() == 3 && ddd.startsWith("0")) ddd = ddd.substring(1);
        if (ddd.length() > 2) ddd = ddd.substring(ddd.length() - 2);

        if (phone.startsWith("0055") && (phone.length() == 14 || phone.length() == 15)) {
            phone = phone.substring(4);
        } else if (phone.startsWith("55") && (phone.length() == 12 || phone.length() == 13)) {
            phone = phone.substring(2);
        }

        if (phone.isEmpty()) return "";
        if (ddd.isEmpty()) return phone;
        // Se o campo de telefone já trouxer DDD + número, não duplica o DDD.
        if ((phone.length() == 10 || phone.length() == 11) && phone.startsWith(ddd)) return phone;
        return ddd + phone;
    }

    private static String get(List<String> row, int index) {
        if (index < 0 || index >= row.size()) return "";
        return row.get(index) == null ? "" : row.get(index);
    }

    private static boolean isEmptyRecord(List<String> row) {
        if (row == null || row.isEmpty()) return true;
        for (String field : row) if (field != null && !field.trim().isEmpty()) return false;
        return true;
    }

    private static BufferedReader openReader(Path path, Charset charset) throws IOException {
        var decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        return new BufferedReader(new InputStreamReader(Files.newInputStream(path), decoder));
    }

    private static boolean isDecodingError(Throwable ex) {
        Throwable current = ex;
        while (current != null) {
            if (current instanceof CharacterCodingException) return true;
            current = current.getCause();
        }
        return false;
    }

    private static char detectDelimiter(Path path, Charset charset) throws IOException {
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

    private static String printableDelimiter(char delimiter) {
        return delimiter == '\t' ? "TAB" : "'" + delimiter + "'";
    }

    private static void writeCsvRecord(BufferedWriter writer, List<String> fields, char delimiter) throws IOException {
        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) writer.write(delimiter);
            String value = fields.get(i) == null ? "" : fields.get(i);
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

    private static final class Stats {
        long inputRows;
        long writtenRows;
        long blankRows;
        long discardedEmptyNumber;
        long missingPhone;
        long fieldCountWarnings;
        String encoding;
    }

    /** CSV reader que respeita delimitadores e aspas, inclusive aspas duplicadas. */
    private static final class CsvReader implements AutoCloseable {
        private final PushbackReader reader;
        private final char delimiter;

        CsvReader(BufferedReader reader, char delimiter) {
            this.reader = new PushbackReader(reader, 1);
            this.delimiter = delimiter;
        }

        List<String> readRecord() throws IOException {
            List<String> fields = new ArrayList<>();
            StringBuilder field = new StringBuilder();
            boolean quoted = false;
            boolean started = false;

            while (true) {
                int next = reader.read();
                if (next == -1) {
                    if (quoted) throw new IOException("CSV inválido: campo entre aspas não foi fechado.");
                    if (!started && fields.isEmpty() && field.length() == 0) return null;
                    fields.add(field.toString());
                    return fields;
                }
                char c = (char) next;
                started = true;

                if (quoted) {
                    if (c == '"') {
                        int after = reader.read();
                        if (after == '"') {
                            field.append('"');
                        } else {
                            quoted = false;
                            if (after != -1) reader.unread(after);
                        }
                    } else {
                        field.append(c);
                    }
                } else if (c == '"' && field.length() == 0) {
                    quoted = true;
                } else if (c == delimiter) {
                    fields.add(field.toString());
                    field.setLength(0);
                } else if (c == '\n') {
                    fields.add(field.toString());
                    return fields;
                } else if (c == '\r') {
                    int after = reader.read();
                    if (after != '\n' && after != -1) reader.unread(after);
                    fields.add(field.toString());
                    return fields;
                } else {
                    field.append(c);
                }
            }
        }

        @Override
        public void close() throws IOException {
            reader.close();
        }
    }

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // Mantém o visual padrão do Swing se o tema do sistema não estiver disponível.
        }
        javax.swing.SwingUtilities.invokeLater(() -> new LegacyConverterV1().setVisible(true));
    }
}
