package br.com.livrocaixa.controller;

import br.com.livrocaixa.controller.dto.RecebimentoInicial;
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

/** Consulta + fatura em um passo, com recebimento imediato (à vista ou entrada) e edição do rascunho. */
class FaturamentoControllerTest {

    private static final LocalDate DATA = LocalDate.of(2026, 11, 10);

    private MemoriaConsultaDAO consultaDAO;
    private ConsultaController consultas;
    private ParcelamentoController parcelamento;
    private FaturamentoController faturamento;
    private Cliente cliente;
    private TipoConsulta tipo;

    @BeforeEach
    void setUp() {
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.admin());
        MemoriaPagamentoDAO pagamentoDAO = new MemoriaPagamentoDAO();
        MemoriaParcelaDAO parcelaDAO = new MemoriaParcelaDAO(pagamentoDAO);
        consultaDAO = new MemoriaConsultaDAO(parcelaDAO);
        ClienteController clienteController = new ClienteController(new MemoriaClienteDAO());
        TipoConsultaController tipoController = new TipoConsultaController(new MemoriaTipoConsultaDAO());
        consultas = new ConsultaController(consultaDAO, clienteController, tipoController);
        parcelamento = new ParcelamentoController(parcelaDAO, pagamentoDAO, new MemoriaSaidaDAO());
        faturamento = new FaturamentoController(consultas, parcelamento);
        cliente = clienteController.salvar(DadosTesteFactory.clienteValido(null, "Roberto Silva", "52998224725"));
        tipo = tipoController.salvar(DadosTesteFactory.tipoConsultaPadrao());
    }

    @AfterEach
    void tearDown() {
        SessaoUsuario.getInstancia().encerrar();
    }

    private static void assertValor(String esperado, BigDecimal atual) {
        assertEquals(0, new BigDecimal(esperado).compareTo(atual), "esperado " + esperado + " mas foi " + atual);
    }

    private Consulta aVista(String valor) {
        return consultas.prepararConsulta(cliente, tipo, DATA, "obs", new BigDecimal(valor), true, null, null, null);
    }

    private Consulta aPrazo(String valor, int qtd, String entrada) {
        return consultas.prepararConsulta(cliente, tipo, DATA, "obs", new BigDecimal(valor), false, qtd,
                LocalDate.of(2026, 12, 10), entrada == null ? null : new BigDecimal(entrada));
    }

    private RecebimentoInicial pagto(FormaPagamento forma, String valor) {
        return new RecebimentoInicial(forma, new BigDecimal(valor), DATA);
    }

    @Test
    void aVistaRecebidaNaHoraQuitaAParcelaUnica() {
        Consulta salva = faturamento.registrarConsulta(aVista("500.00"),
                List.of(pagto(DadosTesteFactory.formaPix(), "500.00")));

        Parcela parcela = salva.getFatura().getParcelas().get(0);
        assertEquals(Integer.valueOf(TipoParcela.ID_A_VISTA), parcela.getTipoParcela().getId());
        assertTrue(parcela.getSituacaoParcela().isPaga());
        assertEquals(1, parcela.getPagamentos().size());
        assertEquals("PIX", parcela.getPagamentos().get(0).getFormaPagamento().getDescricao());
    }

    @Test
    void aVistaPodeSerDivididaEmFormasDePagamento() {
        Consulta salva = faturamento.registrarConsulta(aVista("500.00"), List.of(
                pagto(DadosTesteFactory.formaPix(), "300.00"),
                pagto(DadosTesteFactory.formaEspecie(), "200.00")));

        Parcela parcela = salva.getFatura().getParcelas().get(0);
        assertEquals(2, parcela.getPagamentos().size());
        assertTrue(parcela.getSituacaoParcela().isPaga());
        assertValor("500.00", parcela.getValorPago());
    }

    @Test
    void recebimentoParcialDeixaSaldoEmAbertoNaMesmaParcela() {
        Consulta salva = faturamento.registrarConsulta(aVista("500.00"),
                List.of(pagto(DadosTesteFactory.formaPix(), "200.00")));

        Parcela parcela = salva.getFatura().getParcelas().get(0);
        assertTrue(parcela.getSituacaoParcela().isParcial());
        assertValor("300.00", parcela.getSaldo());
    }

    @Test
    void semRecebimentoSalvaComParcelaEmAberto() {
        Consulta semLista = faturamento.registrarConsulta(aVista("500.00"), null);
        Consulta listaVazia = faturamento.registrarConsulta(aVista("300.00"), List.of());

        assertTrue(semLista.getFatura().getParcelas().get(0).getSituacaoParcela().isEmAberto());
        assertTrue(listaVazia.getFatura().getParcelas().get(0).getSituacaoParcela().isEmAberto());
        assertEquals(2, consultaDAO.listarPorPeriodo(DATA, DATA).size());
    }

    @Test
    void entradaPodeSerRecebidaNaHoraEAsDemaisParcelasFicamAbertas() {
        Consulta salva = faturamento.registrarConsulta(aPrazo("700.00", 2, "100.00"),
                List.of(pagto(DadosTesteFactory.formaEspecie(), "100.00")));

        List<Parcela> parcelas = salva.getFatura().getParcelas();
        assertEquals(3, parcelas.size());
        assertEquals(Integer.valueOf(TipoParcela.ID_ENTRADA), parcelas.get(0).getTipoParcela().getId());
        assertTrue(parcelas.get(0).getSituacaoParcela().isPaga());
        assertTrue(parcelas.get(1).getSituacaoParcela().isEmAberto());
        assertTrue(parcelas.get(2).getSituacaoParcela().isEmAberto());
    }

    @Test
    void aPrazoSemEntradaNaoAceitaRecebimentoImediatoENadaEhSalvo() {
        assertThrows(ValidacaoException.class, () -> faturamento.registrarConsulta(aPrazo("600.00", 2, null),
                List.of(pagto(DadosTesteFactory.formaPix(), "100.00"))));

        assertTrue(consultaDAO.listarPorPeriodo(LocalDate.of(2000, 1, 1), LocalDate.of(2999, 1, 1)).isEmpty());
    }

    @Test
    void recebimentosInvalidosSaoRejeitadosAntesDeGravar() {
        FormaPagamento pix = DadosTesteFactory.formaPix();
        assertThrows(ValidacaoException.class, () -> faturamento.registrarConsulta(aVista("500.00"),
                List.of(pagto(pix, "300.00"), pagto(pix, "300.00"))), "soma maior que a parcela");
        assertThrows(ValidacaoException.class, () -> faturamento.registrarConsulta(aVista("500.00"),
                List.of(pagto(pix, "0.00"))), "valor zero");
        assertThrows(ValidacaoException.class, () -> faturamento.registrarConsulta(aVista("500.00"),
                List.of(new RecebimentoInicial(null, new BigDecimal("10.00"), DATA))), "sem forma");
        assertThrows(ValidacaoException.class, () -> faturamento.registrarConsulta(aVista("500.00"),
                List.of(new RecebimentoInicial(pix, new BigDecimal("10.00"), null))), "sem data");

        assertTrue(consultaDAO.listarPorPeriodo(LocalDate.of(2000, 1, 1), LocalDate.of(2999, 1, 1)).isEmpty());
    }

    @Test
    void valorEVencimentoDoRascunhoPodemSerEditadosAntesDeSalvar() {
        Consulta rascunho = aPrazo("600.00", 2, null);
        consultas.alterarValorParcela(rascunho, 1, new BigDecimal("400.00"));
        consultas.alterarValorParcela(rascunho, 2, new BigDecimal("200.00"));
        consultas.alterarVencimentoParcela(rascunho, 2, LocalDate.of(2027, 3, 15));

        Consulta salva = faturamento.registrarConsulta(rascunho, null);

        List<Parcela> parcelas = salva.getFatura().getParcelas();
        assertValor("400.00", parcelas.get(0).getValor());
        assertEquals(LocalDate.of(2027, 3, 15), parcelas.get(1).getDataVencimento());
    }

    @Test
    void somaQueNaoFechaAposEdicaoImpedeOSalvamento() {
        Consulta rascunho = aPrazo("600.00", 2, null);
        consultas.alterarValorParcela(rascunho, 1, new BigDecimal("400.00"));

        assertThrows(ValidacaoException.class, () -> faturamento.registrarConsulta(rascunho, null));
        assertThrows(ValidacaoException.class, () -> consultas.alterarVencimentoParcela(rascunho, 9, DATA));
        assertThrows(ValidacaoException.class, () -> consultas.alterarVencimentoParcela(rascunho, 1, null));
    }

    @Test
    void vencimentosForaDeOrdemImpedemOSalvamento() {
        Consulta rascunho = aPrazo("600.00", 2, null);
        consultas.alterarVencimentoParcela(rascunho, 2, LocalDate.of(2026, 11, 1)); // antes da parcela 1 (10/12)

        ValidacaoException erro = assertThrows(ValidacaoException.class, () -> faturamento.registrarConsulta(rascunho, null));
        assertTrue(erro.getMessage().contains("ordem cronológica"));
        assertTrue(consultaDAO.listarPorPeriodo(LocalDate.of(2000, 1, 1), LocalDate.of(2999, 1, 1)).isEmpty());
    }

    @Test
    void somenteAdministradorRegistra() {
        Consulta rascunho = aVista("500.00");
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.recepcionista());

        assertThrows(AcessoNegadoException.class, () -> faturamento.registrarConsulta(rascunho, null));
    }
}
