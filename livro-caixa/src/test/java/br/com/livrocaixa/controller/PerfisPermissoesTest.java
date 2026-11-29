package br.com.livrocaixa.controller;

import br.com.livrocaixa.controller.dubles.DadosTesteFactory;
import br.com.livrocaixa.controller.dubles.MemoriaClienteDAO;
import br.com.livrocaixa.controller.dubles.MemoriaFuncionarioDAO;
import br.com.livrocaixa.controller.dubles.MemoriaPerfilDAO;
import br.com.livrocaixa.exception.AcessoNegadoException;
import br.com.livrocaixa.exception.ValidacaoException;
import br.com.livrocaixa.model.Funcionario;
import br.com.livrocaixa.model.Perfil;
import br.com.livrocaixa.model.Permissao;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Cadastro de perfis com permissões, efeito das permissões nos controllers e nome único de funcionário. */
class PerfisPermissoesTest {

    private MemoriaPerfilDAO perfilDAO;
    private PerfilController perfis;
    private FuncionarioController funcionarios;
    private ClienteController clientes;

    @BeforeEach
    void setUp() {
        perfilDAO = new MemoriaPerfilDAO();
        perfis = new PerfilController(perfilDAO);
        funcionarios = new FuncionarioController(new MemoriaFuncionarioDAO());
        clientes = new ClienteController(new MemoriaClienteDAO());
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.admin());
    }

    @AfterEach
    void tearDown() {
        SessaoUsuario.getInstancia().encerrar();
    }

    @Test
    void perfilNovoNasceComTodasAsPermissoesLigadas() {
        Perfil novo = perfis.criar("  Estagiário ");

        assertNotNull(novo.getId());
        assertEquals("Estagiário", novo.getDescricao());
        assertEquals(Permissao.todas(), novo.getPermissoes());
    }

    @Test
    void catalogoTemCodigosUnicosEDescricoes() {
        long codigosDistintos = List.of(Permissao.values()).stream().map(Permissao::getCodigo).distinct().count();
        assertEquals(Permissao.values().length, codigosDistintos);
        for (Permissao p : Permissao.values()) {
            assertFalse(p.getDescricao().isBlank(), p.name());
            assertFalse(p.getGrupo().isBlank(), p.name());
            assertSame(p, Permissao.deCodigo(p.getCodigo()));
        }
    }

    @Test
    void permissoesDoPerfilPodemSerAlteradas() {
        Perfil perfil = perfis.criar("Financeiro");
        perfis.atualizarPermissoes(perfil.getId(), EnumSet.of(Permissao.RECEBER_VER, Permissao.RECEBER_BAIXAR));

        Perfil lido = perfis.buscarPorId(perfil.getId()).orElseThrow();
        assertEquals(EnumSet.of(Permissao.RECEBER_VER, Permissao.RECEBER_BAIXAR), lido.getPermissoes());
        assertTrue(lido.temPermissao(Permissao.RECEBER_BAIXAR));
        assertFalse(lido.temPermissao(Permissao.RELATORIOS_VER));
    }

    @Test
    void administradorSempreTemTudoENaoPodeSerAlterado() {
        Perfil admin = DadosTesteFactory.perfilAdmin();
        perfilDAO.inserir(admin);

        assertTrue(admin.temPermissao(Permissao.PERFIS_GERENCIAR));
        assertThrows(ValidacaoException.class,
                () -> perfis.atualizarPermissoes(admin.getId(), EnumSet.noneOf(Permissao.class)));
        assertThrows(ValidacaoException.class, () -> perfis.excluir(admin.getId()));

        Perfil renomeado = new Perfil(admin.getId(), "Chefe");
        assertThrows(ValidacaoException.class, () -> perfis.salvar(renomeado));
    }

    @Test
    void recepcionistaTemApenasSaidasPorPadrao() {
        Perfil recepcao = DadosTesteFactory.perfilRecepcionista();
        assertEquals(EnumSet.of(Permissao.SAIDAS_REGISTRAR, Permissao.TIPOS_SAIDA_GERENCIAR), recepcao.getPermissoes());
        assertFalse(recepcao.temPermissao(Permissao.CLIENTES_VER));
    }

    @Test
    void nomeDePerfilNaoPodeRepetir() {
        perfis.criar("Financeiro");
        assertThrows(ValidacaoException.class, () -> perfis.criar("financeiro"));
    }

    @Test
    void permissaoDoPerfilLiberaEBloqueiaOperacoesNosControllers() {
        Perfil perfil = perfis.criar("Atendimento");
        perfis.atualizarPermissoes(perfil.getId(), EnumSet.of(Permissao.CLIENTES_VER));
        Funcionario usuario = new Funcionario();
        usuario.setId(50);
        usuario.setNome("Ana");
        usuario.setSenha("abc123");
        usuario.setPerfil(perfil);
        SessaoUsuario.getInstancia().iniciar(usuario);

        assertDoesNotThrow(() -> clientes.listar());
        assertThrows(AcessoNegadoException.class,
                () -> clientes.salvar(DadosTesteFactory.clienteValido(null, "Fulano", "11144477735")));
        assertThrows(AcessoNegadoException.class, () -> funcionarios.listar());
        assertThrows(AcessoNegadoException.class, () -> perfis.listar());

        // Ligando o gerenciamento de clientes, o salvar passa a funcionar.
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.admin());
        perfis.atualizarPermissoes(perfil.getId(), EnumSet.of(Permissao.CLIENTES_VER, Permissao.CLIENTES_GERENCIAR));
        SessaoUsuario.getInstancia().iniciar(usuario);
        assertDoesNotThrow(() -> clientes.salvar(DadosTesteFactory.clienteValido(null, "Fulano", "11144477735")));
    }

    @Test
    void somenteQuemGerenciaPerfisAltera() {
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.recepcionista());
        assertThrows(AcessoNegadoException.class, () -> perfis.criar("Outro"));
    }

    @Test
    void nomeDeFuncionarioDeveSerUnico() {
        Perfil perfil = perfis.criar("Atendimento");
        funcionarios.salvar(funcionario("Maria Souza", perfil));

        assertThrows(ValidacaoException.class, () -> funcionarios.salvar(funcionario("maria souza", perfil)));
        assertThrows(ValidacaoException.class, () -> funcionarios.salvar(funcionario("  Maria   Souza ", perfil)));
        assertThrows(ValidacaoException.class, () -> funcionarios.salvar(funcionario("María Souza", perfil)));

        Funcionario outra = funcionarios.salvar(funcionario("Joana", perfil));
        assertThrows(ValidacaoException.class, () -> funcionarios.atualizar(outra.getId(), "MARIA SOUZA", perfil, ""));
        // Manter o próprio nome na edição continua permitido.
        assertDoesNotThrow(() -> funcionarios.atualizar(outra.getId(), "Joana", perfil, "nova123"));
    }

    private Funcionario funcionario(String nome, Perfil perfil) {
        Funcionario f = new Funcionario();
        f.setNome(nome);
        f.setSenha("senha1");
        f.setPerfil(perfil);
        return f;
    }
}
