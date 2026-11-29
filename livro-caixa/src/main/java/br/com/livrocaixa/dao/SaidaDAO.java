package br.com.livrocaixa.dao;

import br.com.livrocaixa.exception.PersistenciaException;
import br.com.livrocaixa.model.Saida;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Contrato de persistência para a entidade {@link Saida} (gastos do escritório).
 */
public interface SaidaDAO {

    /**
     * Insere uma nova saída no livro caixa e preenche o identificador gerado.
     *
     * @throws PersistenciaException em caso de falha no acesso ao banco de dados
     */
    void inserir(Saida saida);

    /**
     * Busca uma saída pelo identificador, com {@code funcionario} (quem registrou) e {@code tipoSaida} carregados.
     *
     * @throws PersistenciaException em caso de falha no acesso ao banco de dados
     */
    Optional<Saida> buscarPorId(Integer idSaida);

    /**
     * Atualiza data, valor, tipo e observação de uma saída já persistida. O funcionário que a registrou
     * <strong>não</strong> deve ser alterado (mantém a autoria original).
     *
     * @throws PersistenciaException em caso de falha no acesso ao banco de dados
     */
    void atualizar(Saida saida);

    /**
     * Exclui definitivamente uma saída.
     *
     * @throws PersistenciaException em caso de falha no acesso ao banco de dados
     */
    void excluir(Integer idSaida);

    /**
     * Lista todas as saídas cuja data esteja no intervalo fechado {@code [inicio, fim]}, ordenadas por data
     * (mais recente primeiro) e depois por id decrescente, com {@code funcionario} e {@code tipoSaida} carregados.
     *
     * @throws PersistenciaException em caso de falha no acesso ao banco de dados
     */
    List<Saida> listarPorPeriodo(LocalDate inicio, LocalDate fim);

    /**
     * Lista todas as saídas registradas por um determinado funcionário (RF10), na mesma ordenação de
     * {@link #listarPorPeriodo}, com {@code funcionario} e {@code tipoSaida} carregados.
     *
     * @throws PersistenciaException em caso de falha no acesso ao banco de dados
     */
    List<Saida> listarPorFuncionario(Integer idFuncionario);
}
