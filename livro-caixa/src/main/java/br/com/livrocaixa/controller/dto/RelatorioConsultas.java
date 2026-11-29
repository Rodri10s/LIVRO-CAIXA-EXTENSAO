package br.com.livrocaixa.controller.dto;

import br.com.livrocaixa.model.Consulta;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Relatório só das consultas realizadas no período (aba "Consultas"). */
public record RelatorioConsultas(LocalDate dataInicio, LocalDate dataFim, String descricaoPeriodo, String filtro,
                                 List<Consulta> consultas) {

    public RelatorioConsultas {
        Objects.requireNonNull(dataInicio, "dataInicio");
        Objects.requireNonNull(dataFim, "dataFim");
        Objects.requireNonNull(descricaoPeriodo, "descricaoPeriodo");
        filtro = filtro == null || filtro.isBlank() ? null : filtro;
        consultas = consultas == null ? List.of() : List.copyOf(consultas);
    }

    /** Soma do valor total das faturas das consultas (valor contratado, recebido ou não). */
    public BigDecimal totalFaturado() {
        return Totais.somar(consultas, RelatorioConsultas::valor);
    }

    public long clientesAtendidos() {
        return consultas.stream().filter(c -> c.getCliente() != null)
                .map(c -> c.getCliente().getId() != null ? (Object) c.getCliente().getId() : c.getCliente().getNome())
                .distinct().count();
    }

    /** Quantidade de consultas por tipo, da maior para a menor. */
    public Map<String, Long> quantidadePorTipo() {
        Map<String, Long> contagem = new LinkedHashMap<>();
        consultas.forEach(c -> contagem.merge(tipo(c), 1L, Long::sum));
        Map<String, Long> ordenado = new LinkedHashMap<>();
        contagem.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .forEach(e -> ordenado.put(e.getKey(), e.getValue()));
        return Collections.unmodifiableMap(ordenado);
    }

    /** Valor faturado por tipo de consulta, do maior para o menor. */
    public Map<String, BigDecimal> valorPorTipo() {
        return Totais.agrupar(consultas, RelatorioConsultas::valor, RelatorioConsultas::tipo);
    }

    public static BigDecimal valor(Consulta c) {
        return c.getFatura() == null ? null : c.getFatura().getValorTotal();
    }

    private static String tipo(Consulta c) {
        return c.getTipoConsulta() == null ? "Sem tipo" : c.getTipoConsulta().getDescricao();
    }
}
