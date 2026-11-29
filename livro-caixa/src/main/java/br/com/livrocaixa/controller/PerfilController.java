package br.com.livrocaixa.controller;

import br.com.livrocaixa.dao.PerfilDAO;
import br.com.livrocaixa.exception.ValidacaoException;
import br.com.livrocaixa.model.Permissao;
import br.com.livrocaixa.model.Perfil;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Controller para manutenção de perfis de usuário (UC002, RF02).
 * Acesso exclusivo do perfil Administrador.
 */
public class PerfilController extends ControllerBase {

    private final PerfilDAO perfilDAO;

    public PerfilController(PerfilDAO perfilDAO) {
        this(perfilDAO, SessaoUsuario.getInstancia());
    }

    public PerfilController(PerfilDAO perfilDAO, SessaoUsuario sessao) {
        super(sessao);
        this.perfilDAO = Objects.requireNonNull(perfilDAO, "PerfilDAO não pode ser nulo.");
    }

    /**
     * Lista todos os perfis cadastrados.
     */
    public List<Perfil> listar() {
        exigirAlguma(Permissao.PERFIS_GERENCIAR, Permissao.FUNCIONARIOS_GERENCIAR);
        return perfilDAO.listar();
    }

    /**
     * Busca um perfil pelo identificador.
     */
    public Optional<Perfil> buscarPorId(Integer id) {
        exigirAlguma(Permissao.PERFIS_GERENCIAR, Permissao.FUNCIONARIOS_GERENCIAR);
        validarIdObrigatorio(id, "o perfil");
        return perfilDAO.buscarPorId(id);
    }

    /**
     * Salva um perfil (insere se {@code id == null}, atualiza caso contrário) após validação.
     * Um perfil novo nasce com TODAS as permissões ligadas; as permissões de um perfil existente só
     * mudam por {@link #atualizarPermissoes}. O nome do perfil é único e o Administrador não pode ser renomeado.
     */
    public Perfil salvar(Perfil perfil) {
        exigirPermissao(Permissao.PERFIS_GERENCIAR);
        if (perfil == null) {
            throw new ValidacaoException("Os dados do perfil devem ser informados.");
        }
        perfil.validar();
        exigirNomeUnico(perfil.getDescricao(), perfil.getId());
        if (perfil.getId() == null) {
            if (!perfil.permissoesDefinidas()) {
                perfil.setPermissoes(Permissao.todas());
            }
            perfilDAO.inserir(perfil);
        } else {
            Perfil atual = perfilDAO.buscarPorId(perfil.getId())
                    .orElseThrow(() -> new ValidacaoException("Perfil não encontrado para o identificador informado."));
            if (atual.isAdministrador() && !perfil.isAdministrador()) {
                throw new ValidacaoException("O perfil Administrador não pode ser renomeado.");
            }
            if (!perfil.permissoesDefinidas()) {
                perfil.setPermissoes(atual.getPermissoes());
            }
            perfilDAO.atualizar(perfil);
        }
        return perfil;
    }

    /** Cria um perfil com todas as permissões ligadas. */
    public Perfil criar(String descricao) {
        Perfil novo = new Perfil();
        novo.setDescricao(descricao == null ? null : descricao.trim());
        return salvar(novo);
    }

    /** Catálogo de permissões existentes, na ordem de exibição. */
    public List<Permissao> listarPermissoesDisponiveis() {
        exigirAlguma(Permissao.PERFIS_GERENCIAR);
        return List.of(Permissao.values());
    }

    /**
     * Define quais permissões o perfil possui. O Administrador sempre possui todas e não pode ser alterado.
     * O novo conjunto vale para quem entrar no sistema depois da alteração.
     */
    public Perfil atualizarPermissoes(Integer id, java.util.Collection<Permissao> permissoes) {
        exigirPermissao(Permissao.PERFIS_GERENCIAR);
        validarIdObrigatorio(id, "o perfil");
        Perfil perfil = perfilDAO.buscarPorId(id)
                .orElseThrow(() -> new ValidacaoException("Perfil não encontrado para o identificador informado."));
        if (perfil.isAdministrador()) {
            throw new ValidacaoException("O perfil Administrador sempre possui todas as permissões.");
        }
        perfil.setPermissoes(permissoes);
        perfilDAO.atualizar(perfil);
        return perfil;
    }

    private void exigirNomeUnico(String descricao, Integer idIgnorado) {
        String chave = descricao == null ? "" : descricao.trim().toLowerCase(java.util.Locale.ROOT);
        boolean repetido = perfilDAO.listar().stream().anyMatch(p -> !java.util.Objects.equals(p.getId(), idIgnorado)
                && p.getDescricao() != null && p.getDescricao().trim().toLowerCase(java.util.Locale.ROOT).equals(chave));
        if (repetido) {
            throw new ValidacaoException("Já existe um perfil com este nome.");
        }
    }

    /**
     * Exclui um perfil pelo identificador, impedindo exclusão se estiver em uso.
     */
    public void excluir(Integer id) {
        exigirAlguma(Permissao.PERFIS_GERENCIAR);
        validarIdObrigatorio(id, "o perfil");
        if (perfilDAO.buscarPorId(id).map(Perfil::isAdministrador).orElse(false)) {
            throw new ValidacaoException("O perfil Administrador não pode ser excluído.");
        }
        executarExclusao(() -> perfilDAO.excluir(id), "o perfil");
    }
}
