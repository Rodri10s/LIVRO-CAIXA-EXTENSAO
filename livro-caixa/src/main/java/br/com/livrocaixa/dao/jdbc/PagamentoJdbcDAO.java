package br.com.livrocaixa.dao.jdbc;

import br.com.livrocaixa.dao.PagamentoDAO;
import br.com.livrocaixa.model.Fatura;
import br.com.livrocaixa.model.Pagamento;
import br.com.livrocaixa.model.Parcela;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Leitura dos pagamentos (entradas do caixa) já ligados a parcela, fatura, consulta e cliente. */
public final class PagamentoJdbcDAO implements PagamentoDAO {
    private static final String BASE =
            "SELECT pg.id_pagamento, p.id_fatura FROM Pagamento pg JOIN Parcela p ON p.id_parcela = pg.id_parcela ";
    private static final String ORDEM = " ORDER BY pg.data, pg.id_pagamento";

    private final FonteConexao fonte;

    public PagamentoJdbcDAO(FonteConexao fonte) {
        this.fonte = fonte;
    }

    private static List<Pagamento> carregar(Connection c, String filtroEOrdem, Object... parametros) throws SQLException {
        List<int[]> pares = Jdbc.listar(c, BASE + filtroEOrdem,
                rs -> new int[]{rs.getInt("id_pagamento"), rs.getInt("id_fatura")}, parametros);
        if (pares.isEmpty()) return List.of();
        List<Integer> faturas = GrafoJdbc.idsDeFatura(pares);
        Map<Integer, Fatura> grafo = GrafoJdbc.faturas(c, "f.id_fatura IN (" + Jdbc.marcadores(faturas.size()) + ")",
                faturas.toArray());
        Map<Integer, Pagamento> porId = new LinkedHashMap<>();
        for (Parcela p : GrafoJdbc.parcelasPorId(grafo.values()).values()) {
            for (Pagamento pg : p.getPagamentos()) porId.put(pg.getId(), pg);
        }
        List<Pagamento> resultado = new ArrayList<>();
        for (int[] par : pares) {
            Pagamento pg = porId.get(par[0]);
            if (pg != null) resultado.add(pg);
        }
        return resultado;
    }

    @Override
    public List<Pagamento> listarPorPeriodo(LocalDate inicio, LocalDate fim) {
        return Jdbc.executar(fonte, "listar pagamentos",
                c -> carregar(c, "WHERE pg.data BETWEEN ? AND ?" + ORDEM, inicio, fim));
    }

    @Override
    public List<Pagamento> listarPorFuncionario(Integer idFuncionario) {
        return Jdbc.executar(fonte, "listar pagamentos",
                c -> carregar(c, "WHERE pg.id_funcionario = ?" + ORDEM, idFuncionario));
    }
}
