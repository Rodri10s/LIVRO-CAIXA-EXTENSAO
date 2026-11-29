package br.com.livrocaixa.view;

import br.com.livrocaixa.model.Cliente;
import br.com.livrocaixa.model.TipoConsulta;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Dados da consulta digitados no formulário, levados à tela de faturamento (ainda nada foi gravado). */
record RascunhoConsulta(Cliente cliente, TipoConsulta tipo, LocalDate data, String observacao, BigDecimal valor) {
}
