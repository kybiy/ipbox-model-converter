package br.com.ipboxmodelconverter;

import br.com.ipboxmodelconverter.app.AppInfo;
import br.com.ipboxmodelconverter.app.AppLog;
import br.com.ipboxmodelconverter.app.AppSettings;
import br.com.ipboxmodelconverter.ui.MainWindow;
import br.com.ipboxmodelconverter.ui.ThemeManager;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.util.logging.Level;

/**
 * Ponto de entrada do IPBox Model Converter.
 * Converte um CSV do IPBox para o formato do arquivo-modelo (veja {@code core.CsvConverter}).
 */
public final class IPBoxModelConverterApp {

    private static volatile MainWindow window;

    private IPBoxModelConverterApp() {
    }

    public static void main(String[] args) {
        AppLog.init();
        AppLog.get().info("Iniciando " + AppInfo.NAME + " " + AppInfo.version() + " (Java " + Runtime.version() + ")");

        Thread.setDefaultUncaughtExceptionHandler((thread, ex) -> {
            AppLog.get().log(Level.SEVERE, "Erro não tratado na thread " + thread.getName(), ex);
            MainWindow w = window;
            if (w != null) w.showUnexpectedError(ex);
        });

        // Barra de título moderna (integrada ao tema) no Windows 10/11.
        System.setProperty("flatlaf.useWindowDecorations", "true");
        System.setProperty("flatlaf.menuBarEmbedded", "true");

        AppSettings settings = AppSettings.load();
        // A leitura do tema do Windows é feita fora da thread da interface.
        ThemeManager.isDark(settings.theme());

        SwingUtilities.invokeLater(() -> {
            try {
                ThemeManager.installDefaults();
                ThemeManager.apply(settings.theme(), false);
                MainWindow w = new MainWindow(settings);
                window = w;
                w.setVisible(true);
            } catch (RuntimeException ex) {
                AppLog.get().log(Level.SEVERE, "Falha ao iniciar a interface", ex);
                JOptionPane.showMessageDialog(null,
                        "Não foi possível iniciar o aplicativo:\n" + ex.getMessage(),
                        AppInfo.NAME, JOptionPane.ERROR_MESSAGE);
                System.exit(1);
            }
        });
    }
}
