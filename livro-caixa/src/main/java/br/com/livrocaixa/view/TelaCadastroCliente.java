package br.com.livrocaixa.view;

import br.com.livrocaixa.model.Cliente;
import br.com.livrocaixa.model.Consulta;
import br.com.livrocaixa.model.Pagamento;
import br.com.livrocaixa.model.Parcela;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Cadastro do cliente: aba "Dados" (edição de nome e CPF), aba "Consultas" (todas as consultas
 * do cliente) e aba "Financeiro" (parcelas, entradas e pagamentos associados a ele).
 */
final class TelaCadastroCliente {
    private TelaCadastroCliente() {}

    static void show(TelaLivroCaixa.JanelaPrincipal frame, Cliente cliente) {
        JPanel page = TelaLivroCaixa.page();
        ComponentesVisuais.RoundPanel card = new ComponentesVisuais.RoundPanel(16).fill(Color.WHITE);
        card.setLayout(new BorderLayout(0, 14));
        card.setBorder(new EmptyBorder(20, 24, 18, 24));

        JPanel heading = new JPanel();
        heading.setOpaque(false);
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        heading.add(TelaLivroCaixa.title("Cadastro do cliente", 30));
        JLabel subtitle = new JLabel(cliente.getNome() + "  •  CPF " + cliente.getCpf());
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 17));
        subtitle.setForeground(ComponentesVisuais.MUTED);
        heading.add(Box.createVerticalStrut(4));
        heading.add(subtitle);
        heading.add(Box.createVerticalStrut(12));

        CardLayout cards = new CardLayout();
        JPanel content = new JPanel(cards);
        content.setOpaque(false);
        content.add(dados(frame, cliente), "Dados");
        content.add(consultas(frame, cliente), "Consultas");
        content.add(financeiro(frame, cliente), "Financeiro");

        JPanel tabs = new JPanel(new GridLayout(1, 3, 6, 0));
        tabs.setOpaque(false);
        tabs.setMaximumSize(new Dimension(520, 46));
        ButtonGroup group = new ButtonGroup();
        for (String name : new String[]{"Dados", "Consultas", "Financeiro"}) {
            ComponentesVisuais.SegmentToggle tab = new ComponentesVisuais.SegmentToggle(name, 17);
            group.add(tab);
            tab.addActionListener(e -> cards.show(content, name));
            tab.setSelected("Dados".equals(name));
            tabs.add(tab);
        }
        JPanel tabsHolder = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        tabsHolder.setOpaque(false);
        tabs.setPreferredSize(new Dimension(480, 44));
        tabsHolder.add(tabs);
        heading.add(tabsHolder);
        tabsHolder.setAlignmentX(Component.LEFT_ALIGNMENT);
        heading.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(heading, BorderLayout.NORTH);
        card.add(content);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        actions.setOpaque(false);
        actions.setBorder(new CompoundBorder(new MatteBorder(1, 0, 0, 0, ComponentesVisuais.LINE),
                new EmptyBorder(14, 0, 0, 0)));
        JButton back = TelasConsultas.actionButton("Voltar", "back", false, 190);
        back.addActionListener(e -> frame.showPage("Clientes"));
        actions.add(back);
        card.add(actions, BorderLayout.SOUTH);

        page.add(card);
        frame.showCustom("Clientes", page);
    }

    // ------------------------------------------------------------------ aba Dados

    private static JComponent dados(TelaLivroCaixa.JanelaPrincipal frame, Cliente cliente) {
        JTextField name = TelaLivroCaixa.modernField(cliente.getNome());
        Campos.CampoCpf cpf = new Campos.CampoCpf();
        Campos.arredondar(cpf, 8, 12);
        cpf.setText(cliente.getCpf());
        name.setFont(new Font("Segoe UI", Font.PLAIN, 19));
        cpf.setFont(new Font("Segoe UI", Font.PLAIN, 19));

        ComponentesVisuais.RoundPanel form = new ComponentesVisuais.RoundPanel(14)
                .fill(new Color(248, 250, 255)).shadow(false);
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBorder(new EmptyBorder(20, 24, 20, 24));
        form.add(TelaLivroCaixa.taggedField("Nome completo", "Obrigatório", name));
        form.add(Box.createVerticalStrut(16));
        form.add(TelaLivroCaixa.taggedField("CPF", "Obrigatório", cpf));
        form.add(Box.createVerticalStrut(18));
        JButton save = TelasConsultas.actionButton("Salvar alterações", "save", true, 300);
        save.setAlignmentX(Component.LEFT_ALIGNMENT);
        save.addActionListener(e -> {
            try {
                Cliente alterado = new Cliente();
                alterado.setId(cliente.getId());
                alterado.setNome(name.getText().trim());
                alterado.setCpf(cpf.getText().trim());
                frame.ctx.clientes.salvar(alterado);
                TelaLivroCaixa.info(frame, "Dados do cliente atualizados.");
                show(frame, alterado);
            } catch (RuntimeException exception) {
                TelaLivroCaixa.error(frame, TelaLivroCaixa.mensagemDe(exception));
            }
        });
        form.add(save);

        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(form, BorderLayout.NORTH);
        return holder;
    }

    // ------------------------------------------------------------------ aba Consultas

    private static JComponent consultas(TelaLivroCaixa.JanelaPrincipal frame, Cliente cliente) {
        List<Consulta> doCliente = new ArrayList<>();
        try {
            for (Consulta c : frame.ctx.consultas.listarPorPeriodo(TelaLivroCaixa.PERIODO_MIN, TelaLivroCaixa.PERIODO_MAX)) {
                if (c.getCliente() != null && Objects.equals(c.getCliente().getId(), cliente.getId())) doCliente.add(c);
            }
        } catch (RuntimeException exception) {
            return aviso(TelaLivroCaixa.mensagemDe(exception));
        }
        doCliente.sort(Comparator.comparing(Consulta::getData).reversed());

        DefaultTableModel model = ComponentesVisuais.readOnlyModel(
                "Código", "Data", "Tipo", "Funcionário", "Valor", "Ações");
        for (Consulta c : doCliente) {
            model.addRow(new Object[]{c.getId(), TelaLivroCaixa.fmt(c.getData()), c.getTipoConsulta().getDescricao(),
                    c.getFuncionario() == null ? "—" : c.getFuncionario().getNome(),
                    c.getFatura() == null ? "—" : TelaLivroCaixa.money(c.getFatura().getValorTotal()), ""});
        }
        JTable table = ComponentesVisuais.modernTable(model);
        table.setRowHeight(46);
        table.getColumnModel().getColumn(0).setMaxWidth(110);
        table.getColumnModel().getColumn(5).setPreferredWidth(170);
        table.getColumnModel().getColumn(5).setCellRenderer((t, v, sel, foc, r, c) -> {
            JPanel cell = new JPanel(new GridBagLayout());
            cell.setOpaque(true);
            cell.setBackground((r & 1) == 0 ? Color.WHITE : new Color(249, 251, 255));
            JButton view = ComponentesVisuais.primary("Ver fatura", "document");
            view.setFont(new Font("Segoe UI", Font.BOLD, 13));
            view.setBorder(new EmptyBorder(5, 12, 5, 12));
            cell.add(view);
            return cell;
        });
        ComponentesVisuais.onClick(table, event -> {
            int row = table.rowAtPoint(event.getPoint());
            if (row >= 0 && table.columnAtPoint(event.getPoint()) == 5) {
                TelaPagamentoConfirmado.showInvoice(frame, doCliente.get(table.convertRowIndexToModel(row)));
            }
        });
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setOpaque(false);
        JLabel count = new JLabel(doCliente.size() + (doCliente.size() == 1 ? " consulta realizada" : " consultas realizadas"));
        count.setFont(new Font("Segoe UI", Font.BOLD, 15));
        count.setForeground(ComponentesVisuais.MUTED);
        panel.add(count, BorderLayout.NORTH);
        panel.add(new JScrollPane(table));
        return panel;
    }

    // ------------------------------------------------------------------ aba Financeiro

    private static JComponent financeiro(TelaLivroCaixa.JanelaPrincipal frame, Cliente cliente) {
        List<Parcela> parcelas;
        try {
            parcelas = new ArrayList<>(frame.ctx.parcelamentos.listarParcelasDoCliente(cliente));
        } catch (RuntimeException exception) {
            return aviso(TelaLivroCaixa.mensagemDe(exception));
        }
        parcelas.sort(Comparator.comparing(Parcela::getDataVencimento));
        BigDecimal faturado = BigDecimal.ZERO, recebido = BigDecimal.ZERO, descontos = BigDecimal.ZERO, saldo = BigDecimal.ZERO;
        DefaultTableModel parcelasModel = ComponentesVisuais.readOnlyModel(
                "Fatura", "Parcela", "Vencimento", "Valor", "Desconto", "Recebido", "Saldo", "Status");
        List<Pagamento> pagamentos = new ArrayList<>();
        for (Parcela p : parcelas) {
            if (!p.isCancelada()) {
                faturado = faturado.add(p.getValor());
                recebido = recebido.add(p.getValorPago());
                descontos = descontos.add(p.getDesconto());
                saldo = saldo.add(p.getSaldo());
            }
            parcelasModel.addRow(new Object[]{numeroDaFatura(p), TelaFaturamento.rotuloDaParcela(p),
                    TelaLivroCaixa.fmt(p.getDataVencimento()), TelaLivroCaixa.money(p.getValor()),
                    TelaLivroCaixa.money(p.getDesconto()), TelaLivroCaixa.money(p.getValorPago()),
                    TelaLivroCaixa.money(p.getSaldo()), TelasFinanceiras.installmentStatus(p)});
            pagamentos.addAll(p.getPagamentos());
        }
        pagamentos.sort(Comparator.comparing(Pagamento::getData));
        DefaultTableModel pagamentosModel = ComponentesVisuais.readOnlyModel(
                "Data", "Fatura", "Parcela", "Forma de pagamento", "Valor");
        for (Pagamento g : pagamentos) {
            Parcela p = g.getParcela();
            pagamentosModel.addRow(new Object[]{TelaLivroCaixa.fmt(g.getData()), p == null ? "—" : numeroDaFatura(p),
                    p == null ? "—" : TelaFaturamento.rotuloDaParcela(p),
                    g.getFormaPagamento() == null ? "—" : g.getFormaPagamento().getDescricao(),
                    TelaLivroCaixa.money(g.getValor())});
        }

        JPanel totals = new JPanel(new GridLayout(1, 4, 10, 0));
        totals.setOpaque(false);
        totals.add(total("Total faturado", faturado, ComponentesVisuais.INK));
        totals.add(total("Recebido", recebido, new Color(8, 119, 30)));
        totals.add(total("Descontos", descontos, new Color(202, 112, 0)));
        totals.add(total("Saldo em aberto", saldo, ComponentesVisuais.RED));

        JPanel tables = new JPanel(new GridBagLayout());
        tables.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0; gc.fill = GridBagConstraints.BOTH; gc.weightx = 1;
        gc.gridy = 0; gc.weighty = 0.6; gc.insets = new Insets(0, 0, 10, 0);
        tables.add(titled("Parcelas e entradas", tabela(parcelasModel)), gc);
        gc.gridy = 1; gc.weighty = 0.4; gc.insets = new Insets(0, 0, 0, 0);
        tables.add(titled("Pagamentos realizados", tabela(pagamentosModel)), gc);

        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setOpaque(false);
        panel.add(totals, BorderLayout.NORTH);
        panel.add(tables);
        return panel;
    }

    private static JTable tabela(DefaultTableModel model) {
        JTable table = ComponentesVisuais.modernTable(model);
        table.setRowHeight(34);
        table.setFont(new Font("Segoe UI", Font.PLAIN, 16));
        table.getTableHeader().setPreferredSize(new Dimension(0, 36));
        table.getTableHeader().setDefaultRenderer(ComponentesVisuais.headerRenderer(16));
        return table;
    }

    private static JPanel titled(String text, JTable table) {
        JPanel panel = new JPanel(new BorderLayout(0, 4));
        panel.setOpaque(false);
        panel.add(TelaLivroCaixa.title(text, 18), BorderLayout.NORTH);
        panel.add(new JScrollPane(table));
        return panel;
    }

    private static JComponent total(String label, BigDecimal value, Color color) {
        ComponentesVisuais.RoundPanel box = new ComponentesVisuais.RoundPanel(12)
                .fill(new Color(246, 249, 255)).shadow(false);
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        box.setBorder(new EmptyBorder(8, 14, 8, 14));
        JLabel caption = new JLabel(label);
        caption.setFont(new Font("Segoe UI", Font.BOLD, 14));
        caption.setForeground(ComponentesVisuais.MUTED);
        JLabel amount = TelaLivroCaixa.title(TelaLivroCaixa.money(value), 20);
        amount.setForeground(color);
        box.add(caption);
        box.add(amount);
        return box;
    }

    private static String numeroDaFatura(Parcela p) {
        return p.getFatura() == null || p.getFatura().getId() == null ? "—" : String.format("%03d", p.getFatura().getId());
    }

    private static JComponent aviso(String texto) {
        JLabel label = new JLabel(texto);
        label.setFont(new Font("Segoe UI", Font.PLAIN, 17));
        label.setForeground(ComponentesVisuais.MUTED);
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        panel.setOpaque(false);
        panel.add(label);
        return panel;
    }
}
