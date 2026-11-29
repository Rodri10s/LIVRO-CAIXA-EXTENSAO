package br.com.livrocaixa.dao.jdbc;

import br.com.livrocaixa.dao.ConsultaDAO;
import br.com.livrocaixa.model.Consulta;
import br.com.livrocaixa.model.Fatura;
import br.com.livrocaixa.model.Parcela;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Tabelas {@code Consulta}, {@code Fatura} e {@code Parcela}: o agregado é gravado numa só transação. */
public final class ConsultaJdbcDAO implements ConsultaDAO {
    private final FonteConexao fonte;

    public ConsultaJdbcDAO(FonteConexao fonte) {
        this.fonte = fonte;
    }

    @Override
    public void inserirComFatura(Consulta consulta) {
        Jdbc.transacao(fonte, "registrar consulta e fatura", c -> {
            consulta.setId(Jdbc.inserir(c,
                    "INSERT INTO Consulta (observacao, data, id_cliente, id_tipo_consulta, id_funcionario) "
                            + "VALUES (?, ?, ?, ?, ?)",
                    consulta.getObservacao(), consulta.getData(), consulta.getCliente().getId(),
                    consulta.getTipoConsulta().getId(), consulta.getFuncionario().getId()));
            Fatura fatura = consulta.getFatura();
            fatura.setId(Jdbc.inserir(c,
                    "INSERT INTO Fatura (valor_total, data_inicial, id_consulta) VALUES (?, ?, ?)",
                    fatura.getValorTotal(), fatura.getDataInicial(), consulta.getId()));
            for (Parcela p : fatura.getParcelas()) {
                p.setId(Jdbc.inserir(c,
                        "INSERT INTO Parcela (valor, desconto, data_vencimento, num_parcelas, posicao_parcela, "
                                + "id_fatura, id_tipo_parcela, id_situacao_parcela) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                        p.getValor(), p.getDesconto(), p.getDataVencimento(), p.getNumParcelas(),
                        p.getPosicaoParcela(), fatura.getId(), p.getTipoParcela().getId(),
                        p.getSituacaoParcela().getId()));
            }
            return null;
        });
    }

    @Override
    public Optional<Consulta> buscarPorId(Integer id) {
        return Jdbc.executar(fonte, "buscar consulta", c -> GrafoJdbc.faturas(c, "c.id_consulta = ?", id)
                .values().stream().findFirst().map(Fatura::getConsulta));
    }

    @Override
    public List<Consulta> listarPorPeriodo(LocalDate inicio, LocalDate fim) {
        return Jdbc.executar(fonte, "listar consultas", c -> {
            List<Consulta> consultas = new ArrayList<>();
            for (Fatura f : GrafoJdbc.faturas(c, "c.data BETWEEN ? AND ?", inicio, fim).values()) {
                consultas.add(f.getConsulta());
            }
            return consultas;
        });
    }
}
