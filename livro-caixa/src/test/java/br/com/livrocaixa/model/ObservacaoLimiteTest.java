package br.com.livrocaixa.model;

import br.com.livrocaixa.controller.dubles.DadosTesteFactory;
import br.com.livrocaixa.exception.ValidacaoException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/** Observações da consulta e da saída aceitam até 500 caracteres (VARCHAR(500) no banco). */
class ObservacaoLimiteTest {

    private static Consulta consulta(String observacao) {
        Consulta c = new Consulta();
        c.setData(LocalDate.of(2026, 11, 29));
        c.setCliente(DadosTesteFactory.clienteValido(1, "Cliente", "529.982.247-25"));
        c.setTipoConsulta(DadosTesteFactory.tipoConsultaPadrao());
        c.setFuncionario(DadosTesteFactory.admin());
        c.setObservacao(observacao);
        return c;
    }

    private static Saida saida(String observacao) {
        Saida s = new Saida();
        s.setData(LocalDate.of(2026, 11, 29));
        s.setValor(new BigDecimal("10.00"));
        s.setTipoSaida(DadosTesteFactory.tipoSaidaPadrao());
        s.setFuncionario(DadosTesteFactory.admin());
        s.setObservacao(observacao);
        return s;
    }

    @Test
    void consultaAceitaAte500Caracteres() {
        assertEquals(500, Consulta.LIMITE_OBSERVACAO);
        assertDoesNotThrow(() -> consulta("á".repeat(500)).validar());
        ValidacaoException e = assertThrows(ValidacaoException.class, () -> consulta("a".repeat(501)).validar());
        assertTrue(e.getMessage().contains("500"), e.getMessage());
    }

    @Test
    void saidaAceitaAte500Caracteres() {
        assertEquals(500, Saida.LIMITE_OBSERVACAO);
        assertDoesNotThrow(() -> saida("á".repeat(500)).validar());
        ValidacaoException e = assertThrows(ValidacaoException.class, () -> saida("a".repeat(501)).validar());
        assertTrue(e.getMessage().contains("500"), e.getMessage());
    }
}
