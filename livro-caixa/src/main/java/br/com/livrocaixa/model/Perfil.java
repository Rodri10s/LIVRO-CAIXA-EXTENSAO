package br.com.livrocaixa.model;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

public class Perfil extends DominioSimples {
    public static final String ADMINISTRADOR = "Administrador";
    public static final String RECEPCIONISTA = "Recepcionista";

    /** {@code null} = ainda não definidas (perfil lido sem permissões): vale o padrão do perfil. */
    private Set<Permissao> permissoes;

    public Perfil() {}
    public Perfil(Integer id, String descricao) { super(id, descricao); }

    public boolean isAdministrador() { return ADMINISTRADOR.equalsIgnoreCase(getDescricao()); }
    public boolean isRecepcionista() { return RECEPCIONISTA.equalsIgnoreCase(getDescricao()); }

    /** O Administrador sempre tem tudo; nos demais vale o conjunto marcado no cadastro do perfil. */
    public boolean temPermissao(Permissao permissao) {
        return isAdministrador() || getPermissoes().contains(permissao);
    }

    public boolean permissoesDefinidas() { return permissoes != null; }

    public Set<Permissao> getPermissoes() {
        if (isAdministrador()) return Collections.unmodifiableSet(Permissao.todas());
        if (permissoes == null) return Collections.unmodifiableSet(Permissao.padraoDoPerfil(getDescricao()));
        return Collections.unmodifiableSet(permissoes);
    }

    public void setPermissoes(Collection<Permissao> novas) {
        this.permissoes = novas == null || novas.isEmpty()
                ? EnumSet.noneOf(Permissao.class) : EnumSet.copyOf(novas);
    }
}
