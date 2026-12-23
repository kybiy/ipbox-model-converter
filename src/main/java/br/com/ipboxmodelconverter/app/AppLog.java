package br.com.ipboxmodelconverter.app;

import java.io.IOException;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/** Log técnico em {@code %APPDATA%\IPBoxModelConverter\logs} (rotativo, até 3 x 1 MB). */
public final class AppLog {

    private static final Logger LOGGER = Logger.getLogger("br.com.ipboxmodelconverter");
    private static volatile boolean initialized;

    private AppLog() {
    }

    public static synchronized void init() {
        if (initialized) return;
        initialized = true;
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "%1$tF %1$tT %4$-7s [%3$s] %5$s%6$s%n");
        try {
            String pattern = AppPaths.logDir().resolve("app-%g.log").toString();
            FileHandler handler = new FileHandler(pattern, 1_000_000, 3, true);
            handler.setEncoding("UTF-8");
            handler.setFormatter(new SimpleFormatter());
            LOGGER.addHandler(handler);
            LOGGER.setUseParentHandlers(false);
        } catch (IOException | SecurityException ex) {
            LOGGER.log(Level.WARNING, "Não foi possível criar o arquivo de log", ex);
        }
    }

    public static Logger get() {
        return LOGGER;
    }
}
