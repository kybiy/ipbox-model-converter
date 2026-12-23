package br.com.ipboxmodelconverter.core;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Regras de limpeza de texto usadas na conversão (cabeçalhos, dígitos e telefone).
 * As regras são idênticas às da versão 1.x; apenas a implementação foi otimizada.
 */
public final class TextRules {

    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");

    private TextRules() {
    }

    /**
     * Normaliza um cabeçalho para comparação: remove BOM, acentos, pontuação e espaços,
     * e corrige caracteres típicos de arquivos CP850/UTF-8 lidos com a codificação errada.
     */
    public static String normalizeHeader(String value) {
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

        String decomposed = COMBINING_MARKS.matcher(Normalizer.normalize(repaired, Normalizer.Form.NFD)).replaceAll("");
        String lower = decomposed.toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(lower.length());
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) out.append(c);
        }
        return out.toString();
    }

    /** Mantém somente os dígitos ASCII 0-9 (equivalente a {@code replaceAll("[^0-9]", "")}). */
    public static String digitsOnly(String value) {
        if (value == null || value.isEmpty()) return "";
        int length = value.length();
        // Caminho rápido: a maioria dos valores já contém apenas dígitos.
        int i = 0;
        while (i < length) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') break;
            i++;
        }
        if (i == length) return value;
        StringBuilder out = new StringBuilder(length);
        out.append(value, 0, i);
        for (; i < length; i++) {
            char c = value.charAt(i);
            if (c >= '0' && c <= '9') out.append(c);
        }
        return out.toString();
    }

    /**
     * Junta DDD e telefone em uma única coluna, removendo o código do país (55)
     * e evitando duplicar o DDD quando o telefone já o contém.
     */
    public static String combinePhone(String rawDdd, String rawPhone) {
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

    /** Retorna o índice do primeiro cabeçalho igual (após normalização) a algum dos apelidos, na ordem dos apelidos. */
    public static int findExact(List<String> headers, String... aliases) {
        String[] normalized = new String[headers.size()];
        for (int i = 0; i < normalized.length; i++) normalized[i] = normalizeHeader(headers.get(i));
        for (String alias : aliases) {
            String expected = normalizeHeader(alias);
            for (int i = 0; i < normalized.length; i++) {
                if (normalized[i].equals(expected)) return i;
            }
        }
        return -1;
    }

    /** Procura a coluna de CNPJ, aceitando variações que contenham "cnpj" (exceto colunas de sócio/CPF). */
    public static int findCnpj(List<String> headers) {
        int index = findExact(headers, "cnpj", "cnpjempresa", "cnpjestabelecimento", "cnpjraiz", "documento");
        if (index >= 0) return index;
        for (int i = 0; i < headers.size(); i++) {
            String h = normalizeHeader(headers.get(i));
            if (h.contains("cnpj") && !h.contains("cpf") && !h.contains("socio")) return i;
        }
        return -1;
    }

    /** Verdadeiro quando o registro não tem nenhum campo com conteúdo. */
    public static boolean isEmptyRecord(List<String> row) {
        if (row == null || row.isEmpty()) return true;
        for (String field : row) if (field != null && !field.trim().isEmpty()) return false;
        return true;
    }
}
