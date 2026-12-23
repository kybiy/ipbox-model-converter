package br.com.ipboxmodelconverter.core;

/** Recebe mensagens e progresso da conversão. Os métodos são chamados na thread de trabalho. */
public interface ConversionListener {

    ConversionListener NONE = new ConversionListener() {
        @Override
        public void log(String message) {
        }
    };

    /** Mensagem para o relatório. */
    void log(String message);

    /**
     * Progresso da leitura da origem.
     *
     * @param bytesRead  bytes lidos do CSV de origem até agora
     * @param totalBytes tamanho do CSV de origem
     * @param rows       linhas de dados processadas
     */
    default void progress(long bytesRead, long totalBytes, long rows) {
    }
}
