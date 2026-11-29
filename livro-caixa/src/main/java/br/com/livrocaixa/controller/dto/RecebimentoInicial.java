package br.com.livrocaixa.controller.dto;

import br.com.livrocaixa.model.FormaPagamento;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Valor recebido na hora de registrar a fatura (pagamento à vista ou entrada), com a forma de
 * pagamento usada. Pode haver mais de um (ex.: parte em PIX e parte em espécie).
 */
public record RecebimentoInicial(FormaPagamento formaPagamento, BigDecimal valor, LocalDate data) {
}
