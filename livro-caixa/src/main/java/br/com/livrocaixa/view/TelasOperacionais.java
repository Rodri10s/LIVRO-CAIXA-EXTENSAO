package br.com.livrocaixa.view;

import br.com.livrocaixa.model.Cliente;
import br.com.livrocaixa.model.Consulta;
import br.com.livrocaixa.model.Funcionario;
import br.com.livrocaixa.model.TipoConsulta;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumnModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/** Telas de listagem desenhadas individualmente conforme os protótipos 02 e 04. */
final class TelasOperacionais {
    private static final Color FILTER_BG = new Color(242, 247, 255);
    private static final Color HEADER_BG = new Color(225, 235, 249);

    private TelasOperacionais() {}

    static JComponent buildClients(TelaLivroCaixa.JanelaPrincipal frame) {
        JPanel root = TelaLivroCaixa.page();
        root.setBorder(new EmptyBorder(18, 18, 18, 18));

        JPanel north = new JPanel(new BorderLayout(0, 16));
        north.setOpaque(false);
        north.add(TelaLivroCaixa.title("Cadastro de clientes", 28), BorderLayout.NORTH);

        ComponentesVisuais.RoundPanel filters = new ComponentesVisuais.RoundPanel(15).fill(FILTER_BG).shadow(false);
        filters.setLayout(new GridBagLayout());
        filters.setBorder(new EmptyBorder(17, 20, 17, 20));
        GridBagConstraints g = baseGrid();

        JLabel filterLabel = TelaLivroCaixa.title("Nome ou CPF", 18);
        g.gridx = 0; g.weightx = 0; g.insets = new Insets(0, 0, 0, 14);
        filters.add(filterLabel, g);

        JTextField search = TelaLivroCaixa.modernField("");
        search.setPreferredSize(new Dimension(370, 48));
        g.gridx = 1; g.weightx = 1; g.fill = GridBagConstraints.HORIZONTAL; g.insets = new Insets(0, 0, 0, 16);
        filters.add(search, g);

        JButton find = primary("Buscar", "search");
        JButton clear = secondary("Limpar", "clear");
        JButton add = primary("Novo cliente", "user");
        dimension(find, 160, 52); dimension(clear, 150, 52); dimension(add, 220, 52);
        g.weightx = 0; g.fill = GridBagConstraints.NONE; g.insets = new Insets(0, 0, 0, 12);
        g.gridx = 2; filters.add(find, g);
        g.gridx = 3; filters.add(clear, g);
        g.gridx = 4; g.insets = new Insets(0, 0, 0, 0); filters.add(add, g);
        north.add(filters);
        root.add(north, BorderLayout.NORTH);

        List<Cliente> source = new ArrayList<>(frame.ctx.clientes.listar());
        source.sort(Comparator.comparingInt(Cliente::getId));
        DefaultTableModel model = ComponentesVisuais.readOnlyModel("Código", "Nome", "CPF", "Ações");
        for (Cliente c : source) model.addRow(new Object[]{String.format("%03d", c.getId()), c.getNome(), c.getCpf(), ""});

        JTable table = ComponentesVisuais.modernTable(model);
        table.setRowHeight(62);
        table.getTableHeader().setPreferredSize(new Dimension(0, 54));
        table.getColumnModel().getColumn(3).setCellRenderer(new ActionRenderer(ActionKind.CLIENT));
        setWidths(table.getColumnModel(), new int[]{130, 360, 310, 340});

        TableRowSorter<DefaultTableModel> sorter = castSorter(table);
        Runnable applyFilter = () -> {
            // Nome (sem diferenciar acentos/caixa) ou CPF, com ou sem pontos e traço.
            String query = Campos.normalizar(search.getText());
            String queryDigits = Campos.apenasDigitos(search.getText());
            sorter.setRowFilter(query.isBlank() ? null : new RowFilter<>() {
                @Override public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> entry) {
                    if (Campos.normalizar(String.valueOf(entry.getValue(1))).contains(query)) return true;
                    String cpf = String.valueOf(entry.getValue(2));
                    return cpf.toLowerCase().contains(query)
                            || (!queryDigits.isEmpty() && Campos.apenasDigitos(cpf).contains(queryDigits));
                }
            });
        };
        find.addActionListener(e -> applyFilter.run());
        search.addActionListener(e -> applyFilter.run());
        clear.addActionListener(e -> { search.setText(""); applyFilter.run(); });
        add.addActionListener(e -> frame.clientDialog(null));

        ComponentesVisuais.onClick(table, e -> {
            int viewRow = table.rowAtPoint(e.getPoint()), col = table.columnAtPoint(e.getPoint());
            if (viewRow < 0 || col != 3) return;
            int row = table.convertRowIndexToModel(viewRow);
            int id = Integer.parseInt(String.valueOf(model.getValueAt(row, 0)));
            Cliente client = source.stream().filter(c -> c.getId() == id).findFirst().orElse(null);
            if (client == null) return;
            Rectangle cell = table.getCellRect(viewRow, col, true);
            if (e.getX() - cell.x < cell.width / 2) frame.clientDialog(client);
            else if (TelaLivroCaixa.confirm(frame, "Excluir o cliente \"" + client.getNome() + "\"?")) {
                try {
                    frame.ctx.clientes.excluir(client.getId());
                    frame.showPage("Clientes");
                } catch (RuntimeException exception) {
                    TelaLivroCaixa.error(frame, TelaLivroCaixa.mensagemDe(exception));
                }
            }
        });

        ComponentesVisuais.RoundPanel tableCard = new ComponentesVisuais.RoundPanel(15).fill(Color.WHITE).shadow(false);
        tableCard.setLayout(new BorderLayout());
        tableCard.setBorder(new EmptyBorder(0, 0, 0, 0));
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(new LineBorder(ComponentesVisuais.LINE));
        tableCard.add(scroll);
        JLabel footer = new JLabel(source.size() + " clientes cadastrados");
        footer.setFont(new Font("Segoe UI", Font.BOLD, 18));
        footer.setForeground(ComponentesVisuais.INK);
        footer.setOpaque(true); footer.setBackground(HEADER_BG); footer.setBorder(new EmptyBorder(13, 18, 13, 18));
        tableCard.add(footer, BorderLayout.SOUTH);
        JPanel holder = new JPanel(new BorderLayout()); holder.setOpaque(false); holder.setBorder(new EmptyBorder(16, 0, 0, 0)); holder.add(tableCard);
        root.add(holder);
        return root;
    }

    static JComponent buildAppointments(TelaLivroCaixa.JanelaPrincipal frame) {
        JPanel root = TelaLivroCaixa.page();
        root.setBorder(new EmptyBorder(18, 18, 18, 18));

        JPanel upper = new JPanel(new BorderLayout(0, 16)); upper.setOpaque(false);
        ComponentesVisuais.RoundPanel filters = new ComponentesVisuais.RoundPanel(15).fill(FILTER_BG).shadow(false);
        filters.setLayout(new GridBagLayout()); filters.setBorder(new EmptyBorder(17, 18, 17, 18));
        GridBagConstraints g = baseGrid();

        JTextField initial = TelaLivroCaixa.dateField(TelaLivroCaixa.fmt(TelaLivroCaixa.inicioDoMes()));
        JTextField end = TelaLivroCaixa.dateField(TelaLivroCaixa.fmt(TelaLivroCaixa.fimDoMes()));
        Campos.CampoBusca<String> client = nomes(frame.ctx.clientes.listar().stream().map(Cliente::getNome).toList());
        Campos.CampoBusca<String> type = nomes(frame.ctx.tiposConsulta.listar().stream().map(TipoConsulta::getDescricao).toList());
        Campos.CampoBusca<String> employee = nomes(frame.ctx.funcionarios.listar().stream().map(Funcionario::getNome).toList());
        Component[] controls = {dateField(initial), dateField(end), client, type, employee};
        String[] labels = {"Data inicial", "Data final", "Cliente", "Tipo de consulta", "Funcionário"};
        double[] weights = {.9, .9, 1.0, 1.05, 1.1};
        for (int i = 0; i < labels.length; i++) {
            g.gridx = i; g.gridy = 0; g.weightx = weights[i]; g.fill = GridBagConstraints.HORIZONTAL;
            g.insets = new Insets(0, 0, 7, i == labels.length - 1 ? 0 : 16);
            filters.add(TelaLivroCaixa.title(labels[i], 17), g);
            g.gridy = 1; g.insets = new Insets(0, 0, 0, i == labels.length - 1 ? 0 : 16);
            controls[i].setPreferredSize(new Dimension(190, 48)); filters.add(controls[i], g);
        }
        JButton apply = primary("Aplicar filtros", "filter"); JButton clear = secondary("Limpar", "clear");
        dimension(apply, 220, 54); dimension(clear, 165, 54);
        g.gridy = 2; g.gridx = 0; g.gridwidth = 1; g.weightx = 0; g.fill = GridBagConstraints.NONE; g.anchor = GridBagConstraints.WEST; g.insets = new Insets(18, 0, 0, 12);
        filters.add(apply, g); g.gridx = 1; g.insets = new Insets(18, 0, 0, 0); filters.add(clear, g);
        upper.add(filters, BorderLayout.NORTH);
        JPanel createBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0)); createBar.setOpaque(false);
        JButton create = primary("Nova consulta", "newDocument"); dimension(create, 260, 56); create.addActionListener(e -> frame.novaConsulta()); createBar.add(create);
        upper.add(createBar);
        root.add(upper, BorderLayout.NORTH);

        // O período é filtrado no Controller; cliente, tipo e funcionário filtram as linhas já carregadas.
        List<Consulta> source = new ArrayList<>();
        DefaultTableModel model = ComponentesVisuais.readOnlyModel(
                "Código", "Data", "Cliente", "Tipo", "Funcionário", "Ações");
        Runnable reload = () -> {
            LocalDate from = safeDate(initial.getText(), TelaLivroCaixa.PERIODO_MIN);
            LocalDate to = safeDate(end.getText(), TelaLivroCaixa.PERIODO_MAX);
            try {
                List<Consulta> loaded = frame.ctx.consultas.listarPorPeriodo(from, to);
                source.clear();
                source.addAll(loaded);
                model.setRowCount(0);
                for (Consulta c : source) {
                    model.addRow(new Object[]{c.getId(), TelaLivroCaixa.fmt(c.getData()), c.getCliente().getNome(),
                            c.getTipoConsulta().getDescricao(), c.getFuncionario().getNome(), ""});
                }
            } catch (RuntimeException exception) {
                TelaLivroCaixa.error(frame, TelaLivroCaixa.mensagemDe(exception));
            }
        };
        JTable table = ComponentesVisuais.modernTable(model); table.setRowHeight(62); table.getTableHeader().setPreferredSize(new Dimension(0, 54));
        table.getColumnModel().getColumn(5).setCellRenderer(new ActionRenderer(ActionKind.APPOINTMENT));
        setWidths(table.getColumnModel(), new int[]{105, 145, 225, 250, 215, 340});
        TableRowSorter<DefaultTableModel> sorter = castSorter(table);
        Runnable applyFilters = () -> {
            reload.run();
            sorter.setRowFilter(new RowFilter<>() {
                @Override public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> entry) {
                    return combina(client, String.valueOf(entry.getValue(2)))
                            && combina(type, String.valueOf(entry.getValue(3)))
                            && combina(employee, String.valueOf(entry.getValue(4)));
                }
            });
        };
        apply.addActionListener(e -> applyFilters.run());
        clear.addActionListener(e -> {
            initial.setText(TelaLivroCaixa.fmt(TelaLivroCaixa.inicioDoMes()));
            end.setText(TelaLivroCaixa.fmt(TelaLivroCaixa.fimDoMes()));
            client.setSelectedItem(null);
            type.setSelectedItem(null);
            employee.setSelectedItem(null);
            sorter.setRowFilter(null);
            reload.run();
        });
        reload.run();
        ComponentesVisuais.onClick(table, e -> {
            int viewRow = table.rowAtPoint(e.getPoint()), col = table.columnAtPoint(e.getPoint());
            if (viewRow < 0 || col != 5) return;
            int row = table.convertRowIndexToModel(viewRow);
            int id = Integer.parseInt(String.valueOf(model.getValueAt(row, 0)));
            Consulta consulta = source.stream().filter(a -> a.getId() == id).findFirst().orElse(null);
            if (consulta == null) return;
            // Consulta faturada só pode ser visualizada (sem editar nem excluir).
            Rectangle cell = table.getCellRect(viewRow, col, true);
            if (e.getX() - cell.x < cell.width / 2) TelaDetalheConsulta.abrir(frame, consulta);
            else TelaFaturamento.showFatura(frame, consulta);
        });
        ComponentesVisuais.RoundPanel tableCard = new ComponentesVisuais.RoundPanel(15).fill(Color.WHITE).shadow(false); tableCard.setLayout(new BorderLayout());
        JScrollPane scroll = new JScrollPane(table); scroll.setBorder(new LineBorder(ComponentesVisuais.LINE)); tableCard.add(scroll);
        JPanel holder = new JPanel(new BorderLayout()); holder.setOpaque(false); holder.setBorder(new EmptyBorder(16, 0, 0, 0)); holder.add(tableCard);
        root.add(holder);
        return root;
    }

    private static GridBagConstraints baseGrid() {
        GridBagConstraints g = new GridBagConstraints(); g.gridy = 0; g.anchor = GridBagConstraints.CENTER;
        return g;
    }

    /** Campo de data com o ícone de calendário dentro da borda arredondada. */
    private static JPanel dateField(JTextField field) {
        JLabel icon = new JLabel(ComponentesVisuais.vectorIcon("calendar", 22, ComponentesVisuais.INK), SwingConstants.CENTER);
        icon.setBorder(new EmptyBorder(0, 0, 0, 6));
        return Campos.comAdorno(field, icon, 44);
    }

    /** Caixa de busca de nomes: em branco = todos; digitar sem escolher também filtra (contém, sem acentos). */
    static Campos.CampoBusca<String> nomes(List<String> values) {
        Campos.CampoBusca<String> box = TelaLivroCaixa.searchBox(values.stream().distinct().toList(), v -> v);
        box.setDica("Todos");
        return box;
    }

    /** Aplica a regra de um filtro de nome a um valor de linha. */
    static boolean combina(Campos.CampoBusca<String> filtro, String valor) {
        if (filtro.getSelectedItem() != null) return filtro.getSelectedItem().equals(valor);
        String digitado = Campos.normalizar(filtro.getTexto());
        return digitado.isEmpty() || Campos.normalizar(valor).contains(digitado);
    }

    private static LocalDate safeDate(String value, LocalDate fallback) {
        try {
            return TelaLivroCaixa.parseDate(value);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    @SuppressWarnings("unchecked")
    private static TableRowSorter<DefaultTableModel> castSorter(JTable table) {
        return (TableRowSorter<DefaultTableModel>) table.getRowSorter();
    }

    private static JButton primary(String text, String icon) {
        return new ComponentesVisuais.RoundButton(text, listIcon(icon, 22, Color.WHITE), ComponentesVisuais.BLUE, Color.WHITE);
    }

    private static JButton secondary(String text, String icon) {
        return new ComponentesVisuais.RoundButton(text, listIcon(icon, 21, ComponentesVisuais.INK),
                new Color(233, 240, 250), ComponentesVisuais.INK);
    }

    private static Icon listIcon(String name, int size, Color color) {
        String sharedName = switch (name) {
            case "clear" -> "close";
            case "newDocument" -> "document";
            default -> name;
        };
        return ComponentesVisuais.vectorIcon(sharedName, size, color);
    }
    private static void dimension(JComponent c, int width, int height) {Dimension d = new Dimension(width, height); c.setPreferredSize(d); c.setMinimumSize(d);}
    private static void setWidths(TableColumnModel columns, int[] widths) {for(int i=0;i<widths.length;i++) columns.getColumn(i).setPreferredWidth(widths[i]);}

    private enum ActionKind { CLIENT, APPOINTMENT }
    private static final class ActionRenderer implements TableCellRenderer {
        private final ActionKind kind;
        ActionRenderer(ActionKind kind) {this.kind = kind;}
        @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focus, int row, int column) {
            JPanel panel = new JPanel(new GridBagLayout()); panel.setBorder(new EmptyBorder(7, 12, 7, 12)); panel.setOpaque(true);
            panel.setBackground(selected ? table.getSelectionBackground() : (row & 1) == 0 ? Color.WHITE : new Color(249, 251, 255));
            Color editColor = kind == ActionKind.CLIENT ? ComponentesVisuais.BLUE : ComponentesVisuais.INK;
            if (kind == ActionKind.APPOINTMENT) {
                // Metade esquerda: detalhes (somente leitura, com as observações); metade direita: fatura.
                JButton details = new ComponentesVisuais.RoundButton("Detalhes", ComponentesVisuais.vectorIcon("info", 17, ComponentesVisuais.BLUE),
                        new Color(231, 240, 252), ComponentesVisuais.BLUE);
                JButton view = new ComponentesVisuais.RoundButton("Ver fatura", ComponentesVisuais.vectorIcon("document", 17, Color.WHITE),
                        ComponentesVisuais.BLUE, Color.WHITE);
                for (JButton b : new JButton[]{details, view}) {
                    b.setFont(new Font("Segoe UI", Font.BOLD, 14));
                    b.setBorder(new EmptyBorder(6, 10, 6, 10));
                }
                ComponentesVisuais.addActionPair(panel, details, view);
                return panel;
            }
            JButton first = new ComponentesVisuais.RoundButton(kind == ActionKind.CLIENT ? "Cadastro" : "Editar", ComponentesVisuais.vectorIcon(kind == ActionKind.CLIENT ? "user" : "edit", 17, editColor),
                    new Color(231, 240, 252), editColor);
            JButton second = new ComponentesVisuais.RoundButton("Excluir", ComponentesVisuais.vectorIcon("trash", 17, ComponentesVisuais.RED), new Color(255, 230, 232), ComponentesVisuais.RED);
            first.setFont(new Font("Segoe UI", Font.BOLD, 14));
            second.setFont(new Font("Segoe UI", Font.BOLD, 14));
            first.setBorder(new EmptyBorder(6, 10, 6, 10));
            second.setBorder(new EmptyBorder(6, 10, 6, 10));
            ComponentesVisuais.addActionPair(panel, first, second);
            return panel;
        }
    }
}
