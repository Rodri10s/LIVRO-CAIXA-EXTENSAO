package br.com.livrocaixa.view;

import br.com.livrocaixa.exception.AcessoNegadoException;
import br.com.livrocaixa.exception.PersistenciaException;
import br.com.livrocaixa.exception.ValidacaoException;
import br.com.livrocaixa.model.Funcionario;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/** Login pelos dois perfis e helpers das telas que não dependem de janela. */
class AutenticacaoTelasTest {

    @Test
    void administradorEntraETemAcessoAosCadastros() {
        CoordenadorTelas coordenador = new CoordenadorTelas();

        Funcionario usuario = coordenador.autenticar("Administrador", "123456");

        assertTrue(usuario.isAdministrador());
        assertDoesNotThrow(() -> coordenador.getContext().clientes.listar());
        coordenador.encerrarSessao();
    }

    @Test
    void recepcionistaConsegueEntrarEUsaSomenteSaidasETiposDeSaida() {
        CoordenadorTelas coordenador = new CoordenadorTelas();

        Funcionario usuario = coordenador.autenticar("Recepcionista", "123456");

        assertTrue(usuario.getPerfil().isRecepcionista());
        assertDoesNotThrow(() -> coordenador.getContext().tiposSaida.listar());
        assertThrows(AcessoNegadoException.class, () -> coordenador.getContext().clientes.listar());
        coordenador.encerrarSessao();
    }

    @Test
    void credenciaisInvalidasSaoRecusadas() {
        CoordenadorTelas coordenador = new CoordenadorTelas();

        assertThrows(ValidacaoException.class, () -> coordenador.autenticar("Administrador", "errada"));
        assertThrows(ValidacaoException.class, () -> coordenador.autenticar("Ninguém", "123456"));
    }

    @Test
    void periodoPadraoEhOMesCorrenteDoRelogioDoSistema() {
        LocalDate hoje = LocalDate.now();

        assertEquals(1, TelaLivroCaixa.inicioDoMes().getDayOfMonth());
        assertEquals(hoje.getMonth(), TelaLivroCaixa.inicioDoMes().getMonth());
        assertEquals(hoje.lengthOfMonth(), TelaLivroCaixa.fimDoMes().getDayOfMonth());
        assertTrue(TelaLivroCaixa.PERIODO_MIN.isBefore(TelaLivroCaixa.PERIODO_MAX));
    }

    @Test
    void valorSemMoedaVoltaAoFormatoDeEdicao() {
        String texto = TelaLivroCaixa.plainMoney(new BigDecimal("1200"));

        assertEquals("1.200,00", texto);
        assertEquals(0, new BigDecimal("1200.00").compareTo(TelaLivroCaixa.parseMoney(texto)));
    }

    @Test
    void mensagensDeErroNaoExpoemDetalhesTecnicos() {
        assertEquals("Valor inválido.", TelaLivroCaixa.mensagemDe(new ValidacaoException("Valor inválido.")));
        assertTrue(TelaLivroCaixa.mensagemDe(new PersistenciaException("falha SQL interna", new RuntimeException()))
                .contains("banco de dados"));
        assertFalse(TelaLivroCaixa.mensagemDe(new IllegalStateException("detalhe interno"))
                .contains("detalhe interno"));
    }
}
