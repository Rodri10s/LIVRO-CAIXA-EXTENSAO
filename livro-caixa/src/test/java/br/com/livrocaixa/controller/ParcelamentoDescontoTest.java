package br.com.livrocaixa.controller;

import br.com.livrocaixa.controller.dubles.*;
import br.com.livrocaixa.exception.AcessoNegadoException;
import br.com.livrocaixa.exception.ValidacaoException;
import br.com.livrocaixa.model.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Baixa com desconto, total pendente e listagens por vencimento / em aberto. */
class ParcelamentoDescontoTest {

    private MemoriaParcelaDAO parcelaDAO;
    private ConsultaController consultaController;
    private ParcelamentoController parcelamento;
    private Cliente cliente;
    private TipoConsulta tipoConsulta;
    private List<Parcela> parcelas;

    @BeforeEach
    void setUp() {
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.admin());
        MemoriaPagamentoDAO pagamentoDAO = new MemoriaPagamentoDAO();
        parcelaDAO = new MemoriaParcelaDAO(pagamentoDAO);
        ClienteController clienteController = new ClienteController(new MemoriaClienteDAO());
        TipoConsultaController tipoController = new TipoConsultaController(new MemoriaTipoConsultaDAO());
        consultaController = new ConsultaController(new MemoriaConsultaDAO(parcelaDAO), clienteController, tipoController);
        parcelamento = new ParcelamentoController(parcelaDAO, pagamentoDAO, new MemoriaSaidaDAO());

        cliente = clienteController.salvar(DadosTesteFactory.clienteValido(null, "Roberto Silva", "52998224725"));
        tipoConsulta = tipoController.salvar(DadosTesteFactory.tipoConsultaPadrao());

        Consulta c = consultaController.prepararConsulta(cliente, tipoConsulta, LocalDate.of(2026, 10, 1),
                "Honorários", new BigDecimal("600.00"), false, 2, LocalDate.of(2026, 11, 10), null);
        consultaController.salvarConsulta(c);
        parcelas = parcelamento.listarParcelasDoCliente(cliente); // 2 x 300,00: 10/11 e 10/12
    }

    @AfterEach
    void tearDown() {
        SessaoUsuario.getInstancia().encerrar();
    }

    private static void assertValor(String esperado, BigDecimal atual) {
        assertEquals(0, new BigDecimal(esperado).compareTo(atual), "esperado " + esperado + " mas foi " + atual);
    }

    @Test
    void baixaComDescontoPeloControllerGravaDescontoEAtualizaSaldo() {
        Parcela p1 = parcelas.get(0);

        Pagamento pg = parcelamento.baixarParcela(p1.getId(), new BigDecimal("250.00"), new BigDecimal("50.00"),
                DadosTesteFactory.formaPix(), LocalDate.of(2026, 11, 10));

        assertNotNull(pg.getId());
        assertValor("250.00", pg.getValor());
        assertValor("50.00", p1.getDesconto());
        assertValor("0.00", p1.getSaldo());
        assertTrue(p1.getSituacaoParcela().isPaga());

        // desfazer a baixa remove o pagamento, mas o desconto é da parcela e permanece
        parcelamento.desfazerBaixa(p1.getId(), pg.getId());
        assertValor("50.00", p1.getDesconto());
        assertValor("250.00", p1.getSaldo());
        assertTrue(p1.getSituacaoParcela().isEmAberto());

        parcelamento.alterarDescontoParcela(p1.getId(), BigDecimal.ZERO);
        assertValor("300.00", p1.getSaldo());
    }

    @Test
    void alterarDescontoPeloControllerValidaLimitesEExigeAdministrador() {
        Parcela p1 = parcelas.get(0);

        Parcela atualizada = parcelamento.alterarDescontoParcela(p1.getId(), new BigDecimal("100.00"));
        assertValor("200.00", atualizada.getSaldo());
        assertThrows(ValidacaoException.class, () -> parcelamento.alterarDescontoParcela(p1.getId(), new BigDecimal("300.01")));
        assertThrows(ValidacaoException.class, () -> parcelamento.alterarDescontoParcela(null, BigDecimal.ONE));

        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.recepcionista());
        assertThrows(AcessoNegadoException.class, () -> parcelamento.alterarDescontoParcela(p1.getId(), BigDecimal.ONE));
    }

    @Test
    void descontoMaiorQueOSaldoEhRejeitado() {
        Parcela p1 = parcelas.get(0);
        assertThrows(ValidacaoException.class, () -> parcelamento.baixarParcela(p1.getId(),
                new BigDecimal("280.00"), new BigDecimal("30.00"), DadosTesteFactory.formaPix(), LocalDate.now()));
        assertTrue(p1.getPagamentos().isEmpty());
    }

    @Test
    void totalPendenteConsideraSaldoDescontosECancelamentos() {
        assertValor("600.00", parcelamento.calcularTotalPendente());

        parcelamento.baixarParcela(parcelas.get(0).getId(), new BigDecimal("300.00"),
                DadosTesteFactory.formaPix(), LocalDate.of(2026, 11, 10));
        assertValor("300.00", parcelamento.calcularTotalPendente());
        assertEquals(1, parcelamento.listarParcelasEmAberto().size());

        parcelamento.baixarParcela(parcelas.get(1).getId(), new BigDecimal("100.00"), new BigDecimal("50.00"),
                DadosTesteFactory.formaPix(), LocalDate.of(2026, 11, 11));
        assertValor("150.00", parcelamento.calcularTotalPendente());

        parcelamento.cancelarParcela(parcelas.get(1).getId());
        assertValor("0.00", parcelamento.calcularTotalPendente());
        assertTrue(parcelamento.listarParcelasEmAberto().isEmpty());
    }

    @Test
    void listaPorVencimentoFiltraPeriodoEOrdena() {
        List<Parcela> novembro = parcelamento.listarParcelasPorVencimento(
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));
        assertEquals(1, novembro.size());
        assertEquals(LocalDate.of(2026, 11, 10), novembro.get(0).getDataVencimento());

        List<Parcela> tudo = parcelamento.listarParcelasPorVencimento(
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31));
        assertEquals(2, tudo.size());
        assertTrue(tudo.get(0).getDataVencimento().isBefore(tudo.get(1).getDataVencimento()));

        assertThrows(ValidacaoException.class, () -> parcelamento.listarParcelasPorVencimento(
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 11, 1)));
    }

    @Test
    void novasOperacoesSaoExclusivasDoAdministrador() {
        Integer id = parcelas.get(0).getId();
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.recepcionista());

        assertThrows(AcessoNegadoException.class, () -> parcelamento.calcularTotalPendente());
        assertThrows(AcessoNegadoException.class, () -> parcelamento.listarParcelasEmAberto());
        assertThrows(AcessoNegadoException.class, () -> parcelamento.listarParcelasPorVencimento(
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)));
        assertThrows(AcessoNegadoException.class, () -> parcelamento.baixarParcela(id,
                BigDecimal.TEN, BigDecimal.ONE, DadosTesteFactory.formaPix(), LocalDate.now()));
    }
}
