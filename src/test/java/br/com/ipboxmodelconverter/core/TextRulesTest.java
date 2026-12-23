package br.com.ipboxmodelconverter.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextRulesTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "NULL", value = {
            "12.345.678/0001-90|12345678000190",
            "01310-100|01310100",
            "12A|12",
            "45-B|45",
            "SN|''",
            "S/N|''",
            "''|''",
            "NULL|''",
            "123|123",
            "１２3|3"   // dígitos de largura total não são ASCII e são removidos (igual à v1)
    })
    void digitsOnlyKeepsOnlyAsciiDigits(String input, String expected) {
        assertEquals(expected, TextRules.digitsOnly(input));
        assertEquals(input == null ? "" : input.replaceAll("[^0-9]", ""), TextRules.digitsOnly(input));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "11|98765-4321|11987654321",
            "(21)|3333-4444|2133334444",
            "055 31|98765-4321|31987654321",
            "5511|987654321|11987654321",
            "011|987654321|11987654321",
            "''|11987654321|11987654321",
            "11|11987654321|11987654321",      // telefone já contém o DDD
            "11|5511987654321|11987654321",    // código do país no telefone
            "11|005511987654321|11987654321",
            "11|''|''",
            "''|''|''"
    })
    void combinePhone(String ddd, String phone, String expected) {
        assertEquals(expected, TextRules.combinePhone(ddd, phone));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Número|numero",
            "N£mero|numero",           // CP850 lido como Windows-1252
            "NÃºmero|numero",          // UTF-8 lido como Windows-1252
            "\uFEFFCNPJ|cnpj",
            "DDD Celular 1|dddcelular1",
            "  Código Postal |codigopostal",
            "Num. Celular (1)|numcelular1"
    })
    void normalizeHeader(String header, String expected) {
        assertEquals(expected, TextRules.normalizeHeader(header));
    }

    @Test
    void findExactRespectsAliasOrder() {
        List<String> headers = List.of("Telefone", "Celular", "Num Celular 1");
        assertEquals(2, TextRules.findExact(headers, "numcelular1", "telefone"));
        assertEquals(0, TextRules.findExact(headers, "telefone", "numcelular1"));
        assertEquals(-1, TextRules.findExact(headers, "cep"));
    }

    @Test
    void findCnpjFallsBackToContains() {
        assertEquals(1, TextRules.findCnpj(List.of("CPF Sócio CNPJ", "CNPJ da Matriz")));
        assertEquals(-1, TextRules.findCnpj(List.of("CPF", "CNPJ Sócio")));
        assertEquals(0, TextRules.findCnpj(List.of("Documento", "CNPJ Empresa X")));
    }

    @Test
    void emptyRecord() {
        assertTrue(TextRules.isEmptyRecord(null));
        assertTrue(TextRules.isEmptyRecord(List.of()));
        assertTrue(TextRules.isEmptyRecord(List.of("", "  ", "\t")));
        assertFalse(TextRules.isEmptyRecord(List.of("", "x")));
    }
}
