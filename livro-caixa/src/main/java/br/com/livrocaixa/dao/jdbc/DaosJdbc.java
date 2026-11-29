package br.com.livrocaixa.dao.jdbc;

import br.com.livrocaixa.dao.ClienteDAO;
import br.com.livrocaixa.dao.ConsultaDAO;
import br.com.livrocaixa.dao.FormaPagamentoDAO;
import br.com.livrocaixa.dao.FuncionarioDAO;
import br.com.livrocaixa.dao.PagamentoDAO;
import br.com.livrocaixa.dao.ParcelaDAO;
import br.com.livrocaixa.dao.PerfilDAO;
import br.com.livrocaixa.dao.SaidaDAO;
import br.com.livrocaixa.dao.TipoConsultaDAO;
import br.com.livrocaixa.dao.TipoSaidaDAO;

/** Conjunto de DAOs JDBC criados sobre a mesma fonte de conexões (usado pela raiz de composição). */
public final class DaosJdbc {
    public final PerfilDAO perfil;
    public final FuncionarioDAO funcionario;
    public final ClienteDAO cliente;
    public final FormaPagamentoDAO formaPagamento;
    public final TipoConsultaDAO tipoConsulta;
    public final TipoSaidaDAO tipoSaida;
    public final ConsultaDAO consulta;
    public final ParcelaDAO parcela;
    public final PagamentoDAO pagamento;
    public final SaidaDAO saida;

    public DaosJdbc(FonteConexao fonte) {
        perfil = new PerfilJdbcDAO(fonte);
        funcionario = new FuncionarioJdbcDAO(fonte);
        cliente = new ClienteJdbcDAO(fonte);
        formaPagamento = new FormaPagamentoJdbcDAO(fonte);
        tipoConsulta = new TipoConsultaJdbcDAO(fonte);
        tipoSaida = new TipoSaidaJdbcDAO(fonte);
        consulta = new ConsultaJdbcDAO(fonte);
        parcela = new ParcelaJdbcDAO(fonte);
        pagamento = new PagamentoJdbcDAO(fonte);
        saida = new SaidaJdbcDAO(fonte);
    }
}
