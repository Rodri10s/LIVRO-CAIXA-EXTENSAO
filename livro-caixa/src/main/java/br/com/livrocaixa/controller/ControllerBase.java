package br.com.livrocaixa.controller;

import br.com.livrocaixa.exception.AcessoNegadoException;
import br.com.livrocaixa.exception.PersistenciaException;
import br.com.livrocaixa.exception.ValidacaoException;
import br.com.livrocaixa.model.Funcionario;
import br.com.livrocaixa.model.Permissao;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Objects;

/**
 * Classe base para os controllers do sistema. Centraliza a verificação obrigatória
 * de autenticação e permissões por perfil (RNF001) e utilitários comuns de validação
 * e tradução de erros de integridade referencial.
 */
public abstract class ControllerBase {

    protected final SessaoUsuario sessao;

    protected ControllerBase() {
        this(SessaoUsuario.getInstancia());
    }

    protected ControllerBase(SessaoUsuario sessao) {
        this.sessao = Objects.requireNonNull(sessao, "SessaoUsuario não pode ser nula.");
    }

    /**
     * Garante que há um usuário autenticado na sessão e retorna esse funcionário.
     *
     * @throws AcessoNegadoException se não houver usuário autenticado
     */
    protected Funcionario exigirLogin() {
        Funcionario usuario = sessao.getUsuarioLogado();
        if (usuario == null) {
            throw new AcessoNegadoException("Acesso negado. Faça login para utilizar o sistema.");
        }
        return usuario;
    }

    /**
     * Garante que o usuário autenticado possui a permissão informada (o Administrador sempre possui).
     *
     * @throws AcessoNegadoException se não estiver logado ou o perfil não tiver a permissão
     */
    protected Funcionario exigirPermissao(Permissao permissao) {
        return exigirAlguma(permissao);
    }

    /**
     * Garante que o usuário autenticado possui ao menos uma das permissões informadas.
     */
    protected Funcionario exigirAlguma(Permissao... permissoes) {
        Funcionario usuario = exigirLogin();
        for (Permissao permissao : permissoes) {
            if (usuario.temPermissao(permissao)) {
                return usuario;
            }
        }
        throw new AcessoNegadoException("Acesso negado. O perfil do usuário não tem permissão para esta operação.");
    }

    /**
     * Valida que um identificador obrigatório foi informado e é positivo.
     */
    protected void validarIdObrigatorio(Integer id, String nomeEntidade) {
        if (id == null || id <= 0) {
            throw new ValidacaoException("Informe um identificador válido para " + nomeEntidade + ".");
        }
    }

    /**
     * Valida um intervalo fechado de datas: ambas obrigatórias e início não posterior ao fim.
     */
    protected void validarPeriodo(LocalDate inicio, LocalDate fim) {
        if (inicio == null || fim == null) {
            throw new ValidacaoException("Informe a data inicial e a data final do período.");
        }
        if (inicio.isAfter(fim)) {
            throw new ValidacaoException("A data inicial não pode ser posterior à data final.");
        }
    }

    /**
     * Executa uma operação de exclusão no DAO traduzindo violações de chave estrangeira
     * ({@code ON DELETE RESTRICT}) em uma {@link ValidacaoException} amigável ao usuário.
     */
    protected void executarExclusao(Runnable operacaoExclusao, String nomeEntidade) {
        try {
            operacaoExclusao.run();
        } catch (PersistenciaException e) {
            if (isErroIntegridadeReferencial(e)) {
                throw new ValidacaoException(
                        "Não é possível excluir " + nomeEntidade
                                + " porque há registros vinculados no sistema.");
            }
            throw e;
        }
    }

    private boolean isErroIntegridadeReferencial(PersistenciaException e) {
        if (e.isViolacaoIntegridade()) {
            return true;
        }
        Throwable causa = e.getCause();
        while (causa != null) {
            String nomeClasse = causa.getClass().getName();
            String msg = causa.getMessage() == null ? "" : causa.getMessage().toLowerCase(Locale.ROOT);
            if (nomeClasse.contains("SQLIntegrityConstraintViolationException")
                    || msg.contains("foreign key")
                    || msg.contains("cannot delete or update a parent row")
                    || msg.contains("restrict")) {
                return true;
            }
            causa = causa.getCause();
        }
        return false;
    }
}
