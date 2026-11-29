package br.com.livrocaixa.controller;

import br.com.livrocaixa.controller.dubles.DadosTesteFactory;
import br.com.livrocaixa.controller.dubles.MemoriaSaidaDAO;
import br.com.livrocaixa.exception.AcessoNegadoException;
import br.com.livrocaixa.exception.ValidacaoException;
import br.com.livrocaixa.model.Funcionario;
import br.com.livrocaixa.model.Saida;
import br.com.livrocaixa.model.TipoSaida;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Listagem, edição e exclusão de saídas: Administrador em tudo; Recepcionista só nas próprias. */
class SaidaEdicaoExclusaoTest {

    private static final LocalDate INI = LocalDate.of(2026, 11, 1);
    private static final LocalDate FIM = LocalDate.of(2026, 11, 30);

    private MemoriaSaidaDAO saidaDAO;
    private SaidaController controller;
    private TipoSaida tipo;
    private Funcionario outraRecepcionista;

    @BeforeEach
    void setUp() {
        saidaDAO = new MemoriaSaidaDAO();
        controller = new SaidaController(saidaDAO);
        tipo = DadosTesteFactory.tipoSaidaPadrao();
        outraRecepcionista = new Funcionario();
        outraRecepcionista.setId(3);
        outraRecepcionista.setNome("Outra Recepção");
        outraRecepcionista.setSenha("x");
        outraRecepcionista.setPerfil(DadosTesteFactory.perfilRecepcionista());
    }

    @AfterEach
    void tearDown() {
        SessaoUsuario.getInstancia().encerrar();
    }

    private Saida registrarComo(Funcionario autor, String valor, int dia) {
        SessaoUsuario.getInstancia().iniciar(autor);
        return controller.registrarSaida(LocalDate.of(2026, 11, dia), new BigDecimal(valor), tipo, "obs");
    }

    @Test
    void administradorEditaQualquerSaidaMantendoOAutorOriginal() {
        Saida daRecepcao = registrarComo(DadosTesteFactory.recepcionista(), "50.00", 5);
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.admin());

        Saida editada = controller.atualizarSaida(
                daRecepcao.getId(), LocalDate.of(2026, 11, 6), new BigDecimal("75.00"), tipo, "corrigida");

        assertEquals(new BigDecimal("75.00"), saidaDAO.buscarPorId(daRecepcao.getId()).orElseThrow().getValor());
        assertEquals("corrigida", editada.getObservacao());
        assertEquals(DadosTesteFactory.recepcionista().getId(), editada.getFuncionario().getId());
    }

    @Test
    void recepcionistaEditaEExcluiApenasAsProprias() {
        Saida minha = registrarComo(DadosTesteFactory.recepcionista(), "10.00", 3);
        Saida deOutra = registrarComo(outraRecepcionista, "20.00", 4);
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.recepcionista());

        controller.atualizarSaida(minha.getId(), minha.getData(), new BigDecimal("12.00"), tipo, "ok");
        assertThrows(AcessoNegadoException.class, () ->
                controller.atualizarSaida(deOutra.getId(), deOutra.getData(), new BigDecimal("1.00"), tipo, "x"));
        assertThrows(AcessoNegadoException.class, () -> controller.excluirSaida(deOutra.getId()));
        assertThrows(AcessoNegadoException.class, () -> controller.buscarPorId(deOutra.getId()));

        controller.excluirSaida(minha.getId());
        assertTrue(saidaDAO.buscarPorId(minha.getId()).isEmpty());
        assertTrue(saidaDAO.buscarPorId(deOutra.getId()).isPresent());
    }

    @Test
    void edicaoInvalidaNaoAlteraORegistro() {
        Saida original = registrarComo(DadosTesteFactory.admin(), "40.00", 8);

        assertThrows(ValidacaoException.class, () ->
                controller.atualizarSaida(original.getId(), original.getData(), BigDecimal.ZERO, tipo, "x"));
        assertThrows(ValidacaoException.class, () ->
                controller.atualizarSaida(original.getId(), null, new BigDecimal("5.00"), tipo, "x"));
        assertThrows(ValidacaoException.class, () ->
                controller.atualizarSaida(original.getId(), original.getData(), new BigDecimal("5.00"), null, "x"));

        Saida noBanco = saidaDAO.buscarPorId(original.getId()).orElseThrow();
        assertEquals(new BigDecimal("40.00"), noBanco.getValor());
        assertEquals(LocalDate.of(2026, 11, 8), noBanco.getData());
    }

    @Test
    void administradorExcluiQualquerEInexistenteGeraErroAmigavel() {
        Saida daRecepcao = registrarComo(DadosTesteFactory.recepcionista(), "10.00", 2);
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.admin());

        controller.excluirSaida(daRecepcao.getId());

        assertTrue(saidaDAO.buscarPorId(daRecepcao.getId()).isEmpty());
        assertThrows(ValidacaoException.class, () -> controller.excluirSaida(999));
        assertThrows(ValidacaoException.class, () -> controller.excluirSaida(null));
    }

    @Test
    void listagemDaRecepcionistaMostraSoAsSuasEDoAdministradorMostraTodas() {
        registrarComo(DadosTesteFactory.recepcionista(), "10.00", 3);
        registrarComo(outraRecepcionista, "20.00", 4);
        registrarComo(DadosTesteFactory.admin(), "30.00", 5);

        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.recepcionista());
        assertEquals(1, controller.listarPorPeriodo(INI, FIM).size());

        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.admin());
        List<Saida> todas = controller.listarPorPeriodo(INI, FIM);
        assertEquals(3, todas.size());
        assertEquals(LocalDate.of(2026, 11, 5), todas.get(0).getData(), "mais recente primeiro");
    }

    @Test
    void periodoInvalidoESemLoginSaoRejeitados() {
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.admin());
        assertThrows(ValidacaoException.class, () -> controller.listarPorPeriodo(FIM, INI));
        assertThrows(ValidacaoException.class, () -> controller.listarPorPeriodo(null, FIM));

        SessaoUsuario.getInstancia().encerrar();
        assertThrows(AcessoNegadoException.class, () -> controller.listarPorPeriodo(INI, FIM));
        assertThrows(AcessoNegadoException.class, () -> controller.excluirSaida(1));
    }
}
