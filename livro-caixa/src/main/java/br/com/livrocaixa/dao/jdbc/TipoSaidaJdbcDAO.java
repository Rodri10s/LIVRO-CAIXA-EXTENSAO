package br.com.livrocaixa.dao.jdbc;

import br.com.livrocaixa.dao.TipoSaidaDAO;
import br.com.livrocaixa.model.TipoSaida;

/** Tabela {@code TipoSaida}. */
public final class TipoSaidaJdbcDAO extends DominioJdbcDAO<TipoSaida> implements TipoSaidaDAO {
    public TipoSaidaJdbcDAO(FonteConexao fonte) {
        super(fonte, "TipoSaida", "id_tipo_saida", "tipo de saída", TipoSaida::new);
    }
}
