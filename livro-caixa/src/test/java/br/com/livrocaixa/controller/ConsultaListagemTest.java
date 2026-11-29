package br.com.livrocaixa.controller;

import br.com.livrocaixa.controller.dubles.*;
import br.com.livrocaixa.exception.AcessoNegadoException;
import br.com.livrocaixa.exception.ValidacaoException;
import br.com.livrocaixa.model.Cliente;
import br.com.livrocaixa.model.Consulta;
import br.com.livrocaixa.model.TipoConsulta;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ConsultaListagemTest {

    private ConsultaController controller;
    private Cliente cliente;
    private TipoConsulta tipo;

    @BeforeEach
    void setUp() {
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.admin());
        MemoriaParcelaDAO parcelaDAO = new MemoriaParcelaDAO(new MemoriaPagamentoDAO());
        ClienteController clienteController = new ClienteController(new MemoriaClienteDAO());
        TipoConsultaController tipoController = new TipoConsultaController(new MemoriaTipoConsultaDAO());
        controller = new ConsultaController(new MemoriaConsultaDAO(parcelaDAO), clienteController, tipoController);
        cliente = clienteController.salvar(DadosTesteFactory.clienteValido(null, "Roberto Silva", "52998224725"));
        tipo = tipoController.salvar(DadosTesteFactory.tipoConsultaPadrao());
    }

    @AfterEach
    void tearDown() {
        SessaoUsuario.getInstancia().encerrar();
    }

    private void registrar(int dia, String valor) {
        Consulta c = controller.prepararConsulta(cliente, tipo, LocalDate.of(2026, 11, dia), "obs",
                new BigDecimal(valor), true, null, null, null);
        controller.salvarConsulta(c);
    }

    @Test
    void listaPorPeriodoDaMaisRecenteParaAMaisAntigaComFatura() {
        registrar(2, "100.00");
        registrar(20, "200.00");
        registrar(10, "300.00");

        List<Consulta> lista = controller.listarPorPeriodo(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 15));

        assertEquals(2, lista.size());
        assertEquals(LocalDate.of(2026, 11, 10), lista.get(0).getData());
        assertNotNull(lista.get(0).getFatura());
        assertFalse(lista.get(0).getFatura().getParcelas().isEmpty());
    }

    @Test
    void periodoInvalidoEPermissaoSaoValidados() {
        assertThrows(ValidacaoException.class, () ->
                controller.listarPorPeriodo(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 11, 1)));

        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.recepcionista());
        assertThrows(AcessoNegadoException.class, () ->
                controller.listarPorPeriodo(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)));
    }
}
