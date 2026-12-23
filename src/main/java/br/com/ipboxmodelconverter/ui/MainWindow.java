package br.com.ipboxmodelconverter.ui;

import br.com.ipboxmodelconverter.app.AppInfo;
import br.com.ipboxmodelconverter.app.AppLog;
import br.com.ipboxmodelconverter.app.AppPaths;
import br.com.ipboxmodelconverter.app.AppSettings;
import br.com.ipboxmodelconverter.app.Theme;
import br.com.ipboxmodelconverter.core.ConversionCancelledException;
import br.com.ipboxmodelconverter.core.ConversionListener;
import br.com.ipboxmodelconverter.core.ConversionStats;
import br.com.ipboxmodelconverter.core.CsvConverter;
import br.com.ipboxmodelconverter.core.EncodingOption;
import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.util.SystemFileChooser;

import javax.imageio.ImageIO;
import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JEditorPane;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.TransferHandler;
import javax.swing.UIManager;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableColumn;
import javax.swing.text.BadLocationException;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.GraphicsEnvironment;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Image;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.logging.Level;

/** Janela principal do conversor. */
public final class MainWindow extends JFrame {

    private static final int MAX_LOG_CHARS = 400_000;
    private static final NumberFormat INT_FORMAT = NumberFormat.getIntegerInstance(Locale.of("pt", "BR"));
    private static final String DEFAULT_OUTPUT_NAME = "ipbox_convertido.csv";

    private final AppSettings settings;
    private final Timer saveTimer;
    private final Toaster toaster;

    private final JTextField sourceField = createPathField("Selecione ou arraste o CSV exportado do IPBox", "file-csv");
    private final JTextField modelField = createPathField("Selecione ou arraste o arquivo-modelo (cabeçalhos)", "template");
    private final JTextField outputField = createPathField("Escolha onde salvar o CSV convertido", "save");
    private final JComboBox<EncodingOption> encodingCombo = new JComboBox<>(EncodingOption.values());
    private final JTextArea logArea = new JTextArea();
    private final JProgressBar progressBar = new JProgressBar(0, 100);
    private final JLabel progressLabel = new JLabel("Aguardando arquivos");
    private final JLabel progressPercent = new JLabel(" ");
    private final JLabel statusLabel = new JLabel();
    private final StatChip readChip = new StatChip("Linhas lidas", "rows", "App.info");
    private final StatChip writtenChip = new StatChip("Registros gravados", "check-circle", "App.success");
    private final StatChip discardedChip = new StatChip("Descartadas", "trash-x", "App.warning");
    private final StatChip noPhoneChip = new StatChip("Sem telefone", "phone-off", "App.mutedForeground");
    private final DefaultTableModel previewModel = new DefaultTableModel() {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable previewTable = new JTable(previewModel);
    private final CardLayout previewCards = new CardLayout();
    private final JPanel previewPanel = new JPanel(previewCards);
    private final JLabel previewInfo = new JLabel(" ");
    private final JTabbedPane tabs = new JTabbedPane();
    private final JButton themeButton = new JButton();
    private final List<JRadioButtonMenuItem> themeItems = new ArrayList<>();

    private final Action chooseSourceAction;
    private final Action chooseModelAction;
    private final Action chooseOutputAction;
    private final Action convertAction;
    private final Action cancelAction;
    private final Action openOutputFolderAction;
    private final Action clearLogAction;

    private Path sourcePath;
    private Path modelPath;
    private Path outputPath;
    private Path lastOutput;
    private ConversionWorker worker;
    private boolean closeRequested;

    public MainWindow(AppSettings settings) {
        super(AppInfo.NAME);
        this.settings = settings;
        this.saveTimer = new Timer(500, e -> settings.save());
        saveTimer.setRepeats(false);

        chooseSourceAction = action("Selecionar CSV do IPBox...", "file-csv", KeyEvent.VK_O, e -> chooseSource());
        chooseModelAction = action("Selecionar arquivo-modelo...", "template", KeyEvent.VK_M, e -> chooseModel());
        chooseOutputAction = action("Salvar resultado em...", "save", KeyEvent.VK_S, e -> chooseOutput());
        convertAction = action("Converter CSV", null, KeyEvent.VK_ENTER, e -> startConversion());
        convertAction.putValue(Action.SMALL_ICON, Icons.fixed("play", 16, java.awt.Color.WHITE));
        cancelAction = action("Cancelar", "stop", 0, e -> cancelConversion());
        cancelAction.putValue(Action.ACCELERATOR_KEY, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0));
        cancelAction.setEnabled(false);
        openOutputFolderAction = action("Abrir pasta do resultado", "folder-open", 0, e -> openOutputFolder());
        openOutputFolderAction.setEnabled(false);
        clearLogAction = action("Limpar relatório", "eraser", KeyEvent.VK_L, e -> clearLog());

        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setIconImages(loadAppIcons());
        setJMenuBar(buildMenuBar());
        setContentPane(buildContent());
        toaster = new Toaster(getRootPane());
        installDropTargets();
        restoreState();

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                requestClose();
            }
        });
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                rememberWindowState();
            }

            @Override
            public void componentMoved(ComponentEvent e) {
                rememberWindowState();
            }
        });
        addWindowStateListener(e -> rememberWindowState());
    }

    // ------------------------------------------------------------------ construção da interface

    private Action action(String name, String icon, int ctrlKey, Consumer<ActionEvent> handler) {
        Action action = new AbstractAction(name) {
            @Override
            public void actionPerformed(ActionEvent e) {
                handler.accept(e);
            }
        };
        if (icon != null) action.putValue(Action.SMALL_ICON, Icons.get(icon, 16));
        if (ctrlKey != 0) {
            action.putValue(Action.ACCELERATOR_KEY, KeyStroke.getKeyStroke(ctrlKey, InputEvent.CTRL_DOWN_MASK));
        }
        return action;
    }

    private JMenuBar buildMenuBar() {
        JMenuBar bar = new JMenuBar();

        JMenu file = new JMenu("Arquivo");
        file.setMnemonic('A');
        file.add(new JMenuItem(chooseSourceAction));
        file.add(new JMenuItem(chooseModelAction));
        file.add(new JMenuItem(chooseOutputAction));
        file.addSeparator();
        file.add(menuItem(convertAction, Icons.get("play", 16)));
        file.add(new JMenuItem(cancelAction));
        file.addSeparator();
        file.add(new JMenuItem(openOutputFolderAction));
        file.addSeparator();
        JMenuItem exit = new JMenuItem("Sair", Icons.get("exit", 16));
        exit.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_Q, InputEvent.CTRL_DOWN_MASK));
        exit.addActionListener(e -> requestClose());
        file.add(exit);
        bar.add(file);

        JMenu view = new JMenu("Exibir");
        view.setMnemonic('E');
        JMenu themeMenu = new JMenu("Tema");
        themeMenu.setIcon(Icons.get("settings", 16));
        ButtonGroup group = new ButtonGroup();
        for (Theme theme : Theme.values()) {
            JRadioButtonMenuItem item = new JRadioButtonMenuItem(theme.label());
            item.setIcon(Icons.get(switch (theme) {
                case SYSTEM -> "monitor";
                case LIGHT -> "sun";
                case DARK -> "moon";
            }, 16));
            item.putClientProperty("theme", theme);
            item.setSelected(settings.theme() == theme);
            item.addActionListener(e -> setTheme(theme));
            group.add(item);
            themeItems.add(item);
            themeMenu.add(item);
        }
        view.add(themeMenu);
        JMenuItem toggle = new JMenuItem("Alternar claro/escuro");
        toggle.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_T, InputEvent.CTRL_DOWN_MASK));
        toggle.addActionListener(e -> toggleTheme());
        view.add(toggle);
        view.addSeparator();
        view.add(new JMenuItem(clearLogAction));
        bar.add(view);

        JMenu help = new JMenu("Ajuda");
        help.setMnemonic('j');
        JMenuItem rules = new JMenuItem("Regras de conversão", Icons.get("help", 16));
        rules.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_F1, 0));
        rules.addActionListener(e -> showRules());
        help.add(rules);
        JMenuItem dataDir = new JMenuItem("Abrir pasta de configurações e logs", Icons.get("folder-open", 16));
        dataDir.addActionListener(e -> openFolder(AppPaths.dataDir(), null));
        help.add(dataDir);
        help.addSeparator();
        JMenuItem about = new JMenuItem("Sobre", Icons.get("info", 16));
        about.addActionListener(e -> showAbout());
        help.add(about);
        bar.add(help);
        return bar;
    }

    private static JMenuItem menuItem(Action action, Icon icon) {
        JMenuItem item = new JMenuItem(action);
        item.setIcon(icon);
        return item;
    }

    private JComponent buildContent() {
        // BorderLayout: as seções superiores mantêm o tamanho e o relatório ocupa o espaço restante.
        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.add(buildHeader());
        top.add(Box.createVerticalStrut(12));
        top.add(buildFilesCard());
        top.add(Box.createVerticalStrut(12));
        top.add(buildProgressCard());
        top.add(Box.createVerticalStrut(12));

        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBorder(BorderFactory.createEmptyBorder(8, 20, 16, 20));
        root.add(top, BorderLayout.NORTH);
        root.add(buildTabsCard(), BorderLayout.CENTER);
        root.add(buildActionBar(), BorderLayout.SOUTH);
        return root;
    }

    private JComponent buildHeader() {
        JPanel header = new JPanel(new BorderLayout(14, 0));
        header.setOpaque(false);

        JLabel logo = new JLabel();
        Image logoImage = loadImage("/br/com/ipboxmodelconverter/app-icon-48.png");
        if (logoImage != null) logo.setIcon(new javax.swing.ImageIcon(logoImage));
        header.add(logo, BorderLayout.WEST);

        JLabel title = new JLabel("Converter IPBox para o arquivo-modelo");
        title.putClientProperty(FlatClientProperties.STYLE_CLASS, "h2");
        title.putClientProperty(FlatClientProperties.STYLE, "foreground: $App.headerForeground");
        JLabel subtitle = new JLabel("Limpa CNPJ e CEP, remove letras do NUMERO (descarta a linha se não sobrar dígito) e une DDD + telefone.");
        subtitle.putClientProperty(FlatClientProperties.STYLE, "foreground: $App.mutedForeground");
        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        texts.add(title);
        texts.add(Box.createVerticalStrut(2));
        texts.add(subtitle);
        header.add(texts, BorderLayout.CENTER);

        themeButton.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON);
        themeButton.setFocusable(false);
        themeButton.addActionListener(e -> toggleTheme());
        updateThemeButton();
        JPanel east = new JPanel(new GridBagLayout());
        east.setOpaque(false);
        east.add(themeButton);
        header.add(east, BorderLayout.EAST);
        return header;
    }

    private JComponent buildFilesCard() {
        Card card = new Card(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 6, 5, 6);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.gridy = 0;
        c.gridx = 0;
        c.gridwidth = 3;
        card.add(sectionTitle("Arquivos"), c);
        c.gridwidth = 1;

        addFileRow(card, c, "CSV do IPBox", sourceField, chooseSourceAction, "Selecionar...");
        addFileRow(card, c, "Arquivo-modelo", modelField, chooseModelAction, "Selecionar...");
        addFileRow(card, c, "Salvar resultado em", outputField, chooseOutputAction, "Escolher...");

        c.gridy++;
        c.gridx = 0;
        c.weightx = 0;
        card.add(new JLabel("Codificação do IPBox"), c);
        c.gridx = 1;
        c.gridwidth = 2;
        c.weightx = 1;
        encodingCombo.setToolTipText("Deixe em Automático. Se os acentos aparecerem errados, teste Windows-1252 ou CP850.");
        encodingCombo.addActionListener(e -> {
            Object selected = encodingCombo.getSelectedItem();
            if (selected instanceof EncodingOption option) {
                settings.setEncoding(option);
                scheduleSave();
            }
        });
        card.add(encodingCombo, c);
        return card;
    }

    private void addFileRow(JPanel card, GridBagConstraints c, String label, JTextField field, Action action, String buttonText) {
        c.gridy++;
        c.gridx = 0;
        c.weightx = 0;
        JLabel l = new JLabel(label);
        l.setLabelFor(field);
        card.add(l, c);
        c.gridx = 1;
        c.weightx = 1;
        card.add(field, c);
        c.gridx = 2;
        c.weightx = 0;
        JButton button = new JButton(action);
        button.setText(buttonText);
        button.setToolTipText((String) action.getValue(Action.NAME));
        card.add(button, c);
    }

    private JComponent buildProgressCard() {
        Card card = new Card(new BorderLayout(0, 10));

        JPanel top = new JPanel(new BorderLayout(8, 0));
        top.setOpaque(false);
        progressLabel.putClientProperty(FlatClientProperties.STYLE, "font: bold");
        progressPercent.putClientProperty(FlatClientProperties.STYLE, "foreground: $App.mutedForeground");
        top.add(progressLabel, BorderLayout.CENTER);
        top.add(progressPercent, BorderLayout.EAST);

        progressBar.putClientProperty(FlatClientProperties.PROGRESS_BAR_LARGE_HEIGHT, true);
        progressBar.setValue(0);

        JPanel bars = new JPanel(new BorderLayout(0, 8));
        bars.setOpaque(false);
        bars.add(top, BorderLayout.NORTH);
        bars.add(progressBar, BorderLayout.CENTER);

        JPanel chips = new JPanel(new GridLayout(1, 4, 10, 10));
        chips.setOpaque(false);
        readChip.setToolTipText("Linhas de dados lidas do CSV do IPBox (exceto linhas totalmente vazias)");
        writtenChip.setToolTipText("Registros gravados no CSV convertido");
        discardedChip.setToolTipText("Linhas removidas porque NUMERO ficou sem nenhum dígito (ex.: SN, S/N, vazio)");
        noPhoneChip.setToolTipText("Linhas mantidas com TELEFONE vazio");
        chips.add(readChip);
        chips.add(writtenChip);
        chips.add(discardedChip);
        chips.add(noPhoneChip);
        // Layout adaptável: 4 colunas em janelas largas, 2 x 2 em janelas estreitas.
        chips.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                GridLayout layout = (GridLayout) chips.getLayout();
                int columns = chips.getWidth() < 640 ? 2 : 4;
                if (layout.getColumns() != columns) {
                    layout.setColumns(columns);
                    layout.setRows(4 / columns);
                    chips.revalidate();
                }
            }
        });

        card.add(bars, BorderLayout.NORTH);
        card.add(chips, BorderLayout.CENTER);
        return card;
    }

    private JComponent buildTabsCard() {
        logArea.setEditable(false);
        logArea.setLineWrap(false);
        logArea.putClientProperty(FlatClientProperties.STYLE,
                "font: $monospaced.font; background: $App.logBackground");
        logArea.setMargin(new Insets(8, 10, 8, 10));
        logArea.setText("Selecione o CSV do IPBox e o arquivo-modelo.\n"
                + "O arquivo-modelo serve somente para copiar os cabeçalhos; as linhas de exemplo dele não serão copiadas.\n");
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.setBorder(BorderFactory.createEmptyBorder());

        previewTable.setFillsViewportHeight(true);
        previewTable.setAutoCreateRowSorter(false);
        previewTable.getTableHeader().setReorderingAllowed(false);
        previewTable.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        JScrollPane tableScroll = new JScrollPane(previewTable);
        tableScroll.setBorder(BorderFactory.createEmptyBorder());

        JLabel empty = new JLabel("Execute uma conversão para ver as primeiras linhas do resultado.",
                Icons.get("table", 32), SwingConstants.CENTER);
        empty.setVerticalTextPosition(SwingConstants.BOTTOM);
        empty.setHorizontalTextPosition(SwingConstants.CENTER);
        empty.setIconTextGap(10);
        empty.putClientProperty(FlatClientProperties.STYLE, "foreground: $App.mutedForeground");

        JPanel tableWithInfo = new JPanel(new BorderLayout(0, 6));
        tableWithInfo.setOpaque(false);
        previewInfo.putClientProperty(FlatClientProperties.STYLE, "foreground: $App.mutedForeground; font: -1");
        previewInfo.setBorder(BorderFactory.createEmptyBorder(0, 4, 2, 4));
        tableWithInfo.add(tableScroll, BorderLayout.CENTER);
        tableWithInfo.add(previewInfo, BorderLayout.SOUTH);

        previewPanel.setOpaque(false);
        previewPanel.add(empty, "empty");
        previewPanel.add(tableWithInfo, "table");
        previewCards.show(previewPanel, "empty");

        tabs.putClientProperty(FlatClientProperties.TABBED_PANE_TAB_TYPE, FlatClientProperties.TABBED_PANE_TAB_TYPE_UNDERLINED);
        tabs.putClientProperty(FlatClientProperties.STYLE, "background: $App.cardBackground");
        tabs.addTab("Relatório", Icons.get("report", 16), logScroll);
        tabs.addTab("Pré-visualização", Icons.get("table", 16), previewPanel);

        JButton clear = new JButton(clearLogAction);
        clear.setText(null);
        clear.setToolTipText("Limpar relatório (Ctrl+L)");
        clear.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON);
        clear.setFocusable(false);
        JPanel trailing = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 6, 4));
        trailing.setOpaque(false);
        trailing.add(clear);
        tabs.putClientProperty(FlatClientProperties.TABBED_PANE_TRAILING_COMPONENT, trailing);

        Card card = new Card(new BorderLayout(), 6, 16);
        card.add(tabs, BorderLayout.CENTER);
        card.setPreferredSize(new Dimension(200, 220));
        card.setMinimumSize(new Dimension(200, 140));
        return card;
    }

    private JComponent buildActionBar() {
        JPanel bar = new JPanel(new BorderLayout(12, 0));
        bar.setOpaque(false);
        statusLabel.putClientProperty(FlatClientProperties.STYLE, "foreground: $App.mutedForeground");
        bar.add(statusLabel, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(new JButton(openOutputFolderAction));
        buttons.add(new JButton(cancelAction));
        JButton run = new JButton(convertAction);
        run.putClientProperty(FlatClientProperties.STYLE, "font: bold +1; margin: 8,20,8,20");
        run.setToolTipText("Converter (Ctrl+Enter)");
        getRootPane().setDefaultButton(run);
        buttons.add(run);
        bar.add(buttons, BorderLayout.EAST);
        return bar;
    }

    private static JLabel sectionTitle(String text) {
        JLabel label = new JLabel(text);
        label.putClientProperty(FlatClientProperties.STYLE_CLASS, "h4");
        label.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));
        return label;
    }

    private static JTextField createPathField(String placeholder, String icon) {
        JTextField field = new JTextField();
        field.setEditable(false);
        field.setColumns(36);
        field.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, placeholder);
        field.putClientProperty(FlatClientProperties.TEXT_FIELD_LEADING_ICON, Icons.get(icon, 16));
        field.putClientProperty(FlatClientProperties.STYLE, "margin: 5,8,5,8");
        return field;
    }

    private static List<Image> loadAppIcons() {
        List<Image> images = new ArrayList<>();
        for (int size : new int[]{16, 24, 32, 48, 64, 128, 256}) {
            Image image = loadImage("/br/com/ipboxmodelconverter/app-icon-" + size + ".png");
            if (image != null) images.add(image);
        }
        return images;
    }

    private static Image loadImage(String resource) {
        try (InputStream in = MainWindow.class.getResourceAsStream(resource)) {
            return in == null ? null : ImageIO.read(in);
        } catch (IOException ex) {
            return null;
        }
    }

    // ------------------------------------------------------------------ estado e preferências

    private void restoreState() {
        encodingCombo.setSelectedItem(settings.encoding());
        Path savedModel = settings.modelPath();
        if (savedModel != null && Files.isRegularFile(savedModel)) setModelPath(savedModel);
        updateStatus();

        pack();
        Dimension min = new Dimension(800, 700);
        setMinimumSize(min);
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        Rectangle saved = settings.windowBounds();
        if (saved != null && isOnScreen(saved)) {
            setBounds(saved);
        } else {
            int w = Math.min(1040, screen.width - 40);
            int h = Math.min(820, screen.height - 40);
            setSize(Math.max(min.width, w), Math.max(min.height, h));
            setLocationRelativeTo(null);
        }
        if (settings.windowMaximized()) setExtendedState(getExtendedState() | Frame.MAXIMIZED_BOTH);
    }

    private static boolean isOnScreen(Rectangle r) {
        for (var device : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            Rectangle bounds = device.getDefaultConfiguration().getBounds();
            Rectangle visible = bounds.intersection(r);
            if (visible.width >= 120 && visible.height >= 80) return true;
        }
        return false;
    }

    private void rememberWindowState() {
        if (!isDisplayable()) return;
        boolean maximized = (getExtendedState() & Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH;
        settings.setWindowMaximized(maximized);
        if (!maximized && (getExtendedState() & Frame.ICONIFIED) == 0) settings.setWindowBounds(getBounds());
        scheduleSave();
    }

    private void scheduleSave() {
        saveTimer.restart();
    }

    // ------------------------------------------------------------------ tema

    private void setTheme(Theme theme) {
        if (theme == Theme.SYSTEM) ThemeManager.refreshSystemTheme();
        settings.setTheme(theme);
        scheduleSave();
        ThemeManager.apply(theme, true);
        for (JRadioButtonMenuItem item : themeItems) item.setSelected(item.getClientProperty("theme") == theme);
        updateThemeButton();
    }

    private void toggleTheme() {
        setTheme(ThemeManager.isDark(settings.theme()) ? Theme.LIGHT : Theme.DARK);
    }

    private void updateThemeButton() {
        boolean dark = ThemeManager.isDark(settings.theme());
        themeButton.setIcon(Icons.get(dark ? "sun" : "moon", 20));
        themeButton.setToolTipText(dark ? "Usar tema claro (Ctrl+T)" : "Usar tema escuro (Ctrl+T)");
    }

    // ------------------------------------------------------------------ seleção de arquivos

    private void chooseSource() {
        Path start = sourcePath != null ? sourcePath : settings.lastSourceDir();
        Path chosen = chooseCsv("Selecione o CSV gerado pelo IPBox", start, false);
        if (chosen != null) setSourcePath(chosen);
    }

    private void chooseModel() {
        Path chosen = chooseCsv("Selecione o arquivo-modelo", modelPath, false);
        if (chosen != null) setModelPath(chosen);
    }

    private void chooseOutput() {
        Path start = outputPath;
        if (start == null) {
            Path dir = settings.lastOutputDir();
            start = dir != null ? dir.resolve(DEFAULT_OUTPUT_NAME) : Path.of(DEFAULT_OUTPUT_NAME);
        }
        Path selected = chooseCsv("Salvar CSV convertido", start, true);
        if (selected == null) return;
        if (!selected.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".csv")) {
            selected = selected.resolveSibling(selected.getFileName() + ".csv");
        }
        setOutputPath(selected.toAbsolutePath().normalize());
    }

    private Path chooseCsv(String title, Path current, boolean save) {
        SystemFileChooser chooser = new SystemFileChooser();
        chooser.setDialogTitle(title);
        chooser.setFileFilter(new SystemFileChooser.FileNameExtensionFilter("Arquivos CSV (*.csv)", "csv"));
        if (current != null) {
            if (Files.isDirectory(current)) {
                chooser.setCurrentDirectory(current.toFile());
            } else {
                Path parent = current.toAbsolutePath().getParent();
                if (parent != null && Files.isDirectory(parent)) chooser.setCurrentDirectory(parent.toFile());
                if (save || Files.isRegularFile(current)) chooser.setSelectedFile(current.toFile());
            }
        }
        int result = save ? chooser.showSaveDialog(this) : chooser.showOpenDialog(this);
        File file = result == SystemFileChooser.APPROVE_OPTION ? chooser.getSelectedFile() : null;
        return file == null ? null : file.toPath().toAbsolutePath().normalize();
    }

    private void setSourcePath(Path chosen) {
        sourcePath = chosen;
        sourceField.setText(chosen.toString());
        sourceField.setToolTipText(chosen.toString());
        sourceField.setCaretPosition(sourceField.getDocument().getLength());
        sourceField.putClientProperty(FlatClientProperties.OUTLINE, null);
        Path parent = chosen.getParent();
        if (parent != null) settings.setLastSourceDir(parent);
        if (outputPath == null) setOutputPath(chosen.resolveSibling(DEFAULT_OUTPUT_NAME));
        scheduleSave();
        updateStatus();
    }

    private void setModelPath(Path chosen) {
        modelPath = chosen;
        modelField.setText(chosen.toString());
        modelField.setToolTipText(chosen.toString());
        modelField.setCaretPosition(modelField.getDocument().getLength());
        modelField.putClientProperty(FlatClientProperties.OUTLINE, null);
        settings.setModelPath(chosen);
        scheduleSave();
        updateStatus();
    }

    private void setOutputPath(Path chosen) {
        outputPath = chosen;
        outputField.setText(chosen.toString());
        outputField.setToolTipText(chosen.toString());
        outputField.setCaretPosition(outputField.getDocument().getLength());
        outputField.putClientProperty(FlatClientProperties.OUTLINE, null);
        Path parent = chosen.getParent();
        if (parent != null) settings.setLastOutputDir(parent);
        scheduleSave();
        updateStatus();
    }

    /** Permite arrastar arquivos CSV para os campos (ou para a janela, que preenche o CSV do IPBox). */
    private void installDropTargets() {
        sourceField.setTransferHandler(new FileDropHandler(this::setSourcePath));
        modelField.setTransferHandler(new FileDropHandler(this::setModelPath));
        outputField.setTransferHandler(new FileDropHandler(p -> setOutputPath(p)));
        getRootPane().setTransferHandler(new FileDropHandler(this::setSourcePath));
    }

    private final class FileDropHandler extends TransferHandler {
        private final Consumer<Path> target;

        FileDropHandler(Consumer<Path> target) {
            this.target = target;
        }

        @Override
        public boolean canImport(TransferSupport support) {
            return worker == null && support.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
        }

        @Override
        public boolean importData(TransferSupport support) {
            if (!canImport(support)) return false;
            try {
                @SuppressWarnings("unchecked")
                List<File> files = (List<File>) support.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                if (files.isEmpty()) return false;
                Path path = files.getFirst().toPath().toAbsolutePath().normalize();
                if (Files.isDirectory(path)) {
                    toaster.show(Toaster.Kind.WARNING, "Arraste um arquivo", "Pastas não são aceitas; solte um arquivo CSV.");
                    return false;
                }
                target.accept(path);
                return true;
            } catch (Exception ex) {
                AppLog.get().log(Level.WARNING, "Falha ao soltar arquivo", ex);
                return false;
            }
        }
    }

    // ------------------------------------------------------------------ conversão

    private void startConversion() {
        if (worker != null) return;
        if (sourcePath == null || modelPath == null || outputPath == null) {
            if (sourcePath == null) sourceField.putClientProperty(FlatClientProperties.OUTLINE, FlatClientProperties.OUTLINE_WARNING);
            if (modelPath == null) modelField.putClientProperty(FlatClientProperties.OUTLINE, FlatClientProperties.OUTLINE_WARNING);
            if (outputPath == null) outputField.putClientProperty(FlatClientProperties.OUTLINE, FlatClientProperties.OUTLINE_WARNING);
            toaster.show(Toaster.Kind.WARNING, "Arquivos não selecionados",
                    "Selecione o CSV do IPBox, o arquivo-modelo e o destino do resultado.");
            return;
        }
        if (!Files.isRegularFile(sourcePath)) {
            sourceField.putClientProperty(FlatClientProperties.OUTLINE, FlatClientProperties.OUTLINE_ERROR);
            showError("O CSV do IPBox não foi encontrado.");
            return;
        }
        if (!Files.isRegularFile(modelPath)) {
            modelField.putClientProperty(FlatClientProperties.OUTLINE, FlatClientProperties.OUTLINE_ERROR);
            showError("O arquivo-modelo não foi encontrado.");
            return;
        }
        if (CsvConverter.isSameFile(sourcePath, outputPath) || CsvConverter.isSameFile(modelPath, outputPath)) {
            outputField.putClientProperty(FlatClientProperties.OUTLINE, FlatClientProperties.OUTLINE_ERROR);
            showError("O resultado não pode sobrescrever o CSV de origem nem o arquivo-modelo.");
            return;
        }

        EncodingOption encoding = (EncodingOption) encodingCombo.getSelectedItem();
        appendLog("\n============================================================\n");
        appendLog("Iniciando conversão...\nOrigem: " + sourcePath + "\nModelo: " + modelPath + "\nDestino: " + outputPath + "\n");

        readChip.clear();
        writtenChip.clear();
        discardedChip.clear();
        noPhoneChip.clear();
        progressBar.setValue(0);
        progressBar.setIndeterminate(true);
        progressLabel.setText("Analisando cabeçalhos...");
        progressPercent.setText(" ");
        tabs.setSelectedIndex(0);

        worker = new ConversionWorker(sourcePath, modelPath, outputPath, encoding);
        setRunning(true);
        worker.execute();
    }

    private void cancelConversion() {
        if (worker != null && worker.cancelRequested.compareAndSet(false, true)) {
            progressLabel.setText("Cancelando...");
            appendLog("Cancelamento solicitado...\n");
        }
    }

    private void setRunning(boolean running) {
        convertAction.setEnabled(!running);
        cancelAction.setEnabled(running);
        chooseSourceAction.setEnabled(!running);
        chooseModelAction.setEnabled(!running);
        chooseOutputAction.setEnabled(!running);
        encodingCombo.setEnabled(!running);
        openOutputFolderAction.setEnabled(!running && lastOutput != null);
        setCursor(running ? java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.WAIT_CURSOR) : null);
        updateStatus();
    }

    private final class ConversionWorker extends SwingWorker<ConversionStats, String> implements ConversionListener {
        private final Path source;
        private final Path model;
        private final Path output;
        private final EncodingOption encoding;
        final AtomicBoolean cancelRequested = new AtomicBoolean();
        private final AtomicLong rows = new AtomicLong();

        ConversionWorker(Path source, Path model, Path output, EncodingOption encoding) {
            this.source = source;
            this.model = model;
            this.output = output;
            this.encoding = encoding;
            addPropertyChangeListener(evt -> {
                if ("progress".equals(evt.getPropertyName())) {
                    int value = (Integer) evt.getNewValue();
                    progressBar.setIndeterminate(false);
                    progressBar.setValue(value);
                    progressPercent.setText(value + "%");
                    if (!cancelRequested.get()) {
                        progressLabel.setText("Processando... " + INT_FORMAT.format(rows.get()) + " linhas lidas");
                    }
                }
            });
        }

        @Override
        protected ConversionStats doInBackground() throws Exception {
            Thread.currentThread().setName("ipbox-conversion");
            return CsvConverter.convert(source, model, output, encoding, this, cancelRequested::get);
        }

        @Override
        public void log(String message) {
            publish(message);
        }

        @Override
        public void progress(long bytesRead, long totalBytes, long rowCount) {
            rows.set(rowCount);
            int percent = (int) Math.min(100, Math.max(0, bytesRead * 100 / Math.max(1, totalBytes)));
            setProgress(percent);
        }

        @Override
        protected void process(List<String> chunks) {
            StringBuilder sb = new StringBuilder();
            for (String line : chunks) sb.append(line).append('\n');
            appendLog(sb.toString());
        }

        @Override
        protected void done() {
            worker = null;
            progressBar.setIndeterminate(false);
            try {
                ConversionStats stats = get();
                onSuccess(output, stats);
            } catch (ExecutionException ex) {
                Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                if (cause instanceof ConversionCancelledException) onCancelled();
                else onFailure(cause);
            } catch (java.util.concurrent.CancellationException ex) {
                onCancelled();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                onCancelled();
            } finally {
                setRunning(false);
                if (closeRequested) closeNow();
            }
        }
    }

    private void onSuccess(Path output, ConversionStats stats) {
        lastOutput = output;
        progressBar.setValue(100);
        progressPercent.setText("100%");
        progressLabel.setText("Conversão concluída");
        readChip.setValue(stats.inputRows());
        writtenChip.setValue(stats.writtenRows());
        discardedChip.setValue(stats.discardedEmptyNumber());
        noPhoneChip.setValue(stats.missingPhone());
        appendLog("\nCONCLUÍDO: " + stats.writtenRows() + " registros gravados em:\n" + output + "\n");
        fillPreview(stats);
        toaster.show(Toaster.Kind.SUCCESS, "Conversão concluída!",
                INT_FORMAT.format(stats.writtenRows()) + " registros gravados.\n"
                        + INT_FORMAT.format(stats.discardedEmptyNumber()) + " linha(s) removida(s) porque NUMERO ficou vazio.");
        AppLog.get().info("Conversão concluída: " + stats.writtenRows() + " registros -> " + output);
    }

    private void onCancelled() {
        progressBar.setValue(0);
        progressPercent.setText(" ");
        progressLabel.setText("Conversão cancelada");
        appendLog("\nConversão cancelada. O arquivo de destino não foi alterado.\n");
        if (!closeRequested) {
            toaster.show(Toaster.Kind.INFO, "Conversão cancelada", "O arquivo de destino não foi alterado.");
        }
    }

    private void onFailure(Throwable cause) {
        AppLog.get().log(Level.WARNING, "Falha na conversão", cause);
        String message = cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
        progressBar.setValue(0);
        progressPercent.setText(" ");
        progressLabel.setText("Falha na conversão");
        appendLog("\nERRO: " + message + "\n");
        if (closeRequested) return;
        toaster.show(Toaster.Kind.ERROR, "Erro na conversão", "Veja os detalhes no relatório.");
        JTextArea text = new JTextArea("Não foi possível converter o arquivo:\n" + message);
        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setOpaque(false);
        text.setColumns(48);
        text.setRows(Math.min(12, 2 + message.length() / 48));
        JOptionPane.showMessageDialog(this, new JScrollPane(text), "Erro na conversão", JOptionPane.ERROR_MESSAGE);
    }

    private void fillPreview(ConversionStats stats) {
        List<String> headers = stats.outputHeaders();
        Object[] columns = new Object[headers.size() + 1];
        columns[0] = "#";
        for (int i = 0; i < headers.size(); i++) columns[i + 1] = headers.get(i);
        Object[][] data = new Object[stats.preview().size()][];
        for (int r = 0; r < data.length; r++) {
            List<String> row = stats.preview().get(r);
            Object[] values = new Object[row.size() + 1];
            values[0] = r + 1;
            for (int i = 0; i < row.size(); i++) values[i + 1] = row.get(i);
            data[r] = values;
        }
        previewModel.setDataVector(data, columns);
        TableColumn index = previewTable.getColumnModel().getColumn(0);
        index.setMaxWidth(70);
        index.setPreferredWidth(56);
        long shown = data.length;
        previewInfo.setText(shown == stats.writtenRows()
                ? "Mostrando todos os " + INT_FORMAT.format(shown) + " registros."
                : "Mostrando os primeiros " + INT_FORMAT.format(shown) + " de " + INT_FORMAT.format(stats.writtenRows()) + " registros.");
        previewCards.show(previewPanel, data.length == 0 ? "empty" : "table");
    }

    // ------------------------------------------------------------------ relatório, status, ajuda

    private void appendLog(String text) {
        var doc = logArea.getDocument();
        logArea.append(text);
        int length = doc.getLength();
        if (length > MAX_LOG_CHARS) {
            // Mantém o relatório limitado para não crescer indefinidamente na memória.
            try {
                int cut = length - MAX_LOG_CHARS * 3 / 4;
                String head = doc.getText(0, Math.min(length, cut + 200));
                int newline = head.indexOf('\n', cut);
                doc.remove(0, newline >= 0 ? newline + 1 : cut);
                doc.insertString(0, "[... início do relatório removido ...]\n", null);
            } catch (BadLocationException ignored) {
                // não deve ocorrer
            }
        }
        logArea.setCaretPosition(doc.getLength());
    }

    private void clearLog() {
        logArea.setText("");
    }

    private void updateStatus() {
        if (worker != null) {
            statusLabel.setText("Conversão em andamento — pressione Esc para cancelar.");
            return;
        }
        int ready = (sourcePath != null ? 1 : 0) + (modelPath != null ? 1 : 0) + (outputPath != null ? 1 : 0);
        statusLabel.setText(ready == 3
                ? "Pronto para converter (Ctrl+Enter)."
                : ready + " de 3 arquivos definidos. Você também pode arrastar arquivos CSV para a janela.");
        if (ready == 3 && "Aguardando arquivos".equals(progressLabel.getText())) progressLabel.setText("Pronto");
    }

    private void showError(String message) {
        toaster.show(Toaster.Kind.ERROR, "Erro", message);
    }

    private void openOutputFolder() {
        if (lastOutput != null) openFolder(lastOutput.getParent(), lastOutput);
    }

    /** Abre a pasta no Explorador do Windows, selecionando o arquivo quando informado. */
    private void openFolder(Path folder, Path select) {
        try {
            boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
            if (windows) {
                List<String> cmd = new ArrayList<>(List.of("explorer.exe"));
                if (select != null && Files.exists(select)) cmd.add("/select,\"" + select + "\"");
                else cmd.add(folder.toString());
                new ProcessBuilder(cmd).start();
            } else if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(folder.toFile());
            }
        } catch (IOException ex) {
            AppLog.get().log(Level.WARNING, "Não foi possível abrir a pasta", ex);
            showError("Não foi possível abrir a pasta:\n" + folder);
        }
    }

    private void showRules() {
        String html = """
                <html><body style='width: 460px'>
                <h3>Regras aplicadas</h3>
                <ul>
                <li>A primeira linha do arquivo-modelo define os cabeçalhos e a ordem das colunas. As linhas de exemplo do modelo não são copiadas.</li>
                <li><b>DOCUMENTO</b>: usa o CNPJ e mantém somente os dígitos.</li>
                <li><b>CEP</b>: mantém somente os dígitos.</li>
                <li><b>NUMERO</b>: remove letras e caracteres não numéricos (12A → 12; 45-B → 45). Se não sobrar nenhum dígito (SN, S/N ou vazio), a linha é descartada.</li>
                <li><b>TELEFONE</b>: une DDD e número, remove o código do país 55 e evita duplicar o DDD.</li>
                <li>Registros totalmente vazios são ignorados. Linhas sem telefone são mantidas com TELEFONE vazio.</li>
                <li>O CSV de saída usa o separador do arquivo-modelo e UTF-8 com BOM (abre corretamente no Excel).</li>
                <li>Os arquivos de entrada nunca são alterados. O destino só é substituído quando a conversão termina com sucesso.</li>
                </ul>
                <h3>Atalhos</h3>
                <p>Ctrl+O origem · Ctrl+M modelo · Ctrl+S destino · Ctrl+Enter converter · Esc cancelar · Ctrl+T tema · F1 ajuda</p>
                </body></html>""";
        JEditorPane pane = new JEditorPane("text/html", html);
        pane.setEditable(false);
        pane.setOpaque(false);
        pane.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, true);
        JOptionPane.showMessageDialog(this, pane, "Regras de conversão", JOptionPane.PLAIN_MESSAGE);
    }

    private void showAbout() {
        Runtime.Version v = Runtime.version();
        String text = "<html><b>" + AppInfo.NAME + "</b> " + AppInfo.version() + "<br><br>"
                + "Java " + v + " (" + System.getProperty("java.vendor", "") + ")<br>"
                + "Interface: FlatLaf<br><br>"
                + "Configurações e logs:<br>" + Toaster.escape(AppPaths.dataDir().toString()) + "</html>";
        Image logo = loadImage("/br/com/ipboxmodelconverter/app-icon-64.png");
        JOptionPane.showMessageDialog(this, text, "Sobre", JOptionPane.INFORMATION_MESSAGE,
                logo != null ? new javax.swing.ImageIcon(logo) : null);
    }

    // ------------------------------------------------------------------ encerramento

    private void requestClose() {
        if (worker != null) {
            int answer = JOptionPane.showConfirmDialog(this,
                    "Uma conversão está em andamento. Deseja cancelá-la e sair?",
                    "Sair", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (answer != JOptionPane.YES_OPTION) return;
            closeRequested = true;
            cancelConversion();
            // done() chamará closeNow() quando a thread terminar e o arquivo temporário for removido.
            return;
        }
        closeNow();
    }

    private void closeNow() {
        rememberWindowState();
        saveTimer.stop();
        settings.save();
        dispose();
        AppLog.get().info("Aplicativo encerrado");
        // Garante o fim do processo mesmo que algum timer/thread do AWT ainda esteja ativo.
        Toolkit.getDefaultToolkit().getSystemEventQueue().postEvent(new java.awt.event.InvocationEvent(this, () -> System.exit(0)));
    }

    /** Usado na inicialização para exibir mensagens de erro não tratadas. */
    public void showUnexpectedError(Throwable ex) {
        SwingUtilities.invokeLater(() -> toaster.show(Toaster.Kind.ERROR, "Erro inesperado",
                (ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage())
                        + "\nDetalhes em " + AppPaths.logDir()));
    }
}
