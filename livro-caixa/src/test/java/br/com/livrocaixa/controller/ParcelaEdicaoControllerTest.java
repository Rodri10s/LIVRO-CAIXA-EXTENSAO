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

/** Alteração de valor e vencimento de parcelas já salvas (renegociação). */
class ParcelaEdicaoControllerTest {

    private ParcelamentoController parcelamento;
    private Cliente cliente;
    private List<Parcela> parcelas;

    @BeforeEach
    void setUp() {
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.admin());
        MemoriaPagamentoDAO pagamentoDAO = new MemoriaPagamentoDAO();
        MemoriaParcelaDAO parcelaDAO = new MemoriaParcelaDAO(pagamentoDAO);
        ClienteController clienteController = new ClienteController(new MemoriaClienteDAO());
        TipoConsultaController tipoController = new TipoConsultaController(new MemoriaTipoConsultaDAO());
        ConsultaController consultas = new ConsultaController(new MemoriaConsultaDAO(parcelaDAO), clienteController, tipoController);
        parcelamento = new ParcelamentoController(parcelaDAO, pagamentoDAO, new MemoriaSaidaDAO());
        cliente = clienteController.salvar(DadosTesteFactory.clienteValido(null, "Roberto Silva", "52998224725"));
        TipoConsulta tipo = tipoController.salvar(DadosTesteFactory.tipoConsultaPadrao());
        consultas.salvarConsulta(consultas.prepararConsulta(cliente, tipo, LocalDate.of(2026, 10, 1), "obs",
                new BigDecimal("600.00"), false, 2, LocalDate.of(2026, 11, 10), null));
        parcelas = parcelamento.listarParcelasDoCliente(cliente);
    }

    @AfterEach
    void tearDown() {
        SessaoUsuario.getInstancia().encerrar();
    }

    private static void assertValor(String esperado, BigDecimal atual) {
        assertEquals(0, new BigDecimal(esperado).compareTo(atual), "esperado " + esperado + " mas foi " + atual);
    }

    @Test
    void vencimentoDeParcelaSalvaPodeSerAlterado() {
        Integer id = parcelas.get(0).getId();

        Parcela alterada = parcelamento.alterarVencimentoParcela(id, LocalDate.of(2026, 12, 5));

        assertEquals(LocalDate.of(2026, 12, 5), alterada.getDataVencimento());
        assertEquals(LocalDate.of(2026, 12, 5), parcelamento.listarParcelasDoCliente(cliente).stream()
                .filter(p -> p.getId().equals(id)).findFirst().orElseThrow().getDataVencimento());
    }

    @Test
    void vencimentoNaoAlteraParcelaQuitadaCanceladaOuSemData() {
        Parcela paga = parcelas.get(0);
        parcelamento.baixarParcela(paga.getId(), new BigDecimal("300.00"), DadosTesteFactory.formaPix(), LocalDate.now());
        Parcela cancelada = parcelas.get(1);
        parcelamento.cancelarParcela(cancelada.getId());

        assertThrows(ValidacaoException.class, () -> parcelamento.alterarVencimentoParcela(paga.getId(), LocalDate.now()));
        assertThrows(ValidacaoException.class, () -> parcelamento.alterarVencimentoParcela(cancelada.getId(), LocalDate.now()));
        assertThrows(ValidacaoException.class, () -> parcelamento.alterarVencimentoParcela(paga.getId(), null));
    }

    @Test
    void valorDeParcelaSalvaPodeSerAlteradoRespeitandoOJaAbatido() {
        Parcela p1 = parcelas.get(0);
        parcelamento.baixarParcela(p1.getId(), new BigDecimal("100.00"), new BigDecimal("50.00"),
                DadosTesteFactory.formaPix(), LocalDate.now());

        assertThrows(ValidacaoException.class, () -> parcelamento.alterarValorParcela(p1.getId(), new BigDecimal("149.99")));
        Parcela alterada = parcelamento.alterarValorParcela(p1.getId(), new BigDecimal("250.00"));

        assertValor("100.00", alterada.getSaldo());
        assertTrue(alterada.getSituacaoParcela().isParcial());
        assertThrows(ValidacaoException.class, () -> parcelamento.alterarValorParcela(p1.getId(), BigDecimal.ZERO));
    }

    @Test
    void reduzirOValorAteOAbatidoQuitaAParcela() {
        Parcela p1 = parcelas.get(0);
        parcelamento.baixarParcela(p1.getId(), new BigDecimal("100.00"), DadosTesteFactory.formaPix(), LocalDate.now());

        Parcela alterada = parcelamento.alterarValorParcela(p1.getId(), new BigDecimal("100.00"));

        assertTrue(alterada.getSituacaoParcela().isPaga());
    }

    @Test
    void edicoesSaoExclusivasDoAdministrador() {
        Integer id = parcelas.get(0).getId();
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.recepcionista());

        assertThrows(AcessoNegadoException.class, () -> parcelamento.alterarVencimentoParcela(id, LocalDate.now()));
        assertThrows(AcessoNegadoException.class, () -> parcelamento.alterarValorParcela(id, BigDecimal.TEN));
        assertThrows(AcessoNegadoException.class, () -> parcelamento.buscarParcela(id));
    }

    @Test
    void buscarParcelaTrazAParcelaComOsPagamentos() {
        Integer id = parcelas.get(0).getId();
        parcelamento.baixarParcela(id, new BigDecimal("100.00"), DadosTesteFactory.formaPix(), LocalDate.now());

        Parcela achada = parcelamento.buscarParcela(id);

        assertEquals(id, achada.getId());
        assertEquals(1, achada.getPagamentos().size());
        assertValor("200.00", achada.getSaldo());
        assertThrows(ValidacaoException.class, () -> parcelamento.buscarParcela(null));
        assertThrows(ValidacaoException.class, () -> parcelamento.buscarParcela(9999));
    }
}
