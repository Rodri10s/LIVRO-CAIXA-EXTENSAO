package br.com.livrocaixa.dao.jdbc;

import br.com.livrocaixa.exception.PersistenciaException;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Verifica commit/rollback/fechamento e a tradução de erros usando uma Connection falsa (sem banco). */
class JdbcTransacaoTest {

    private final List<String> chamadas = new ArrayList<>();

    private FonteConexao fonte() {
        return () -> (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Connection.class},
                (proxy, metodo, args) -> {
                    chamadas.add(metodo.getName() + (args != null && args.length > 0 ? "(" + args[0] + ")" : ""));
                    return metodo.getReturnType() == boolean.class ? false : null;
                });
    }

    @Test
    void confirmaQuandoCorpoTerminaBem() {
        String r = Jdbc.transacao(fonte(), "teste", c -> "ok");
        assertEquals("ok", r);
        assertEquals(List.of("setAutoCommit(false)", "commit", "close"), chamadas);
    }

    @Test
    void desfazQuandoCorpoLancaExcecaoDeNegocio() {
        assertThrows(IllegalArgumentException.class, () -> Jdbc.transacao(fonte(), "teste", c -> {
            throw new IllegalArgumentException("regra");
        }));
        assertEquals(List.of("setAutoCommit(false)", "rollback", "close"), chamadas);
    }

    @Test
    void desfazETraduzErroSql() {
        PersistenciaException e = assertThrows(PersistenciaException.class, () -> Jdbc.transacao(fonte(), "gravar", c -> {
            throw new SQLException("detalhe técnico", "23000");
        }));
        assertTrue(chamadas.contains("rollback"));
        assertFalse(e.getMessage().contains("detalhe técnico"), "a mensagem não expõe o SQL");
    }

    @Test
    void falhaAoConectarViraPersistenciaException() {
        PersistenciaException e = assertThrows(PersistenciaException.class, () -> Jdbc.executar(
                () -> { throw new SQLException("recusou"); }, "listar", c -> null));
        assertTrue(e.getMessage().contains("conectar"), e.getMessage());
    }
}
