package br.com.livrocaixa.view;

import br.com.livrocaixa.exception.AcessoNegadoException;
import br.com.livrocaixa.model.Funcionario;
import br.com.livrocaixa.model.Saida;
import br.com.livrocaixa.model.Parcela;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellRenderer;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Telas financeiras de listagem, desenhadas conforme os protótipos 08 e 11. */
final class TelasFinanceiras {

    private TelasFinanceiras() {}

    static JComponent buildReceivables(TelaLivroCaixa.JanelaPrincipal frame) {
        JPanel page = TelaLivroCaixa.page();
        ComponentesVisuais.RoundPanel surface = new ComponentesVisuais.RoundPanel(16).fill(Color.WHITE);
        surface.setLayout(new BorderLayout(0, 15));
        surface.setBorder(new EmptyBorder(17, 18, 17, 18));

        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        JLabel heading = TelaLivroCaixa.title("Contas a receber", 29);
        heading.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(heading);
        top.add(Box.createVerticalStrut(14));

        JPanel cards = new JPanel(new GridLayout(1, 3, 14, 0));
        cards.setOpaque(false);
        cards.setMaximumSize(new Dimension(Integer.MAX_VALUE, 118));
        cards.setPreferredSize(new Dimension(0, 118));
        cards.add(financialCard("A receber", TelaLivroCaixa.money(frame.ctx.parcelamentos.calcularTotalPendente()), ComponentesVisuais.BLUE,
                new Color(236, 243, 255), "coins"));
        BigDecimal overdue = frame.ctx.parcelamentos.listarParcelasAtrasadas(null).stream()
                .map(Parcela::getSaldo).reduce(BigDecimal.ZERO, BigDecimal::add);
        cards.add(financialCard("Vencido", TelaLivroCaixa.money(overdue), new Color(205, 23, 31),
                new Color(255, 232, 233), "warning"));
        cards.add(financialCard("Recebido no mês", TelaLivroCaixa.money(frame.ctx.relatorios.gerarFluxoCaixa(
                TelaLivroCaixa.inicioDoMes(), TelaLivroCaixa.fimDoMes()).getTotalEntradas()), new Color(8, 119, 30),
                new Color(229, 247, 227), "check"));
        cards.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(cards);
        top.add(Box.createVerticalStrut(14));

        // Período padrão: 15 dias para trás e 15 para a frente (também restaurado por "Limpar").
        JTextField start = TelaLivroCaixa.dateField(TelaLivroCaixa.fmt(LocalDate.now().minusDays(15)));
        JTextField end = TelaLivroCaixa.dateField(TelaLivroCaixa.fmt(LocalDate.now().plusDays(15)));
        Campos.CampoBusca<String> client = TelasOperacionais.nomes(
                frame.ctx.clientes.listar().stream().map(c -> c.getNome()).toList());
        Campos.CampoBusca<String> status = TelasOperacionais.nomes(List.of("Em Aberto", "Parcial", "Vencido", "Pago", "Cancelada"));
        ComponentesVisuais.RoundPanel filters = new ComponentesVisuais.RoundPanel(14).fill(new Color(245, 248, 255)).shadow(false);
        filters.setBorder(new EmptyBorder(11, 12, 11, 12));
        filters.setLayout(new GridBagLayout());
        GridBagConstraints gc = constraints();
        addFilter(filters, gc, 0, "Data inicial", TelaLivroCaixa.dateFieldIcon(start), 1.0);
        addFilter(filters, gc, 1, "Data final", TelaLivroCaixa.dateFieldIcon(end), 1.0);
        addFilter(filters, gc, 2, "Cliente", client, 1.15);
        addFilter(filters, gc, 3, "Status", status, 1.0);
        JButton apply = ComponentesVisuais.primary("Aplicar filtros", "filter");
        JButton clear = ComponentesVisuais.secondary("Limpar", "refresh");
        gc.gridx = 4; gc.weightx = 0; gc.fill = GridBagConstraints.NONE; gc.anchor = GridBagConstraints.SOUTH;
        gc.insets = new Insets(20, 8, 0, 0); filters.add(apply, gc);
        gc.gridx = 5; gc.insets = new Insets(20, 8, 0, 0); filters.add(clear, gc);
        filters.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(filters);
        surface.add(top, BorderLayout.NORTH);

        String[] columns = {"Cliente", "Fatura", "Parcela", "Vencimento", "Valor", "Status", "Ações"};
        DefaultTableModel model = ComponentesVisuais.readOnlyModel(columns);
        JTable table = ComponentesVisuais.modernTable(model);
        table.setRowHeight(48);
        table.getColumnModel().getColumn(1).setMaxWidth(110);
        table.getColumnModel().getColumn(2).setMaxWidth(110);
        table.getColumnModel().getColumn(4).setPreferredWidth(135);
        table.getColumnModel().getColumn(5).setPreferredWidth(125);
        table.getColumnModel().getColumn(6).setPreferredWidth(330);
        table.getColumnModel().getColumn(6).setCellRenderer(new DualActionRenderer("Registrar pagamento", "Ver fatura", true));
        List<Parcela> visible = new ArrayList<>();

        Runnable refresh = () -> {
            filtrosReceber = new String[]{start.getText(), end.getText(), client.getTexto(), status.getTexto()};
            LocalDate from = parseDateOr(start.getText(), TelaLivroCaixa.PERIODO_MIN);
            LocalDate to = parseDateOr(end.getText(), TelaLivroCaixa.PERIODO_MAX);
            visible.clear();
            model.setRowCount(0);
            try {
                frame.ctx.parcelamentos.listarParcelasPorVencimento(from, to).stream()
                        .filter(x -> TelasOperacionais.combina(client, TelaLivroCaixa.JanelaPrincipal.nomeDoCliente(x)))
                        .forEach(x -> {
                            String state = installmentStatus(x);
                            if (!TelasOperacionais.combina(status, state)) return;
                            visible.add(x);
                            model.addRow(new Object[]{TelaLivroCaixa.JanelaPrincipal.nomeDoCliente(x),
                                    String.format("%03d", idDaFatura(x)), TelaFaturamento.rotuloDaParcela(x),
                                    TelaLivroCaixa.fmt(x.getDataVencimento()), TelaLivroCaixa.money(x.getValor()),
                                    state, ""});
                        });
            } catch (RuntimeException exception) {
                TelaLivroCaixa.error(frame, TelaLivroCaixa.mensagemDe(exception));
            }
        };
        apply.addActionListener(e -> refresh.run());
        clear.addActionListener(e -> {
            start.setText(TelaLivroCaixa.fmt(LocalDate.now().minusDays(15)));
            end.setText(TelaLivroCaixa.fmt(LocalDate.now().plusDays(15)));
            client.setSelectedItem(null);
            status.setSelectedItem(null);
            refresh.run();
        });
        ComponentesVisuais.onClick(table, event -> {
            int viewRow = table.rowAtPoint(event.getPoint());
            int col = table.columnAtPoint(event.getPoint());
            if (viewRow < 0 || col != 6) return;
            int row = table.convertRowIndexToModel(viewRow);
            if (row >= visible.size()) return;
            Parcela item = visible.get(row);
            int action = actionIndex(table, viewRow, col, event);
            if (action == 0) {
                if (item.isCancelada()) return;
                if (item.isPaga()) {
                    frame.paymentConfirmed(item);
                } else {
                    frame.paymentDialog(item);
                }
            } else if (action == 1) {
                TelaPagamentoConfirmado.showInvoice(frame, item);
            }
        });
        if (restaurarFiltros && filtrosReceber != null) { // volta à lista exatamente como estava
            start.setText(filtrosReceber[0]);
            end.setText(filtrosReceber[1]);
            client.setSelectedItem(filtrosReceber[2].isBlank() ? null : filtrosReceber[2]);
            status.setSelectedItem(filtrosReceber[3].isBlank() ? null : filtrosReceber[3]);
        }
        restaurarFiltros = false;
        refresh.run();
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(new LineBorder(ComponentesVisuais.LINE));
        surface.add(scroll);
        page.add(surface);
        return page;
    }

    private static String[] filtrosReceber;
    private static boolean restaurarFiltros;

    /** Reabre "Contas a receber" com os mesmos filtros que o usuário estava usando. */
    static void voltarParaContasAReceber(TelaLivroCaixa.JanelaPrincipal frame) {
        restaurarFiltros = true;
        frame.showPage("Contas a receber");
    }

    static JComponent buildExpenses(TelaLivroCaixa.JanelaPrincipal frame) {
        JPanel page = TelaLivroCaixa.page();
        ComponentesVisuais.RoundPanel surface = new ComponentesVisuais.RoundPanel(16).fill(Color.WHITE);
        surface.setLayout(new BorderLayout(0, 12));
        surface.setBorder(new EmptyBorder(17, 18, 17, 18));

        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        JLabel heading = TelaLivroCaixa.title("Controle de saídas", 29);
        heading.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(heading);
        top.add(Box.createVerticalStrut(12));

        JTextField start = TelaLivroCaixa.dateField(TelaLivroCaixa.fmt(TelaLivroCaixa.inicioDoMes()));
        JTextField end = TelaLivroCaixa.dateField(TelaLivroCaixa.fmt(TelaLivroCaixa.fimDoMes()));
        Campos.CampoBusca<String> type = TelasOperacionais.nomes(
                frame.ctx.tiposSaida.listar().stream().map(item -> item.getDescricao()).toList());
        Campos.CampoBusca<String> employee = TelasOperacionais.nomes(nomesDeFuncionarios(frame));
        ComponentesVisuais.RoundPanel filters = new ComponentesVisuais.RoundPanel(14).fill(new Color(245, 248, 255)).shadow(false);
        filters.setBorder(new EmptyBorder(11, 12, 11, 12));
        filters.setLayout(new GridBagLayout());
        GridBagConstraints gc = constraints();
        addFilter(filters, gc, 0, "Data inicial", TelaLivroCaixa.dateFieldIcon(start), 1.0);
        addFilter(filters, gc, 1, "Data final", TelaLivroCaixa.dateFieldIcon(end), 1.0);
        addFilter(filters, gc, 2, "Tipo de saída", type, 1.15);
        addFilter(filters, gc, 3, "Funcionário", employee, 1.0);
        JButton apply = ComponentesVisuais.primary("Aplicar filtros", "filter");
        JButton clear = ComponentesVisuais.secondary("Limpar", "refresh");
        gc.gridx = 4;
        gc.weightx = 0;
        gc.fill = GridBagConstraints.NONE;
        gc.anchor = GridBagConstraints.SOUTH;
        gc.insets = new Insets(20, 8, 0, 0);
        filters.add(apply, gc);
        gc.gridx = 5;
        filters.add(clear, gc);
        filters.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(filters);
        top.add(Box.createVerticalStrut(11));

        JPanel addRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        addRow.setOpaque(false);
        JButton add = ComponentesVisuais.primary("Nova saída", "plus");
        add.addActionListener(e -> frame.expenseDialog(null));
        addRow.add(add);
        addRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(addRow);
        surface.add(top, BorderLayout.NORTH);

        String[] columns = {"Código", "Data", "Tipo de saída", "Funcionário", "Valor", "Ações"};
        DefaultTableModel model = ComponentesVisuais.readOnlyModel(columns);
        JTable table = ComponentesVisuais.modernTable(model);
        table.setRowHeight(43);
        table.getColumnModel().getColumn(0).setMaxWidth(115);
        table.getColumnModel().getColumn(1).setPreferredWidth(145);
        table.getColumnModel().getColumn(4).setPreferredWidth(165);
        table.getColumnModel().getColumn(5).setPreferredWidth(225);
        table.getColumnModel().getColumn(5).setCellRenderer(new DualActionRenderer("Editar", "Excluir", false));

        List<Saida> visible = new ArrayList<>();
        JLabel totalValue = TelaLivroCaixa.title(TelaLivroCaixa.money(BigDecimal.ZERO), 22);
        totalValue.setForeground(Color.WHITE);
        Runnable refresh = () -> {
            LocalDate from = parseDateOr(start.getText(), TelaLivroCaixa.PERIODO_MIN);
            LocalDate to = parseDateOr(end.getText(), TelaLivroCaixa.PERIODO_MAX);
            List<Saida> loaded;
            try {
                loaded = frame.ctx.saidas.listarPorPeriodo(from, to);
            } catch (RuntimeException exception) {
                TelaLivroCaixa.error(frame, TelaLivroCaixa.mensagemDe(exception));
                return;
            }
            visible.clear();
            model.setRowCount(0);
            BigDecimal[] total = {BigDecimal.ZERO};
            loaded.stream()
                    .filter(x -> TelasOperacionais.combina(type, nomeDoTipo(x)))
                    .filter(x -> TelasOperacionais.combina(employee, nomeDoAutor(x)))
                    .forEach(x -> {
                        visible.add(x);
                        total[0] = total[0].add(x.getValor());
                        model.addRow(new Object[]{String.format("%03d", x.getId()), TelaLivroCaixa.fmt(x.getData()),
                                nomeDoTipo(x), nomeDoAutor(x), TelaLivroCaixa.money(x.getValor()), ""});
                    });
            totalValue.setText(TelaLivroCaixa.money(total[0]));
        };
        apply.addActionListener(e -> refresh.run());
        clear.addActionListener(e -> {
            start.setText(TelaLivroCaixa.fmt(TelaLivroCaixa.inicioDoMes()));
            end.setText(TelaLivroCaixa.fmt(TelaLivroCaixa.fimDoMes()));
            type.setSelectedItem(null);
            employee.setSelectedItem(null);
            refresh.run();
        });
        ComponentesVisuais.onClick(table, event -> {
            int viewRow = table.rowAtPoint(event.getPoint());
            int col = table.columnAtPoint(event.getPoint());
            if (viewRow < 0 || col != 5) return;
            int row = table.convertRowIndexToModel(viewRow);
            if (row >= visible.size()) return;
            Saida item = visible.get(row);
            int action = actionIndex(table, viewRow, col, event);
            if (action == 0) {
                frame.expenseDialog(item);
            } else if (action == 1 && TelaLivroCaixa.confirm(frame,
                    "Excluir a saída \"" + nomeDoTipo(item) + "\" de "
                            + TelaLivroCaixa.money(item.getValor()) + "?")) {
                try {
                    frame.ctx.saidas.excluirSaida(item.getId());
                    refresh.run();
                } catch (RuntimeException exception) {
                    TelaLivroCaixa.error(frame, TelaLivroCaixa.mensagemDe(exception));
                }
            }
        });

        refresh.run();
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(new LineBorder(ComponentesVisuais.LINE));
        surface.add(scroll);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        footer.setOpaque(false);
        ComponentesVisuais.RoundPanel totalBox = new ComponentesVisuais.RoundPanel(13).fill(new Color(244, 248, 255)).shadow(false);
        totalBox.setLayout(new BorderLayout());
        totalBox.setBorder(new EmptyBorder(5, 18, 5, 5));
        JLabel totalLabel = TelaLivroCaixa.title("Total do período", 18);
        totalLabel.setBorder(new EmptyBorder(0, 0, 0, 20));
        totalBox.add(totalLabel);
        ComponentesVisuais.RoundPanel blue = new ComponentesVisuais.RoundPanel(11).fill(new Color(25, 68, 210)).line(null).shadow(false);
        blue.setBorder(new EmptyBorder(8, 20, 8, 20));
        blue.add(totalValue);
        totalBox.add(blue, BorderLayout.EAST);
        footer.add(totalBox);
        surface.add(footer, BorderLayout.SOUTH);

        page.add(surface);
        return page;
    }

    private static ComponentesVisuais.RoundPanel financialCard(String label, String value, Color color, Color fill, String icon) {
        ComponentesVisuais.RoundPanel card = new ComponentesVisuais.RoundPanel(15).fill(fill)
                .line(new Color(color.getRed(), color.getGreen(), color.getBlue(), 105)).shadow(false);
        card.setLayout(new BorderLayout(14, 0));
        card.setBorder(new EmptyBorder(17, 22, 17, 22));
        JLabel glyph = new JLabel(ComponentesVisuais.vectorIcon(icon, 48, color));
        glyph.setBorder(new EmptyBorder(0, 0, 0, 18));
        card.add(glyph, BorderLayout.WEST);
        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        text.add(TelaLivroCaixa.title(label, 20));
        text.add(Box.createVerticalStrut(8));
        JLabel amount = TelaLivroCaixa.title(value, 28);
        amount.setForeground(color);
        text.add(amount);
        card.add(text);
        return card;
    }

    private static GridBagConstraints constraints() {
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridy = 0;
        gc.weighty = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.anchor = GridBagConstraints.WEST;
        return gc;
    }

    private static void addFilter(JPanel target, GridBagConstraints base, int x, String label,
                                  JComponent field, double weight) {
        GridBagConstraints gc = (GridBagConstraints) base.clone();
        gc.gridx = x;
        gc.weightx = weight;
        gc.insets = new Insets(0, x == 0 ? 0 : 8, 0, 0);
        JPanel box = new JPanel(new BorderLayout(0, 4));
        box.setOpaque(false);
        JLabel l = new JLabel(label);
        l.setFont(new Font("Segoe UI", Font.BOLD, 15));
        box.add(l, BorderLayout.NORTH);
        field.setPreferredSize(new Dimension(150, 44));
        box.add(field);
        target.add(box, gc);
    }

    private static String nomeDoTipo(Saida saida) {
        return saida.getTipoSaida() == null ? "—" : saida.getTipoSaida().getDescricao();
    }

    private static String nomeDoAutor(Saida saida) {
        return saida.getFuncionario() == null ? "—" : saida.getFuncionario().getNome();
    }

    /** Administrador filtra por qualquer funcionário; a Recepcionista só enxerga as próprias saídas. */
    private static List<String> nomesDeFuncionarios(TelaLivroCaixa.JanelaPrincipal frame) {
        try {
            return frame.ctx.funcionarios.listar().stream().map(Funcionario::getNome).toList();
        } catch (AcessoNegadoException exception) {
            return List.of(frame.employee);
        }
    }

    private static LocalDate parseDateOr(String value, LocalDate fallback) {
        try {
            return TelaLivroCaixa.parseDate(value);
        } catch (Exception e) {
            return fallback;
        }
    }

    /** Situação exibida: Cancelada, Pago, Vencido, Parcial (já recebeu algo) ou Em Aberto. */
    static String installmentStatus(Parcela x) {
        if (x.isCancelada()) return "Cancelada";
        if (x.isPaga()) return "Pago";
        if (x.isAtrasada(LocalDate.now())) return "Vencido";
        return x.getValorAbatido().signum() > 0 ? "Parcial" : "Em Aberto";
    }

    private static int idDaFatura(Parcela x) {
        return x.getFatura() == null || x.getFatura().getId() == null ? 0 : x.getFatura().getId();
    }

    /** Mantém a área clicável exatamente sobre os dois botões desenhados pelo renderer. */
    private static int actionIndex(JTable table, int viewRow, int column, MouseEvent event) {
        Rectangle cell = table.getCellRect(viewRow, column, true);
        TableCellRenderer renderer = table.getCellRenderer(viewRow, column);
        Component rendered = renderer.getTableCellRendererComponent(
                table, table.getValueAt(viewRow, column), false, false, viewRow, column);
        if (!(rendered instanceof Container container)) return -1;
        container.setBounds(0, 0, cell.width, cell.height);
        container.doLayout();
        Point point = new Point(event.getX() - cell.x, event.getY() - cell.y);
        int action = 0;
        for (Component component : container.getComponents()) {
            if (!(component instanceof AbstractButton)) continue;
            if (component.getBounds().contains(point)) return action;
            action++;
        }
        return -1;
    }

    private static final class DualActionRenderer implements TableCellRenderer {
        private final String first, second;
        private final boolean primaryFirst;

        DualActionRenderer(String first, String second, boolean primaryFirst) {
            this.first = first;
            this.second = second;
            this.primaryFirst = primaryFirst;
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focus,
                                                       int row, int column) {
            JPanel p = new JPanel(new GridBagLayout());
            p.setBorder(new EmptyBorder(4, 7, 4, 7));
            p.setOpaque(true);
            p.setBackground(selected ? table.getSelectionBackground()
                    : (row & 1) == 0 ? Color.WHITE : new Color(249, 251, 255));
            String state = primaryFirst && table.getColumnCount() > 5
                    ? String.valueOf(table.getValueAt(row, 5)) : "";
            boolean paid = "Pago".equals(state);
            boolean cancelled = "Cancelada".equals(state);
            String firstLabel = cancelled ? "Cancelada" : paid ? "Ver pagamentos" : first;
            JButton a = cancelled ? ComponentesVisuais.secondary(firstLabel, "close")
                    : primaryFirst && !paid ? ComponentesVisuais.primary(firstLabel, "wallet")
                    : ComponentesVisuais.secondary(firstLabel, primaryFirst ? "wallet" : "edit");
            a.setEnabled(!cancelled);
            JButton b = primaryFirst ? ComponentesVisuais.secondary(second, "document")
                    : new ComponentesVisuais.RoundButton(second, ComponentesVisuais.vectorIcon("trash", 16, ComponentesVisuais.RED),
                    new Color(255, 235, 237), ComponentesVisuais.RED);
            a.setFont(new Font("Segoe UI", Font.BOLD, 12));
            b.setFont(new Font("Segoe UI", Font.BOLD, 12));
            a.setBorder(new EmptyBorder(5, 9, 5, 9));
            b.setBorder(new EmptyBorder(5, 9, 5, 9));
            ComponentesVisuais.addActionPair(p, a, b);
            return p;
        }
    }
}
