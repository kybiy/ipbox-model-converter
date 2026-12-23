package br.com.ipboxmodelconverter.app;

import br.com.ipboxmodelconverter.core.EncodingOption;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.Rectangle;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppSettingsTest {

    @TempDir
    Path dir;

    @Test
    void defaultsWhenFileIsMissing() {
        AppSettings settings = AppSettings.load(dir.resolve("nao-existe.properties"));
        assertEquals(Theme.SYSTEM, settings.theme());
        assertEquals(EncodingOption.AUTO, settings.encoding());
        assertNull(settings.modelPath());
        assertNull(settings.windowBounds());
        assertFalse(settings.windowMaximized());
    }

    @Test
    void roundTrip() {
        Path file = dir.resolve("sub/settings.properties");
        AppSettings settings = AppSettings.load(file);
        settings.setTheme(Theme.DARK);
        settings.setEncoding(EncodingOption.CP850);
        settings.setModelPath(dir.resolve("modelo.csv"));
        settings.setLastSourceDir(dir);
        settings.setWindowBounds(new Rectangle(10, 20, 900, 700));
        settings.setWindowMaximized(true);
        settings.save();
        assertTrue(Files.isRegularFile(file));

        AppSettings loaded = AppSettings.load(file);
        assertEquals(Theme.DARK, loaded.theme());
        assertEquals(EncodingOption.CP850, loaded.encoding());
        assertEquals(dir.resolve("modelo.csv").toAbsolutePath(), loaded.modelPath());
        assertEquals(dir.toAbsolutePath(), loaded.lastSourceDir());
        assertEquals(new Rectangle(10, 20, 900, 700), loaded.windowBounds());
        assertTrue(loaded.windowMaximized());
    }

    @Test
    void accentedPathsRoundTripAndFileIsUtf8() throws IOException {
        Path file = dir.resolve("settings.properties");
        Path model = dir.resolve("Usuários").resolve("modelo ação 日本.csv");
        AppSettings settings = AppSettings.load(file);
        settings.setModelPath(model);
        settings.save();
        assertEquals(model.toAbsolutePath(), AppSettings.load(file).modelPath());
        assertTrue(Files.readString(file, java.nio.charset.StandardCharsets.UTF_8).contains("preferências"));
    }

    @Test
    void invalidValuesFallBackToDefaults() throws IOException {
        Path file = dir.resolve("settings.properties");
        Files.writeString(file, "theme=ROXO\nencoding=???\nwindow.bounds=a,b\nmodelPath=\u0000inválido\n");
        AppSettings settings = AppSettings.load(file);
        assertEquals(Theme.SYSTEM, settings.theme());
        assertEquals(EncodingOption.AUTO, settings.encoding());
        assertNull(settings.windowBounds());
        assertNull(settings.modelPath());
    }

    @Test
    void saveLeavesNoTemporaryFiles() throws IOException {
        Path file = dir.resolve("settings.properties");
        AppSettings settings = AppSettings.load(file);
        for (int i = 0; i < 5; i++) {
            settings.setTheme(i % 2 == 0 ? Theme.LIGHT : Theme.DARK);
            settings.save();
        }
        try (var files = Files.list(dir)) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void encodingAcceptsV1Labels() {
        assertEquals(EncodingOption.WINDOWS_1252, EncodingOption.fromString("Windows-1252"));
        assertEquals(EncodingOption.AUTO, EncodingOption.fromString("Automático (recomendado)"));
        assertEquals(EncodingOption.UTF_8, EncodingOption.fromString("utf_8"));
        assertEquals(EncodingOption.AUTO, EncodingOption.fromString(null));
    }
}
