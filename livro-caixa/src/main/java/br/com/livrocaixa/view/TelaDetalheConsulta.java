package br.com.livrocaixa.view;

import br.com.livrocaixa.model.Consulta;
import br.com.livrocaixa.model.Fatura;
import br.com.livrocaixa.model.Parcela;
import br.com.livrocaixa.model.TipoParcela;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import java.awt.*;
import java.util.List;

/** Detalhes de uma consulta já registrada, somente leitura (inclui as Observações digitadas no registro). */
final class TelaDetalheConsulta extends JDialog {

    static void abrir(TelaLivroCaixa.JanelaPrincipal frame, Consulta consulta) {
        new TelaDetalheConsulta(frame, consulta).setVisible(true);
    }

    private TelaDetalheConsulta(TelaLivroCaixa.JanelaPrincipal frame, Consulta consulta) {
        super(frame, "Detalhes da consulta", ModalityType.APPLICATION_MODAL);
        setIconImage(TelaLivroCaixa.appIcon());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        JPanel corpo = new JPanel(new BorderLayout(0, 16));
        corpo.setBackground(Color.WHITE);
        corpo.setBorder(new EmptyBorder(24, 30, 22, 30));
        corpo.add(TelaLivroCaixa.title("Consulta nº " + consulta.getId(), 26), BorderLayout.NORTH);

        JPanel dados = new JPanel(new GridBagLayout());
        dados.setOpaque(false);
        String[][] linhas = {
                {"Data", TelaLivroCaixa.fmt(consulta.getData())},
                {"Cliente", consulta.getCliente() == null ? "—" : consulta.getCliente().getNome()},
                {"CPF", consulta.getCliente() == null ? "—" : texto(consulta.getCliente().getCpf())},
                {"Tipo de consulta", consulta.getTipoConsulta() == null ? "—" : consulta.getTipoConsulta().getDescricao()},
                {"Funcionário", consulta.getFuncionario() == null ? "—" : consulta.getFuncionario().getNome()},
                {"Valor total", consulta.getFatura() == null ? "—" : TelaLivroCaixa.money(consulta.getFatura().getValorTotal())},
                {"Pagamento", formaDePagamento(consulta.getFatura())},
        };
        GridBagConstraints g = new GridBagConstraints();
        g.anchor = GridBagConstraints.NORTHWEST;
        for (int i = 0; i < linhas.length; i++) {
            g.gridy = i;
            g.gridx = 0; g.weightx = 0; g.fill = GridBagConstraints.NONE; g.insets = new Insets(0, 0, 9, 18);
            JLabel rotulo = new JLabel(linhas[i][0]);
            rotulo.setFont(TelaLivroCaixa.BOLD);
            rotulo.setForeground(ComponentesVisuais.INK);
            dados.add(rotulo, g);
            g.gridx = 1; g.weightx = 1; g.fill = GridBagConstraints.HORIZONTAL; g.insets = new Insets(0, 0, 9, 0);
            dados.add(valor(linhas[i][1]), g);
        }

        JLabel tituloObs = new JLabel("Observações");
        tituloObs.setFont(TelaLivroCaixa.BOLD);
        tituloObs.setForeground(ComponentesVisuais.INK);
        String observacao = consulta.getObservacao();
        boolean vazia = observacao == null || observacao.isBlank();
        JTextArea obs = new JTextArea(vazia ? "Nenhuma observação registrada." : observacao);
        obs.setEditable(false);
        obs.setLineWrap(true);
        obs.setWrapStyleWord(true);
        obs.setFont(TelaLivroCaixa.NORMAL);
        obs.setForeground(vazia ? new Color(120, 130, 148) : ComponentesVisuais.INK);
        obs.setBackground(new Color(246, 249, 254));
        obs.setBorder(new EmptyBorder(10, 12, 10, 12));
        obs.setCaretPosition(0);
        JScrollPane rolagem = new JScrollPane(obs);
        rolagem.setBorder(new LineBorder(ComponentesVisuais.LINE));
        rolagem.setPreferredSize(new Dimension(0, 130));

        JPanel blocoObs = new JPanel(new BorderLayout(0, 6));
        blocoObs.setOpaque(false);
        blocoObs.add(tituloObs, BorderLayout.NORTH);
        blocoObs.add(rolagem);

        JPanel meio = new JPanel(new BorderLayout(0, 10));
        meio.setOpaque(false);
        meio.add(dados, BorderLayout.NORTH);
        meio.add(blocoObs);
        corpo.add(meio);

        JButton fatura = new ComponentesVisuais.RoundButton("Ver fatura", ComponentesVisuais.vectorIcon("document", 18, ComponentesVisuais.INK),
                new Color(235, 241, 250), ComponentesVisuais.INK);
        JButton fechar = new ComponentesVisuais.RoundButton("Fechar", ComponentesVisuais.vectorIcon("close", 18, Color.WHITE),
                TelaLivroCaixa.BLUE, Color.WHITE);
        fatura.setPreferredSize(new Dimension(160, 48));
        fechar.setPreferredSize(new Dimension(140, 48));
        fatura.setEnabled(consulta.getFatura() != null);
        fatura.addActionListener(e -> { dispose(); TelaFaturamento.showFatura(frame, consulta); });
        fechar.addActionListener(e -> dispose());
        JPanel botoes = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        botoes.setOpaque(false);
        botoes.add(fatura);
        botoes.add(fechar);
        corpo.add(botoes, BorderLayout.SOUTH);

        setContentPane(corpo);
        getRootPane().setDefaultButton(fechar);
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        setSize(620, 620);
        setLocationRelativeTo(frame);
    }

    /** "À vista" ou a quantidade de parcelas (com a entrada, se houver). */
    static String formaDePagamento(Fatura fatura) {
        if (fatura == null || fatura.getParcelas().isEmpty()) return "—";
        List<Parcela> parcelas = fatura.getParcelas();
        if (parcelas.size() == 1 && parcelas.get(0).getTipoParcela() != null
                && Integer.valueOf(TipoParcela.ID_A_VISTA).equals(parcelas.get(0).getTipoParcela().getId())) {
            return "À vista";
        }
        long entradas = parcelas.stream().filter(p -> p.getTipoParcela() != null
                && Integer.valueOf(TipoParcela.ID_ENTRADA).equals(p.getTipoParcela().getId())).count();
        long mensais = parcelas.size() - entradas;
        String texto = mensais + (mensais == 1 ? " parcela mensal" : " parcelas mensais");
        return entradas > 0 ? "Entrada + " + texto : texto;
    }

    private static String texto(String valor) {
        return valor == null || valor.isBlank() ? "—" : valor;
    }

    /** Valor selecionável (dá para copiar), mas não editável; quebra linha em textos longos. */
    private static JComponent valor(String texto) {
        JTextArea campo = new JTextArea(texto);
        campo.setEditable(false);
        campo.setOpaque(false);
        campo.setLineWrap(true);
        campo.setWrapStyleWord(true);
        campo.setFont(TelaLivroCaixa.NORMAL);
        campo.setForeground(ComponentesVisuais.INK);
        campo.setBorder(null);
        return campo;
    }
}
