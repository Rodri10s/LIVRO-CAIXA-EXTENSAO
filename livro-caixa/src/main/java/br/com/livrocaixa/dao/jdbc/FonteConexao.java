package br.com.livrocaixa.dao.jdbc;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Entrega a conexão de cada operação dos DAOs, que a fecham ao terminar. Em produção é
 * {@code ConexaoFactory::getConexao}, que reaproveita conexões (o {@code close()} as devolve ao pool).
 */
@FunctionalInterface
public interface FonteConexao {
    Connection abrir() throws SQLException;
}
