package br.com.livrocaixa.dao.jdbc;

import br.com.livrocaixa.model.DominioSimples;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/** Base das tabelas de domínio simples (id + descricao): TipoConsulta, TipoSaida, FormaPagamento. */
abstract class DominioJdbcDAO<T extends DominioSimples> {
    private final FonteConexao fonte;
    private final String tabela;
    private final String colunaId;
    private final String nomeAmigavel;
    private final Supplier<T> fabrica;

    DominioJdbcDAO(FonteConexao fonte, String tabela, String colunaId, String nomeAmigavel, Supplier<T> fabrica) {
        this.fonte = fonte;
        this.tabela = tabela;
        this.colunaId = colunaId;
        this.nomeAmigavel = nomeAmigavel;
        this.fabrica = fabrica;
    }

    private Jdbc.Mapeador<T> mapeador() {
        return rs -> {
            T item = fabrica.get();
            item.setId(rs.getInt(colunaId));
            item.setDescricao(rs.getString("descricao"));
            return item;
        };
    }

    public Optional<T> buscarPorId(Integer id) {
        return Jdbc.executar(fonte, "buscar " + nomeAmigavel, c -> Jdbc.um(c,
                "SELECT " + colunaId + ", descricao FROM " + tabela + " WHERE " + colunaId + " = ?", mapeador(), id));
    }

    public List<T> listar() {
        return Jdbc.executar(fonte, "listar " + nomeAmigavel, c -> Jdbc.listar(c,
                "SELECT " + colunaId + ", descricao FROM " + tabela + " ORDER BY " + colunaId, mapeador()));
    }

    public void inserir(T item) {
        item.setId(Jdbc.executar(fonte, "inserir " + nomeAmigavel, c -> Jdbc.inserir(c,
                "INSERT INTO " + tabela + " (descricao) VALUES (?)", item.getDescricao())));
    }

    public void atualizar(T item) {
        Jdbc.executar(fonte, "atualizar " + nomeAmigavel, c -> Jdbc.atualizar(c,
                "UPDATE " + tabela + " SET descricao = ? WHERE " + colunaId + " = ?", item.getDescricao(), item.getId()));
    }

    public void excluir(Integer id) {
        Jdbc.executar(fonte, "excluir " + nomeAmigavel, c -> Jdbc.atualizar(c,
                "DELETE FROM " + tabela + " WHERE " + colunaId + " = ?", id));
    }
}
