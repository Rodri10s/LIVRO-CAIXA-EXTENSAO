package br.com.livrocaixa.controller.dto;

import br.com.livrocaixa.model.Pagamento;
import br.com.livrocaixa.model.TipoParcela;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Relatório só das entradas (pagamentos recebidos) do período (aba "Recebimentos"). */
public record RelatorioEntradas(LocalDate dataInicio, LocalDate dataFim, String descricaoPeriodo, String filtro,
                                List<Pagamento> entradas) {

    public RelatorioEntradas {
        Objects.requireNonNull(dataInicio, "dataInicio");
        Objects.requireNonNull(dataFim, "dataFim");
        Objects.requireNonNull(descricaoPeriodo, "descricaoPeriodo");
        filtro = filtro == null || filtro.isBlank() ? null : filtro;
        entradas = entradas == null ? List.of() : List.copyOf(entradas);
    }

    public BigDecimal total() {
        return Totais.somar(entradas, Pagamento::getValor);
    }

    public BigDecimal totalAVista() {
        return Totais.somar(entradas.stream().filter(RelatorioEntradas::isAVista).toList(), Pagamento::getValor);
    }

    public BigDecimal totalAPrazo() {
        return Totais.somar(entradas.stream().filter(p -> !isAVista(p)).toList(), Pagamento::getValor);
    }

    /** Total recebido por forma de pagamento, do maior para o menor. */
    public Map<String, BigDecimal> porFormaPagamento() {
        return Totais.agrupar(entradas, Pagamento::getValor,
                p -> p.getFormaPagamento() == null ? "Não informada" : p.getFormaPagamento().getDescricao());
    }

    public static boolean isAVista(Pagamento pagamento) {
        return pagamento.getParcela() != null
                && pagamento.getParcela().getTipoParcela() != null
                && Integer.valueOf(TipoParcela.ID_A_VISTA).equals(pagamento.getParcela().getTipoParcela().getId());
    }
}
