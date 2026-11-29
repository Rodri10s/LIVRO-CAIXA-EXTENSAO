package br.com.livrocaixa.view;

import br.com.livrocaixa.model.Parcela;
import br.com.livrocaixa.model.TipoParcela;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Rótulo único de parcela usado no painel, na prévia e na visualização da fatura. */
class RotuloParcelaTest {

    private static Parcela parcela(TipoParcela tipo, int posicao, int total) {
        Parcela p = new Parcela();
        p.setTipoParcela(tipo);
        p.setPosicaoParcela(posicao);
        p.setNumParcelas(total);
        return p;
    }

    @Test
    void entradaEAVistaTemNomeEAsDemaisUsamPosicaoSobreTotal() {
        assertEquals("Entrada", TelaFaturamento.rotuloDaParcela(parcela(TipoParcela.entrada(), 1, 4)));
        assertEquals("À vista", TelaFaturamento.rotuloDaParcela(parcela(TipoParcela.aVista(), 1, 1)));
        assertEquals("2/4", TelaFaturamento.rotuloDaParcela(parcela(TipoParcela.parcela(), 2, 4)));
    }

    @Test
    void statusSeparaEmAbertoDeParcial() {
        Parcela p = parcela(TipoParcela.parcela(), 1, 2);
        p.setValor(new java.math.BigDecimal("100.00"));
        p.setDataVencimento(java.time.LocalDate.now().plusDays(10));
        assertEquals("Em Aberto", TelasFinanceiras.installmentStatus(p));
        p.setDesconto(new java.math.BigDecimal("10.00"));
        assertEquals("Parcial", TelasFinanceiras.installmentStatus(p));
    }

    @Test
    void telaDeAcessoNaoMaximizaNemFechaPeloX() throws Exception {
        if (java.awt.GraphicsEnvironment.isHeadless()) return;
        TelaLivroCaixa.JanelaLogin[] janela = new TelaLivroCaixa.JanelaLogin[1];
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            janela[0] = new TelaLivroCaixa.JanelaLogin(new br.com.livrocaixa.view.CoordenadorTelas());
        });
        try {
            assertFalse(janela[0].isResizable());
            assertEquals(javax.swing.WindowConstants.DO_NOTHING_ON_CLOSE, janela[0].getDefaultCloseOperation());
        } finally {
            javax.swing.SwingUtilities.invokeAndWait(janela[0]::dispose);
        }
    }
}
