package br.com.livrocaixa.controller;

import br.com.livrocaixa.controller.dto.RelatorioFluxoCaixa;
import br.com.livrocaixa.controller.dubles.*;
import br.com.livrocaixa.exception.AcessoNegadoException;
import br.com.livrocaixa.exception.ValidacaoException;
import br.com.livrocaixa.model.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Relatório por intervalo livre, descontos fora do caixa e agrupamentos para as telas. */
class RelatorioIntervaloTest {

    private static final LocalDate INI = LocalDate.of(2026, 11, 1);
    private static final LocalDate FIM = LocalDate.of(2026, 11, 30);

    private MemoriaPagamentoDAO pagamentoDAO;
    private MemoriaSaidaDAO saidaDAO;
    private ParcelamentoController parcelamento;
    private ConsultaController consultaController;
    private RelatorioController relatorio;
    private SaidaController saidas;
    private Cliente cliente;
    private TipoConsulta tipoConsulta;

    @BeforeEach
    void setUp() {
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.admin());
        pagamentoDAO = new MemoriaPagamentoDAO();
        saidaDAO = new MemoriaSaidaDAO();
        MemoriaParcelaDAO parcelaDAO = new MemoriaParcelaDAO(pagamentoDAO);
        ClienteController clienteController = new ClienteController(new MemoriaClienteDAO());
        TipoConsultaController tipoController = new TipoConsultaController(new MemoriaTipoConsultaDAO());
        consultaController = new ConsultaController(new MemoriaConsultaDAO(parcelaDAO), clienteController, tipoController);
        parcelamento = new ParcelamentoController(parcelaDAO, pagamentoDAO, saidaDAO);
        relatorio = new RelatorioController(pagamentoDAO, saidaDAO);
        saidas = new SaidaController(saidaDAO);
        cliente = clienteController.salvar(DadosTesteFactory.clienteValido(null, "Roberto Silva", "52998224725"));
        tipoConsulta = tipoController.salvar(DadosTesteFactory.tipoConsultaPadrao());
    }

    @AfterEach
    void tearDown() {
        SessaoUsuario.getInstancia().encerrar();
    }

    private static void assertValor(String esperado, BigDecimal atual) {
        assertEquals(0, new BigDecimal(esperado).compareTo(atual), "esperado " + esperado + " mas foi " + atual);
    }

    private List<Parcela> consulta(boolean aVista, String valor, int qtd) {
        Consulta c = consultaController.prepararConsulta(cliente, tipoConsulta, LocalDate.of(2026, 11, 2), "obs",
                new BigDecimal(valor), aVista, aVista ? null : qtd, aVista ? null : LocalDate.of(2026, 11, 10), null);
        consultaController.salvarConsulta(c);
        return new ArrayList<>(c.getFatura().getParcelas());
    }

    @Test
    void descontoDaParcelaNaoEntraNoCaixa() {
        Parcela p = consulta(true, "1000.00", 1).get(0);
        parcelamento.baixarParcela(p.getId(), new BigDecimal("900.00"), new BigDecimal("100.00"),
                DadosTesteFactory.formaPix(), LocalDate.of(2026, 11, 5));
        saidas.registrarSaida(LocalDate.of(2026, 11, 6), new BigDecimal("200.00"),
                DadosTesteFactory.tipoSaidaPadrao(), "aluguel");

        RelatorioFluxoCaixa r = relatorio.gerarFluxoCaixa(INI, FIM);

        assertValor("900.00", r.getTotalEntradas());
        assertValor("200.00", r.getTotalSaidas());
        assertValor("700.00", r.getSaldo());
        assertEquals("01/11/2026 a 30/11/2026", r.getDescricaoPeriodo());
    }

    @Test
    void agrupaPorFormaDePagamentoTipoDeSaidaEAVistaVersusAPrazo() {
        Parcela vista = consulta(true, "500.00", 1).get(0);
        List<Parcela> prazo = consulta(false, "600.00", 2);
        parcelamento.baixarParcela(vista.getId(), new BigDecimal("500.00"),
                DadosTesteFactory.formaEspecie(), LocalDate.of(2026, 11, 3));
        parcelamento.baixarParcela(prazo.get(0).getId(), new BigDecimal("300.00"),
                DadosTesteFactory.formaPix(), LocalDate.of(2026, 11, 10));
        parcelamento.baixarParcela(prazo.get(1).getId(), new BigDecimal("100.00"),
                DadosTesteFactory.formaPix(), LocalDate.of(2026, 11, 11));
        saidas.registrarSaida(LocalDate.of(2026, 11, 4), new BigDecimal("80.00"), DadosTesteFactory.tipoSaidaPadrao(), "a");
        saidas.registrarSaida(LocalDate.of(2026, 11, 5), new BigDecimal("20.00"), DadosTesteFactory.tipoSaidaPadrao(), "b");

        RelatorioFluxoCaixa r = relatorio.gerarFluxoCaixa(INI, FIM);

        assertValor("500.00", r.getTotalEntradasAVista());
        assertValor("400.00", r.getTotalEntradasAPrazo());
        List<String> formas = new ArrayList<>(r.getEntradasPorFormaPagamento().keySet());
        assertEquals(List.of("Espécie", "PIX"), formas, "maior valor primeiro");
        assertValor("400.00", r.getEntradasPorFormaPagamento().get("PIX"));
        assertValor("100.00", r.getSaidasPorTipo().get("Material de Escritório"));
    }

    @Test
    void periodoSemMovimentoVoltaZeradoEIntervaloInvalidoEhRejeitado() {
        RelatorioFluxoCaixa r = relatorio.gerarFluxoCaixa(INI, FIM);
        assertTrue(r.isSemMovimentacoes());
        assertValor("0.00", r.getSaldo());
        assertTrue(r.getEntradasPorFormaPagamento().isEmpty());

        assertThrows(ValidacaoException.class, () -> relatorio.gerarFluxoCaixa(FIM, INI));
        assertThrows(ValidacaoException.class, () -> relatorio.gerarFluxoCaixa(null, FIM));
    }

    @Test
    void mesmoResultadoPeloMesInteiroEPeloIntervaloEquivalente() {
        Parcela p = consulta(true, "100.00", 1).get(0);
        parcelamento.baixarParcela(p.getId(), new BigDecimal("100.00"), DadosTesteFactory.formaPix(), LocalDate.of(2026, 11, 30));

        RelatorioFluxoCaixa porMes = relatorio.gerarFluxoCaixa(2026, 11, null);
        RelatorioFluxoCaixa porIntervalo = relatorio.gerarFluxoCaixa(INI, FIM);

        assertValor(porMes.getTotalEntradas().toPlainString(), porIntervalo.getTotalEntradas());
        assertEquals(porMes.getEntradas().size(), porIntervalo.getEntradas().size());
    }

    @Test
    void intervaloLivreExigeAdministrador() {
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.recepcionista());
        assertThrows(AcessoNegadoException.class, () -> relatorio.gerarFluxoCaixa(INI, FIM));
    }
}
