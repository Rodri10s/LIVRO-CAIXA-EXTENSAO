package br.com.livrocaixa.controller;

import br.com.livrocaixa.dao.FuncionarioDAO;
import br.com.livrocaixa.exception.ValidacaoException;
import br.com.livrocaixa.model.Permissao;
import br.com.livrocaixa.model.Funcionario;
import br.com.livrocaixa.model.Perfil;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Controller para manutenção do cadastro de funcionários (UC002, RF02).
 * Acesso exclusivo do perfil Administrador.
 */
public class FuncionarioController extends ControllerBase {

    private final FuncionarioDAO funcionarioDAO;

    public FuncionarioController(FuncionarioDAO funcionarioDAO) {
        this(funcionarioDAO, SessaoUsuario.getInstancia());
    }

    public FuncionarioController(FuncionarioDAO funcionarioDAO, SessaoUsuario sessao) {
        super(sessao);
        this.funcionarioDAO = Objects.requireNonNull(
                funcionarioDAO, "FuncionarioDAO não pode ser nulo.");
    }

    /**
     * Lista todos os funcionários cadastrados.
     */
    public List<Funcionario> listar() {
        exigirAlguma(Permissao.FUNCIONARIOS_GERENCIAR, Permissao.PERFIS_GERENCIAR, Permissao.RELATORIOS_VER, Permissao.CONSULTAS_VER, Permissao.SAIDAS_GERENCIAR_TODAS);
        return funcionarioDAO.listar();
    }

    /**
     * Busca um funcionário pelo identificador.
     */
    public Optional<Funcionario> buscarPorId(Integer id) {
        exigirAlguma(Permissao.FUNCIONARIOS_GERENCIAR, Permissao.PERFIS_GERENCIAR, Permissao.RELATORIOS_VER, Permissao.CONSULTAS_VER, Permissao.SAIDAS_GERENCIAR_TODAS);
        validarIdObrigatorio(id, "o funcionário");
        return funcionarioDAO.buscarPorId(id);
    }

    /**
     * Salva um funcionário (insere se {@code id == null}, atualiza caso contrário)
     * após validar os dados obrigatórios no model.
     */
    public Funcionario salvar(Funcionario funcionario) {
        exigirAlguma(Permissao.FUNCIONARIOS_GERENCIAR);
        if (funcionario == null) {
            throw new ValidacaoException("Os dados do funcionário devem ser informados.");
        }
        funcionario.validar();
        exigirNomeUnico(funcionario.getNome(), funcionario.getId());
        if (funcionario.getId() == null) {
            funcionarioDAO.inserir(funcionario);
        } else {
            funcionarioDAO.atualizar(funcionario);
        }
        return funcionario;
    }

    /**
     * Edita nome, perfil e (opcionalmente) a senha de um funcionário já cadastrado. Senha em branco
     * mantém a atual. Não permite rebaixar o último Administrador, para o sistema nunca ficar sem
     * quem gerencie os cadastros.
     *
     * @return o funcionário atualizado
     */
    public Funcionario atualizar(Integer id, String nome, Perfil perfil, String novaSenha) {
        exigirAlguma(Permissao.FUNCIONARIOS_GERENCIAR);
        validarIdObrigatorio(id, "o funcionário");
        Funcionario atual = funcionarioDAO.buscarPorId(id)
                .orElseThrow(() -> new ValidacaoException("Funcionário não encontrado para o identificador informado."));

        Funcionario editado = new Funcionario();
        editado.setId(atual.getId());
        editado.setNome(nome == null ? null : nome.trim());
        editado.setPerfil(perfil);
        boolean trocarSenha = novaSenha != null && !novaSenha.isBlank();
        editado.setSenha(trocarSenha ? novaSenha : atual.getSenha());
        editado.validar();
        exigirNomeUnico(editado.getNome(), id);

        Funcionario logado = sessao.getUsuarioLogado();
        boolean editandoASiMesmo = logado != null && Objects.equals(logado.getId(), id);
        if (editandoASiMesmo && perfil != null && atual.getPerfil() != null
                && !Objects.equals(atual.getPerfil().getId(), perfil.getId())) {
            throw new ValidacaoException("Não é possível alterar o próprio perfil. Peça a outro Administrador.");
        }
        if (atual.isAdministrador() && !editado.isAdministrador() && !existeOutroAdministrador(id)) {
            throw new ValidacaoException("Não é possível alterar o perfil do único Administrador do sistema.");
        }
        funcionarioDAO.atualizar(editado);

        // Mantém a sessão coerente se o próprio usuário logado foi editado (nome/senha).
        if (editandoASiMesmo) {
            sessao.iniciar(editado);
        }
        return editado;
    }

    /** O nome identifica o funcionário no login, então não pode repetir (sem diferenciar caixa e acentos). */
    private void exigirNomeUnico(String nome, Integer idIgnorado) {
        String chave = chaveDoNome(nome);
        boolean repetido = funcionarioDAO.listar().stream()
                .anyMatch(f -> !Objects.equals(f.getId(), idIgnorado) && chaveDoNome(f.getNome()).equals(chave));
        if (repetido) {
            throw new ValidacaoException("Já existe um funcionário com este nome. Use um nome diferente.");
        }
    }

    private static String chaveDoNome(String nome) {
        String semAcento = java.text.Normalizer.normalize(nome == null ? "" : nome, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return semAcento.trim().replaceAll("\\s+", " ").toLowerCase(java.util.Locale.ROOT);
    }

    private boolean existeOutroAdministrador(Integer idIgnorado) {
        return funcionarioDAO.listar().stream()
                .anyMatch(f -> f.isAdministrador() && !Objects.equals(f.getId(), idIgnorado));
    }

    /**
     * Exclui um funcionário pelo identificador. Impede a exclusão do próprio usuário
     * autenticado na sessão e de funcionários com movimentações vinculadas.
     */
    public void excluir(Integer id) {
        Funcionario logado = exigirAlguma(Permissao.FUNCIONARIOS_GERENCIAR);
        validarIdObrigatorio(id, "o funcionário");
        if (Objects.equals(logado.getId(), id)) {
            throw new ValidacaoException("Não é possível excluir o funcionário atualmente logado.");
        }
        executarExclusao(() -> funcionarioDAO.excluir(id), "o funcionário");
    }
}
