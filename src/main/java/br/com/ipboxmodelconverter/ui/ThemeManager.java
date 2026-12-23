package br.com.ipboxmodelconverter.ui;

import br.com.ipboxmodelconverter.app.AppLog;
import br.com.ipboxmodelconverter.app.Theme;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.extras.FlatAnimatedLafChange;
import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.formdev.flatlaf.themes.FlatMacLightLaf;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/** Aplica os temas claro/escuro (FlatLaf) e detecta o tema do Windows. */
public final class ThemeManager {

    private static final String ACCENT = "#2563EB";
    private static Boolean systemDarkCache;

    private ThemeManager() {
    }

    /** Configuração feita uma única vez, antes de criar qualquer componente. */
    public static void installDefaults() {
        FlatLaf.registerCustomDefaultsSource("br.com.ipboxmodelconverter.themes");
        FlatLaf.setGlobalExtraDefaults(Map.of("@accentColor", ACCENT));
    }

    public static boolean isDark(Theme theme) {
        return switch (theme) {
            case DARK -> true;
            case LIGHT -> false;
            case SYSTEM -> systemPrefersDark();
        };
    }

    /** Aplica o tema. Com {@code animate}, faz uma transição suave entre os temas. */
    public static void apply(Theme theme, boolean animate) {
        boolean dark = isDark(theme);
        if (animate) FlatAnimatedLafChange.showSnapshot();
        boolean ok = dark ? FlatMacDarkLaf.setup() : FlatMacLightLaf.setup();
        if (!ok) AppLog.get().warning("Não foi possível aplicar o tema " + theme);
        if (animate) {
            FlatLaf.updateUI();
            FlatAnimatedLafChange.hideSnapshotWithAnimation();
        }
    }

    /** Lê a preferência "modo de aplicativo" do Windows (AppsUseLightTheme = 0 indica escuro). */
    public static synchronized boolean systemPrefersDark() {
        if (systemDarkCache != null) return systemDarkCache;
        boolean dark = false;
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) {
            Process process = null;
            try {
                process = new ProcessBuilder("reg", "query",
                        "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize",
                        "/v", "AppsUseLightTheme")
                        .redirectErrorStream(true)
                        .start();
                StringBuilder out = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) out.append(line).append('\n');
                }
                if (process.waitFor(3, TimeUnit.SECONDS)) {
                    dark = out.toString().matches("(?s).*AppsUseLightTheme\\s+REG_DWORD\\s+0x0+\\s.*");
                }
            } catch (Exception ex) {
                AppLog.get().log(Level.FINE, "Não foi possível ler o tema do Windows", ex);
            } finally {
                if (process != null && process.isAlive()) process.destroyForcibly();
            }
        }
        systemDarkCache = dark;
        return dark;
    }

    /** Descarta o valor em cache (para reler o tema do Windows). */
    public static synchronized void refreshSystemTheme() {
        systemDarkCache = null;
    }
}
