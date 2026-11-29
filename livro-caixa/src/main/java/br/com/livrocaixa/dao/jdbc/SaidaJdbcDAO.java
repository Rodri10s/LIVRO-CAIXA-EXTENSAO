package br.com.livrocaixa.dao.jdbc;

import br.com.livrocaixa.dao.SaidaDAO;
import br.com.livrocaixa.model.Funcionario;
import br.com.livrocaixa.model.Perfil;
import br.com.livrocaixa.model.Saida;
import br.com.livrocaixa.model.TipoSaida;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Tabela {@code Saida} (gastos do escritório). */
public final class SaidaJdbcDAO implements SaidaDAO {
    private static final String SELECT =
            "SELECT s.id_saida, s.observacao, s.valor, s.data, "
                    + "fu.id_funcionario, fu.nome AS nome_funcionario, pf.id_perfil, pf.descricao AS perfil, "
                    + "ts.id_tipo_saida, ts.descricao AS tipo "
                    + "FROM Saida s "
                    + "JOIN Funcionario fu ON fu.id_funcionario = s.id_funcionario "
                    + "JOIN Perfil pf ON pf.id_perfil = fu.id_perfil "
                    + "JOIN TipoSaida ts ON ts.id_tipo_saida = s.id_tipo_saida ";
    private static final String ORDEM = " ORDER BY s.data DESC, s.id_saida DESC";

    private static final Jdbc.Mapeador<Saida> MAPEADOR = rs -> {
        Saida s = new Saida();
        s.setId(rs.getInt("id_saida"));
        s.setObservacao(rs.getString("observacao"));
        s.setValor(rs.getBigDecimal("valor"));
        s.setData(Jdbc.data(rs, "data"));
        s.setFuncionario(funcionarioResumido(rs.getInt("id_funcionario"), rs.getString("nome_funcionario"),
                rs.getInt("id_perfil"), rs.getString("perfil")));
        s.setTipoSaida(new TipoSaida(rs.getInt("id_tipo_saida"), rs.getString("tipo")));
        return s;
    };

    private final FonteConexao fonte;

    public SaidaJdbcDAO(FonteConexao fonte) {
        this.fonte = fonte;
    }

    /** Funcionário sem senha nem permissões: basta para exibir o nome e o perfil de quem registrou. */
    static Funcionario funcionarioResumido(int id, String nome, int idPerfil, String perfil) {
        Funcionario f = new Funcionario();
        f.setId(id);
        f.setNome(nome);
        f.setPerfil(new Perfil(idPerfil, perfil));
        return f;
    }

    @Override
    public void inserir(Saida s) {
        s.setId(Jdbc.executar(fonte, "inserir saída", c -> Jdbc.inserir(c,
                "INSERT INTO Saida (observacao, valor, data, id_funcionario, id_tipo_saida) VALUES (?, ?, ?, ?, ?)",
                s.getObservacao(), s.getValor(), s.getData(), s.getFuncionario().getId(), s.getTipoSaida().getId())));
    }

    @Override
    public Optional<Saida> buscarPorId(Integer idSaida) {
        return Jdbc.executar(fonte, "buscar saída",
                c -> Jdbc.um(c, SELECT + "WHERE s.id_saida = ?", MAPEADOR, idSaida));
    }

    @Override
    public void atualizar(Saida s) {
        // o funcionário (autoria) não é alterado
        Jdbc.executar(fonte, "atualizar saída", c -> Jdbc.atualizar(c,
                "UPDATE Saida SET observacao = ?, valor = ?, data = ?, id_tipo_saida = ? WHERE id_saida = ?",
                s.getObservacao(), s.getValor(), s.getData(), s.getTipoSaida().getId(), s.getId()));
    }

    @Override
    public void excluir(Integer idSaida) {
        Jdbc.executar(fonte, "excluir saída", c -> Jdbc.atualizar(c, "DELETE FROM Saida WHERE id_saida = ?", idSaida));
    }

    @Override
    public List<Saida> listarPorPeriodo(LocalDate inicio, LocalDate fim) {
        return Jdbc.executar(fonte, "listar saídas", c -> Jdbc.listar(c,
                SELECT + "WHERE s.data BETWEEN ? AND ?" + ORDEM, MAPEADOR, inicio, fim));
    }

    @Override
    public List<Saida> listarPorFuncionario(Integer idFuncionario) {
        return Jdbc.executar(fonte, "listar saídas", c -> Jdbc.listar(c,
                SELECT + "WHERE s.id_funcionario = ?" + ORDEM, MAPEADOR, idFuncionario));
    }
}
