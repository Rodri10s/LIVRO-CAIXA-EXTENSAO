package br.com.livrocaixa.dao.jdbc;

import java.sql.Connection;
import java.sql.SQLException;

/** Entrega uma conexão nova a cada operação dos DAOs (em produção: {@code ConexaoFactory::getConexao}). */
@FunctionalInterface
public interface FonteConexao {
    Connection abrir() throws SQLException;
}
