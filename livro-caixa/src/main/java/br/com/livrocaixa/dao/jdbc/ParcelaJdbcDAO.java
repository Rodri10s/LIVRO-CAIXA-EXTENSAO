package br.com.livrocaixa.dao.jdbc;

import br.com.livrocaixa.dao.ParcelaDAO;
import br.com.livrocaixa.model.Fatura;
import br.com.livrocaixa.model.Pagamento;
import br.com.livrocaixa.model.Parcela;
import br.com.livrocaixa.model.SituacaoParcela;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Tabelas {@code Parcela} e {@code Pagamento}. Toda leitura devolve a parcela com seus pagamentos
 * vinculados (o saldo e a situação dependem disso); baixa, estorno e cancelamento são transacionais.
 */
public final class ParcelaJdbcDAO implements ParcelaDAO {
    private static final String BASE =
            "SELECT p.id_parcela, p.id_fatura FROM Parcela p "
                    + "JOIN Fatura f ON f.id_fatura = p.id_fatura "
                    + "JOIN Consulta c ON c.id_consulta = f.id_consulta ";
    private static final String ORDEM = " ORDER BY p.data_vencimento, p.id_parcela";
    private static final String NAO_QUITADA =
            "p.id_situacao_parcela IN (" + SituacaoParcela.ID_EM_ABERTO + ", " + SituacaoParcela.ID_PARCIAL + ")";

    private final FonteConexao fonte;

    public ParcelaJdbcDAO(FonteConexao fonte) {
        this.fonte = fonte;
    }

    /** Localiza as parcelas (só ids), depois carrega as faturas inteiras e devolve na ordem da consulta. */
    private static List<Parcela> carregar(Connection c, String filtroEOrdem, Object... parametros) throws SQLException {
        List<int[]> pares = Jdbc.listar(c, BASE + filtroEOrdem,
                rs -> new int[]{rs.getInt("id_parcela"), rs.getInt("id_fatura")}, parametros);
        if (pares.isEmpty()) return List.of();
        List<Integer> faturas = GrafoJdbc.idsDeFatura(pares);
        Map<Integer, Fatura> grafo = GrafoJdbc.faturas(c, "f.id_fatura IN (" + Jdbc.marcadores(faturas.size()) + ")",
                faturas.toArray());
        Map<Integer, Parcela> porId = GrafoJdbc.parcelasPorId(grafo.values());
        List<Parcela> resultado = new ArrayList<>();
        for (int[] par : pares) {
            Parcela p = porId.get(par[0]);
            if (p != null) resultado.add(p);
        }
        return resultado;
    }

    @Override
    public List<Parcela> listarPorCliente(Integer idCliente) {
        return Jdbc.executar(fonte, "listar parcelas do cliente",
                c -> carregar(c, "WHERE c.id_cliente = ?" + ORDEM, idCliente));
    }

    @Override
    public List<Parcela> listarPorVencimento(LocalDate inicio, LocalDate fim) {
        return Jdbc.executar(fonte, "listar parcelas",
                c -> carregar(c, "WHERE p.data_vencimento BETWEEN ? AND ?" + ORDEM, inicio, fim));
    }

    @Override
    public List<Parcela> listarEmAberto() {
        return Jdbc.executar(fonte, "listar parcelas em aberto",
                c -> carregar(c, "WHERE " + NAO_QUITADA + ORDEM));
    }

    @Override
    public List<Parcela> listarAtrasadas(LocalDate dataReferencia, Integer idClienteOpcional) {
        return Jdbc.executar(fonte, "listar parcelas atrasadas", c -> idClienteOpcional == null
                ? carregar(c, "WHERE " + NAO_QUITADA + " AND p.data_vencimento < ?" + ORDEM, dataReferencia)
                : carregar(c, "WHERE " + NAO_QUITADA + " AND p.data_vencimento < ? AND c.id_cliente = ?" + ORDEM,
                dataReferencia, idClienteOpcional));
    }

    @Override
    public Optional<Parcela> buscarPorId(Integer idParcela) {
        return Jdbc.executar(fonte, "buscar parcela",
                c -> carregar(c, "WHERE p.id_parcela = ?", idParcela).stream().findFirst());
    }

    @Override
    public void atualizarValor(Parcela parcela) {
        Jdbc.executar(fonte, "atualizar o valor da parcela", c -> Jdbc.atualizar(c,
                "UPDATE Parcela SET valor = ?, id_situacao_parcela = ? WHERE id_parcela = ?",
                parcela.getValor(), parcela.getSituacaoParcela().getId(), parcela.getId()));
    }

    @Override
    public void atualizarVencimento(Parcela parcela) {
        Jdbc.executar(fonte, "atualizar o vencimento da parcela", c -> Jdbc.atualizar(c,
                "UPDATE Parcela SET data_vencimento = ? WHERE id_parcela = ?",
                parcela.getDataVencimento(), parcela.getId()));
    }

    @Override
    public void atualizarDesconto(Parcela parcela) {
        Jdbc.executar(fonte, "atualizar o desconto da parcela", c -> Jdbc.atualizar(c,
                "UPDATE Parcela SET desconto = ?, id_situacao_parcela = ? WHERE id_parcela = ?",
                parcela.getDesconto(), parcela.getSituacaoParcela().getId(), parcela.getId()));
    }

    @Override
    public void registrarBaixa(Parcela parcela, Pagamento pagamento) {
        Jdbc.transacao(fonte, "registrar o pagamento", c -> {
            pagamento.setId(Jdbc.inserir(c,
                    "INSERT INTO Pagamento (valor, data, id_parcela, id_forma_pagamento, id_funcionario) "
                            + "VALUES (?, ?, ?, ?, ?)",
                    pagamento.getValor(), pagamento.getData(), parcela.getId(),
                    pagamento.getFormaPagamento().getId(), pagamento.getFuncionario().getId()));
            Jdbc.atualizar(c, "UPDATE Parcela SET id_situacao_parcela = ?, desconto = ? WHERE id_parcela = ?",
                    parcela.getSituacaoParcela().getId(), parcela.getDesconto(), parcela.getId());
            return null;
        });
    }

    @Override
    public void desfazerBaixa(Parcela parcela, Pagamento pagamento) {
        Jdbc.transacao(fonte, "desfazer o pagamento", c -> {
            Jdbc.atualizar(c, "DELETE FROM Pagamento WHERE id_pagamento = ?", pagamento.getId());
            Jdbc.atualizar(c, "UPDATE Parcela SET id_situacao_parcela = ? WHERE id_parcela = ?",
                    parcela.getSituacaoParcela().getId(), parcela.getId());
            return null;
        });
    }

    @Override
    public void cancelar(Parcela parcela, List<Pagamento> pagamentosEstornados) {
        Jdbc.transacao(fonte, "cancelar a parcela", c -> {
            Jdbc.atualizar(c, "DELETE FROM Pagamento WHERE id_parcela = ?", parcela.getId());
            Jdbc.atualizar(c, "UPDATE Parcela SET id_situacao_parcela = ?, desconto = 0 WHERE id_parcela = ?",
                    SituacaoParcela.ID_CANCELADA, parcela.getId());
            return null;
        });
    }
}
