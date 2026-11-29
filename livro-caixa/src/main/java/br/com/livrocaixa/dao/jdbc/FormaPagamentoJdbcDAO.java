package br.com.livrocaixa.dao.jdbc;

import br.com.livrocaixa.dao.FormaPagamentoDAO;
import br.com.livrocaixa.model.FormaPagamento;

/** Tabela {@code FormaPagamento}. */
public final class FormaPagamentoJdbcDAO extends DominioJdbcDAO<FormaPagamento> implements FormaPagamentoDAO {
    public FormaPagamentoJdbcDAO(FonteConexao fonte) {
        super(fonte, "FormaPagamento", "id_forma_pagamento", "forma de pagamento", FormaPagamento::new);
    }
}
