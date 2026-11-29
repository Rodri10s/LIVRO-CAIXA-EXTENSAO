package br.com.livrocaixa.model;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Catálogo das permissões do sistema: uma por funcionalidade existente. O {@link #getCodigo() código}
 * é o valor gravado no banco (tabela {@code Permissao}) e deve ser mantido estável.
 * O perfil Administrador sempre possui todas; os demais perfis recebem as que forem marcadas.
 */
public enum Permissao {
    PAINEL_VER("PAINEL_VER", "Painel", "Ver o painel inicial com os resumos do caixa"),

    CLIENTES_VER("CLIENTES_VER", "Clientes", "Consultar a lista de clientes"),
    CLIENTES_GERENCIAR("CLIENTES_GERENCIAR", "Clientes", "Cadastrar, editar e excluir clientes"),

    CONSULTAS_VER("CONSULTAS_VER", "Consultas", "Consultar a lista de consultas e abrir suas faturas"),
    CONSULTAS_REGISTRAR("CONSULTAS_REGISTRAR", "Consultas",
            "Registrar novas consultas, faturas e recebimentos na hora"),

    RECEBER_VER("RECEBER_VER", "Contas a receber", "Ver as parcelas a receber e suas faturas"),
    RECEBER_BAIXAR("RECEBER_BAIXAR", "Contas a receber",
            "Registrar pagamentos e alterar desconto, valor e vencimento das parcelas"),
    RECEBER_DESFAZER("RECEBER_DESFAZER", "Contas a receber", "Desfazer pagamentos e cancelar parcelas"),

    SAIDAS_REGISTRAR("SAIDAS_REGISTRAR", "Saídas",
            "Registrar saídas e ver, editar ou excluir as que o próprio funcionário registrou"),
    SAIDAS_GERENCIAR_TODAS("SAIDAS_GERENCIAR_TODAS", "Saídas",
            "Ver, editar e excluir as saídas registradas por qualquer funcionário"),

    RELATORIOS_VER("RELATORIOS_VER", "Relatórios", "Consultar os relatórios do período"),
    RELATORIOS_EXPORTAR("RELATORIOS_EXPORTAR", "Relatórios", "Exportar o relatório em PDF"),

    FUNCIONARIOS_GERENCIAR("FUNCIONARIOS_GERENCIAR", "Configurações", "Cadastrar, editar e excluir funcionários"),
    PERFIS_GERENCIAR("PERFIS_GERENCIAR", "Configurações", "Criar, editar e excluir perfis e suas permissões"),
    TIPOS_CONSULTA_GERENCIAR("TIPOS_CONSULTA_GERENCIAR", "Configurações", "Manter os tipos de consulta"),
    TIPOS_SAIDA_GERENCIAR("TIPOS_SAIDA_GERENCIAR", "Configurações", "Manter os tipos de saída"),
    FORMAS_PAGAMENTO_GERENCIAR("FORMAS_PAGAMENTO_GERENCIAR", "Configurações", "Manter as formas de pagamento");

    private final String codigo;
    private final String grupo;
    private final String descricao;

    Permissao(String codigo, String grupo, String descricao) {
        this.codigo = codigo;
        this.grupo = grupo;
        this.descricao = descricao;
    }

    public String getCodigo() { return codigo; }
    public String getGrupo() { return grupo; }
    public String getDescricao() { return descricao; }

    /** Todas as permissões, na ordem de exibição. */
    public static Set<Permissao> todas() { return EnumSet.allOf(Permissao.class); }

    /** Permissões agrupadas por tela, na ordem de exibição. */
    public static Map<String, java.util.List<Permissao>> porGrupo() {
        Map<String, java.util.List<Permissao>> mapa = new LinkedHashMap<>();
        for (Permissao p : values()) mapa.computeIfAbsent(p.grupo, g -> new java.util.ArrayList<>()).add(p);
        return mapa;
    }

    public static Permissao deCodigo(String codigo) {
        return Arrays.stream(values()).filter(p -> p.codigo.equalsIgnoreCase(codigo)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Permissão desconhecida: " + codigo));
    }

    /** Permissões padrão dos perfis que já existiam antes do cadastro de permissões. */
    public static Set<Permissao> padraoDoPerfil(String descricaoDoPerfil) {
        if (Perfil.ADMINISTRADOR.equalsIgnoreCase(descricaoDoPerfil)) return todas();
        if (Perfil.RECEPCIONISTA.equalsIgnoreCase(descricaoDoPerfil)) {
            return EnumSet.of(SAIDAS_REGISTRAR, TIPOS_SAIDA_GERENCIAR);
        }
        return EnumSet.noneOf(Permissao.class);
    }
}
