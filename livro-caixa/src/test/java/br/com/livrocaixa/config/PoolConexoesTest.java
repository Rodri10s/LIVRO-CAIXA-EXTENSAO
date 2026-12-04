package br.com.livrocaixa.config;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PoolConexoesTest {

    /** Conexão falsa que registra o que foi feito com ela. */
    static final class Falsa {
        boolean fechada;
        boolean valida = true;
        boolean autoCommit = true;
        int rollbacks;
        int usos;

        Connection conexao() {
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                    new Class<?>[]{Connection.class}, (p, m, a) -> switch (m.getName()) {
                        case "close" -> { fechada = true; yield null; }
                        case "isClosed" -> fechada;
                        case "isValid" -> valida && !fechada;
                        case "getAutoCommit" -> autoCommit;
                        case "setAutoCommit" -> { autoCommit = (Boolean) a[0]; yield null; }
                        case "rollback" -> { rollbacks++; yield null; }
                        case "createStatement" -> { usos++; yield null; }
                        default -> null;
                    });
        }
    }

    private final List<Falsa> abertas = new ArrayList<>();
    private final PoolConexoes pool = new PoolConexoes(() -> {
        Falsa f = new Falsa();
        abertas.add(f);
        return f.conexao();
    }, 2);

    @Test
    void reaproveitaConexaoDevolvida() throws SQLException {
        try (Connection c = pool.emprestar()) { c.createStatement(); }
        try (Connection c = pool.emprestar()) { c.createStatement(); }
        assertEquals(1, abertas.size(), "a segunda operação deve usar a mesma conexão");
        assertEquals(2, abertas.get(0).usos);
        assertFalse(abertas.get(0).fechada);
    }

    @Test
    void descartaConexaoQueCaiu() throws SQLException {
        pool.emprestar().close();
        abertas.get(0).valida = false; // ex.: servidor reiniciou
        pool.emprestar().close();
        assertEquals(2, abertas.size());
        assertTrue(abertas.get(0).fechada);
    }

    @Test
    void transacaoAbertaEhDesfeitaAoDevolver() throws SQLException {
        Connection c = pool.emprestar();
        c.setAutoCommit(false);
        c.close();
        Falsa f = abertas.get(0);
        assertEquals(1, f.rollbacks);
        assertTrue(f.autoCommit);
    }

    @Test
    void usoDepoisDeFecharEhRecusado() throws SQLException {
        Connection c = pool.emprestar();
        c.close();
        assertTrue(c.isClosed());
        assertThrows(SQLException.class, c::createStatement);
        c.close(); // fechar de novo não devolve duas vezes
        assertEquals(1, pool.quantidadeOciosas());
    }

    @Test
    void limitaOciosasEFechaAoEncerrar() throws SQLException {
        Connection a = pool.emprestar(), b = pool.emprestar(), c = pool.emprestar();
        a.close();
        b.close();
        c.close();
        assertEquals(2, pool.quantidadeOciosas());
        assertEquals(1, abertas.stream().filter(f -> f.fechada).count());

        pool.fechar();
        assertTrue(abertas.stream().allMatch(f -> f.fechada));
        pool.emprestar().close(); // depois de encerrado, a devolvida é fechada
        assertTrue(abertas.get(abertas.size() - 1).fechada);
    }
}
