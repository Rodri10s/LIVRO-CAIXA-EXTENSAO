package br.com.livrocaixa.view;

import br.com.livrocaixa.model.Fatura;
import br.com.livrocaixa.model.Parcela;
import br.com.livrocaixa.model.TipoParcela;
import org.junit.jupiter.api.Test;

import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;

import static org.junit.jupiter.api.Assertions.*;

/** Ajustes 3A: detalhes da consulta (somente leitura) e nome completo em células cortadas. */
class DetalheConsultaTest {

    private static Fatura fatura(TipoParcela... tipos) {
        Fatura f = new Fatura();
        for (TipoParcela t : tipos) {
            Parcela p = new Parcela();
            p.setTipoParcela(t);
            f.adicionarParcela(p);
        }
        return f;
    }

    @Test
    void descreveFormaDePagamento() {
        assertEquals("À vista", TelaDetalheConsulta.formaDePagamento(fatura(TipoParcela.aVista())));
        assertEquals("1 parcela mensal", TelaDetalheConsulta.formaDePagamento(fatura(TipoParcela.parcela())));
        assertEquals("3 parcelas mensais", TelaDetalheConsulta.formaDePagamento(
                fatura(TipoParcela.parcela(), TipoParcela.parcela(), TipoParcela.parcela())));
        assertEquals("Entrada + 2 parcelas mensais", TelaDetalheConsulta.formaDePagamento(
                fatura(TipoParcela.entrada(), TipoParcela.parcela(), TipoParcela.parcela())));
        assertEquals("—", TelaDetalheConsulta.formaDePagamento(null));
        assertEquals("—", TelaDetalheConsulta.formaDePagamento(new Fatura()));
    }

    @Test
    void textoCortadoSoQuandoNaoCabeNaColuna() {
        JTable tabela = new JTable(new DefaultTableModel(new Object[][]{{"x"}}, new Object[]{"Cliente"}));
        tabela.getColumnModel().getColumn(0).setWidth(100);
        JLabel celula = new JLabel();
        celula.setFont(TelaLivroCaixa.NORMAL);
        assertFalse(ComponentesVisuais.textoCortado(celula, tabela, 0, "Ana"));
        assertTrue(ComponentesVisuais.textoCortado(celula, tabela, 0, "ROGERIO DA SILVA SAURO DE OLIVEIRA"));
        assertFalse(ComponentesVisuais.textoCortado(celula, tabela, 0, ""));
        assertFalse(ComponentesVisuais.textoCortado(celula, tabela, 0, null));
    }
}
