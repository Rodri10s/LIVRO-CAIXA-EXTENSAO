package br.com.livrocaixa.dao.jdbc;

import br.com.livrocaixa.dao.ClienteDAO;
import br.com.livrocaixa.model.Cliente;

import java.util.List;
import java.util.Optional;

/** Tabela {@code Cliente} (CPF único e já formatado: 000.000.000-00). */
public final class ClienteJdbcDAO implements ClienteDAO {
    private static final String SELECT = "SELECT id_cliente, nome, cpf FROM Cliente ";
    private static final Jdbc.Mapeador<Cliente> MAPEADOR =
            rs -> new Cliente(rs.getInt("id_cliente"), rs.getString("nome"), rs.getString("cpf"));

    private final FonteConexao fonte;

    public ClienteJdbcDAO(FonteConexao fonte) {
        this.fonte = fonte;
    }

    @Override
    public Optional<Cliente> buscarPorId(Integer id) {
        return Jdbc.executar(fonte, "buscar cliente",
                c -> Jdbc.um(c, SELECT + "WHERE id_cliente = ?", MAPEADOR, id));
    }

    @Override
    public Optional<Cliente> buscarPorCpf(String cpf) {
        return Jdbc.executar(fonte, "buscar cliente",
                c -> Jdbc.um(c, SELECT + "WHERE cpf = ?", MAPEADOR, cpf));
    }

    @Override
    public List<Cliente> listar() {
        return Jdbc.executar(fonte, "listar clientes",
                c -> Jdbc.listar(c, SELECT + "ORDER BY id_cliente", MAPEADOR));
    }

    @Override
    public void inserir(Cliente cliente) {
        cliente.setId(Jdbc.executar(fonte, "inserir cliente", c -> Jdbc.inserir(c,
                "INSERT INTO Cliente (nome, cpf) VALUES (?, ?)", cliente.getNome(), cliente.getCpf())));
    }

    @Override
    public void atualizar(Cliente cliente) {
        Jdbc.executar(fonte, "atualizar cliente", c -> Jdbc.atualizar(c,
                "UPDATE Cliente SET nome = ?, cpf = ? WHERE id_cliente = ?",
                cliente.getNome(), cliente.getCpf(), cliente.getId()));
    }

    @Override
    public void excluir(Integer id) {
        Jdbc.executar(fonte, "excluir cliente", c -> Jdbc.atualizar(c, "DELETE FROM Cliente WHERE id_cliente = ?", id));
    }
}
