package br.com.livrocaixa.controller.dto;

import br.com.livrocaixa.model.Pagamento;
import br.com.livrocaixa.model.Saida;
import br.com.livrocaixa.model.TipoParcela;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * DTO imutável contendo os dados consolidados do relatório de fluxo de caixa
 * para um período específico (UC006, RF11).
 */
public final class RelatorioFluxoCaixa {

    private final LocalDate dataInicio;
    private final LocalDate dataFim;
    private final String descricaoPeriodo;
    private final BigDecimal totalEntradas;
    private final BigDecimal totalSaidas;
    private final BigDecimal saldo;
    private final List<Pagamento> entradas;
    private final List<Saida> saidas;
    private final String filtro;

    public RelatorioFluxoCaixa(
            LocalDate dataInicio,
            LocalDate dataFim,
            String descricaoPeriodo,
            BigDecimal totalEntradas,
            BigDecimal totalSaidas,
            BigDecimal saldo,
            List<Pagamento> entradas,
            List<Saida> saidas) {
        this(dataInicio, dataFim, descricaoPeriodo, totalEntradas, totalSaidas, saldo, entradas, saidas, null);
    }

    /** @param filtro descrição do filtro aplicado além do período (ex.: "Funcionário: Maria"); null = nenhum */
    public RelatorioFluxoCaixa(
            LocalDate dataInicio,
            LocalDate dataFim,
            String descricaoPeriodo,
            BigDecimal totalEntradas,
            BigDecimal totalSaidas,
            BigDecimal saldo,
            List<Pagamento> entradas,
            List<Saida> saidas,
            String filtro) {
        this.filtro = filtro == null || filtro.isBlank() ? null : filtro;
        this.dataInicio = Objects.requireNonNull(dataInicio, "dataInicio não pode ser nula");
        this.dataFim = Objects.requireNonNull(dataFim, "dataFim não pode ser nula");
        this.descricaoPeriodo = Objects.requireNonNull(descricaoPeriodo, "descricaoPeriodo não pode ser nula");
        this.totalEntradas = Objects.requireNonNull(totalEntradas, "totalEntradas não pode ser nulo");
        this.totalSaidas = Objects.requireNonNull(totalSaidas, "totalSaidas não pode ser nulo");
        this.saldo = Objects.requireNonNull(saldo, "saldo não pode ser nulo");
        this.entradas = entradas == null ? List.of() : Collections.unmodifiableList(List.copyOf(entradas));
        this.saidas = saidas == null ? List.of() : Collections.unmodifiableList(List.copyOf(saidas));
    }

    public LocalDate getDataInicio() {
        return dataInicio;
    }

    public LocalDate getDataFim() {
        return dataFim;
    }

    public String getDescricaoPeriodo() {
        return descricaoPeriodo;
    }

    public BigDecimal getTotalEntradas() {
        return totalEntradas;
    }

    public BigDecimal getTotalSaidas() {
        return totalSaidas;
    }

    public BigDecimal getSaldo() {
        return saldo;
    }

    public List<Pagamento> getEntradas() {
        return entradas;
    }

    public List<Saida> getSaidas() {
        return saidas;
    }

    /** Filtro aplicado além do período (ex.: "Funcionário: Maria"), ou null. */
    public String getFiltro() {
        return filtro;
    }

    /**
     * Indica se o período consultado não possui nenhuma entrada nem saída registrada.
     */
    public boolean isSemMovimentacoes() {
        return entradas.isEmpty() && saidas.isEmpty();
    }

    /** Entradas de pagamentos de parcelas do tipo "à vista". */
    public BigDecimal getTotalEntradasAVista() {
        return somarEntradas(true);
    }

    /** Entradas de pagamentos de parcelas a prazo (tipos Parcela e Entrada, ou tipo desconhecido). */
    public BigDecimal getTotalEntradasAPrazo() {
        return somarEntradas(false);
    }

    /** Total recebido por forma de pagamento, do maior para o menor valor. */
    public Map<String, BigDecimal> getEntradasPorFormaPagamento() {
        return agrupar(entradas, Pagamento::getValor,
                p -> p.getFormaPagamento() == null ? "Não informada" : p.getFormaPagamento().getDescricao());
    }

    /** Total gasto por tipo de saída, do maior para o menor valor. */
    public Map<String, BigDecimal> getSaidasPorTipo() {
        return agrupar(saidas, Saida::getValor,
                s -> s.getTipoSaida() == null ? "Sem tipo" : s.getTipoSaida().getDescricao());
    }

    private BigDecimal somarEntradas(boolean aVista) {
        return entradas.stream()
                .filter(p -> isAVista(p) == aVista)
                .map(Pagamento::getValor)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static boolean isAVista(Pagamento pagamento) {
        return pagamento.getParcela() != null
                && pagamento.getParcela().getTipoParcela() != null
                && Integer.valueOf(TipoParcela.ID_A_VISTA).equals(pagamento.getParcela().getTipoParcela().getId());
    }

    private static <T> Map<String, BigDecimal> agrupar(
            List<T> itens, Function<T, BigDecimal> valor, Function<T, String> chave) {
        Map<String, BigDecimal> totais = new LinkedHashMap<>();
        for (T item : itens) {
            BigDecimal v = valor.apply(item);
            if (v != null) {
                totais.merge(chave.apply(item), v, BigDecimal::add);
            }
        }
        Map<String, BigDecimal> ordenado = new LinkedHashMap<>();
        totais.entrySet().stream()
                .sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .forEach(e -> ordenado.put(e.getKey(), e.getValue()));
        return Collections.unmodifiableMap(ordenado);
    }
}
