package br.com.ipboxmodelconverter.app;

import br.com.ipboxmodelconverter.core.EncodingOption;

import java.awt.Rectangle;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
import java.util.logging.Level;

/** Preferências do usuário, salvas em {@code settings.properties} na pasta de dados. */
public final class AppSettings {

    private static final String THEME = "theme";
    private static final String ENCODING = "encoding";
    private static final String MODEL_PATH = "modelPath";
    private static final String SOURCE_DIR = "lastSourceDir";
    private static final String OUTPUT_DIR = "lastOutputDir";
    private static final String WINDOW = "window.bounds";
    private static final String MAXIMIZED = "window.maximized";

    private final Path file;
    private final Properties props = new Properties();

    private AppSettings(Path file) {
        this.file = file;
    }

    public static AppSettings load() {
        return load(AppPaths.settingsFile());
    }

    public static AppSettings load(Path file) {
        AppSettings settings = new AppSettings(file);
        if (Files.isRegularFile(file)) {
            try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                settings.props.load(in);
            } catch (IOException | IllegalArgumentException ex) {
                // Arquivo corrompido ou com codificação inválida: começa com as preferências padrão.
                AppLog.get().log(Level.WARNING, "Preferências inválidas; usando valores padrão", ex);
                settings.props.clear();
            }
        }
        return settings;
    }

    /** Grava de forma atômica (arquivo temporário + renomear), para nunca deixar um arquivo corrompido. */
    public synchronized void save() {
        try {
            Path parent = file.toAbsolutePath().getParent();
            Files.createDirectories(parent);
            Path temp = Files.createTempFile(parent, "settings-", ".tmp");
            try {
                try (Writer out = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                    props.store(out, AppInfo.NAME + " - preferências");
                }
                try {
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ex) {
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException ex) {
            AppLog.get().log(Level.WARNING, "Não foi possível salvar as preferências", ex);
        }
    }

    public Path file() {
        return file;
    }

    public synchronized Theme theme() {
        return Theme.fromString(props.getProperty(THEME));
    }

    public synchronized void setTheme(Theme theme) {
        props.setProperty(THEME, theme.name());
    }

    public synchronized EncodingOption encoding() {
        return EncodingOption.fromString(props.getProperty(ENCODING));
    }

    public synchronized void setEncoding(EncodingOption encoding) {
        props.setProperty(ENCODING, encoding.name());
    }

    public synchronized Path modelPath() {
        return path(MODEL_PATH);
    }

    public synchronized void setModelPath(Path path) {
        setPath(MODEL_PATH, path);
    }

    public synchronized Path lastSourceDir() {
        return path(SOURCE_DIR);
    }

    public synchronized void setLastSourceDir(Path dir) {
        setPath(SOURCE_DIR, dir);
    }

    public synchronized Path lastOutputDir() {
        return path(OUTPUT_DIR);
    }

    public synchronized void setLastOutputDir(Path dir) {
        setPath(OUTPUT_DIR, dir);
    }

    public synchronized Rectangle windowBounds() {
        String value = props.getProperty(WINDOW);
        if (value == null) return null;
        String[] parts = value.split(",");
        if (parts.length != 4) return null;
        try {
            Rectangle r = new Rectangle(Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()),
                    Integer.parseInt(parts[2].trim()), Integer.parseInt(parts[3].trim()));
            return r.width > 0 && r.height > 0 ? r : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public synchronized void setWindowBounds(Rectangle r) {
        if (r != null) props.setProperty(WINDOW, r.x + "," + r.y + "," + r.width + "," + r.height);
    }

    public synchronized boolean windowMaximized() {
        return Boolean.parseBoolean(props.getProperty(MAXIMIZED, "false"));
    }

    public synchronized void setWindowMaximized(boolean maximized) {
        props.setProperty(MAXIMIZED, Boolean.toString(maximized));
    }

    private Path path(String key) {
        String value = props.getProperty(key);
        if (value == null || value.isBlank()) return null;
        try {
            return Path.of(value);
        } catch (InvalidPathException ex) {
            return null;
        }
    }

    private void setPath(String key, Path path) {
        if (path == null) props.remove(key);
        else props.setProperty(key, path.toAbsolutePath().normalize().toString());
    }
}
