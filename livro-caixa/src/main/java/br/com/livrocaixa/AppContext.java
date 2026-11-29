package br.com.livrocaixa;

import br.com.livrocaixa.controller.*;
import br.com.livrocaixa.dao.*;
import br.com.livrocaixa.config.ConexaoFactory;
import br.com.livrocaixa.dao.jdbc.DaosJdbc;
import br.com.livrocaixa.dao.jdbc.FonteConexao;
import br.com.livrocaixa.dev.ArmazenamentoMemoria;
import br.com.livrocaixa.relatorio.ExportadorRelatorioPdf;

/**
 * Raiz de composição: único lugar que conhece as implementações dos DAOs.
 * <p>
 * O modo é escolhido pela propriedade {@code livrocaixa.modo}: {@code banco} (MySQL via JDBC, configurado em
 * {@code db.properties}) ou {@code demo} (memória, dados apagados ao fechar). O padrão deste construtor é
 * {@code demo}; {@link App} define {@code banco} como padrão da aplicação.
 */
public final class AppContext {
    public final AutenticacaoController autenticacao;
    public final PerfilController perfis;
    public final FuncionarioController funcionarios;
    public final ClienteController clientes;
    public final FormaPagamentoController formasPagamento;
    public final TipoConsultaController tiposConsulta;
    public final TipoSaidaController tiposSaida;
    public final ConsultaController consultas;
    public final SaidaController saidas;
    public final ParcelamentoController parcelamentos;
    public final FaturamentoController faturamento;
    public final RelatorioController relatorios;

    /** DAOs escolhidos para esta execução. */
    private record Armazem(PerfilDAO perfil, FuncionarioDAO funcionario, ClienteDAO cliente, FormaPagamentoDAO forma,
                           TipoConsultaDAO tipoConsulta, TipoSaidaDAO tipoSaida, ConsultaDAO consulta,
                           ParcelaDAO parcela, PagamentoDAO pagamento, SaidaDAO saida) {
        static Armazem jdbc(FonteConexao fonte) {
            DaosJdbc d = new DaosJdbc(fonte);
            return new Armazem(d.perfil, d.funcionario, d.cliente, d.formaPagamento, d.tipoConsulta, d.tipoSaida,
                    d.consulta, d.parcela, d.pagamento, d.saida);
        }

        static Armazem memoria() {
            ArmazenamentoMemoria m = new ArmazenamentoMemoria();
            return new Armazem(m.perfilDAO, m.funcionarioDAO, m.clienteDAO, m.formaPagamentoDAO, m.tipoConsultaDAO,
                    m.tipoSaidaDAO, m.consultaDAO, m.parcelaDAO, m.pagamentoDAO, m.saidaDAO);
        }
    }

    /** Escolhe o modo pela propriedade {@code livrocaixa.modo} (padrão: demo). */
    public AppContext() {
        this(escolherArmazem());
    }

    /** Usa o banco acessado pela fonte de conexões informada (usado nos testes de integração). */
    public AppContext(FonteConexao fonte) {
        this(Armazem.jdbc(fonte));
    }

    private static Armazem escolherArmazem() {
        String modo = System.getProperty("livrocaixa.modo", "demo");
        if ("banco".equalsIgnoreCase(modo)) return Armazem.jdbc(ConexaoFactory::getConexao);
        if ("demo".equalsIgnoreCase(modo)) return Armazem.memoria();
        throw new IllegalStateException("Modo desconhecido: \"" + modo + "\". Use -Dlivrocaixa.modo=banco ou demo.");
    }

    private AppContext(Armazem a) {
        PerfilDAO perfil = a.perfil(); FuncionarioDAO funcionario = a.funcionario(); ClienteDAO cliente = a.cliente();
        FormaPagamentoDAO forma = a.forma(); TipoConsultaDAO tipoConsulta = a.tipoConsulta();
        TipoSaidaDAO tipoSaida = a.tipoSaida(); ConsultaDAO consulta = a.consulta(); ParcelaDAO parcela = a.parcela();
        PagamentoDAO pagamento = a.pagamento(); SaidaDAO saida = a.saida();
        autenticacao = new AutenticacaoController(funcionario);
        perfis = new PerfilController(perfil);
        funcionarios = new FuncionarioController(funcionario);
        clientes = new ClienteController(cliente);
        formasPagamento = new FormaPagamentoController(forma);
        tiposConsulta = new TipoConsultaController(tipoConsulta);
        tiposSaida = new TipoSaidaController(tipoSaida);
        consultas = new ConsultaController(consulta, clientes, tiposConsulta);
        saidas = new SaidaController(saida, tiposSaida);
        parcelamentos = new ParcelamentoController(parcela, pagamento, saida);
        faturamento = new FaturamentoController(consultas, parcelamentos);
        relatorios = new RelatorioController(pagamento, saida, consulta, new ExportadorRelatorioPdf());
    }
}
