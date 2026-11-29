package br.com.livrocaixa.view;

import br.com.livrocaixa.controller.dto.RecebimentoInicial;
import br.com.livrocaixa.exception.ValidacaoException;
import br.com.livrocaixa.model.Consulta;
import br.com.livrocaixa.model.FormaPagamento;
import br.com.livrocaixa.model.Parcela;
import br.com.livrocaixa.model.TipoParcela;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellRenderer;
import java.awt.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Tela de faturamento da consulta, à vista ou a prazo (somente parcelas mensais).
 * A View só monta a interface e lê os campos: as parcelas são geradas e validadas pelos
 * Controllers, e a consulta, a fatura e os recebimentos informados são gravados juntos ao confirmar.
 */
final class TelaFaturamento {
    private TelaFaturamento() {}

    static void show(TelaLivroCaixa.JanelaPrincipal frame, RascunhoConsulta rascunho) {
        frame.showCustom("Consultas", montar(frame, rascunho));
    }

    /** Monta a tela de faturamento (separada de {@link #show} para permitir testes sem janela). */
    static JPanel montar(TelaLivroCaixa.JanelaPrincipal frame, RascunhoConsulta rascunho) {
        JPanel page = TelaLivroCaixa.page();
        ComponentesVisuais.RoundPanel surface = new ComponentesVisuais.RoundPanel(17)
                .fill(new Color(252, 253, 255))
                .line(new Color(174, 198, 234))
                .shadow(false);
        surface.setLayout(new BorderLayout(0, 12));
        surface.setBorder(new EmptyBorder(14, 18, 14, 18));

        JPanel top = new JPanel(new BorderLayout(0, 12));
        top.setOpaque(false);
        top.add(TelaLivroCaixa.title("Faturamento da consulta", 41), BorderLayout.NORTH);
        top.add(invoiceBanner(rascunho));
        surface.add(top, BorderLayout.NORTH);

        JLabel informed = summaryValue(TelaLivroCaixa.money(BigDecimal.ZERO), ComponentesVisuais.INK, 22);
        JLabel remaining = summaryValue(TelaLivroCaixa.money(rascunho.valor()), ComponentesVisuais.INK, 24);
        JComponent summary = summaryPanel(rascunho.valor(), informed, remaining);

        JPanel left = new JPanel(new BorderLayout(0, 10));
        left.setOpaque(false);
        JLabel typeTitle = TelaLivroCaixa.title("Tipo de pagamento", 25);
        left.add(typeTitle, BorderLayout.NORTH);

        JPanel leftBody = new JPanel(new BorderLayout(0, 12));
        leftBody.setOpaque(false);
        JPanel segmented = new JPanel(new GridLayout(1, 2));
        segmented.setOpaque(false);
        ComponentesVisuais.SegmentToggle cash = new ComponentesVisuais.SegmentToggle("À vista", 21);
        ComponentesVisuais.SegmentToggle term = new ComponentesVisuais.SegmentToggle("À prazo", 21);
        ButtonGroup group = new ButtonGroup();
        group.add(cash); group.add(term); cash.setSelected(true);
        segmented.add(cash); segmented.add(term);
        segmented.setPreferredSize(new Dimension(0, 50));
        leftBody.add(segmented, BorderLayout.NORTH);

        // CardLayout alterna os dois formulários sem trocar a tela inteira.
        CardLayout modes = new CardLayout();
        JPanel cards = new JPanel(modes);
        cards.setOpaque(false);

        // Recebimentos informados na hora (à vista); a lista acompanha as linhas da tabela.
        List<RecebimentoInicial> recebimentos = new ArrayList<>();
        DefaultTableModel cashModel = ComponentesVisuais.readOnlyModel(
                new Object[][]{}, "Forma de pagamento", "Valor", "Ação");
        JTable cashTable = prominentTable(cashModel);
        cashTable.getColumnModel().getColumn(0).setPreferredWidth(330);
        cashTable.getColumnModel().getColumn(1).setPreferredWidth(235);
        cashTable.getColumnModel().getColumn(2).setPreferredWidth(155);
        cashTable.getColumnModel().getColumn(2).setCellRenderer(new RemoveRenderer());
        JPanel cashPanel = new JPanel();
        cashPanel.setOpaque(false);
        cashPanel.setLayout(new BoxLayout(cashPanel, BoxLayout.Y_AXIS));
        JLabel formsTitle = TelaLivroCaixa.title("Recebimento na hora (opcional)", 25);
        formsTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        cashPanel.add(formsTitle);
        cashPanel.add(Box.createVerticalStrut(9));
        JScrollPane cashScroll = new JScrollPane(cashTable);
        cashScroll.setBorder(new LineBorder(new Color(146, 177, 224), 1, true));
        cashScroll.setAlignmentX(Component.LEFT_ALIGNMENT);
        Dimension tableSize = new Dimension(Integer.MAX_VALUE, 154);
        cashScroll.setPreferredSize(tableSize);
        cashScroll.setMaximumSize(tableSize);
        cashScroll.setMinimumSize(new Dimension(200, 154));
        cashPanel.add(cashScroll);
        cashPanel.add(Box.createVerticalStrut(12));

        Campos.CampoBusca<FormaPagamento> cashMethod = TelaLivroCaixa.searchBox(
                frame.ctx.formasPagamento.listar(), FormaPagamento::getDescricao);
        cashMethod.setDica("Digite a forma de pagamento");
        Campos.CampoMonetario cashValue = TelaLivroCaixa.moneyField(rascunho.valor());
        JButton addMethod = new ComponentesVisuais.RoundButton("Adicionar", ComponentesVisuais.vectorIcon("plus", 22, Color.WHITE), ComponentesVisuais.BLUE, Color.WHITE);
        addMethod.setFont(new Font("Segoe UI", Font.BOLD, 17));
        addMethod.setPreferredSize(new Dimension(165, 46));
        ComponentesVisuais.RoundPanel addPayment = new ComponentesVisuais.RoundPanel(12).fill(new Color(242, 247, 255)).shadow(false);
        addPayment.setLayout(new BorderLayout(12, 0));
        addPayment.setBorder(new EmptyBorder(10, 12, 10, 12));
        addPayment.setAlignmentX(Component.LEFT_ALIGNMENT);
        addPayment.setMaximumSize(new Dimension(Integer.MAX_VALUE, 96));
        JPanel addFields = new JPanel(new GridLayout(1, 2, 12, 0));
        addFields.setOpaque(false);
        addFields.add(fieldBlock("Forma de pagamento", cashMethod));
        addFields.add(fieldBlock("Valor", cashValue));
        addPayment.add(addFields);
        addPayment.add(addMethod, BorderLayout.EAST);
        cashPanel.add(addPayment);
        cards.add(cashPanel, "cash");

        TermComponents termComponents = termPanel(frame, rascunho);
        cards.add(termComponents.panel, "term");
        leftBody.add(cards);
        left.add(leftBody);

        JPanel mainRow = new JPanel(new BorderLayout(18, 0));
        mainRow.setOpaque(false);
        mainRow.add(left, BorderLayout.CENTER);
        JPanel summarySlot = new JPanel(new BorderLayout());
        summarySlot.setOpaque(false);
        summarySlot.setPreferredSize(new Dimension(400, 0));
        summarySlot.setMinimumSize(new Dimension(340, 0));
        summarySlot.add(summary, BorderLayout.NORTH);
        mainRow.add(summarySlot, BorderLayout.EAST);

        JLabel infoMessage = new JLabel();
        infoMessage.setFont(new Font("Segoe UI", Font.PLAIN, 18));
        infoMessage.setForeground(new Color(20, 38, 70));

        // Tudo entre o cabeçalho e os botões rola na vertical: a tela se adapta a qualquer tamanho de monitor.
        Campos.PainelRolavel middle = new Campos.PainelRolavel(new BorderLayout(0, 12));
        middle.add(mainRow);
        middle.add(infoBar(infoMessage), BorderLayout.SOUTH);
        surface.add(Campos.rolagemVertical(middle));

        // Recalcula o resumo quando um recebimento é adicionado ou removido.
        Runnable refreshCash = () -> {
            BigDecimal total = BigDecimal.ZERO;
            for (RecebimentoInicial item : recebimentos) total = total.add(item.valor());
            informed.setText(TelaLivroCaixa.money(total));
            BigDecimal rest = rascunho.valor().subtract(total);
            remaining.setText(TelaLivroCaixa.money(rest));
            remaining.setForeground(rest.signum() == 0 ? new Color(6, 128, 28) : ComponentesVisuais.INK);
            cashValue.setValor(rest.signum() > 0 ? rest : BigDecimal.ZERO);
        };
        ComponentesVisuais.onClick(cashTable, event -> {
            int row = cashTable.rowAtPoint(event.getPoint());
            int col = cashTable.columnAtPoint(event.getPoint());
            if (row >= 0 && col == 2) {
                int modelRow = cashTable.convertRowIndexToModel(row);
                cashModel.removeRow(modelRow);
                recebimentos.remove(modelRow);
                refreshCash.run();
            }
        });
        addMethod.addActionListener(e -> {
            try {
                BigDecimal value = cashValue.getValor();
                if (value.signum() <= 0) throw new ValidacaoException("Informe um valor maior que zero.");
                BigDecimal after = cashTotal(recebimentos).add(value);
                if (after.compareTo(rascunho.valor()) > 0) {
                    throw new ValidacaoException("O total informado não pode ultrapassar o valor da consulta.");
                }
                FormaPagamento forma = cashMethod.getSelectedItem();
                if (forma == null) throw new ValidacaoException("Escolha a forma de pagamento na lista.");
                recebimentos.add(new RecebimentoInicial(forma, value, rascunho.data()));
                cashModel.addRow(new Object[]{forma, TelaLivroCaixa.money(value), ""});
                refreshCash.run();
            } catch (RuntimeException ex) {
                TelaLivroCaixa.error(frame, ex instanceof ValidacaoException
                        ? ex.getMessage() : "Informe um valor válido.");
            }
        });
        cash.addActionListener(e -> {
            modes.show(cards, "cash");
            infoMessage.setText("A fatura à vista gera uma parcela única. O valor recebido acima entra no caixa; o saldo fica em aberto.");
            refreshCash.run();
        });
        term.addActionListener(e -> {
            modes.show(cards, "term");
            // As parcelas só são geradas ao clicar em "Gerar parcelas".
            refreshTermSummary(rascunho, termComponents.model, informed, remaining);
            infoMessage.setText("Parcelas mensais. Escolha valores iguais ou personalize vencimento e valor na tabela.");
        });
        termComponents.generate.addActionListener(e -> generateTermRows(frame, rascunho, termComponents, informed, remaining));
        termComponents.equal.addActionListener(e -> {
            if (termComponents.model.getRowCount() > 0) {
                termComponents.modeHint.setText("Valores calculados automaticamente.");
                generateTermRows(frame, rascunho, termComponents, informed, remaining);
                termComponents.model.fireTableDataChanged();
            }
        });
        termComponents.custom.addActionListener(e -> {
            if (termComponents.model.getRowCount() > 0) {
                termComponents.modeHint.setText("Edite vencimento e valor das parcelas na tabela.");
            }
            termComponents.model.fireTableDataChanged();
            refreshTermSummary(rascunho, termComponents.model, informed, remaining);
        });
        termComponents.model.addTableModelListener(e ->
                refreshTermSummary(rascunho, termComponents.model, informed, remaining));
        infoMessage.setText("A fatura à vista gera uma parcela única. O valor recebido acima entra no caixa; o saldo fica em aberto.");
        refreshCash.run();

        JPanel footer = new JPanel(new BorderLayout(0, 12));
        footer.setOpaque(false);
        footer.add(new JSeparator(), BorderLayout.NORTH);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        actions.setOpaque(false);
        JButton back = actionButton("Voltar", "back", false, 205);
        JButton save = actionButton("Salvar consulta e fatura", "save", true, 400);
        back.addActionListener(e -> TelasConsultas.showForm(frame, rascunho));
        save.addActionListener(e -> {
            try {
                if (cash.isSelected()) saveCashInvoice(frame, rascunho, recebimentos);
                else saveTermInvoice(frame, rascunho, termComponents);
                frame.showSuccessPage("Consulta e fatura registradas com sucesso", "Consultas");
            } catch (RuntimeException ex) {
                TelaLivroCaixa.error(frame, TelaLivroCaixa.mensagemDe(ex));
            }
        });
        actions.add(back); actions.add(save);
        footer.add(actions, BorderLayout.CENTER);
        surface.add(footer, BorderLayout.SOUTH);

        page.add(surface);
        return page;
    }

    private static JComponent invoiceBanner(RascunhoConsulta r) {
        ComponentesVisuais.RoundPanel banner = new ComponentesVisuais.RoundPanel(12).fill(new Color(229, 239, 255)).shadow(false);
        banner.setBorder(new EmptyBorder(12, 15, 12, 15));
        banner.setLayout(new GridLayout(1, 5));
        banner.add(bannerCell("Nova consulta", true));
        banner.add(bannerCell("Cliente:  " + r.cliente().getNome(), false));
        banner.add(bannerCell("Tipo:  " + r.tipo().getDescricao(), false));
        banner.add(bannerCell("Data:  " + TelaLivroCaixa.fmt(r.data()), false));
        banner.add(bannerCell("Valor total:  " + TelaLivroCaixa.money(r.valor()), false));
        banner.setPreferredSize(new Dimension(0, 60));
        return banner;
    }

    private static JLabel bannerCell(String text, boolean strong) {
        JLabel label = new JLabel(text, SwingConstants.CENTER);
        label.setFont(new Font("Segoe UI", strong ? Font.BOLD : Font.PLAIN, strong ? 21 : 17));
        label.setForeground(new Color(8, 22, 45));
        label.setBorder(new EmptyBorder(0, 6, 0, 6));
        return label;
    }

    private static JTable prominentTable(DefaultTableModel model) {
        JTable table = ComponentesVisuais.modernTable(model);
        table.setFont(new Font("Segoe UI", Font.PLAIN, 20));
        table.setRowHeight(50);
        table.getTableHeader().setPreferredSize(new Dimension(0, 50));
        table.getTableHeader().setDefaultRenderer(ComponentesVisuais.headerRenderer(20));
        return table;
    }

    private static JComponent summaryPanel(BigDecimal total, JLabel informed, JLabel remaining) {
        ComponentesVisuais.RoundPanel card = new ComponentesVisuais.RoundPanel(15)
                .fill(new Color(248, 250, 255))
                .line(new Color(142, 172, 220))
                .shadow(false);
        card.setPreferredSize(new Dimension(425, 286));
        card.setLayout(new BorderLayout());
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(new Color(225, 236, 252));
        header.setBorder(new EmptyBorder(12, 17, 12, 17));
        header.add(TelaLivroCaixa.title("Resumo", 30));
        card.add(header, BorderLayout.NORTH);
        JPanel rows = new JPanel();
        rows.setOpaque(false);
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        rows.setBorder(new EmptyBorder(9, 17, 12, 17));
        addSummaryLine(rows, "Valor da consulta", summaryValue(TelaLivroCaixa.money(total), ComponentesVisuais.INK, 22));
        addSummaryLine(rows, "Total informado", informed);
        addSummaryLine(rows, "Saldo restante", remaining);
        card.add(rows);
        return card;
    }

    private static void addSummaryLine(JPanel rows, String label, JLabel value) {
        JPanel line = new JPanel(new BorderLayout(10, 0));
        line.setOpaque(false);
        JLabel name = new JLabel(label);
        name.setFont(new Font("Segoe UI", label.startsWith("Saldo") ? Font.BOLD : Font.PLAIN, 20));
        line.add(name);
        line.add(value, BorderLayout.EAST);
        line.setMaximumSize(new Dimension(Integer.MAX_VALUE, 49));
        line.setAlignmentX(Component.LEFT_ALIGNMENT);
        rows.add(line);
        JSeparator separator = new JSeparator();
        separator.setAlignmentX(Component.LEFT_ALIGNMENT);
        separator.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        rows.add(separator);
    }

    private static JLabel summaryValue(String text, Color color, int size) {
        JLabel label = new JLabel(text);
        label.setFont(new Font("Segoe UI", Font.BOLD, size));
        label.setForeground(color);
        label.setHorizontalAlignment(SwingConstants.RIGHT);
        return label;
    }

    private static JComponent infoBar(JLabel text) {
        ComponentesVisuais.RoundPanel info = new ComponentesVisuais.RoundPanel(12).fill(new Color(228, 239, 255)).line(new Color(123, 167, 232)).shadow(false);
        info.setLayout(new BorderLayout(12, 0));
        info.setBorder(new EmptyBorder(10, 16, 10, 16));
        info.add(new JLabel(ComponentesVisuais.vectorIcon("info", 29, new Color(27, 100, 229))), BorderLayout.WEST);
        info.add(text);
        info.setPreferredSize(new Dimension(0, 50));
        return info;
    }

    private static TermComponents termPanel(TelaLivroCaixa.JanelaPrincipal frame, RascunhoConsulta rascunho) {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setOpaque(false);
        JPanel fields = new JPanel(new GridLayout(2, 3, 14, 8));
        fields.setOpaque(false);
        Campos.CampoMonetario entry = TelaLivroCaixa.moneyField(BigDecimal.ZERO);
        // Em branco = receber depois; escolhendo uma forma, a entrada é recebida já neste cadastro.
        Campos.CampoBusca<FormaPagamento> entryVia = TelaLivroCaixa.searchBox(
                frame.ctx.formasPagamento.listar(), FormaPagamento::getDescricao);
        entryVia.setDica("Receber depois");
        JTextField firstDue = TelaLivroCaixa.dateField(TelaLivroCaixa.fmt(rascunho.data().plusMonths(1)));
        JTextField count = largeField("");
        JTextField period = TelaLivroCaixa.modernField("Mensal");
        period.setEditable(false);
        period.setFocusable(false);
        JPanel valueMode = new JPanel(new GridLayout(1, 2));
        valueMode.setOpaque(false);
        ComponentesVisuais.SegmentToggle equal = new ComponentesVisuais.SegmentToggle("Iguais");
        ComponentesVisuais.SegmentToggle custom = new ComponentesVisuais.SegmentToggle("Manuais");
        equal.setFont(new Font("Segoe UI", Font.BOLD, 17));
        equal.setBorder(new EmptyBorder(5, 6, 5, 6));
        custom.setFont(new Font("Segoe UI", Font.BOLD, 17));
        custom.setBorder(new EmptyBorder(5, 6, 5, 6));
        ButtonGroup values = new ButtonGroup(); values.add(equal); values.add(custom); equal.setSelected(true);
        valueMode.add(equal); valueMode.add(custom);
        fields.add(fieldBlock("Entrada", entry));
        fields.add(fieldBlock("Entrada recebida via", entryVia));
        fields.add(fieldBlock("Primeiro vencimento", TelaLivroCaixa.dateFieldIcon(firstDue)));
        fields.add(fieldBlock("Número de parcelas", count));
        fields.add(fieldBlock("Periodicidade", period));
        fields.add(fieldBlock("Valores das parcelas", valueMode));
        panel.add(fields, BorderLayout.NORTH);
        DefaultTableModel model = ComponentesVisuais.editableModel(
                new String[]{"Parcela", "Tipo", "Vencimento", "Valor", "Status"},
                (firstValue, column) -> custom.isSelected() && (column == 2 || column == 3));
        JTable table = ComponentesVisuais.modernTable(model);
        table.setFont(new Font("Segoe UI", Font.PLAIN, 18));
        table.setRowHeight(40);
        table.getTableHeader().setPreferredSize(new Dimension(0, 42));
        table.getTableHeader().setDefaultRenderer(ComponentesVisuais.headerRenderer(18));
        table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(new LineBorder(new Color(146, 177, 224), 1, true));
        // Tabela alta o bastante para ver ao menos 6 parcelas; acima disso ela rola por dentro.
        scroll.setPreferredSize(new Dimension(0, 42 + 40 * 5 + 4));
        JButton generate = new ComponentesVisuais.RoundButton("Gerar parcelas", ComponentesVisuais.vectorIcon("chart", 23, Color.WHITE), ComponentesVisuais.BLUE, Color.WHITE);
        generate.setFont(new Font("Segoe UI", Font.BOLD, 16));
        generate.setPreferredSize(new Dimension(215, 40));
        JPanel preview = new JPanel(new BorderLayout(0, 5));
        preview.setOpaque(false);
        JPanel previewHeader = new JPanel(new BorderLayout(12, 0));
        previewHeader.setOpaque(false);
        previewHeader.add(TelaLivroCaixa.title("Prévia das parcelas", 21), BorderLayout.WEST);
        JLabel modeHint = new JLabel("Informe o número de parcelas e clique em Gerar parcelas.");
        modeHint.setFont(new Font("Segoe UI", Font.PLAIN, 15));
        modeHint.setForeground(ComponentesVisuais.MUTED);
        modeHint.setHorizontalAlignment(SwingConstants.RIGHT);
        previewHeader.add(modeHint, BorderLayout.CENTER);
        previewHeader.add(generate, BorderLayout.EAST);
        preview.add(previewHeader, BorderLayout.NORTH);
        preview.add(scroll);
        panel.add(preview);
        return new TermComponents(panel, entry, entryVia, firstDue, count, period, model, table,
                equal, custom, modeHint, generate, new Consulta[1]);
    }

    private static JTextField largeField(String value) {
        JTextField field = TelaLivroCaixa.modernField(value);
        field.setFont(new Font("Segoe UI", Font.PLAIN, 18));
        field.setPreferredSize(new Dimension(130, 44));
        return field;
    }

    private static JPanel fieldBlock(String label, JComponent component) {
        JPanel panel = new JPanel(new BorderLayout(0, 2));
        panel.setOpaque(false);
        JLabel name = new JLabel(label);
        name.setFont(new Font("Segoe UI", Font.BOLD, 16));
        panel.add(name, BorderLayout.NORTH);
        panel.add(component);
        return panel;
    }

    /** Gera a prévia pelo Controller (regras de divisão e arredondamento); nada é gravado ainda. */
    private static void generateTermRows(TelaLivroCaixa.JanelaPrincipal frame, RascunhoConsulta rascunho,
                                         TermComponents c, JLabel informed, JLabel remaining) {
        // Encerra qualquer edição em andamento: senão a célula em edição gravaria o valor antigo
        // por cima da parcela recém-gerada, e "Gerar parcelas" não refaria todas elas.
        if (c.table.isEditing()) c.table.getCellEditor().cancelCellEditing();
        if (c.count.getText().isBlank()) {
            c.draft[0] = null;
            c.model.setRowCount(0);
            c.modeHint.setText("Informe o número de parcelas e clique em Gerar parcelas.");
            refreshTermSummary(rascunho, c.model, informed, remaining);
            TelaLivroCaixa.error(frame, "Informe o número de parcelas para gerar a prévia.");
            return;
        }
        try {
            BigDecimal entry = c.entry.getValor();
            int count = Integer.parseInt(c.count.getText().trim());
            LocalDate first = TelaLivroCaixa.parseDate(c.firstDue.getText());
            if (count < 1 || count > 60) {
                throw new ValidacaoException("Informe entre 1 e 60 parcelas.");
            }
            Consulta draft = frame.ctx.consultas.prepararConsulta(rascunho.cliente(), rascunho.tipo(), rascunho.data(),
                    rascunho.observacao(), rascunho.valor(), false, count, first, entry);
            c.draft[0] = draft;
            c.model.setRowCount(0);
            List<Parcela> parcelas = draft.getFatura().getParcelas();
            for (Parcela p : parcelas) {
                c.model.addRow(new Object[]{rotuloDaParcela(p), isEntrada(p) ? "Entrada" : "Mensal",
                        TelaLivroCaixa.fmt(p.getDataVencimento()), TelaLivroCaixa.money(p.getValor()), "Em Aberto"});
            }
            c.modeHint.setText(c.custom.isSelected()
                    ? "Edite vencimento e valor das parcelas na tabela."
                    : "Valores calculados automaticamente.");
            refreshTermSummary(rascunho, c.model, informed, remaining);
        } catch (RuntimeException ex) {
            c.draft[0] = null;
            informed.setText("Dados inválidos");
            remaining.setText("—");
            remaining.setForeground(ComponentesVisuais.RED);
            if (ex instanceof ValidacaoException || ex instanceof IllegalArgumentException && ex.getMessage() != null
                    && !(ex instanceof NumberFormatException)) {
                c.modeHint.setText(ex.getMessage());
            } else {
                c.modeHint.setText("Revise entrada, datas e número de parcelas.");
            }
        }
    }

    /** Rótulo único usado nas telas: "Entrada", "À vista" ou posição/total gravados na parcela. */
    static String rotuloDaParcela(Parcela parcela) {
        if (isEntrada(parcela)) return "Entrada";
        if (parcela.getTipoParcela() != null
                && Integer.valueOf(TipoParcela.ID_A_VISTA).equals(parcela.getTipoParcela().getId())) {
            return "À vista";
        }
        return parcela.getPosicaoParcela() + "/" + parcela.getNumParcelas();
    }

    static boolean isEntrada(Parcela parcela) {
        return parcela.getTipoParcela() != null
                && Integer.valueOf(TipoParcela.ID_ENTRADA).equals(parcela.getTipoParcela().getId());
    }

    private static void refreshTermSummary(RascunhoConsulta rascunho, DefaultTableModel model,
                                           JLabel informed, JLabel remaining) {
        BigDecimal total = BigDecimal.ZERO;
        if (model.getRowCount() == 0) { // prévia ainda não gerada
            informed.setText(TelaLivroCaixa.money(BigDecimal.ZERO));
            informed.setForeground(ComponentesVisuais.INK);
            remaining.setText(TelaLivroCaixa.money(rascunho.valor()));
            remaining.setForeground(ComponentesVisuais.INK);
            return;
        }
        boolean valid = true;
        for (int row = 0; row < model.getRowCount(); row++) {
            try {
                BigDecimal value = TelaLivroCaixa.parseMoney(String.valueOf(model.getValueAt(row, 3)));
                if (value.signum() <= 0) valid = false;
                total = total.add(value);
                TelaLivroCaixa.parseDate(String.valueOf(model.getValueAt(row, 2)));
            } catch (RuntimeException error) {
                valid = false;
            }
        }
        informed.setText(valid ? TelaLivroCaixa.money(total) : "Revise a tabela");
        BigDecimal rest = rascunho.valor().subtract(total);
        remaining.setText(valid ? TelaLivroCaixa.money(rest) : "—");
        remaining.setForeground(valid && rest.signum() == 0 ? new Color(6, 128, 28) : ComponentesVisuais.RED);
    }

    private static BigDecimal cashTotal(List<RecebimentoInicial> recebimentos) {
        BigDecimal total = BigDecimal.ZERO;
        for (RecebimentoInicial item : recebimentos) total = total.add(item.valor());
        return total;
    }

    /** À vista: uma parcela única; os recebimentos informados viram baixas imediatas (podem ser vários). */
    private static void saveCashInvoice(TelaLivroCaixa.JanelaPrincipal frame, RascunhoConsulta r,
                                        List<RecebimentoInicial> recebimentos) {
        Consulta draft = frame.ctx.consultas.prepararConsulta(r.cliente(), r.tipo(), r.data(), r.observacao(),
                r.valor(), true, null, null, null);
        frame.ctx.faturamento.registrarConsulta(draft, recebimentos);
    }

    /** A prazo: aplica à prévia as edições feitas na tabela e grava consulta, fatura e parcelas juntas. */
    private static void saveTermInvoice(TelaLivroCaixa.JanelaPrincipal frame, RascunhoConsulta r,
                                        TermComponents c) {
        if (c.table.isEditing() && !c.table.getCellEditor().stopCellEditing()) {
            throw new ValidacaoException("Conclua a edição da parcela antes de salvar.");
        }
        Consulta draft = c.draft[0];
        if (draft == null || c.model.getRowCount() == 0) {
            throw new ValidacaoException("Informe o número de parcelas e clique em Gerar parcelas antes de salvar.");
        }
        List<Parcela> parcelas = draft.getFatura().getParcelas();
        if (parcelas.size() != c.model.getRowCount()) {
            throw new ValidacaoException("Gere as parcelas novamente antes de salvar.");
        }
        for (int row = 0; row < parcelas.size(); row++) {
            BigDecimal value;
            LocalDate date;
            try {
                value = TelaLivroCaixa.parseMoney(String.valueOf(c.model.getValueAt(row, 3)));
                date = TelaLivroCaixa.parseDate(String.valueOf(c.model.getValueAt(row, 2)));
            } catch (RuntimeException error) {
                throw new ValidacaoException("Revise os vencimentos e valores das parcelas.");
            }
            int posicao = parcelas.get(row).getPosicaoParcela();
            frame.ctx.consultas.alterarValorParcela(draft, posicao, value);
            frame.ctx.consultas.alterarVencimentoParcela(draft, posicao, date);
        }
        List<RecebimentoInicial> recebimentos = List.of();
        FormaPagamento forma = c.entryVia.getSelectedItem();
        if (forma != null) {
            if (!isEntrada(parcelas.get(0))) {
                throw new ValidacaoException("Informe um valor de entrada para recebê-la agora.");
            }
            recebimentos = List.of(new RecebimentoInicial(forma, parcelas.get(0).getValor(), r.data()));
        }
        frame.ctx.faturamento.registrarConsulta(draft, recebimentos);
    }

    /** Visualização (somente leitura) da fatura de uma consulta já registrada. */
    static void showFatura(TelaLivroCaixa.JanelaPrincipal frame, Consulta consulta) {
        frame.showCustom("Consultas", montarFatura(frame, consulta));
    }

    static JPanel montarFatura(TelaLivroCaixa.JanelaPrincipal frame, Consulta consulta) {
        JPanel page = TelaLivroCaixa.page();
        ComponentesVisuais.RoundPanel surface = new ComponentesVisuais.RoundPanel(17)
                .fill(new Color(252, 253, 255))
                .line(new Color(174, 198, 234))
                .shadow(false);
        surface.setLayout(new BorderLayout(0, 12));
        surface.setBorder(new EmptyBorder(14, 18, 14, 18));

        ComponentesVisuais.RoundPanel banner = new ComponentesVisuais.RoundPanel(12).fill(new Color(229, 239, 255)).shadow(false);
        banner.setBorder(new EmptyBorder(12, 15, 12, 15));
        banner.setLayout(new GridLayout(1, 5));
        banner.add(bannerCell("Consulta nº " + consulta.getId(), true));
        banner.add(bannerCell("Cliente:  " + consulta.getCliente().getNome(), false));
        banner.add(bannerCell("Tipo:  " + consulta.getTipoConsulta().getDescricao(), false));
        banner.add(bannerCell("Data:  " + TelaLivroCaixa.fmt(consulta.getData()), false));
        banner.add(bannerCell("Valor total:  " + TelaLivroCaixa.money(consulta.getFatura().getValorTotal()), false));
        banner.setPreferredSize(new Dimension(0, 60));
        JPanel top = new JPanel(new BorderLayout(0, 12));
        top.setOpaque(false);
        top.add(TelaLivroCaixa.title("Fatura da consulta", 41), BorderLayout.NORTH);
        top.add(banner);
        surface.add(top, BorderLayout.NORTH);

        LocalDate hoje = LocalDate.now();
        List<Parcela> parcelas = consulta.getFatura().getParcelas();
        Object[][] rows = parcelas.stream().map(p -> new Object[]{
                rotuloDaParcela(p),
                TelaLivroCaixa.fmt(p.getDataVencimento()),
                TelaLivroCaixa.money(p.getValor()),
                TelaLivroCaixa.money(p.getValorPago()),
                TelaLivroCaixa.money(p.getDesconto()),
                TelaLivroCaixa.money(p.getSaldo()),
                p.isAtrasada(hoje) ? "Vencida" : p.getSituacaoParcela().getDescricao()
        }).toArray(Object[][]::new);
        JTable table = prominentTable(ComponentesVisuais.readOnlyModel(
                rows, "Parcela", "Vencimento", "Valor", "Recebido", "Desconto", "Saldo", "Situação"));
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(new LineBorder(new Color(146, 177, 224), 1, true));
        surface.add(scroll);

        JPanel footer = new JPanel(new BorderLayout(0, 12));
        footer.setOpaque(false);
        footer.add(new JSeparator(), BorderLayout.NORTH);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        actions.setOpaque(false);
        JButton back = actionButton("Voltar", "back", false, 205);
        back.addActionListener(e -> frame.showPage("Consultas"));
        actions.add(back);
        footer.add(actions, BorderLayout.CENTER);
        surface.add(footer, BorderLayout.SOUTH);

        page.add(surface);
        return page;
    }

    private static JButton actionButton(String text, String icon, boolean primary, int width) {
        JButton button = new ComponentesVisuais.RoundButton(
                text,
                ComponentesVisuais.vectorIcon(icon, 27, primary ? Color.WHITE : ComponentesVisuais.INK),
                primary ? ComponentesVisuais.BLUE : new Color(235, 241, 251),
                primary ? Color.WHITE : ComponentesVisuais.INK
        );
        button.setFont(new Font("Segoe UI", Font.BOLD, 21));
        button.setPreferredSize(new Dimension(width, 56));
        return button;
    }

    private record TermComponents(JPanel panel, Campos.CampoMonetario entry, Campos.CampoBusca<FormaPagamento> entryVia,
                                  JTextField firstDue,
                                  JTextField count, JTextField period, DefaultTableModel model, JTable table,
                                  ComponentesVisuais.SegmentToggle equal, ComponentesVisuais.SegmentToggle custom, JLabel modeHint,
                                  JButton generate, Consulta[] draft) {}

    private static final class RemoveRenderer implements TableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                                 boolean focus, int row, int column) {
            JPanel panel = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 6));
            panel.setOpaque(true);
            panel.setBackground(selected ? table.getSelectionBackground() : (row & 1) == 0 ? Color.WHITE : new Color(249, 251, 255));
            JButton remove = new ComponentesVisuais.RoundButton("Remover", ComponentesVisuais.vectorIcon("trash", 16, ComponentesVisuais.RED),
                    new Color(255, 238, 240), ComponentesVisuais.RED);
            remove.setFont(new Font("Segoe UI", Font.PLAIN, 17));
            remove.setBorder(new EmptyBorder(5, 17, 5, 17));
            panel.add(remove);
            return panel;
        }
    }
}
