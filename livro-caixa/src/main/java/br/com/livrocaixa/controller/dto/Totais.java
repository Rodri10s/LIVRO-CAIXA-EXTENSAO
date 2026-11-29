package br.com.livrocaixa.controller.dto;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** Somas e agrupamentos usados pelos DTOs de relatório. */
final class Totais {
    private Totais() {}

    static <T> BigDecimal somar(List<T> itens, Function<T, BigDecimal> valor) {
        return itens.stream().map(valor).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Agrupa somando os valores; resultado do maior para o menor (empate: ordem alfabética). */
    static <T> Map<String, BigDecimal> agrupar(List<T> itens, Function<T, BigDecimal> valor, Function<T, String> chave) {
        Map<String, BigDecimal> totais = new LinkedHashMap<>();
        for (T item : itens) {
            BigDecimal v = valor.apply(item);
            if (v != null) totais.merge(chave.apply(item), v, BigDecimal::add);
        }
        Map<String, BigDecimal> ordenado = new LinkedHashMap<>();
        totais.entrySet().stream()
                .sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .forEach(e -> ordenado.put(e.getKey(), e.getValue()));
        return Collections.unmodifiableMap(ordenado);
    }
}
