package br.com.livrocaixa.view;

import br.com.livrocaixa.AppContext;
import br.com.livrocaixa.model.Funcionario;

/**
 * Liga a interface aos Controllers: monta o {@link AppContext}, autentica e inicia a View.
 * Nenhuma tela acessa dados de outra forma que não pelos Controllers do contexto.
 */
public final class CoordenadorTelas {
    private final AppContext context;

    /** Cria o coordenador com o contexto padrão da aplicação. */
    public CoordenadorTelas() {
        this.context = new AppContext();
    }

    /** Autentica pela camada Controller real do projeto MVC. */
    public Funcionario autenticar(String nome, String senha) {
        return context.autenticacao.login(nome, senha);
    }

    public void encerrarSessao() {
        context.autenticacao.logout();
    }

    public AppContext getContext() {
        return context;
    }

    /** Inicia a View e entrega a ela este Controller. */
    public void iniciar() {
        TelaLivroCaixa.start(this);
    }
}
