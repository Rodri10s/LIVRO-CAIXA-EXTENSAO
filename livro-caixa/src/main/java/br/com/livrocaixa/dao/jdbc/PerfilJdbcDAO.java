package br.com.livrocaixa.dao.jdbc;

import br.com.livrocaixa.dao.PerfilDAO;
import br.com.livrocaixa.model.Perfil;
import br.com.livrocaixa.model.Permissao;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Tabelas {@code Perfil} e {@code PerfilPermissao}. Ao ler, cada perfil já vem com suas permissões;
 * ao gravar, o conjunto de permissões do perfil é regravado na mesma transação.
 */
public final class PerfilJdbcDAO implements PerfilDAO {
    private final FonteConexao fonte;

    public PerfilJdbcDAO(FonteConexao fonte) {
        this.fonte = fonte;
    }

    private static final Jdbc.Mapeador<Perfil> MAPEADOR =
            rs -> new Perfil(rs.getInt("id_perfil"), rs.getString("descricao"));

    @Override
    public Optional<Perfil> buscarPorId(Integer id) {
        return Jdbc.executar(fonte, "buscar perfil", c -> {
            Optional<Perfil> perfil = Jdbc.um(c, "SELECT id_perfil, descricao FROM Perfil WHERE id_perfil = ?", MAPEADOR, id);
            if (perfil.isPresent()) carregarPermissoes(c, perfil.get());
            return perfil;
        });
    }

    @Override
    public List<Perfil> listar() {
        return Jdbc.executar(fonte, "listar perfis", c -> {
            List<Perfil> perfis = Jdbc.listar(c, "SELECT id_perfil, descricao FROM Perfil ORDER BY id_perfil", MAPEADOR);
            for (Perfil p : perfis) carregarPermissoes(c, p);
            return perfis;
        });
    }

    @Override
    public void inserir(Perfil perfil) {
        Jdbc.transacao(fonte, "inserir perfil", c -> {
            perfil.setId(Jdbc.inserir(c, "INSERT INTO Perfil (descricao) VALUES (?)", perfil.getDescricao()));
            gravarPermissoes(c, perfil);
            return null;
        });
    }

    @Override
    public void atualizar(Perfil perfil) {
        Jdbc.transacao(fonte, "atualizar perfil", c -> {
            Jdbc.atualizar(c, "UPDATE Perfil SET descricao = ? WHERE id_perfil = ?", perfil.getDescricao(), perfil.getId());
            gravarPermissoes(c, perfil);
            return null;
        });
    }

    @Override
    public void excluir(Integer id) {
        // PerfilPermissao some junto (ON DELETE CASCADE); funcionários vinculados bloqueiam (RESTRICT).
        Jdbc.executar(fonte, "excluir perfil", c -> Jdbc.atualizar(c, "DELETE FROM Perfil WHERE id_perfil = ?", id));
    }

    /** Permissões gravadas para o perfil (usado também pelo {@link FuncionarioJdbcDAO}). */
    static void carregarPermissoes(Connection c, Perfil perfil) throws SQLException {
        List<String> codigos = Jdbc.listar(c,
                "SELECT m.codigo FROM PerfilPermissao pp JOIN Permissao m ON m.id = pp.permissao_id WHERE pp.perfil_id = ?",
                rs -> rs.getString(1), perfil.getId());
        Set<Permissao> conjunto = EnumSet.noneOf(Permissao.class);
        for (String codigo : codigos) {
            try {
                conjunto.add(Permissao.deCodigo(codigo));
            } catch (IllegalArgumentException desconhecida) {
                // permissão que esta versão do sistema não conhece: ignorada
            }
        }
        perfil.setPermissoes(conjunto);
    }

    private static void gravarPermissoes(Connection c, Perfil perfil) throws SQLException {
        if (!perfil.permissoesDefinidas() && !perfil.isAdministrador()) return; // nada foi escolhido: mantém o que há
        Jdbc.atualizar(c, "DELETE FROM PerfilPermissao WHERE perfil_id = ?", perfil.getId());
        for (Permissao permissao : perfil.getPermissoes()) {
            Jdbc.atualizar(c, "INSERT INTO PerfilPermissao (perfil_id, permissao_id) "
                    + "SELECT ?, id FROM Permissao WHERE codigo = ?", perfil.getId(), permissao.getCodigo());
        }
    }
}
