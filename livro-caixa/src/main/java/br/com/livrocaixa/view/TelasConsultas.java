package br.com.livrocaixa.view;

import br.com.livrocaixa.model.Cliente;
import br.com.livrocaixa.model.TipoConsulta;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import java.awt.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Constrói o formulário de nova consulta e mantém o resumo lateral sincronizado com os campos.
 * Consulta e fatura são gravadas juntas: este formulário só coleta os dados e segue para a tela
 * de faturamento, onde o registro é efetivamente salvo pelo Controller.
 */
final class TelasConsultas {
    private TelasConsultas() {}

    static void showForm(TelaLivroCaixa.JanelaPrincipal frame, RascunhoConsulta initial) {
        if (frame.ctx.clientes.listar().isEmpty()) {
            TelaLivroCaixa.error(frame, "Cadastre um cliente primeiro.");
            return;
        }
        frame.showCustom("Consultas", montarForm(frame, initial));
    }

    /** Monta o formulário (separado de {@link #showForm} para permitir testes sem janela). */
    static JPanel montarForm(TelaLivroCaixa.JanelaPrincipal frame, RascunhoConsulta initial) {
        List<Cliente> clientes = frame.ctx.clientes.listar();

        JPanel page = TelaLivroCaixa.page();
        ComponentesVisuais.RoundPanel surface = new ComponentesVisuais.RoundPanel(17)
                .fill(new Color(252, 253, 255))
                .line(new Color(185, 205, 237))
                .shadow(false);
        surface.setLayout(new BorderLayout(0, 14));
        surface.setBorder(new EmptyBorder(18, 22, 18, 22));

        JPanel heading = new JPanel();
        heading.setOpaque(false);
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        JLabel title = TelaLivroCaixa.title("Nova consulta", 42);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        heading.add(title);
        heading.add(Box.createVerticalStrut(3));
        JLabel subtitle = new JLabel("Registre os dados do atendimento");
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 27));
        subtitle.setForeground(new Color(29, 44, 70));
        subtitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        heading.add(subtitle);
        heading.add(Box.createVerticalStrut(9));
        JLabel hint = new JLabel("Cadastre uma nova opção sem sair desta tela.", ComponentesVisuais.vectorIcon("info", 23, new Color(24, 67, 164)), SwingConstants.LEFT);
        hint.setIconTextGap(9);
        hint.setFont(new Font("Segoe UI", Font.ITALIC, 18));
        hint.setForeground(new Color(34, 59, 106));
        hint.setAlignmentX(Component.LEFT_ALIGNMENT);
        heading.add(hint);
        // Reserva a altura completa das três linhas do cabeçalho, inclusive em 1500x850.
        surface.add(heading, BorderLayout.NORTH);

        Campos.CampoBusca<Cliente> client = TelaLivroCaixa.searchBox(clientes, Cliente::getNome);
        Campos.CampoBusca<TipoConsulta> type = TelaLivroCaixa.searchBox(
                frame.ctx.tiposConsulta.listar(), TipoConsulta::getDescricao);
        client.setDica("Digite para buscar o cliente");
        type.setDica("Digite para buscar o tipo");
        // Quem registra é sempre o usuário logado: só exibição, sem seletor.
        JTextField employee = TelaLivroCaixa.modernField(frame.employee);
        employee.setEditable(false);
        employee.setFocusable(false);
        JTextField date = TelaLivroCaixa.dateField(TelaLivroCaixa.fmt(
                initial == null ? LocalDate.now() : initial.data()));
        Campos.CampoMonetario amount = TelaLivroCaixa.moneyField(initial == null ? null : initial.valor());
        Campos.AreaTexto notes = new Campos.AreaTexto(initial == null ? "" : initial.observacao());
        notes.setFont(new Font("Segoe UI", Font.PLAIN, 19));
        notes.setForeground(ComponentesVisuais.INK);
        if (initial != null) {
            client.setSelectedItem(initial.cliente());
            type.setSelectedItem(initial.tipo());
        }

        JButton newClient = largeSecondary("Novo cliente", "plus", 200);
        JButton newType = largeSecondary("Novo tipo", "plus", 160);
        newClient.addActionListener(e -> TelaLivroCaixa.quickEntry(
                frame,
                "Novo cliente",
                "Cadastre o cliente sem sair da consulta.",
                new String[]{"Nome completo", "CPF"},
                values -> client.adicionar(frame.ctx.consultas.cadastrarClienteDuranteConsulta(
                        new Cliente(null, values[0].trim(), values[1].trim())))));
        newType.addActionListener(e -> TelaLivroCaixa.quickEntry(
                frame,
                "Novo tipo de consulta",
                "Crie uma opção sem perder os dados do atendimento.",
                new String[]{"Nome do tipo"},
                values -> type.adicionar(frame.ctx.consultas.cadastrarTipoConsultaDuranteConsulta(
                        new TipoConsulta(null, values[0].trim())))));

        JPanel clientLine = lineWithButton(client, newClient);
        JPanel typeLine = lineWithButton(type, newType);

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints fc = new GridBagConstraints();
        fc.fill = GridBagConstraints.BOTH;
        fc.weightx = 1;
        fc.insets = new Insets(0, 0, 14, 16);
        fc.gridx = 0; fc.gridy = 0;
        form.add(fieldBlock("Cliente", clientLine), fc);
        fc.gridx = 1; fc.insets = new Insets(0, 0, 14, 0);
        form.add(fieldBlock("Tipo de consulta", typeLine), fc);
        JPanel trio = new JPanel(new GridLayout(1, 3, 16, 0));
        trio.setOpaque(false);
        trio.add(fieldBlock("Data", TelaLivroCaixa.dateFieldIcon(date)));
        trio.add(fieldBlock("Valor total da consulta", amount));
        trio.add(fieldBlock("Funcionário", employee));
        fc.gridx = 0; fc.gridy = 1; fc.gridwidth = 2; fc.insets = new Insets(0, 0, 14, 0);
        form.add(trio, fc);
        fc.gridy = 2; fc.weighty = 1; fc.insets = new Insets(0, 0, 0, 0);
        form.add(fieldBlock("Observações", Campos.caixaComContador(notes, Campos.LIMITE_OBSERVACAO_CONSULTA)), fc);

        JLabel summaryClient = summaryValue("—");
        JLabel summaryType = summaryValue("—");
        JLabel summaryDate = summaryValue(date.getText());
        JLabel summaryAmount = summaryValue("R$ " + amount.getText());
        JLabel summaryEmployee = summaryValue(frame.employee);
        JComponent summary = summaryPanel(
                "Resumo da consulta",
                new String[]{"Cliente", "Tipo de consulta", "Data", "Valor total", "Funcionário"},
                summaryClient, summaryType, summaryDate, summaryAmount, summaryEmployee);
        JPanel summarySlot = summarySlot(summary);

        JPanel body = new JPanel(new GridBagLayout());
        body.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridy = 0; gc.fill = GridBagConstraints.BOTH; gc.weighty = 1;
        gc.gridx = 0; gc.weightx = 1; gc.insets = new Insets(0, 0, 0, 20);
        body.add(form, gc);
        gc.gridx = 1; gc.weightx = 0; gc.insets = new Insets(0, 0, 0, 0);
        body.add(summarySlot, gc);
        surface.add(body);

        // O resumo funciona como uma prévia imediata do que foi digitado/selecionado.
        Runnable refreshSummary = () -> {
            summaryClient.setText(client.getSelectedItem() == null ? "—" : client.getSelectedItem().getNome());
            summaryType.setText(type.getSelectedItem() == null ? "—" : type.getSelectedItem().getDescricao());
            summaryDate.setText(Campos.dataVazia(date.getText()) ? "—" : date.getText());
            summaryAmount.setText("R$ " + amount.getText());
        };
        refreshSummary.run();
        client.addActionListener(e -> refreshSummary.run());
        type.addActionListener(e -> refreshSummary.run());
        ComponentesVisuais.onDocumentChange(date.getDocument(), refreshSummary);
        ComponentesVisuais.onDocumentChange(amount.getDocument(), refreshSummary);

        JPanel footer = new JPanel(new BorderLayout(0, 12));
        footer.setOpaque(false);
        footer.add(new JSeparator(), BorderLayout.NORTH);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        actions.setOpaque(false);
        JButton cancel = actionButton("Cancelar", "close", false, 215);
        JButton next = actionButton("Continuar para faturamento", "document", true, 430);
        cancel.addActionListener(e -> frame.showPage("Consultas"));
        next.addActionListener(e -> {
            BigDecimal value = amount.getValor();
            LocalDate when;
            try {
                when = TelaLivroCaixa.parseDate(date.getText());
            } catch (RuntimeException ex) {
                TelaLivroCaixa.error(frame, "Informe a data da consulta (dd/mm/aaaa).");
                return;
            }
            if (client.getSelectedItem() == null) {
                TelaLivroCaixa.error(frame, "Selecione um cliente da lista (ou cadastre um novo).");
                return;
            }
            if (type.getSelectedItem() == null) {
                TelaLivroCaixa.error(frame, "Selecione ou cadastre um tipo de consulta.");
                return;
            }
            if (value.signum() <= 0) {
                TelaLivroCaixa.error(frame, "O valor total da consulta deve ser maior que zero.");
                return;
            }
            if (notes.getText().trim().length() > Campos.LIMITE_OBSERVACAO_CONSULTA) {
                TelaLivroCaixa.error(frame, "O campo \"Observação\" aceita no máximo "
                        + Campos.LIMITE_OBSERVACAO_CONSULTA + " caracteres.");
                return;
            }
            TelaFaturamento.show(frame, new RascunhoConsulta(
                    client.getSelectedItem(), type.getSelectedItem(),
                    when, notes.getText().trim(), value));
        });
        actions.add(cancel); actions.add(next);
        footer.add(actions, BorderLayout.CENTER);
        surface.add(footer, BorderLayout.SOUTH);

        page.add(surface);
        return page;
    }

    static void styleCombo(JComboBox<?> combo) {
        combo.setFont(new Font("Segoe UI", Font.PLAIN, 21));
        combo.setBackground(Color.WHITE);
        combo.setForeground(ComponentesVisuais.INK);
        combo.setPreferredSize(new Dimension(220, 50));
        combo.setMinimumSize(new Dimension(120, 50));
    }

    static JPanel lineWithButton(JComponent field, JButton button) {
        JPanel line = new JPanel(new BorderLayout(10, 0));
        line.setOpaque(false);
        line.add(field);
        line.add(button, BorderLayout.EAST);
        return line;
    }

    static JPanel fieldBlock(String label, JComponent component) {
        JPanel panel = new JPanel(new BorderLayout(0, 7));
        panel.setOpaque(false);
        JLabel name = new JLabel(label);
        name.setFont(new Font("Segoe UI", Font.BOLD, 21));
        name.setForeground(new Color(10, 20, 42));
        panel.add(name, BorderLayout.NORTH);
        panel.add(component);
        return panel;
    }

    static JButton largeSecondary(String text, String icon, int width) {
        JButton button = new ComponentesVisuais.RoundButton(text, ComponentesVisuais.vectorIcon(icon, 23, ComponentesVisuais.BLUE), new Color(235, 241, 251), ComponentesVisuais.INK);
        button.setFont(new Font("Segoe UI", Font.BOLD, 18));
        button.setPreferredSize(new Dimension(width, 50));
        return button;
    }

    static JLabel summaryValue(String text) {
        JLabel value = new JLabel(text);
        value.setFont(new Font("Segoe UI", Font.PLAIN, 20));
        value.setForeground(new Color(10, 25, 48));
        return value;
    }

    static JComponent summaryPanel(String title, String[] labels, JLabel... values) {
        ComponentesVisuais.RoundPanel card = new ComponentesVisuais.RoundPanel(15) {
            @Override public Dimension getPreferredSize() {
                Dimension d = super.getPreferredSize();
                return new Dimension(Math.max(350, d.width), Math.min(d.height, 400));
            }
        };
        card.fill(new Color(246, 249, 255)).line(new Color(145, 174, 224)).shadow(false);
        card.setLayout(new BorderLayout());
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(new Color(225, 236, 252));
        header.setBorder(new EmptyBorder(14, 18, 14, 18));
        header.add(TelaLivroCaixa.title(title, 26));
        card.add(header, BorderLayout.NORTH);
        // As linhas dividem a altura disponível: o cartão encolhe junto com a janela e nada é cortado.
        JPanel rows = new JPanel(new GridLayout(labels.length, 1));
        rows.setOpaque(false);
        rows.setBorder(new EmptyBorder(4, 18, 4, 18));
        for (int index = 0; index < labels.length; index++) {
            rows.add(summaryRow(labels[index], values[index], index < labels.length - 1));
        }
        card.add(rows);
        return card;
    }

    private static JComponent summaryRow(String label, JLabel value, boolean separator) {
        JPanel row = new JPanel(new BorderLayout(0, 1));
        row.setOpaque(false);
        row.setBorder(new EmptyBorder(6, 0, 0, 0));
        JLabel heading = new JLabel(label);
        heading.setFont(new Font("Segoe UI", Font.BOLD, 18));
        heading.setForeground(new Color(12, 25, 52));
        value.setFont(new Font("Segoe UI", Font.PLAIN, 18));
        row.add(heading, BorderLayout.NORTH);
        row.add(value, BorderLayout.CENTER);
        if (separator) row.add(new JSeparator(), BorderLayout.SOUTH);
        return row;
    }

    /** Coluna do resumo: o cartão ocupa a altura preferida, mas nunca mais do que há disponível. */
    static JPanel summarySlot(JComponent card) {
        JPanel slot = new JPanel(null) {
            @Override public Dimension getPreferredSize() {
                Dimension d = card.getPreferredSize();
                Insets i = getInsets();
                return new Dimension(d.width + i.left + i.right, d.height + i.top + i.bottom);
            }
            @Override public Dimension getMinimumSize() { return new Dimension(card.getMinimumSize().width, 0); }
            @Override public void doLayout() {
                int altura = Math.min(card.getPreferredSize().height, getHeight());
                card.setBounds(0, 0, getWidth(), altura);
            }
        };
        slot.setOpaque(false);
        slot.add(card);
        return slot;
    }

    static JButton actionButton(String text, String icon, boolean primary, int width) {
        Color iconColor = primary ? Color.WHITE : ComponentesVisuais.INK;
        JButton button = new ComponentesVisuais.RoundButton(
                text,
                ComponentesVisuais.vectorIcon(icon, 27, iconColor),
                primary ? ComponentesVisuais.BLUE : new Color(235, 241, 251),
                primary ? Color.WHITE : ComponentesVisuais.INK
        );
        button.setFont(new Font("Segoe UI", Font.BOLD, 21));
        button.setPreferredSize(new Dimension(width, 56));
        return button;
    }
}
