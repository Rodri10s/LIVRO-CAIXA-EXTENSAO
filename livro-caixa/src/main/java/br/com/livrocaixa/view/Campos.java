package br.com.livrocaixa.view;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.text.AbstractDocument;
import javax.swing.text.DocumentFilter;
import javax.swing.text.JTextComponent;
import javax.swing.text.MaskFormatter;
import java.awt.*;
import java.awt.event.*;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * Campos de formulário compartilhados por todas as telas: bordas arredondadas, CPF, valor monetário,
 * data com máscara e caixa de busca com lista filtrada. Nenhum deles conhece regra de negócio.
 */
final class Campos {
    private Campos() {}

    static final Color BORDA = new Color(163, 181, 211);
    static final Color BORDA_FOCO = new Color(0, 94, 245);
    static final int RAIO = 14;

    /** Remove acentos e caixa, para buscas tolerantes ("jose" encontra "José"). */
    static String normalizar(String texto) {
        if (texto == null) return "";
        String semAcento = Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return semAcento.toLowerCase(Locale.ROOT).trim();
    }

    static String apenasDigitos(String texto) {
        return texto == null ? "" : texto.replaceAll("\\D", "");
    }

    // ------------------------------------------------------------------ borda e fundo arredondados

    /** Borda arredondada que muda de cor quando o campo recebe o foco. */
    static class BordaArredondada extends EmptyBorder {
        BordaArredondada(int vertical, int horizontal) { super(vertical, horizontal, vertical, horizontal); }

        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
            Graphics2D g2 = (Graphics2D) g.create();
            ComponentesVisuais.antialias(g2);
            boolean foco = c instanceof JComponent jc && Boolean.TRUE.equals(jc.getClientProperty("campo.foco"));
            g2.setColor(foco ? BORDA_FOCO : BORDA);
            g2.setStroke(new BasicStroke(foco ? 1.8f : 1.2f));
            g2.drawRoundRect(x + 1, y + 1, width - 3, height - 3, RAIO, RAIO);
            g2.dispose();
        }
    }

    private static void paintFundo(Graphics g, JComponent c) {
        Graphics2D g2 = (Graphics2D) g.create();
        ComponentesVisuais.antialias(g2);
        g2.setColor(c.isEnabled() && !(c instanceof JTextComponent t && !t.isEditable())
                ? Color.WHITE : new Color(244, 247, 252));
        g2.fillRoundRect(1, 1, c.getWidth() - 2, c.getHeight() - 2, RAIO, RAIO);
        g2.dispose();
    }

    /** Aplica fundo/borda arredondados e destaque de foco a qualquer campo de texto. */
    static void arredondar(JTextComponent campo, int vertical, int horizontal) {
        campo.setOpaque(false);
        campo.setBorder(new BordaArredondada(vertical, horizontal));
        campo.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) { campo.putClientProperty("campo.foco", true); campo.repaint(); }
            @Override public void focusLost(FocusEvent e) { campo.putClientProperty("campo.foco", false); campo.repaint(); }
        });
    }

    static class CampoTexto extends JTextField {
        CampoTexto(String texto) { super(texto); }
        @Override protected void paintComponent(Graphics g) { paintFundo(g, this); super.paintComponent(g); }
    }

    /** Área de texto (observações) com fundo e borda arredondados, sem barra de rolagem própria. */
    static class AreaTexto extends JTextArea {
        AreaTexto(String texto) {
            super(texto == null ? "" : texto);
            setLineWrap(true);
            setWrapStyleWord(true);
            arredondar(this, 10, 14);
        }
        @Override protected void paintComponent(Graphics g) { paintFundo(g, this); super.paintComponent(g); }
    }

    /** Limite de caracteres da "Observação" da saída (igual ao das regras de negócio e do banco). */
    static final int LIMITE_OBSERVACAO = br.com.livrocaixa.model.Saida.LIMITE_OBSERVACAO;
    /** Limite de caracteres das "Observações" da consulta (igual ao das regras de negócio e do banco). */
    static final int LIMITE_OBSERVACAO_CONSULTA = br.com.livrocaixa.model.Consulta.LIMITE_OBSERVACAO;

    /**
     * Caixa de observações: rolagem vertical quando o texto passa da área visível e contador
     * "digitados/limite" (vermelho acima do limite). A borda arredondada é da caixa, não da área de texto.
     */
    static JComponent caixaComContador(AreaTexto area, int limite) {
        area.setOpaque(false);
        area.setBorder(new EmptyBorder(8, 12, 8, 8));
        JScrollPane rolagem = new JScrollPane(area, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        rolagem.setBorder(BorderFactory.createEmptyBorder());
        rolagem.setOpaque(false);
        rolagem.getViewport().setOpaque(false);
        rolagem.getVerticalScrollBar().setUnitIncrement(18);
        rolagem.getVerticalScrollBar().setUI(new BarraFina());
        rolagem.getVerticalScrollBar().setPreferredSize(new Dimension(12, 0));

        JLabel contador = new JLabel();
        contador.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        contador.setBorder(new EmptyBorder(0, 0, 6, 12));
        contador.setHorizontalAlignment(SwingConstants.RIGHT);
        Runnable atualizar = () -> {
            int n = area.getText().length();
            contador.setText(n + "/" + limite);
            contador.setForeground(n > limite ? ComponentesVisuais.RED : ComponentesVisuais.MUTED);
        };
        atualizar.run();
        ComponentesVisuais.onDocumentChange(area.getDocument(), atualizar);

        JPanel caixa = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                ComponentesVisuais.antialias(g2);
                g2.setColor(Color.WHITE);
                g2.fillRoundRect(1, 1, getWidth() - 2, getHeight() - 2, RAIO, RAIO);
                boolean foco = area.hasFocus();
                g2.setColor(foco ? BORDA_FOCO : BORDA);
                g2.setStroke(new BasicStroke(foco ? 1.8f : 1.2f));
                g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, RAIO, RAIO);
                g2.dispose();
            }
        };
        caixa.setOpaque(false);
        caixa.setBorder(new EmptyBorder(3, 3, 3, 3));
        caixa.add(rolagem);
        caixa.add(contador, BorderLayout.SOUTH);
        area.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) { caixa.repaint(); }
            @Override public void focusLost(FocusEvent e) { caixa.repaint(); }
        });
        // O tamanho inicial não cresce com o texto: o conteúdo é que rola.
        caixa.setPreferredSize(new Dimension(300, 120));
        return caixa;
    }

    static class CampoSenha extends JPasswordField {
        CampoSenha(String texto) { super(texto); }
        @Override protected void paintComponent(Graphics g) { paintFundo(g, this); super.paintComponent(g); }
    }

    // ------------------------------------------------------------------ CPF

    /** CPF: só dígitos, no máximo 11, formatado como XXX.XXX.XXX-XX enquanto se digita. */
    static final class CampoCpf extends CampoTexto {
        CampoCpf() {
            super("");
            ((AbstractDocument) getDocument()).setDocumentFilter(new DocumentFilter() {
                @Override public void insertString(FilterBypass fb, int offset, String s, javax.swing.text.AttributeSet a)
                        throws javax.swing.text.BadLocationException { replace(fb, offset, 0, s, a); }

                @Override public void replace(FilterBypass fb, int offset, int length, String s,
                                              javax.swing.text.AttributeSet a) throws javax.swing.text.BadLocationException {
                    String atual = fb.getDocument().getText(0, fb.getDocument().getLength());
                    String novo = atual.substring(0, offset) + (s == null ? "" : s) + atual.substring(offset + length);
                    escrever(fb, novo);
                }

                @Override public void remove(FilterBypass fb, int offset, int length)
                        throws javax.swing.text.BadLocationException {
                    String atual = fb.getDocument().getText(0, fb.getDocument().getLength());
                    escrever(fb, atual.substring(0, offset) + atual.substring(offset + length));
                }

                private void escrever(FilterBypass fb, String bruto) throws javax.swing.text.BadLocationException {
                    String formatado = formatarCpf(bruto);
                    fb.replace(0, fb.getDocument().getLength(), formatado, null);
                }
            });
        }

        String getDigitos() { return apenasDigitos(getText()); }
    }

    static String formatarCpf(String bruto) {
        String d = apenasDigitos(bruto);
        if (d.length() > 11) d = d.substring(0, 11);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < d.length(); i++) {
            if (i == 3 || i == 6) sb.append('.');
            if (i == 9) sb.append('-');
            sb.append(d.charAt(i));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ dinheiro

    /** Valor monetário no padrão 0,00: cada dígito digitado empurra os anteriores uma casa para a esquerda. */
    static final class CampoMonetario extends CampoTexto {
        private static final int MAX_DIGITOS = 11;
        private boolean interno;

        CampoMonetario(BigDecimal inicial) {
            super("0,00");
            setHorizontalAlignment(SwingConstants.RIGHT);
            ((AbstractDocument) getDocument()).setDocumentFilter(new DocumentFilter() {
                @Override public void insertString(FilterBypass fb, int offset, String s, javax.swing.text.AttributeSet a)
                        throws javax.swing.text.BadLocationException { replace(fb, offset, 0, s, a); }

                @Override public void replace(FilterBypass fb, int offset, int length, String s,
                                              javax.swing.text.AttributeSet a) throws javax.swing.text.BadLocationException {
                    if (interno) { fb.replace(offset, length, s, a); return; }
                    String atual = fb.getDocument().getText(0, fb.getDocument().getLength());
                    escrever(fb, atual.substring(0, offset) + (s == null ? "" : s) + atual.substring(offset + length));
                }

                @Override public void remove(FilterBypass fb, int offset, int length)
                        throws javax.swing.text.BadLocationException {
                    if (interno) { fb.remove(offset, length); return; }
                    String atual = fb.getDocument().getText(0, fb.getDocument().getLength());
                    escrever(fb, atual.substring(0, offset) + atual.substring(offset + length));
                }

                private void escrever(FilterBypass fb, String bruto) throws javax.swing.text.BadLocationException {
                    String d = apenasDigitos(bruto);
                    if (d.length() > MAX_DIGITOS) d = d.substring(d.length() - MAX_DIGITOS);
                    String formatado = formatarCentavos(d.isEmpty() ? 0 : Long.parseLong(d));
                    fb.replace(0, fb.getDocument().getLength(), formatado, null);
                    setCaretPosition(getDocument().getLength());
                }
            });
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) {
                    SwingUtilities.invokeLater(() -> setCaretPosition(getDocument().getLength()));
                }
            });
            setValor(inicial);
        }

        /** Define o valor por código; textos como "250,00" ou "250.00" são lidos como valor, não como dígitos. */
        void setValor(BigDecimal valor) {
            long centavos = valor == null ? 0 : valor.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).longValue();
            interno = true;
            try { super.setText(formatarCentavos(Math.max(centavos, 0))); } finally { interno = false; }
        }

        @Override public void setText(String texto) {
            if (texto == null || texto.isBlank()) { setValor(BigDecimal.ZERO); return; }
            try { setValor(TelaLivroCaixa.parseMoney(texto)); } catch (RuntimeException e) { setValor(BigDecimal.ZERO); }
        }

        BigDecimal getValor() { return TelaLivroCaixa.parseMoney(getText()); }
    }

    static String formatarCentavos(long centavos) {
        long reais = centavos / 100;
        String milhares = String.format(Locale.ROOT, "%,d", reais).replace(',', '.');
        return milhares + "," + String.format(Locale.ROOT, "%02d", centavos % 100);
    }

    // ------------------------------------------------------------------ data

    /** Data dd/MM/aaaa com máscara sempre visível (__/__/____). */
    static JFormattedTextField campoData(String texto) {
        MaskFormatter mascara;
        try {
            mascara = new MaskFormatter("##/##/####") {
                @Override protected void invalidEdit() { /* sem sinal sonoro */ }
            };
        } catch (ParseException e) {
            throw new IllegalStateException(e);
        }
        mascara.setPlaceholderCharacter('_');
        mascara.setValueContainsLiteralCharacters(true);
        JFormattedTextField campo = new JFormattedTextField(mascara) {
            @Override protected void paintComponent(Graphics g) { paintFundo(g, this); super.paintComponent(g); }
        };
        campo.setFocusLostBehavior(JFormattedTextField.PERSIST);
        campo.setText(texto == null || texto.isBlank() ? "__/__/____" : texto);
        campo.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) {
                SwingUtilities.invokeLater(() -> {
                    int posicao = campo.getText().indexOf('_');
                    campo.setCaretPosition(posicao < 0 ? campo.getText().length() : posicao);
                });
            }
        });
        return campo;
    }

    /** Volta o campo de data à máscara vazia (__/__/____). */
    static void limparData(JTextField campo) {
        if (campo instanceof JFormattedTextField formatado) formatado.setValue(null);
        else campo.setText("__/__/____");
    }

    static boolean dataVazia(String texto) {
        return texto == null || texto.replaceAll("[_/\\s]", "").isEmpty();
    }

    /** Itens cujo texto contém o termo digitado (em qualquer posição, sem diferenciar acentos nem caixa); vazio = todos. */
    static <T> List<T> filtrar(List<T> itens, Function<T, String> rotulo, String termo) {
        String procurado = normalizar(termo);
        return itens.stream().filter(i -> procurado.isEmpty() || normalizar(rotulo.apply(i)).contains(procurado)).toList();
    }

    /** Campo com um adorno (ex.: ícone de calendário) desenhado dentro da borda, à direita. */
    static JPanel comAdorno(JComponent campo, JComponent adorno, int largura) {
        JPanel painel = new JPanel(null) {
            @Override public void doLayout() {
                campo.setBounds(0, 0, getWidth(), getHeight());
                adorno.setBounds(getWidth() - largura, 0, largura, getHeight());
            }
            @Override public Dimension getPreferredSize() { return campo.getPreferredSize(); }
            @Override public Dimension getMinimumSize() { return new Dimension(120, campo.getPreferredSize().height); }
        };
        painel.setOpaque(false);
        painel.add(adorno);
        painel.add(campo);
        return painel;
    }

    /**
     * Painel para telas longas: acompanha a largura da janela (sem rolagem horizontal) e só rola na
     * vertical quando o conteúdo não cabe; se sobrar espaço, o conteúdo se estica para preenchê-lo.
     */
    static class PainelRolavel extends JPanel implements Scrollable {
        PainelRolavel(LayoutManager layout) { super(layout); setOpaque(false); }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int orientation, int direction) { return 24; }
        @Override public int getScrollableBlockIncrement(Rectangle r, int orientation, int direction) { return Math.max(60, r.height - 60); }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() {
            return getParent() instanceof JViewport vp && vp.getHeight() > getPreferredSize().height;
        }
    }

    /** Ícone de caixa de seleção arredondada, no padrão visual do sistema. */
    static Icon iconeCaixa(boolean marcada, boolean ativa) {
        return new Icon() {
            @Override public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                ComponentesVisuais.antialias(g2);
                Color base = marcada ? (ativa ? ComponentesVisuais.BLUE : new Color(150, 175, 220)) : Color.WHITE;
                g2.setColor(base);
                g2.fillRoundRect(x + 1, y + 1, 20, 20, 7, 7);
                g2.setColor(marcada ? base : (ativa ? BORDA : new Color(200, 208, 222)));
                g2.setStroke(new BasicStroke(1.5f));
                g2.drawRoundRect(x + 1, y + 1, 20, 20, 7, 7);
                if (marcada) {
                    g2.setColor(Color.WHITE);
                    g2.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.drawPolyline(new int[]{x + 6, x + 10, x + 17}, new int[]{y + 12, y + 16, y + 7}, 3);
                }
                g2.dispose();
            }
            @Override public int getIconWidth() { return 24; }
            @Override public int getIconHeight() { return 24; }
        };
    }

    /** Aplica o ícone arredondado a uma caixa de seleção. */
    static void estilizarCaixa(JCheckBox caixa) {
        caixa.setIcon(iconeCaixa(false, true));
        caixa.setSelectedIcon(iconeCaixa(true, true));
        caixa.setDisabledIcon(iconeCaixa(false, false));
        caixa.setDisabledSelectedIcon(iconeCaixa(true, false));
        caixa.setIconTextGap(10);
        caixa.setFocusPainted(false);
    }

    /** Barra de rolagem fina e discreta, no tom do sistema. */
    static final class BarraFina extends javax.swing.plaf.basic.BasicScrollBarUI {
        @Override protected void configureScrollBarColors() { trackColor = new Color(0, 0, 0, 0); }
        @Override protected JButton createDecreaseButton(int orientation) { return vazio(); }
        @Override protected JButton createIncreaseButton(int orientation) { return vazio(); }
        private static JButton vazio() { JButton b = new JButton(); b.setPreferredSize(new Dimension(0, 0)); return b; }
        @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) { }
        @Override protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
            if (r.isEmpty() || !scrollbar.isEnabled()) return;
            Graphics2D g2 = (Graphics2D) g.create();
            ComponentesVisuais.antialias(g2);
            g2.setColor(isThumbRollover() ? new Color(110, 140, 190) : new Color(160, 182, 218));
            g2.fillRoundRect(r.x + 2, r.y + 2, r.width - 4, r.height - 4, 8, 8);
            g2.dispose();
        }
    }

    static JScrollPane rolagemVertical(JComponent conteudo) {
        JScrollPane rolagem = new JScrollPane(conteudo, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        rolagem.setBorder(BorderFactory.createEmptyBorder());
        rolagem.setOpaque(false);
        rolagem.getViewport().setOpaque(false);
        rolagem.getVerticalScrollBar().setUnitIncrement(24);
        rolagem.getVerticalScrollBar().setUI(new BarraFina());
        rolagem.getVerticalScrollBar().setPreferredSize(new Dimension(12, 0));
        return rolagem;
    }

    // ------------------------------------------------------------------ caixa de busca

    /**
     * Caixa de digitação com lista: a cada letra a lista é refeita com os itens que contêm o texto em
     * qualquer posição (sem diferenciar maiúsculas/acentos); mostra 5 linhas e rola para o restante.
     * Em branco, mostra todas as opções. {@link #getSelectedItem()} é {@code null} até uma opção ser escolhida.
     */
    static final class CampoBusca<T> extends JPanel {
        /** Linha informativa da lista. Tipo próprio: em CampoBusca<String> os itens também são Strings. */
        private record Aviso(String texto) {}

        private static final int LINHAS_VISIVEIS = 5;
        private static final int ALTURA_LINHA = 34;

        private final CampoTexto campo = new CampoTexto("");
        private final Function<T, String> rotulo;
        private final List<T> itens = new ArrayList<>();
        private final DefaultListModel<Object> modelo = new DefaultListModel<>();
        private final JList<Object> lista = new JList<>(modelo);
        private final JPopupMenu popup = new JPopupMenu();
        private final List<ActionListener> ouvintes = new ArrayList<>();
        private T selecionado;
        private boolean ajustando;
        private String dica = "";
        private JButton seta;

        @Override public void doLayout() {
            campo.setBounds(0, 0, getWidth(), getHeight());
            seta.setBounds(getWidth() - 40, 0, 40, getHeight());
        }

        @Override public Dimension getPreferredSize() { return campo.getPreferredSize(); }
        @Override public Dimension getMinimumSize() { return new Dimension(120, campo.getPreferredSize().height); }

        CampoBusca(List<T> itens, Function<T, String> rotulo) {
            super(new BorderLayout());
            this.rotulo = rotulo;
            setOpaque(false);
            arredondar(campo, 8, 12);
            campo.setFont(new Font("Segoe UI", Font.PLAIN, 17));
            campo.setBorder(new BordaArredondada(8, 12) {
                @Override public Insets getBorderInsets(Component c) { return new Insets(8, 12, 8, 40); }
            });
            campo.setPreferredSize(new Dimension(250, 46));
            JButton seta = new JButton(ComponentesVisuais.vectorIcon("chevronDown", 17, new Color(74, 94, 121)));
            seta.setContentAreaFilled(false);
            seta.setBorder(new EmptyBorder(0, 6, 0, 12));
            seta.setFocusable(false);
            seta.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            seta.addActionListener(e -> {
                if (popup.isVisible()) popup.setVisible(false);
                else { campo.requestFocusInWindow(); abrir(true); }
            });
            // A seta fica sobre o campo (dentro da borda), numa camada própria.
            setLayout(null);
            this.seta = seta;
            add(seta);
            add(campo);

            lista.setFont(new Font("Segoe UI", Font.PLAIN, 16));
            lista.setFixedCellHeight(ALTURA_LINHA);
            lista.setVisibleRowCount(LINHAS_VISIVEIS);
            lista.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            lista.setCellRenderer(new DefaultListCellRenderer() {
                @Override public Component getListCellRendererComponent(JList<?> l, Object valor, int i, boolean sel, boolean foco) {
                    JLabel c = (JLabel) super.getListCellRendererComponent(l, valor, i, sel, false);
                    c.setBorder(new EmptyBorder(0, 12, 0, 12));
                    if (valor instanceof Aviso aviso) {
                        c.setText(aviso.texto());
                        c.setForeground(ComponentesVisuais.MUTED);
                        c.setBackground(Color.WHITE);
                    } else {
                        @SuppressWarnings("unchecked") T item = (T) valor;
                        c.setText(CampoBusca.this.rotulo.apply(item));
                        c.setBackground(sel ? new Color(222, 234, 255) : Color.WHITE);
                        c.setForeground(ComponentesVisuais.INK);
                    }
                    return c;
                }
            });
            lista.addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    if (!SwingUtilities.isLeftMouseButton(e)) return;
                    int indice = lista.locationToIndex(e.getPoint());
                    if (indice >= 0 && lista.getCellBounds(indice, indice) != null
                            && lista.getCellBounds(indice, indice).contains(e.getPoint())) escolher(indice);
                }
            });
            lista.addMouseMotionListener(new MouseMotionAdapter() {
                @Override public void mouseMoved(MouseEvent e) {
                    int indice = lista.locationToIndex(e.getPoint());
                    if (indice >= 0 && indice != lista.getSelectedIndex()) lista.setSelectedIndex(indice);
                }
            });
            JScrollPane rolagem = new JScrollPane(lista);
            rolagem.setBorder(BorderFactory.createEmptyBorder());
            popup.setFocusable(false);
            lista.setFocusable(false);
            rolagem.setFocusable(false);
            rolagem.getVerticalScrollBar().setFocusable(false);
            popup.setBorder(BorderFactory.createLineBorder(BORDA));
            popup.add(rolagem);

            ComponentesVisuais.onDocumentChange(campo.getDocument(), () -> {
                if (ajustando) return;
                T anterior = selecionado;
                selecionado = null;
                exatoOuNulo();
                if (anterior != selecionado) disparar();
                abrir(false);
            });
            campo.addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) { if (!popup.isVisible()) abrir(selecionado != null); }
            });
            campo.addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { abrir(selecionado != null); }
                @Override public void focusLost(FocusEvent e) {
                    // Clicar numa sugestão tira o foco do campo antes do clique chegar à lista:
                    // se o ponteiro está sobre o popup, ele permanece aberto até a escolha.
                    if (!ponteiroSobrePopup()) popup.setVisible(false);
                    campo.repaint();
                }
            });
            campo.addKeyListener(new KeyAdapter() {
                @Override public void keyPressed(KeyEvent e) { tecla(e); }
            });
            setItems(itens);
        }

        void setDica(String dica) { this.dica = dica == null ? "" : dica; campo.repaint(); }

        void setItems(List<T> novos) {
            itens.clear();
            itens.addAll(novos);
            if (selecionado != null && !itens.contains(selecionado)) setSelectedItem(null);
        }

        T getSelectedItem() { return selecionado; }

        /** Texto digitado; útil nos filtros, onde digitar sem escolher também filtra. */
        String getTexto() { return campo.getText(); }

        void setSelectedItem(T item) {
            T anterior = selecionado;
            ajustando = true;
            try {
                selecionado = item;
                campo.setText(item == null ? "" : rotulo.apply(item));
            } finally {
                ajustando = false;
            }
            if (anterior != selecionado) disparar();
        }

        /** Inclui um item recém-criado (ex.: "Novo cliente") e já o seleciona. */
        void adicionar(T item) { itens.add(item); setSelectedItem(item); }

        void addActionListener(ActionListener ouvinte) { ouvintes.add(ouvinte); }

        @Override public void setEnabled(boolean ativo) { super.setEnabled(ativo); campo.setEnabled(ativo); }

        /** Texto com acentos/caixa ignorados bate com exatamente um item: considera escolhido. */
        private void exatoOuNulo() {
            String digitado = normalizar(campo.getText());
            if (digitado.isEmpty()) return;
            List<T> iguais = itens.stream().filter(i -> normalizar(rotulo.apply(i)).equals(digitado)).toList();
            if (iguais.size() == 1) selecionado = iguais.get(0);
        }

        private void disparar() {
            ActionEvent evento = new ActionEvent(this, ActionEvent.ACTION_PERFORMED, "selecionado");
            for (ActionListener ouvinte : List.copyOf(ouvintes)) ouvinte.actionPerformed(evento);
        }

        private boolean ponteiroSobrePopup() {
            try {
                if (!popup.isShowing()) return false;
                PointerInfo info = MouseInfo.getPointerInfo();
                if (info == null) return false;
                Point p = info.getLocation();
                Point o = popup.getLocationOnScreen();
                return new Rectangle(o, popup.getSize()).contains(p);
            } catch (HeadlessException | IllegalComponentStateException ex) {
                return false;
            }
        }

        /** Usado por testes: a lista de sugestões, para enviar eventos reais de mouse. */
        JList<Object> listaDeSugestoes() { return lista; }

        /** Usado por testes: abre as sugestões como se o usuário tivesse digitado. */
        void abrirSugestoes() { abrir(false); }

        private void escolher(int indice) {
            Object valor = modelo.get(indice);
            if (valor instanceof Aviso) return;
            @SuppressWarnings("unchecked") T item = (T) valor;
            popup.setVisible(false);
            setSelectedItem(item);
            campo.setCaretPosition(campo.getText().length());
        }

        private void abrir(boolean todas) {
            if (!campo.isShowing() || !campo.isEnabled()) return;
            modelo.clear();
            filtrar(itens, rotulo, todas ? "" : campo.getText()).forEach(modelo::addElement);
            if (modelo.isEmpty()) modelo.addElement(new Aviso("Nenhum resultado encontrado"));
            else lista.setSelectedIndex(0);
            int linhas = Math.min(LINHAS_VISIVEIS, modelo.size());
            int largura = Math.max(getWidth(), 220);
            lista.setPreferredSize(null);
            Component rolagem = popup.getComponent(0);
            ((JComponent) rolagem).setPreferredSize(new Dimension(largura, linhas * ALTURA_LINHA + 2));
            popup.pack();
            if (!popup.isVisible()) popup.show(this, 0, getHeight() + 2);
            else popup.revalidate();
            popup.repaint();
        }

        private void tecla(KeyEvent e) {
            int atual = lista.getSelectedIndex();
            switch (e.getKeyCode()) {
                case KeyEvent.VK_DOWN -> {
                    if (!popup.isVisible()) abrir(selecionado != null);
                    else if (atual < modelo.size() - 1) { lista.setSelectedIndex(atual + 1); lista.ensureIndexIsVisible(atual + 1); }
                    e.consume();
                }
                case KeyEvent.VK_UP -> {
                    if (popup.isVisible() && atual > 0) { lista.setSelectedIndex(atual - 1); lista.ensureIndexIsVisible(atual - 1); }
                    e.consume();
                }
                case KeyEvent.VK_ENTER -> {
                    if (popup.isVisible() && atual >= 0) { escolher(atual); e.consume(); }
                }
                case KeyEvent.VK_ESCAPE -> { if (popup.isVisible()) { popup.setVisible(false); e.consume(); } }
                default -> { }
            }
        }

        @Override protected void paintChildren(Graphics g) {
            super.paintChildren(g);
            if (!dica.isEmpty() && campo.getText().isEmpty() && !campo.hasFocus()) {
                g.setColor(new Color(120, 135, 160));
                g.setFont(campo.getFont());
                FontMetrics m = g.getFontMetrics();
                g.drawString(dica, 12, (getHeight() + m.getAscent() - m.getDescent()) / 2);
            }
        }
    }
}
