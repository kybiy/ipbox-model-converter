package br.com.ipboxmodelconverter.app;

/** Informações gerais do aplicativo. */
public final class AppInfo {

    public static final String NAME = "IPBox Model Converter";
    public static final String ID = "IPBoxModelConverter";

    private AppInfo() {
    }

    /** Versão lida do manifesto do JAR (Implementation-Version); "dev" quando executado pela IDE. */
    public static String version() {
        String version = AppInfo.class.getPackage().getImplementationVersion();
        return version == null || version.isBlank() ? "dev" : version;
    }
}
