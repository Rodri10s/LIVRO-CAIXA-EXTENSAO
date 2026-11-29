package br.com.livrocaixa.dao.jdbc;

import br.com.livrocaixa.model.Cliente;
import br.com.livrocaixa.model.Consulta;
import br.com.livrocaixa.model.Fatura;
import br.com.livrocaixa.model.FormaPagamento;
import br.com.livrocaixa.model.Pagamento;
import br.com.livrocaixa.model.Parcela;
import br.com.livrocaixa.model.SituacaoParcela;
import br.com.livrocaixa.model.TipoConsulta;
import br.com.livrocaixa.model.TipoParcela;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Monta o grafo completo que os Controllers esperam: {@code Consulta -> Cliente/Tipo/Funcionário},
 * {@code Fatura -> Parcelas (todas, na ordem) -> Pagamentos (com forma e funcionário)}.
 * Sempre carrega a fatura inteira, mesmo quando a consulta filtrou só algumas de suas parcelas.
 */
final class GrafoJdbc {
    private GrafoJdbc() {}

    private static final String FATURAS =
            "SELECT f.id_fatura, f.valor_total, f.data_inicial, "
                    + "c.id_consulta, c.observacao, c.data, "
                    + "cl.id_cliente, cl.nome AS nome_cliente, cl.cpf, "
                    + "tc.id_tipo_consulta, tc.descricao AS tipo_consulta, "
                    + "fu.id_funcionario, fu.nome AS nome_funcionario, pf.id_perfil, pf.descricao AS perfil "
                    + "FROM Fatura f "
                    + "JOIN Consulta c ON c.id_consulta = f.id_consulta "
                    + "JOIN Cliente cl ON cl.id_cliente = c.id_cliente "
                    + "JOIN TipoConsulta tc ON tc.id_tipo_consulta = c.id_tipo_consulta "
                    + "JOIN Funcionario fu ON fu.id_funcionario = c.id_funcionario "
                    + "JOIN Perfil pf ON pf.id_perfil = fu.id_perfil ";

    private static final String PARCELAS =
            "SELECT p.id_parcela, p.valor, p.desconto, p.data_vencimento, p.num_parcelas, p.posicao_parcela, p.id_fatura, "
                    + "tp.id_tipo_parcela, tp.descricao AS tipo_parcela, "
                    + "sp.id_situacao_parcela, sp.descricao AS situacao "
                    + "FROM Parcela p "
                    + "JOIN TipoParcela tp ON tp.id_tipo_parcela = p.id_tipo_parcela "
                    + "JOIN SituacaoParcela sp ON sp.id_situacao_parcela = p.id_situacao_parcela ";

    private static final String PAGAMENTOS =
            "SELECT pg.id_pagamento, pg.valor, pg.data, pg.id_parcela, "
                    + "fp.id_forma_pagamento, fp.descricao AS forma, "
                    + "fu.id_funcionario, fu.nome AS nome_funcionario, pf.id_perfil, pf.descricao AS perfil "
                    + "FROM Pagamento pg "
                    + "JOIN FormaPagamento fp ON fp.id_forma_pagamento = pg.id_forma_pagamento "
                    + "JOIN Funcionario fu ON fu.id_funcionario = pg.id_funcionario "
                    + "JOIN Perfil pf ON pf.id_perfil = fu.id_perfil ";

    /**
     * Carrega as faturas que atendem ao filtro (cláusula sobre os apelidos {@code f}, {@code c} e {@code cl}),
     * da consulta mais recente para a mais antiga. A chave do mapa é o id da fatura.
     */
    static Map<Integer, Fatura> faturas(Connection c, String filtro, Object... parametros) throws SQLException {
        Map<Integer, Fatura> faturas = new LinkedHashMap<>();
        for (Fatura f : Jdbc.listar(c, FATURAS + "WHERE " + filtro + " ORDER BY c.data DESC, c.id_consulta DESC",
                GrafoJdbc::fatura, parametros)) {
            faturas.put(f.getId(), f);
        }
        if (faturas.isEmpty()) return faturas;

        Map<Integer, Parcela> parcelas = new LinkedHashMap<>();
        for (Parcela p : Jdbc.listar(c, PARCELAS + "WHERE p.id_fatura IN (" + Jdbc.marcadores(faturas.size())
                        + ") ORDER BY p.id_fatura, p.posicao_parcela, p.id_parcela",
                rs -> {
                    Parcela parcela = parcela(rs);
                    faturas.get(rs.getInt("id_fatura")).adicionarParcela(parcela);
                    return parcela;
                }, faturas.keySet().toArray())) {
            parcelas.put(p.getId(), p);
        }
        if (parcelas.isEmpty()) return faturas;

        Jdbc.listar(c, PAGAMENTOS + "WHERE pg.id_parcela IN (" + Jdbc.marcadores(parcelas.size())
                        + ") ORDER BY pg.data, pg.id_pagamento",
                rs -> {
                    Pagamento pagamento = pagamento(rs);
                    parcelas.get(rs.getInt("id_parcela")).vincularPagamento(pagamento);
                    return pagamento;
                }, parcelas.keySet().toArray());
        return faturas;
    }

    /** Todas as parcelas das faturas informadas, indexadas pelo id da parcela. */
    static Map<Integer, Parcela> parcelasPorId(Collection<Fatura> faturas) {
        Map<Integer, Parcela> mapa = new LinkedHashMap<>();
        for (Fatura f : faturas) {
            for (Parcela p : f.getParcelas()) mapa.put(p.getId(), p);
        }
        return mapa;
    }

    /** Recebe pares (id, id da fatura) e devolve os ids distintos de fatura, preservando a ordem. */
    static List<Integer> idsDeFatura(List<int[]> pares) {
        List<Integer> ids = new ArrayList<>();
        for (int[] par : pares) {
            if (!ids.contains(par[1])) ids.add(par[1]);
        }
        return ids;
    }

    private static Fatura fatura(java.sql.ResultSet rs) throws SQLException {
        Consulta consulta = new Consulta();
        consulta.setId(rs.getInt("id_consulta"));
        consulta.setObservacao(rs.getString("observacao"));
        consulta.setData(Jdbc.data(rs, "data"));
        consulta.setCliente(new Cliente(rs.getInt("id_cliente"), rs.getString("nome_cliente"), rs.getString("cpf")));
        consulta.setTipoConsulta(new TipoConsulta(rs.getInt("id_tipo_consulta"), rs.getString("tipo_consulta")));
        consulta.setFuncionario(SaidaJdbcDAO.funcionarioResumido(rs.getInt("id_funcionario"),
                rs.getString("nome_funcionario"), rs.getInt("id_perfil"), rs.getString("perfil")));
        Fatura fatura = new Fatura();
        fatura.setId(rs.getInt("id_fatura"));
        fatura.setValorTotal(rs.getBigDecimal("valor_total"));
        fatura.setDataInicial(Jdbc.data(rs, "data_inicial"));
        fatura.setConsulta(consulta);
        consulta.setFatura(fatura);
        return fatura;
    }

    private static Parcela parcela(java.sql.ResultSet rs) throws SQLException {
        Parcela p = new Parcela();
        p.setId(rs.getInt("id_parcela"));
        p.setValor(rs.getBigDecimal("valor"));
        p.setDesconto(rs.getBigDecimal("desconto"));
        p.setDataVencimento(Jdbc.data(rs, "data_vencimento"));
        p.setNumParcelas(rs.getInt("num_parcelas"));
        p.setPosicaoParcela(rs.getInt("posicao_parcela"));
        p.setTipoParcela(new TipoParcela(rs.getInt("id_tipo_parcela"), rs.getString("tipo_parcela")));
        p.setSituacaoParcela(new SituacaoParcela(rs.getInt("id_situacao_parcela"), rs.getString("situacao")));
        return p;
    }

    private static Pagamento pagamento(java.sql.ResultSet rs) throws SQLException {
        Pagamento pg = new Pagamento();
        pg.setId(rs.getInt("id_pagamento"));
        pg.setValor(rs.getBigDecimal("valor"));
        pg.setData(Jdbc.data(rs, "data"));
        pg.setFormaPagamento(new FormaPagamento(rs.getInt("id_forma_pagamento"), rs.getString("forma")));
        pg.setFuncionario(SaidaJdbcDAO.funcionarioResumido(rs.getInt("id_funcionario"),
                rs.getString("nome_funcionario"), rs.getInt("id_perfil"), rs.getString("perfil")));
        return pg;
    }
}
