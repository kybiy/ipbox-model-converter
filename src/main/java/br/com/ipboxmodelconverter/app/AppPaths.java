package br.com.ipboxmodelconverter.app;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Pastas de dados do usuário, independentes da pasta de instalação.
 * No Windows: {@code %APPDATA%\IPBoxModelConverter}. Pode ser alterada com
 * {@code -Dipbox.dataDir=...} (usado nos testes).
 */
public final class AppPaths {

    private AppPaths() {
    }

    public static Path dataDir() {
        String override = System.getProperty("ipbox.dataDir");
        Path dir;
        if (override != null && !override.isBlank()) {
            dir = Path.of(override);
        } else {
            String appData = System.getenv("APPDATA");
            dir = appData != null && !appData.isBlank()
                    ? Path.of(appData, AppInfo.ID)
                    : Path.of(System.getProperty("user.home"), "." + AppInfo.ID.toLowerCase());
        }
        try {
            Files.createDirectories(dir);
        } catch (IOException ignored) {
            // Se não for possível criar, as preferências simplesmente não serão salvas.
        }
        return dir;
    }

    public static Path settingsFile() {
        return dataDir().resolve("settings.properties");
    }

    public static Path logDir() {
        Path dir = dataDir().resolve("logs");
        try {
            Files.createDirectories(dir);
        } catch (IOException ignored) {
            // Sem pasta de log o aplicativo continua funcionando.
        }
        return dir;
    }
}
