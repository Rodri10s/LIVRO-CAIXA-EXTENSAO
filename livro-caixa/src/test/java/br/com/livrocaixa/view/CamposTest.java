package br.com.livrocaixa.view;

import org.junit.jupiter.api.Test;

import javax.swing.text.BadLocationException;
import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Comportamento dos campos compartilhados (máscara de CPF, valor monetário, data e busca). */
class CamposTest {

    @Test
    void cpfRecebeSomenteDigitosComMascaraELimiteDeOnze() throws BadLocationException {
        Campos.CampoCpf cpf = new Campos.CampoCpf();
        for (char c : "529abc.982.247-25999".toCharArray()) {
            cpf.getDocument().insertString(cpf.getDocument().getLength(), String.valueOf(c), null);
        }
        assertEquals("529.982.247-25", cpf.getText());
        assertEquals("52998224725", cpf.getDigitos());
    }

    @Test
    void cpfFormataConformeDigita() throws BadLocationException {
        Campos.CampoCpf cpf = new Campos.CampoCpf();
        String esperado = "";
        String[] passos = {"5", "52", "529", "529.9", "529.98", "529.982", "529.982.2", "529.982.24", "529.982.247", "529.982.247-2", "529.982.247-25"};
        String digitos = "52998224725";
        for (int i = 0; i < digitos.length(); i++) {
            cpf.getDocument().insertString(cpf.getDocument().getLength(), digitos.substring(i, i + 1), null);
            assertEquals(passos[i], cpf.getText());
        }
    }

    @Test
    void cpfApagarMantemMascaraCoerente() throws BadLocationException {
        Campos.CampoCpf cpf = new Campos.CampoCpf();
        cpf.setText("52998224725");
        cpf.getDocument().remove(cpf.getText().length() - 1, 1);
        assertEquals("529.982.247-2", cpf.getText());
        cpf.setText("");
        assertEquals("", cpf.getText());
    }

    @Test
    void valorMonetarioDesloceDigitosParaEsquerda() throws BadLocationException {
        Campos.CampoMonetario valor = new Campos.CampoMonetario(null);
        assertEquals("0,00", valor.getText());
        String[] passos = {"0,01", "0,12", "1,23", "12,34", "123,45", "1.234,56"};
        String digitos = "123456";
        for (int i = 0; i < digitos.length(); i++) {
            valor.getDocument().insertString(valor.getDocument().getLength(), digitos.substring(i, i + 1), null);
            assertEquals(passos[i], valor.getText());
        }
        assertEquals(0, new BigDecimal("1234.56").compareTo(valor.getValor()));
    }

    @Test
    void valorMonetarioIgnoraLetrasEAceitaValorPorCodigo() throws BadLocationException {
        Campos.CampoMonetario valor = new Campos.CampoMonetario(new BigDecimal("250.00"));
        assertEquals("250,00", valor.getText());
        valor.getDocument().insertString(valor.getDocument().getLength(), "x", null);
        assertEquals("250,00", valor.getText());
        valor.setValor(new BigDecimal("1200.5"));
        assertEquals("1.200,50", valor.getText());
        valor.setText("");
        assertEquals("0,00", valor.getText());
    }

    @Test
    void dataMantemAMascaraQuandoVazia() {
        javax.swing.JTextField data = TelaLivroCaixa.dateField("");
        assertEquals("__/__/____", data.getText());
        assertTrue(Campos.dataVazia(data.getText()));
        data.setText("28/11/2026");
        assertFalse(Campos.dataVazia(data.getText()));
        Campos.limparData(data);
        assertEquals("__/__/____", data.getText());
        assertEquals(java.time.LocalDate.of(2026, 1, 5), TelaLivroCaixa.parseDateOr("__/__/____", java.time.LocalDate.of(2026, 1, 5)));
    }

    @Test
    void buscaFiltraPorQualquerTrechoSemDiferenciarAcentoNemCaixa() {
        List<String> nomes = List.of("José Almeida", "Mariana Silva", "Ana Souza", "Joana", "Carlos");
        assertEquals(nomes, Campos.filtrar(nomes, n -> n, ""));
        assertEquals(List.of("José Almeida", "Joana"), Campos.filtrar(nomes, n -> n, "jo"));
        assertEquals(List.of("José Almeida"), Campos.filtrar(nomes, n -> n, "jose"));
        assertEquals(List.of("Mariana Silva", "Ana Souza", "Joana"), Campos.filtrar(nomes, n -> n, "ANA"));
        assertEquals(List.of("Ana Souza"), Campos.filtrar(nomes, n -> n, "a so"));
        assertTrue(Campos.filtrar(nomes, n -> n, "zzz").isEmpty());
    }

    @Test
    void buscaSelecionaItemEAvisaOuvintes() {
        Campos.CampoBusca<String> busca = new Campos.CampoBusca<>(List.of("Aluguel", "Água", "Luz"), s -> s);
        int[] chamadas = {0};
        busca.addActionListener(e -> chamadas[0]++);
        assertNull(busca.getSelectedItem());
        busca.setSelectedItem("Luz");
        assertEquals("Luz", busca.getSelectedItem());
        assertEquals("Luz", busca.getTexto());
        busca.adicionar("Internet");
        assertEquals("Internet", busca.getSelectedItem());
        busca.setSelectedItem(null);
        assertEquals("", busca.getTexto());
        assertEquals(3, chamadas[0]);
    }

    @Test
    void formataCpfSemCaracteresExtras() {
        assertEquals("529.982.247-25", Campos.formatarCpf("52998224725"));
        assertEquals("529.982", Campos.formatarCpf("529982"));
        assertEquals("", Campos.formatarCpf("abc"));
        assertEquals("529.982.247-25", Campos.formatarCpf("5299822472599"));
    }

    @Test
    void clicarNaSugestaoComOMouseSelecionaEPreencheOCampo() throws Exception {
        if (java.awt.GraphicsEnvironment.isHeadless()) return;
        Campos.CampoBusca<String> busca = new Campos.CampoBusca<>(List.of("Ramon Rodrigues Silva", "Rogério da Silva"), s -> s);
        javax.swing.JFrame[] janela = new javax.swing.JFrame[1];
        try {
            javax.swing.SwingUtilities.invokeAndWait(() -> {
                janela[0] = new javax.swing.JFrame();
                janela[0].add(busca);
                janela[0].setSize(400, 200);
                janela[0].setVisible(true);
            });
            javax.swing.SwingUtilities.invokeAndWait(() -> {
                busca.setSelectedItem(null);
                busca.requestFocusInWindow();
            });
            javax.swing.SwingUtilities.invokeAndWait(() -> {
                try {
                    var campo = (javax.swing.text.JTextComponent) busca.getComponent(1);
                    campo.setText("Ra");
                } catch (RuntimeException e) { throw e; }
                busca.abrirSugestoes();
                javax.swing.JList<Object> lista = busca.listaDeSugestoes();
                java.awt.Rectangle celula = lista.getCellBounds(0, 0);
                java.awt.Point ponto = new java.awt.Point(celula.x + 10, celula.y + 5);
                lista.dispatchEvent(new java.awt.event.MouseEvent(lista, java.awt.event.MouseEvent.MOUSE_PRESSED,
                        System.currentTimeMillis(), java.awt.event.InputEvent.BUTTON1_DOWN_MASK, ponto.x, ponto.y, 1, false,
                        java.awt.event.MouseEvent.BUTTON1));
            });
            assertEquals("Ramon Rodrigues Silva", busca.getSelectedItem());
            assertEquals("Ramon Rodrigues Silva", busca.getTexto());
        } finally {
            javax.swing.SwingUtilities.invokeAndWait(() -> { if (janela[0] != null) janela[0].dispose(); });
        }
    }

    @Test
    void observacoesTemRolagemVerticalEContador() throws Exception {
        Campos.AreaTexto area = new Campos.AreaTexto("");
        javax.swing.JComponent caixa = Campos.caixaComContador(area, 45);
        javax.swing.JScrollPane rolagem = null;
        javax.swing.JLabel contador = null;
        for (java.awt.Component c : caixa.getComponents()) {
            if (c instanceof javax.swing.JScrollPane r) rolagem = r;
            if (c instanceof javax.swing.JLabel l) contador = l;
        }
        assertNotNull(rolagem);
        assertEquals(javax.swing.ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, rolagem.getVerticalScrollBarPolicy());
        assertEquals("0/45", contador.getText());
        area.setText("abc");
        assertEquals("3/45", contador.getText());
        area.setText("A".repeat(60));
        assertEquals("60/45", contador.getText());
    }

    @Test
    void graficoMostraOValorExatoDaBarraSobOMouse() {
        ComponentesVisuais.CashFlowChart g = new ComponentesVisuais.CashFlowChart()
                .values(new String[]{"Out", "Nov"}, new double[]{0, 1234.5}, new double[]{0, 0});
        g.setSize(520, 285);
        assertEquals("R$ 1.234,50", g.textoDaBarra(1, true));
        java.awt.Rectangle barra = null;
        for (int x = 64; x < 500; x += 2) {
            g.atualizarHover(new java.awt.Point(x, 200));
            if (g.grupoSobMouse() == 1) break;
        }
        assertEquals(1, g.grupoSobMouse());
    }
}
