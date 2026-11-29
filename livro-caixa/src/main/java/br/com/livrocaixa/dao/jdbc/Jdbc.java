package br.com.livrocaixa.dao.jdbc;

import br.com.livrocaixa.exception.PersistenciaException;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Utilitário dos DAOs JDBC: abre/fecha conexões, controla transações e converte {@link SQLException}
 * em {@link PersistenciaException} (que é o único erro de banco que os Controllers conhecem).
 */
final class Jdbc {
    private Jdbc() {}

    @FunctionalInterface
    interface Mapeador<T> {
        T mapear(ResultSet rs) throws SQLException;
    }

    @FunctionalInterface
    interface Corpo<T> {
        T executar(Connection conexao) throws SQLException;
    }

    /** Executa leituras ou escritas simples numa conexão própria (autocommit). */
    static <T> T executar(FonteConexao fonte, String acao, Corpo<T> corpo) {
        try (Connection c = abrir(fonte)) {
            return corpo.executar(c);
        } catch (SQLException e) {
            throw traduzir(acao, e);
        }
    }

    /** Executa várias escritas numa única transação: tudo é gravado ou nada é (rollback). */
    static <T> T transacao(FonteConexao fonte, String acao, Corpo<T> corpo) {
        try (Connection c = abrir(fonte)) {
            try {
                c.setAutoCommit(false);
                T resultado = corpo.executar(c);
                c.commit();
                return resultado;
            } catch (SQLException | RuntimeException e) {
                try {
                    c.rollback();
                } catch (SQLException ignorada) {
                    e.addSuppressed(ignorada);
                }
                if (e instanceof SQLException sql) throw traduzir(acao, sql);
                throw (RuntimeException) e;
            }
        } catch (SQLException e) {
            throw traduzir(acao, e);
        }
    }

    private static Connection abrir(FonteConexao fonte) {
        try {
            return fonte.abrir();
        } catch (SQLException | IllegalStateException e) {
            throw new PersistenciaException("Não foi possível conectar ao banco de dados.", e);
        }
    }

    static <T> List<T> listar(Connection c, String sql, Mapeador<T> mapeador, Object... parametros)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            vincular(ps, parametros);
            try (ResultSet rs = ps.executeQuery()) {
                List<T> itens = new ArrayList<>();
                while (rs.next()) itens.add(mapeador.mapear(rs));
                return itens;
            }
        }
    }

    static <T> Optional<T> um(Connection c, String sql, Mapeador<T> mapeador, Object... parametros)
            throws SQLException {
        List<T> itens = listar(c, sql, mapeador, parametros);
        return itens.isEmpty() ? Optional.empty() : Optional.of(itens.get(0));
    }

    static int atualizar(Connection c, String sql, Object... parametros) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            vincular(ps, parametros);
            return ps.executeUpdate();
        }
    }

    /** INSERT que devolve a chave gerada (AUTO_INCREMENT). */
    static int inserir(Connection c, String sql, Object... parametros) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            vincular(ps, parametros);
            ps.executeUpdate();
            try (ResultSet chaves = ps.getGeneratedKeys()) {
                if (!chaves.next()) throw new SQLException("O banco não devolveu o identificador gerado.");
                return chaves.getInt(1);
            }
        }
    }

    private static void vincular(PreparedStatement ps, Object... parametros) throws SQLException {
        for (int i = 0; i < parametros.length; i++) {
            Object valor = parametros[i];
            if (valor instanceof LocalDate data) ps.setDate(i + 1, Date.valueOf(data));
            else ps.setObject(i + 1, valor);
        }
    }

    static LocalDate data(ResultSet rs, String coluna) throws SQLException {
        Date d = rs.getDate(coluna);
        return d == null ? null : d.toLocalDate();
    }

    /** Violações de integridade (SQLSTATE 23xxx: chave estrangeira, UNIQUE) ganham marcação própria. */
    static PersistenciaException traduzir(String acao, SQLException e) {
        String estado = e.getSQLState();
        if (estado != null && estado.startsWith("23")) {
            return PersistenciaException.violacaoIntegridade("Violação de integridade ao " + acao + ".", e);
        }
        return new PersistenciaException("Falha ao " + acao + ".", e);
    }

    static String marcadores(int quantidade) {
        return String.join(",", java.util.Collections.nCopies(quantidade, "?"));
    }
}
