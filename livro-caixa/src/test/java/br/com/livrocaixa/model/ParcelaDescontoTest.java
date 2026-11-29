package br.com.livrocaixa.model;

import br.com.livrocaixa.exception.ValidacaoException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/** Desconto como propriedade da parcela: abate o saldo, mas não é entrada de caixa. */
class ParcelaDescontoTest {

    private static final LocalDate DATA = LocalDate.of(2026, 11, 20);
    private final FormaPagamento pix = new FormaPagamento(2, "PIX");
    private final Funcionario admin = funcionario();

    private static Funcionario funcionario() {
        Funcionario f = new Funcionario();
        f.setId(1);
        f.setNome("Admin");
        return f;
    }

    private Parcela parcela(String valor) {
        Parcela p = new Parcela();
        p.setId(10);
        p.setValor(new BigDecimal(valor));
        p.setDataVencimento(DATA);
        p.setNumParcelas(1);
        p.setPosicaoParcela(1);
        p.setTipoParcela(TipoParcela.aVista());
        return p;
    }

    private static void assertValor(String esperado, BigDecimal atual) {
        assertEquals(0, new BigDecimal(esperado).compareTo(atual), "esperado " + esperado + " mas foi " + atual);
    }

    @Test
    void baixaParcialComDescontoSomaDescontoNaParcelaEAbateSaldo() {
        Parcela p = parcela("1000.00");

        Pagamento pg = p.baixar(new BigDecimal("400.00"), new BigDecimal("100.00"), pix, admin, DATA);

        assertValor("400.00", pg.getValor());
        assertValor("100.00", p.getDesconto());
        assertValor("400.00", p.getValorPago());
        assertValor("500.00", p.getValorAbatido());
        assertValor("500.00", p.getSaldo());
        assertTrue(p.getSituacaoParcela().isParcial());
    }

    @Test
    void descontosDeBaixasSucessivasSeAcumulamNaParcela() {
        Parcela p = parcela("1000.00");

        p.baixar(new BigDecimal("300.00"), new BigDecimal("50.00"), pix, admin, DATA);
        p.baixar(new BigDecimal("200.00"), new BigDecimal("30.00"), pix, admin, DATA);

        assertValor("80.00", p.getDesconto());
        assertValor("420.00", p.getSaldo());
    }

    @Test
    void descontoPodeQuitarAParcela() {
        Parcela p = parcela("300.00");

        p.baixar(new BigDecimal("280.00"), new BigDecimal("20.00"), pix, admin, DATA);

        assertValor("0.00", p.getSaldo());
        assertTrue(p.getSituacaoParcela().isPaga());
        assertThrows(ValidacaoException.class, () -> p.baixar(BigDecimal.ONE, pix, admin, DATA));
    }

    @Test
    void baixaSemDescontoContinuaFuncionando() {
        Parcela p = parcela("300.00");

        p.baixar(new BigDecimal("300.00"), pix, admin, DATA);

        assertValor("0.00", p.getDesconto());
        assertTrue(p.getSituacaoParcela().isPaga());
    }

    @Test
    void baixaInvalidaNaoAlteraNada() {
        Parcela p = parcela("300.00");

        assertThrows(ValidacaoException.class, () ->
                p.baixar(new BigDecimal("290.00"), new BigDecimal("20.00"), pix, admin, DATA), "valor + desconto > saldo");
        assertThrows(ValidacaoException.class, () ->
                p.baixar(new BigDecimal("100.00"), new BigDecimal("-1.00"), pix, admin, DATA), "desconto negativo");
        assertThrows(ValidacaoException.class, () ->
                p.baixar(BigDecimal.ZERO, new BigDecimal("50.00"), pix, admin, DATA), "valor recebido zero");
        assertTrue(p.getPagamentos().isEmpty());
        assertValor("0.00", p.getDesconto());
        assertTrue(p.getSituacaoParcela().isEmAberto());
    }

    @Test
    void desfazerBaixaMantemODescontoDaParcela() {
        Parcela p = parcela("300.00");
        Pagamento primeiro = p.baixar(new BigDecimal("100.00"), new BigDecimal("50.00"), pix, admin, DATA);
        p.baixar(new BigDecimal("150.00"), pix, admin, DATA);
        assertTrue(p.getSituacaoParcela().isPaga());

        p.desfazerBaixa(primeiro);

        assertValor("50.00", p.getDesconto());
        assertValor("100.00", p.getSaldo());
        assertTrue(p.getSituacaoParcela().isParcial());

        p.alterarDesconto(BigDecimal.ZERO);
        assertValor("150.00", p.getSaldo());
    }

    @Test
    void alterarDescontoSemReceberNadaMantemEmAbertoComSaldoMenor() {
        Parcela p = parcela("300.00");

        p.alterarDesconto(new BigDecimal("40.00"));

        assertValor("260.00", p.getSaldo());
        assertTrue(p.getSituacaoParcela().isEmAberto());
    }

    @Test
    void alterarDescontoRespeitaLimitesECancelamento() {
        Parcela p = parcela("300.00");
        p.baixar(new BigDecimal("100.00"), pix, admin, DATA);

        assertThrows(ValidacaoException.class, () -> p.alterarDesconto(new BigDecimal("-1.00")));
        assertThrows(ValidacaoException.class, () -> p.alterarDesconto(new BigDecimal("200.01")));
        p.alterarDesconto(new BigDecimal("200.00"));
        assertTrue(p.getSituacaoParcela().isPaga());

        Parcela cancelada = parcela("300.00");
        cancelada.cancelar();
        assertThrows(ValidacaoException.class, () -> cancelada.alterarDesconto(BigDecimal.TEN));
    }

    @Test
    void alterarValorNaoPodeFicarAbaixoDoAbatido() {
        Parcela p = parcela("300.00");
        p.baixar(new BigDecimal("100.00"), new BigDecimal("50.00"), pix, admin, DATA);

        assertThrows(ValidacaoException.class, () -> p.alterarValor(new BigDecimal("149.99")));
        p.alterarValor(new BigDecimal("150.00"));
        assertTrue(p.getSituacaoParcela().isPaga());
    }

    @Test
    void cancelarEstornaPagamentosEZeraODesconto() {
        Parcela p = parcela("300.00");
        p.baixar(new BigDecimal("100.00"), new BigDecimal("50.00"), pix, admin, DATA);

        assertEquals(1, p.cancelar().size());

        assertValor("0.00", p.getSaldo());
        assertValor("0.00", p.getDesconto());
        assertTrue(p.getPagamentos().isEmpty());
        assertTrue(p.isCancelada());
    }

    @Test
    void descontoNuloViraZeroEValidarRejeitaDescontoMaiorQueOValor() {
        Parcela p = parcela("100.00");
        p.setDesconto(null);
        assertValor("0.00", p.getDesconto());

        p.setSituacaoParcela(SituacaoParcela.emAberto());
        p.setDesconto(new BigDecimal("100.01"));
        assertThrows(ValidacaoException.class, p::validar);
    }
}
