package br.com.livrocaixa.dao.jdbc;

import br.com.livrocaixa.dao.TipoConsultaDAO;
import br.com.livrocaixa.model.TipoConsulta;

/** Tabela {@code TipoConsulta}. */
public final class TipoConsultaJdbcDAO extends DominioJdbcDAO<TipoConsulta> implements TipoConsultaDAO {
    public TipoConsultaJdbcDAO(FonteConexao fonte) {
        super(fonte, "TipoConsulta", "id_tipo_consulta", "tipo de consulta", TipoConsulta::new);
    }
}
