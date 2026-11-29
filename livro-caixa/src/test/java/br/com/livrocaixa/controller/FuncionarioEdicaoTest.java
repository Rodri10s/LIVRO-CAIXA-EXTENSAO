package br.com.livrocaixa.controller;

import br.com.livrocaixa.controller.dubles.DadosTesteFactory;
import br.com.livrocaixa.controller.dubles.MemoriaFuncionarioDAO;
import br.com.livrocaixa.exception.AcessoNegadoException;
import br.com.livrocaixa.exception.ValidacaoException;
import br.com.livrocaixa.model.Funcionario;
import br.com.livrocaixa.model.Perfil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Edição de nome, perfil e senha de funcionários. */
class FuncionarioEdicaoTest {

    private FuncionarioController controller;
    private Funcionario recepcionista;
    private Funcionario admin;
    private Perfil perfilAdmin;
    private Perfil perfilRecepcionista;

    @BeforeEach
    void setUp() {
        MemoriaFuncionarioDAO dao = new MemoriaFuncionarioDAO();
        controller = new FuncionarioController(dao);
        perfilAdmin = DadosTesteFactory.perfilAdmin();
        perfilRecepcionista = DadosTesteFactory.perfilRecepcionista();
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.admin());

        admin = novo("Administrador", "123456", perfilAdmin);
        recepcionista = novo("Maria", "senha1", perfilRecepcionista);
        SessaoUsuario.getInstancia().iniciar(admin);
    }

    @AfterEach
    void tearDown() {
        SessaoUsuario.getInstancia().encerrar();
    }

    private Funcionario novo(String nome, String senha, Perfil perfil) {
        Funcionario f = new Funcionario();
        f.setNome(nome);
        f.setSenha(senha);
        f.setPerfil(perfil);
        return controller.salvar(f);
    }

    @Test
    void alteraNomeEPerfilMantendoASenhaQuandoEmBranco() {
        Funcionario editado = controller.atualizar(recepcionista.getId(), "  Maria Souza ", perfilAdmin, "  ");

        assertEquals("Maria Souza", editado.getNome());
        assertTrue(editado.isAdministrador());
        assertTrue(editado.senhaConfere("senha1"));
        assertEquals("Maria Souza", controller.buscarPorId(recepcionista.getId()).orElseThrow().getNome());
    }

    @Test
    void trocaASenhaQuandoInformada() {
        controller.atualizar(recepcionista.getId(), "Maria", perfilRecepcionista, "nova-senha");

        Funcionario salvo = controller.buscarPorId(recepcionista.getId()).orElseThrow();
        assertTrue(salvo.senhaConfere("nova-senha"));
        assertFalse(salvo.senhaConfere("senha1"));
    }

    @Test
    void rejeitaNomeVazioPerfilNuloEFuncionarioInexistente() {
        Integer id = recepcionista.getId();
        assertThrows(ValidacaoException.class, () -> controller.atualizar(id, " ", perfilRecepcionista, null));
        assertThrows(ValidacaoException.class, () -> controller.atualizar(id, "Maria", null, null));
        assertThrows(ValidacaoException.class, () -> controller.atualizar(9999, "Maria", perfilRecepcionista, null));
        assertThrows(ValidacaoException.class, () -> controller.atualizar(null, "Maria", perfilRecepcionista, null));
    }

    @Test
    void naoPermiteAlterarOProprioPerfilNemRebaixarOUnicoAdministrador() {
        assertThrows(ValidacaoException.class,
                () -> controller.atualizar(admin.getId(), "Administrador", perfilRecepcionista, null));

        // Outro Administrador (que não é o usuário logado) também não pode ser o último a ser rebaixado.
        Funcionario outro = novo("Carlos", "abc123", perfilAdmin);
        controller.atualizar(outro.getId(), "Carlos", perfilRecepcionista, null);
        Funcionario ultimo = controller.buscarPorId(admin.getId()).orElseThrow();
        SessaoUsuario.getInstancia().iniciar(outro);
        assertThrows(ValidacaoException.class,
                () -> controller.atualizar(ultimo.getId(), "Administrador", perfilRecepcionista, null));
    }

    @Test
    void editarOProprioNomeEhPermitidoEAtualizaASessao() {
        controller.atualizar(admin.getId(), "Admin Geral", perfilAdmin, null);

        assertEquals("Admin Geral", SessaoUsuario.getInstancia().getUsuarioLogado().getNome());
    }

    @Test
    void recepcionistaNaoEditaFuncionarios() {
        Integer id = recepcionista.getId();
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.recepcionista());

        assertThrows(AcessoNegadoException.class,
                () -> controller.atualizar(id, "Maria", perfilRecepcionista, null));
    }
}
