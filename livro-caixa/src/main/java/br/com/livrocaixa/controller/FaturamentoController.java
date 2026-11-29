package br.com.livrocaixa.controller;

import br.com.livrocaixa.controller.dto.RecebimentoInicial;
import br.com.livrocaixa.exception.ValidacaoException;
import br.com.livrocaixa.model.Permissao;
import br.com.livrocaixa.model.Consulta;
import br.com.livrocaixa.model.Parcela;
import br.com.livrocaixa.model.TipoParcela;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * Registra a consulta com a fatura e, se houver, os valores recebidos na hora (à vista ou entrada),
 * em um único passo para a tela de faturamento (UC003 + UC007). Acesso exclusivo do Administrador.
 */
public class FaturamentoController extends ControllerBase {

    private final ConsultaController consultaController;
    private final ParcelamentoController parcelamentoController;

    public FaturamentoController(ConsultaController consultaController, ParcelamentoController parcelamentoController) {
        this(consultaController, parcelamentoController, SessaoUsuario.getInstancia());
    }

    public FaturamentoController(
            ConsultaController consultaController,
            ParcelamentoController parcelamentoController,
            SessaoUsuario sessao) {
        super(sessao);
        this.consultaController = Objects.requireNonNull(consultaController, "ConsultaController não pode ser nulo.");
        this.parcelamentoController = Objects.requireNonNull(parcelamentoController, "ParcelamentoController não pode ser nulo.");
    }

    /**
     * Salva a consulta preparada (consulta + fatura + parcelas, numa única transação) e registra os
     * recebimentos informados sobre a <strong>primeira parcela</strong>, que precisa ser do tipo À vista ou
     * Entrada. Tudo é validado antes de gravar: valores positivos, forma e data informadas e soma não
     * superior ao valor da parcela. Lista vazia ou nula salva só a consulta, com a parcela em aberto.
     *
     * <p>Se a consulta for gravada e algum recebimento falhar (ex.: indisponibilidade do banco), a
     * mensagem da exceção avisa que a consulta existe e que o recebimento deve ser feito em
     * Contas a receber.</p>
     */
    public Consulta registrarConsulta(Consulta consulta, List<RecebimentoInicial> recebimentos) {
        exigirAlguma(Permissao.CONSULTAS_REGISTRAR);
        if (consulta == null || consulta.getFatura() == null) {
            throw new ValidacaoException("A consulta precisa possuir uma fatura gerada.");
        }
        List<RecebimentoInicial> lista = recebimentos == null ? List.of() : recebimentos;
        validarRecebimentos(consulta, lista);

        Consulta salva = consultaController.salvarConsulta(consulta);
        if (lista.isEmpty()) {
            return salva;
        }

        Parcela primeira = primeiraParcela(salva);
        try {
            for (RecebimentoInicial r : lista) {
                parcelamentoController.baixarParcela(primeira.getId(), r.valor(), r.formaPagamento(), r.data());
            }
        } catch (RuntimeException e) {
            throw new ValidacaoException("A consulta foi salva, mas o recebimento não pôde ser registrado ("
                    + e.getMessage() + "). Registre-o em Contas a receber.");
        }
        return salva;
    }

    private void validarRecebimentos(Consulta consulta, List<RecebimentoInicial> lista) {
        if (lista.isEmpty()) {
            return;
        }
        Parcela primeira = primeiraParcela(consulta);
        Integer tipo = primeira.getTipoParcela() == null ? null : primeira.getTipoParcela().getId();
        if (!Integer.valueOf(TipoParcela.ID_A_VISTA).equals(tipo) && !Integer.valueOf(TipoParcela.ID_ENTRADA).equals(tipo)) {
            throw new ValidacaoException("Só é possível receber na hora quando a fatura é à vista ou possui entrada.");
        }
        BigDecimal soma = BigDecimal.ZERO;
        for (RecebimentoInicial r : lista) {
            if (r == null || r.valor() == null || r.valor().signum() <= 0) {
                throw new ValidacaoException("O valor de cada recebimento deve ser maior que zero.");
            }
            if (r.formaPagamento() == null) {
                throw new ValidacaoException("Informe a forma de pagamento de cada recebimento.");
            }
            if (r.data() == null) {
                throw new ValidacaoException("Informe a data de cada recebimento.");
            }
            soma = soma.add(r.valor());
        }
        if (soma.compareTo(primeira.getValor()) > 0) {
            throw new ValidacaoException("A soma dos recebimentos (" + soma
                    + ") é superior ao valor da parcela (" + primeira.getValor() + ").");
        }
    }

    private Parcela primeiraParcela(Consulta consulta) {
        return consulta.getFatura().getParcelas().stream()
                .min(java.util.Comparator.comparingInt(Parcela::getPosicaoParcela))
                .orElseThrow(() -> new ValidacaoException("A fatura não possui parcelas."));
    }
}
