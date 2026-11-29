package br.com.livrocaixa.controller.dto;

import br.com.livrocaixa.model.Saida;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Relatório só das saídas do período (aba "Saídas" da tela de relatórios). */
public record RelatorioSaidas(LocalDate dataInicio, LocalDate dataFim, String descricaoPeriodo, String filtro,
                              List<Saida> saidas) {

    public RelatorioSaidas {
        Objects.requireNonNull(dataInicio, "dataInicio");
        Objects.requireNonNull(dataFim, "dataFim");
        Objects.requireNonNull(descricaoPeriodo, "descricaoPeriodo");
        filtro = filtro == null || filtro.isBlank() ? null : filtro;
        saidas = saidas == null ? List.of() : List.copyOf(saidas);
    }

    public BigDecimal total() {
        return Totais.somar(saidas, Saida::getValor);
    }

    public BigDecimal media() {
        return saidas.isEmpty() ? BigDecimal.ZERO
                : total().divide(BigDecimal.valueOf(saidas.size()), 2, RoundingMode.HALF_UP);
    }

    /** Total gasto por tipo de saída, do maior para o menor. */
    public Map<String, BigDecimal> porTipo() {
        return Totais.agrupar(saidas, Saida::getValor,
                s -> s.getTipoSaida() == null ? "Sem tipo" : s.getTipoSaida().getDescricao());
    }
}
