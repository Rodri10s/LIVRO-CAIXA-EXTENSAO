package br.com.livrocaixa.dao;

import br.com.livrocaixa.exception.PersistenciaException;
import br.com.livrocaixa.model.Pagamento;

import java.time.LocalDate;
import java.util.List;

/**
 * Contrato de leitura para a entidade {@link Pagamento} (entradas efetivas do livro caixa).
 * As operações de escrita de pagamentos ocorrem transacionalmente via {@link ParcelaDAO}.
 */
public interface PagamentoDAO {
    /*
     * Contrato de carregamento (vale para os dois métodos): cada Pagamento deve vir com
     * formaPagamento, funcionario e parcela preenchidos; a parcela com tipoParcela, numParcelas,
     * posicaoParcela e fatura -> consulta -> cliente navegáveis (os relatórios exibem cliente, origem,
     * tipo e forma de pagamento).
     */

    /**
     * Lista todos os pagamentos cuja data esteja no intervalo fechado {@code [inicio, fim]}.
     *
     * @throws PersistenciaException em caso de falha no acesso ao banco de dados
     */
    List<Pagamento> listarPorPeriodo(LocalDate inicio, LocalDate fim);

    /**
     * Lista todos os pagamentos registrados por um determinado funcionário (RF10).
     *
     * @throws PersistenciaException em caso de falha no acesso ao banco de dados
     */
    List<Pagamento> listarPorFuncionario(Integer idFuncionario);
}
