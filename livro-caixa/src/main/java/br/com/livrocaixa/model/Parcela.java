package br.com.livrocaixa.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import br.com.livrocaixa.exception.ValidacaoException;
import br.com.livrocaixa.util.Validacao;

/**
 * Parcela de uma fatura. O saldo é calculado: valor - desconto - soma dos pagamentos recebidos.
 * O {@code desconto} é uma propriedade da própria parcela (coluna {@code desconto} da tabela Parcela):
 * abate o saldo, mas <strong>não</strong> é entrada de caixa. "Desfazer baixa" é só remover o pagamento;
 * o desconto da parcela permanece e só muda por {@link #alterarDesconto(BigDecimal)}. A situação é sempre
 * derivada dos pagamentos e do desconto (RF12/RF13).
 *
 * ATENÇÃO (DAO): para que saldo e situação fiquem corretos, carregue os pagamentos da parcela
 * com {@link #vincularPagamento(Pagamento)}. Após baixar/desfazer/cancelar, persista a nova
 * situação e os pagamentos criados/removidos numa mesma transação.
 */
public class Parcela {
    private Integer id;
    private BigDecimal valor;
    private BigDecimal desconto = BigDecimal.ZERO;
    private LocalDate dataVencimento;
    private int numParcelas;
    private int posicaoParcela;
    private Fatura fatura;
    private TipoParcela tipoParcela;
    private SituacaoParcela situacaoParcela = SituacaoParcela.emAberto();
    private final List<Pagamento> pagamentos = new ArrayList<>();

    public Parcela() {}

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }
    public BigDecimal getValor() { return valor; }
    public void setValor(BigDecimal valor) { this.valor = valor; }
    /** Desconto concedido nesta parcela (nunca nulo; zero quando não houve). */
    public BigDecimal getDesconto() { return desconto; }
    public void setDesconto(BigDecimal desconto) { this.desconto = desconto == null ? BigDecimal.ZERO : desconto; }
    public LocalDate getDataVencimento() { return dataVencimento; }
    public void setDataVencimento(LocalDate dataVencimento) { this.dataVencimento = dataVencimento; }
    public int getNumParcelas() { return numParcelas; }
    public void setNumParcelas(int numParcelas) { this.numParcelas = numParcelas; }
    public int getPosicaoParcela() { return posicaoParcela; }
    public void setPosicaoParcela(int posicaoParcela) { this.posicaoParcela = posicaoParcela; }
    public Fatura getFatura() { return fatura; }
    public void setFatura(Fatura fatura) { this.fatura = fatura; }
    public TipoParcela getTipoParcela() { return tipoParcela; }
    public void setTipoParcela(TipoParcela tipoParcela) { this.tipoParcela = tipoParcela; }
    public SituacaoParcela getSituacaoParcela() { return situacaoParcela; }
    public void setSituacaoParcela(SituacaoParcela situacaoParcela) { this.situacaoParcela = situacaoParcela; }
    public List<Pagamento> getPagamentos() { return Collections.unmodifiableList(pagamentos); }

    /** Para o DAO: anexa um pagamento já existente no banco, sem mexer na situação. */
    public void vincularPagamento(Pagamento p) {
        p.setParcela(this);
        pagamentos.add(p);
    }

    /** Dinheiro efetivamente recebido nesta parcela (soma dos pagamentos; o desconto não entra). */
    public BigDecimal getValorPago() {
        return pagamentos.stream().map(Pagamento::getValor).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Quanto da parcela já foi abatido: dinheiro recebido + desconto. */
    public BigDecimal getValorAbatido() {
        return getValorPago().add(desconto);
    }

    /** Quanto ainda falta receber. Parcela cancelada não tem saldo. */
    public BigDecimal getSaldo() {
        return isCancelada() ? BigDecimal.ZERO : valor.subtract(getValorAbatido());
    }

    public boolean isCancelada() { return situacaoParcela != null && situacaoParcela.isCancelada(); }
    public boolean isPaga() { return situacaoParcela != null && situacaoParcela.isPaga(); }

    /** RF09: vencida e ainda não quitada. Canceladas nunca contam como atrasadas. */
    public boolean isAtrasada(LocalDate referencia) {
        return !isCancelada() && !isPaga() && dataVencimento != null && dataVencimento.isBefore(referencia);
    }

    /** Altera o valor (RF06). Não pode ficar abaixo do que já foi abatido (recebido + descontos). */
    public void alterarValor(BigDecimal novoValor) {
        if (isCancelada()) {
            throw new ValidacaoException("Parcela cancelada não pode ser alterada.");
        }
        Validacao.positivo(novoValor, "Valor da parcela");
        if (novoValor.compareTo(getValorAbatido()) < 0) {
            throw new ValidacaoException("O novo valor é menor que o total já abatido (" + getValorAbatido() + ").");
        }
        this.valor = novoValor;
        atualizarSituacao();
    }

    /** Altera a data de vencimento. Parcelas canceladas ou já quitadas não podem ser alteradas. */
    public void alterarVencimento(LocalDate novoVencimento) {
        if (isCancelada()) {
            throw new ValidacaoException("Parcela cancelada não pode ser alterada.");
        }
        if (isPaga()) {
            throw new ValidacaoException("Parcela quitada não pode ter o vencimento alterado.");
        }
        Validacao.obrigatorio(novoVencimento, "Data de vencimento");
        this.dataVencimento = novoVencimento;
    }

    /**
     * Define o desconto total da parcela (substitui o valor anterior; zero remove o desconto).
     * Não pode ser negativo e, somado ao que já foi recebido, não pode superar o valor da parcela.
     * Se o desconto quitar o saldo, a parcela passa a Paga.
     */
    public void alterarDesconto(BigDecimal novoDesconto) {
        if (isCancelada()) {
            throw new ValidacaoException("Parcela cancelada não pode receber desconto.");
        }
        BigDecimal efetivo = novoDesconto == null ? BigDecimal.ZERO : novoDesconto;
        if (efetivo.signum() < 0) {
            throw new ValidacaoException("O desconto não pode ser negativo.");
        }
        if (getValorPago().add(efetivo).compareTo(valor) > 0) {
            throw new ValidacaoException(
                    "O desconto somado ao valor já recebido (" + getValorPago() + ") supera o valor da parcela.");
        }
        this.desconto = efetivo;
        atualizarSituacao();
    }

    /** Baixa total ou parcial sem desconto (RF12). Equivale a {@code baixar(valor, ZERO, forma, func, data)}. */
    public Pagamento baixar(BigDecimal valorRecebido, FormaPagamento forma, Funcionario func, LocalDate data) {
        return baixar(valorRecebido, BigDecimal.ZERO, forma, func, data);
    }

    /**
     * Baixa total ou parcial, com desconto adicional opcional (RF12). O valor recebido deve ser maior que
     * zero, o desconto não pode ser negativo e {@code valorRecebido + desconto} não pode superar o saldo.
     * O desconto informado é <strong>somado ao desconto da parcela</strong>; o pagamento guarda apenas o
     * dinheiro recebido (única entrada de caixa). A parcela fica Paga quando o saldo zera e Parcial caso
     * contrário. Retorna o Pagamento criado, que o DAO deve gravar junto com a nova situação e o novo
     * desconto da parcela (mesma transação).
     */
    public Pagamento baixar(BigDecimal valorRecebido, BigDecimal desconto, FormaPagamento forma,
                            Funcionario func, LocalDate data) {
        if (isCancelada()) {
            throw new ValidacaoException("Parcela cancelada não pode receber baixas.");
        }
        if (isPaga()) {
            throw new ValidacaoException("A parcela já está quitada.");
        }
        Validacao.positivo(valorRecebido, "Valor recebido");
        BigDecimal descontoAdicional = desconto == null ? BigDecimal.ZERO : desconto;
        if (descontoAdicional.signum() < 0) {
            throw new ValidacaoException("O desconto não pode ser negativo.");
        }
        if (valorRecebido.add(descontoAdicional).compareTo(getSaldo()) > 0) {
            throw new ValidacaoException(
                    "O valor informado somado ao desconto é superior ao saldo da parcela (" + getSaldo() + ").");
        }
        Validacao.obrigatorio(forma, "Forma de pagamento");
        Validacao.obrigatorio(func, "Funcionário");
        Validacao.obrigatorio(data, "Data do pagamento");

        Pagamento p = new Pagamento();
        p.setValor(valorRecebido);
        p.setFormaPagamento(forma);
        p.setFuncionario(func);
        p.setData(data);
        this.desconto = this.desconto.add(descontoAdicional);
        vincularPagamento(p);
        atualizarSituacao();
        return p;
    }

    /** Desfaz uma baixa (RF13): remove o pagamento e recalcula a situação. O DAO deve excluí-lo do banco. */
    public void desfazerBaixa(Pagamento pagamento) {
        if (isCancelada()) {
            throw new ValidacaoException("Parcela cancelada não possui baixas ativas.");
        }
        if (!pagamentos.remove(pagamento)) {
            throw new ValidacaoException("O pagamento informado não pertence a esta parcela.");
        }
        atualizarSituacao();
    }

    /**
     * Cancela definitivamente (RF13). Os pagamentos existentes são estornados do fluxo de caixa e o
     * desconto da parcela é zerado; retorna a lista de pagamentos para o DAO excluir.
     */
    public List<Pagamento> cancelar() {
        if (isCancelada()) {
            throw new ValidacaoException("A parcela já está cancelada.");
        }
        List<Pagamento> estornados = new ArrayList<>(pagamentos);
        pagamentos.clear();
        desconto = BigDecimal.ZERO;
        situacaoParcela = SituacaoParcela.cancelada();
        return estornados;
    }

    public void validar() {
        Validacao.positivo(valor, "Valor da parcela");
        Validacao.obrigatorio(dataVencimento, "Data de vencimento");
        Validacao.obrigatorio(tipoParcela, "Tipo de parcela");
        Validacao.obrigatorio(situacaoParcela, "Situação da parcela");
        if (desconto.signum() < 0 || desconto.compareTo(valor) > 0) {
            throw new ValidacaoException("O desconto deve estar entre zero e o valor da parcela.");
        }
        boolean entrada = tipoParcela.getId() != null && tipoParcela.getId() == TipoParcela.ID_ENTRADA;
        if (posicaoParcela < (entrada ? 0 : 1) || numParcelas < posicaoParcela) {
            throw new ValidacaoException("Posição/quantidade de parcelas inválida.");
        }
    }

    private void atualizarSituacao() {
        if (valor.subtract(getValorAbatido()).signum() == 0) {
            situacaoParcela = SituacaoParcela.paga();
        } else if (getValorPago().signum() > 0) {
            situacaoParcela = SituacaoParcela.parcial();
        } else {
            situacaoParcela = SituacaoParcela.emAberto();
        }
    }
}
