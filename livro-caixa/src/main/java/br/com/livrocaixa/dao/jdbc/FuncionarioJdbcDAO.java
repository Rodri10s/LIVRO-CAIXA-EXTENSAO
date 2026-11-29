package br.com.livrocaixa.dao.jdbc;

import br.com.livrocaixa.dao.FuncionarioDAO;
import br.com.livrocaixa.model.Funcionario;
import br.com.livrocaixa.model.Perfil;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Tabela {@code Funcionario} (nome único). Todo funcionário é lido com o perfil e suas permissões. */
public final class FuncionarioJdbcDAO implements FuncionarioDAO {
    private static final String SELECT =
            "SELECT f.id_funcionario, f.nome, f.senha, p.id_perfil, p.descricao "
                    + "FROM Funcionario f JOIN Perfil p ON p.id_perfil = f.id_perfil ";

    private final FonteConexao fonte;

    public FuncionarioJdbcDAO(FonteConexao fonte) {
        this.fonte = fonte;
    }

    private static final Jdbc.Mapeador<Funcionario> MAPEADOR = rs -> {
        Funcionario f = new Funcionario();
        f.setId(rs.getInt("id_funcionario"));
        f.setNome(rs.getString("nome"));
        f.setSenha(rs.getString("senha"));
        f.setPerfil(new Perfil(rs.getInt("id_perfil"), rs.getString("descricao")));
        return f;
    };

    private static void completarPermissoes(java.sql.Connection c, List<Funcionario> funcionarios) throws SQLException {
        Map<Integer, Perfil> porPerfil = new HashMap<>();
        for (Funcionario f : funcionarios) {
            Perfil perfil = porPerfil.get(f.getPerfil().getId());
            if (perfil == null) {
                perfil = f.getPerfil();
                PerfilJdbcDAO.carregarPermissoes(c, perfil);
                porPerfil.put(perfil.getId(), perfil);
            }
            f.setPerfil(perfil);
        }
    }

    @Override
    public Optional<Funcionario> buscarPorNome(String nome) {
        return Jdbc.executar(fonte, "buscar funcionário", c -> {
            // a ordenação padrão do MySQL ignora maiúsculas e acentos, como a regra do sistema
            List<Funcionario> lista = Jdbc.listar(c, SELECT + "WHERE f.nome = ?", MAPEADOR, nome == null ? "" : nome.trim());
            completarPermissoes(c, lista);
            return lista.stream().findFirst();
        });
    }

    @Override
    public Optional<Funcionario> buscarPorId(Integer id) {
        return Jdbc.executar(fonte, "buscar funcionário", c -> {
            List<Funcionario> lista = Jdbc.listar(c, SELECT + "WHERE f.id_funcionario = ?", MAPEADOR, id);
            completarPermissoes(c, lista);
            return lista.stream().findFirst();
        });
    }

    @Override
    public List<Funcionario> listar() {
        return Jdbc.executar(fonte, "listar funcionários", c -> {
            List<Funcionario> lista = Jdbc.listar(c, SELECT + "ORDER BY f.id_funcionario", MAPEADOR);
            completarPermissoes(c, lista);
            return lista;
        });
    }

    @Override
    public void inserir(Funcionario f) {
        f.setId(Jdbc.executar(fonte, "inserir funcionário", c -> Jdbc.inserir(c,
                "INSERT INTO Funcionario (nome, senha, id_perfil) VALUES (?, ?, ?)",
                f.getNome(), f.getSenha(), f.getPerfil().getId())));
    }

    @Override
    public void atualizar(Funcionario f) {
        Jdbc.executar(fonte, "atualizar funcionário", c -> Jdbc.atualizar(c,
                "UPDATE Funcionario SET nome = ?, senha = ?, id_perfil = ? WHERE id_funcionario = ?",
                f.getNome(), f.getSenha(), f.getPerfil().getId(), f.getId()));
    }

    @Override
    public void excluir(Integer id) {
        Jdbc.executar(fonte, "excluir funcionário", c -> Jdbc.atualizar(c,
                "DELETE FROM Funcionario WHERE id_funcionario = ?", id));
    }
}
