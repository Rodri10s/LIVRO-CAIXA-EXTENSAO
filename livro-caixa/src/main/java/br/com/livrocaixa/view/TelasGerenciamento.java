package br.com.livrocaixa.view;

import br.com.livrocaixa.model.DominioSimples;
import br.com.livrocaixa.model.FormaPagamento;
import br.com.livrocaixa.model.Funcionario;
import br.com.livrocaixa.model.Perfil;
import br.com.livrocaixa.model.Permissao;
import br.com.livrocaixa.model.TipoConsulta;
import br.com.livrocaixa.model.TipoSaida;
import br.com.livrocaixa.controller.dto.RelatorioFluxoCaixa;
import br.com.livrocaixa.model.Consulta;
import br.com.livrocaixa.model.Pagamento;
import br.com.livrocaixa.model.Saida;
import br.com.livrocaixa.model.TipoParcela;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellRenderer;
import java.awt.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Objects;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;

/** Telas de relatórios e configurações reproduzidas a partir dos protótipos 13–16. */
final class TelasGerenciamento {
    private TelasGerenciamento() {}

    static JComponent buildReports(TelaLivroCaixa.JanelaPrincipal frame) {
        JPanel root = TelaLivroCaixa.page();
        root.setBorder(new EmptyBorder(12, 14, 14, 14));

        CardLayout cardsLayout = new CardLayout();
        JPanel cards = new JPanel(cardsLayout);
        cards.setOpaque(false);

        JTextField start = TelaLivroCaixa.dateField(TelaLivroCaixa.fmt(TelaLivroCaixa.inicioDoMes()));
        JTextField end = TelaLivroCaixa.dateField(TelaLivroCaixa.fmt(TelaLivroCaixa.fimDoMes()));
        List<Funcionario> funcionarios = List.of();
        try {
            funcionarios = frame.ctx.funcionarios.listar();
        } catch (RuntimeException exception) {
            TelaLivroCaixa.error(frame, TelaLivroCaixa.mensagemDe(exception));
        }
        Campos.CampoBusca<Funcionario> employee = TelaLivroCaixa.searchBox(funcionarios, Funcionario::getNome);
        employee.setDica("Todos");

        String[] aba = {"Visão geral"};
        Runnable carregar = () -> {
            try {
                LocalDate inicio = TelaLivroCaixa.parseDateOr(start.getText(), TelaLivroCaixa.PERIODO_MIN);
                LocalDate fim = TelaLivroCaixa.parseDateOr(end.getText(), TelaLivroCaixa.PERIODO_MAX);
                Funcionario filtro = employee.getSelectedItem();
                DadosRelatorio dados = DadosRelatorio.carregar(frame, inicio, fim, filtro);
                cards.removeAll();
                cards.add(scrollableReport(overview(frame, dados), 860), "Visão geral");
                cards.add(scrollableReport(expenses(dados), 860), "Saídas");
                cards.add(scrollableReport(appointments(dados), 860), "Consultas");
                cards.add(scrollableReport(receipts(dados), 860), "Recebimentos");
                cardsLayout.show(cards, aba[0]);
                cards.revalidate();
                cards.repaint();
            } catch (RuntimeException exception) {
                TelaLivroCaixa.error(frame, TelaLivroCaixa.mensagemDe(exception));
            }
        };

        JPanel north = new JPanel(new BorderLayout(0, 10));
        north.setOpaque(false);
        JPanel tabBar = new JPanel(new GridLayout(1, 4, 10, 0));
        tabBar.setOpaque(false);
        Map<String, ReportTabButton> buttons = new LinkedHashMap<>();
        addReportTab(tabBar, buttons, "Visão geral", "chart");
        addReportTab(tabBar, buttons, "Saídas", "swap");
        addReportTab(tabBar, buttons, "Consultas", "calendar");
        addReportTab(tabBar, buttons, "Recebimentos", "coins");
        buttons.forEach((name, button) -> button.addActionListener(e -> {
            aba[0] = name;
            cardsLayout.show(cards, name);
            buttons.forEach((n, b) -> b.setSelected(n.equals(name)));
        }));
        buttons.get("Visão geral").setSelected(true);
        north.add(tabBar, BorderLayout.NORTH);
        north.add(reportFilters(frame, start, end, employee, carregar, () -> aba[0]), BorderLayout.CENTER);
        root.add(north, BorderLayout.NORTH);
        root.add(cards);
        carregar.run();
        return root;
    }

    /** Mantém os relatórios largos como a janela e permite percorrer gráfico e tabela verticalmente. */
    private static JComponent scrollableReport(JComponent report) {
        return scrollableReport(report, 540);
    }

    private static JComponent scrollableReport(JComponent report, int altura) {
        JPanel canvas = new JPanel(new BorderLayout());
        canvas.setOpaque(false);
        canvas.setBorder(new EmptyBorder(0, 0, 8, 8));
        canvas.add(report, BorderLayout.CENTER);
        canvas.setPreferredSize(new Dimension(1, altura));

        JScrollPane scroll = new JScrollPane(
                canvas,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
        );
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        scroll.getVerticalScrollBar().setBlockIncrement(180);
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(14, 0));
        return scroll;
    }

    private static void addReportTab(JPanel bar, Map<String, ReportTabButton> map, String text, String icon) {
        ReportTabButton button = new ReportTabButton(text, ComponentesVisuais.vectorIcon(icon, 29, ComponentesVisuais.INK));
        map.put(text, button);
        bar.add(button);
    }

    private static JComponent reportFilters(TelaLivroCaixa.JanelaPrincipal frame, JTextField start, JTextField end,
                                            Campos.CampoBusca<Funcionario> employee, Runnable reload,
                                            java.util.function.Supplier<String> abaAtual) {
        ComponentesVisuais.RoundPanel box = new ComponentesVisuais.RoundPanel(14).fill(Color.WHITE).shadow(false);
        box.setLayout(new GridBagLayout());
        box.setBorder(new EmptyBorder(10, 12, 10, 12));
        GridBagConstraints g = new GridBagConstraints();
        g.gridy = 0;
        g.insets = new Insets(0, 0, 0, 12);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.gridx = 0;
        g.weightx = 0;
        start.setPreferredSize(new Dimension(150, 40));
        end.setPreferredSize(new Dimension(150, 40));
        employee.setPreferredSize(new Dimension(220, 46));
        box.add(blocoFixo(fieldBlock("Data inicial", TelaLivroCaixa.dateFieldIcon(start)), 180), g);
        g.gridx = 1;
        box.add(blocoFixo(fieldBlock("Data final", TelaLivroCaixa.dateFieldIcon(end)), 180), g);
        g.gridx = 2;
        g.weightx = 0;
        box.add(blocoFixo(fieldBlock("Funcionário", employee), 230), g);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 18));
        actions.setOpaque(false);
        JButton apply = ComponentesVisuais.primary("Aplicar filtros", "search");
        JButton clear = ComponentesVisuais.secondary("Limpar", "refresh");
        JButton export = ComponentesVisuais.secondary("Exportar PDF", "print");
        apply.addActionListener(e -> reload.run());
        clear.addActionListener(e -> {
            start.setText(TelaLivroCaixa.fmt(TelaLivroCaixa.inicioDoMes()));
            end.setText(TelaLivroCaixa.fmt(TelaLivroCaixa.fimDoMes()));
            employee.setSelectedItem(null);
            reload.run();
        });
        export.addActionListener(e -> exportarPdf(frame, abaAtual.get(), start, end, employee.getSelectedItem()));
        actions.add(apply);
        actions.add(clear);
        actions.add(export);
        g.gridx = 3;
        g.weightx = 1;
        g.insets = new Insets(0, 0, 0, 0);
        box.add(actions, g);
        return box;
    }

    /**
     * Exporta o relatório da aba aberta, com os mesmos filtros da tela (período e funcionário):
     * Visão geral = fluxo de caixa; Saídas, Consultas e Recebimentos = relatório só daquela aba.
     */
    static void exportarPdf(TelaLivroCaixa.JanelaPrincipal frame, String aba, JTextField start, JTextField end,
                            Funcionario funcionario) {
        try {
            LocalDate inicio = TelaLivroCaixa.parseDateOr(start.getText(), TelaLivroCaixa.PERIODO_MIN);
            LocalDate fim = TelaLivroCaixa.parseDateOr(end.getText(), TelaLivroCaixa.PERIODO_MAX);
            var relatorios = frame.ctx.relatorios;
            // Gera antes de perguntar onde salvar: erros (permissão, período) aparecem sem abrir a janela.
            java.util.function.Consumer<java.nio.file.Path> exportar;
            switch (aba) {
                case "Saídas" -> {
                    var r = relatorios.gerarSaidas(inicio, fim, funcionario);
                    exportar = destino -> relatorios.exportarSaidasPdf(r, destino);
                }
                case "Consultas" -> {
                    var r = relatorios.gerarConsultas(inicio, fim, funcionario);
                    exportar = destino -> relatorios.exportarConsultasPdf(r, destino);
                }
                case "Recebimentos" -> {
                    var r = relatorios.gerarEntradas(inicio, fim, funcionario);
                    exportar = destino -> relatorios.exportarEntradasPdf(r, destino);
                }
                default -> {
                    RelatorioFluxoCaixa r = relatorios.gerarFluxoCaixaFiltrado(inicio, fim, funcionario);
                    exportar = destino -> relatorios.exportarPdf(r, destino);
                }
            }
            var destino = SalvarComo.pdf(frame, "Salvar relatório em PDF", nomeDoArquivo(aba, inicio, fim));
            if (destino.isEmpty()) return;
            exportar.accept(destino.get());
            TelaLivroCaixa.info(frame, "Relatório exportado com sucesso.\n" + destino.get());
        } catch (RuntimeException exception) {
            TelaLivroCaixa.error(frame, TelaLivroCaixa.mensagemDe(exception));
        }
    }

    /** Ex.: "relatorio-saidas_01-11-2026_a_30-11-2026.pdf" (datas em branco = "todo-o-periodo"). */
    static String nomeDoArquivo(String aba, LocalDate inicio, LocalDate fim) {
        String base = switch (aba) {
            case "Saídas" -> "relatorio-saidas";
            case "Consultas" -> "relatorio-consultas";
            case "Recebimentos" -> "relatorio-entradas";
            default -> "fluxo-de-caixa";
        };
        java.time.format.DateTimeFormatter f = java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy");
        boolean semInicio = inicio.getYear() <= 1900, semFim = fim.getYear() >= 9999;
        String periodo = semInicio && semFim ? "todo-o-periodo"
                : semInicio ? "ate_" + fim.format(f)
                : semFim ? "a-partir-de_" + inicio.format(f)
                : inicio.format(f) + "_a_" + fim.format(f);
        return base + "_" + periodo + ".pdf";
    }

    /** Dados já filtrados (período e funcionário) que alimentam as quatro abas de relatório. */
    private record DadosRelatorio(LocalDate inicio, LocalDate fim, List<Pagamento> entradas, List<Saida> saidas,
                                  List<Consulta> consultas, BigDecimal aReceber) {
        static DadosRelatorio carregar(TelaLivroCaixa.JanelaPrincipal frame, LocalDate inicio, LocalDate fim,
                                       Funcionario filtro) {
            RelatorioFluxoCaixa fluxo = frame.ctx.relatorios.gerarFluxoCaixa(inicio, fim);
            List<Pagamento> entradas = fluxo.getEntradas().stream()
                    .filter(p -> filtro == null || (p.getFuncionario() != null
                            && Objects.equals(p.getFuncionario().getId(), filtro.getId()))).toList();
            List<Saida> saidas = fluxo.getSaidas().stream()
                    .filter(s -> filtro == null || (s.getFuncionario() != null
                            && Objects.equals(s.getFuncionario().getId(), filtro.getId()))).toList();
            List<Consulta> consultas = frame.ctx.consultas.listarPorPeriodo(inicio, fim).stream()
                    .filter(c -> filtro == null || (c.getFuncionario() != null
                            && Objects.equals(c.getFuncionario().getId(), filtro.getId()))).toList();
            return new DadosRelatorio(inicio, fim, entradas, saidas, consultas,
                    frame.ctx.parcelamentos.calcularTotalPendente());
        }

        BigDecimal totalEntradas() { return soma(entradas.stream().map(Pagamento::getValor)); }
        BigDecimal totalSaidas() { return soma(saidas.stream().map(Saida::getValor)); }
        BigDecimal saldo() { return totalEntradas().subtract(totalSaidas()); }

        boolean aVista(Pagamento p) {
            return p.getParcela() != null && p.getParcela().getTipoParcela() != null
                    && Integer.valueOf(TipoParcela.ID_A_VISTA).equals(p.getParcela().getTipoParcela().getId());
        }

        static BigDecimal soma(java.util.stream.Stream<BigDecimal> valores) {
            return valores.reduce(BigDecimal.ZERO, BigDecimal::add);
        }
    }

    private static Map<String, BigDecimal> totalPor(List<Pagamento> pagamentos) {
        Map<String, BigDecimal> mapa = new LinkedHashMap<>();
        pagamentos.forEach(p -> mapa.merge(p.getFormaPagamento() == null ? "Não informada"
                : p.getFormaPagamento().getDescricao(), p.getValor(), BigDecimal::add));
        return ordenado(mapa);
    }

    private static Map<String, BigDecimal> saidasPorTipo(List<Saida> saidas) {
        Map<String, BigDecimal> mapa = new LinkedHashMap<>();
        saidas.forEach(s -> mapa.merge(s.getTipoSaida() == null ? "Sem tipo" : s.getTipoSaida().getDescricao(),
                s.getValor(), BigDecimal::add));
        return ordenado(mapa);
    }

    private static Map<String, BigDecimal> ordenado(Map<String, BigDecimal> mapa) {
        Map<String, BigDecimal> resultado = new LinkedHashMap<>();
        mapa.entrySet().stream().sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed())
                .forEach(e -> resultado.put(e.getKey(), e.getValue()));
        return resultado;
    }

    private static String[] chaves(Map<String, ?> mapa) { return mapa.keySet().toArray(String[]::new); }

    private static double[] valores(Map<String, BigDecimal> mapa) {
        return mapa.values().stream().mapToDouble(BigDecimal::doubleValue).toArray();
    }

    private static String registros(int quantidade, String singular, String plural) {
        return quantidade == 1 ? "1 " + singular : quantidade + " " + plural;
    }

    private static JComponent overview(TelaLivroCaixa.JanelaPrincipal frame, DadosRelatorio dados) {
        JPanel page = new JPanel(new BorderLayout(0, 10));
        page.setOpaque(false);
        JPanel stats = statsRow(
                stat("Entradas", TelaLivroCaixa.money(dados.totalEntradas()),
                        new Color(223, 255, 222), new Color(82, 210, 84)),
                stat("Saídas", TelaLivroCaixa.money(dados.totalSaidas()),
                        new Color(255, 229, 231), new Color(244, 130, 137)),
                stat("Saldo", TelaLivroCaixa.money(dados.saldo()),
                        new Color(229, 239, 255), new Color(114, 160, 245)),
                stat("A receber (total em aberto)", TelaLivroCaixa.money(dados.aReceber()),
                        new Color(255, 247, 207), new Color(242, 190, 36))
        );
        stats.setPreferredSize(new Dimension(0, 92));
        page.add(stats, BorderLayout.NORTH);

        ComponentesVisuais.RoundPanel chartCard = panelCard(
                "Entradas × Saídas",
                "Comparação dos valores movimentados no período selecionado");
        chartCard.add(new TwoBarChart(dados.totalEntradas().doubleValue(), dados.totalSaidas().doubleValue()));
        ComponentesVisuais.RoundPanel summaryCard = panelCard("Resumo por sessão");
        JPanel summaries = new JPanel(new GridLayout(3, 1, 0, 8));
        summaries.setOpaque(false);
        long clientes = dados.consultas().stream().map(c -> c.getCliente().getId()).distinct().count();
        summaries.add(sessionCard("Saídas", registros(dados.saidas().size(), "registro", "registros"),
                TelaLivroCaixa.money(dados.totalSaidas()), ComponentesVisuais.RED, "swap"));
        summaries.add(sessionCard("Consultas", registros(dados.consultas().size(), "realizada", "realizadas"),
                registros((int) clientes, "cliente atendido", "clientes atendidos"), ComponentesVisuais.BLUE, "calendar"));
        summaries.add(sessionCard("Recebimentos", registros(dados.entradas().size(), "pagamento", "pagamentos"),
                TelaLivroCaixa.money(dados.totalEntradas()), ComponentesVisuais.GREEN, "coins"));
        summaryCard.add(summaries);

        List<Object[]> movimentos = new ArrayList<>();
        dados.entradas().forEach(p -> movimentos.add(new Object[]{p.getData(), "Entrada",
                TelaFaturamento.rotuloDaParcela(p.getParcela()) + " - "
                        + TelaLivroCaixa.JanelaPrincipal.nomeDoCliente(p.getParcela()),
                nomeDe(p.getFuncionario()),
                p.getFormaPagamento() == null ? "—" : p.getFormaPagamento().getDescricao(), p.getValor()}));
        dados.saidas().forEach(s -> movimentos.add(new Object[]{s.getData(), "Saída",
                s.getTipoSaida() == null ? "—" : s.getTipoSaida().getDescricao(),
                nomeDe(s.getFuncionario()), "—", s.getValor()}));
        movimentos.sort((a, b) -> ((LocalDate) b[0]).compareTo((LocalDate) a[0]));
        Object[][] rows = movimentos.stream().map(m -> new Object[]{
                TelaLivroCaixa.fmt((LocalDate) m[0]), m[1], m[2], m[3], m[4],
                TelaLivroCaixa.money((BigDecimal) m[5])}).toArray(Object[][]::new);
        ComponentesVisuais.RoundPanel table = tableCard(
                "Últimas movimentações",
                new String[]{"Data", "Movimento", "Descrição", "Funcionário", "Forma de pagamento", "Valor"},
                rows, "", 10);
        page.add(reportWorkspaceEmpilhado(chartCard, summaryCard, table));
        return page;
    }

    private static String nomeDe(Funcionario funcionario) {
        return funcionario == null ? "—" : funcionario.getNome();
    }

    private static JComponent expenses(DadosRelatorio dados) {
        JPanel page = new JPanel(new BorderLayout(0, 10));
        page.setOpaque(false);
        List<Saida> saidas = dados.saidas();
        BigDecimal total = dados.totalSaidas();
        BigDecimal average = saidas.isEmpty() ? BigDecimal.ZERO
                : total.divide(BigDecimal.valueOf(saidas.size()), 2, RoundingMode.HALF_UP);
        Saida maior = saidas.stream().max(java.util.Comparator.comparing(Saida::getValor)).orElse(null);
        String maiorTexto = maior == null ? "—" : (maior.getTipoSaida() == null ? "Saída" : maior.getTipoSaida().getDescricao())
                + " - " + TelaLivroCaixa.money(maior.getValor());
        JPanel stats = statsRow(
                stat("Total de saídas", TelaLivroCaixa.money(total),
                        new Color(255, 229, 231), new Color(244, 130, 137)),
                stat("Saídas realizadas", String.valueOf(saidas.size()),
                        new Color(229, 239, 255), new Color(114, 160, 245)),
                stat("Média por saída", TelaLivroCaixa.money(average),
                        new Color(224, 255, 222), new Color(86, 210, 87)),
                stat("Maior saída", maiorTexto, new Color(255, 247, 207), new Color(242, 190, 36))
        );
        stats.setPreferredSize(new Dimension(0, 92));
        page.add(stats, BorderLayout.NORTH);
        Map<String, BigDecimal> porTipo = saidasPorTipo(saidas);
        ComponentesVisuais.RoundPanel chart = panelCard(
                "Saídas por tipo",
                "Total gasto em cada categoria — do maior para o menor");
        chart.add(new HorizontalBarChart(chaves(porTipo), valores(porTipo), true, ComponentesVisuais.RED));
        ComponentesVisuais.RoundPanel summary = summaryColumn(
                "Resumo das saídas",
                sessionCard("Maior saída", maior == null || maior.getTipoSaida() == null ? "—"
                        : maior.getTipoSaida().getDescricao(),
                        maior == null ? "—" : TelaLivroCaixa.money(maior.getValor()), ComponentesVisuais.RED, "swap"),
                sessionCard("Quantidade", "No período", registros(saidas.size(), "registro", "registros"),
                        ComponentesVisuais.BLUE, "document"),
                sessionCard("Média por saída", "Valor médio", TelaLivroCaixa.money(average), ComponentesVisuais.GREEN, "chart")
        );
        Object[][] rows = saidas.stream()
                .map(x -> new Object[]{TelaLivroCaixa.fmt(x.getData()),
                        x.getTipoSaida() == null ? "—" : x.getTipoSaida().getDescricao(),
                        nomeDe(x.getFuncionario()), TelaLivroCaixa.money(x.getValor())})
                .toArray(Object[][]::new);
        ComponentesVisuais.RoundPanel table = tableCard("Detalhamento das saídas",
                new String[]{"Data", "Tipo de saída", "Funcionário", "Valor"}, rows,
                "");
        page.add(reportWorkspaceEmpilhado(chart, summary, table));
        return page;
    }

    private static JComponent appointments(DadosRelatorio dados) {
        JPanel page = new JPanel(new BorderLayout(0, 10));
        page.setOpaque(false);
        List<Consulta> consultas = dados.consultas();
        Map<String, Long> porTipo = new LinkedHashMap<>();
        consultas.forEach(c -> porTipo.merge(c.getTipoConsulta().getDescricao(), 1L, Long::sum));
        Map<String, Long> tiposOrdenados = new LinkedHashMap<>();
        porTipo.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .forEach(e -> tiposOrdenados.put(e.getKey(), e.getValue()));
        Map<String, Long> porFuncionario = new LinkedHashMap<>();
        consultas.forEach(c -> porFuncionario.merge(nomeDe(c.getFuncionario()), 1L, Long::sum));
        long clientes = consultas.stream().map(c -> c.getCliente().getId()).distinct().count();
        String tipoMaisRealizado = tiposOrdenados.isEmpty() ? "—" : tiposOrdenados.keySet().iterator().next();
        String funcionarioMais = porFuncionario.entrySet().stream().max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey).orElse("—");
        JPanel stats = statsRow(
                stat("Consultas realizadas", String.valueOf(consultas.size()), new Color(255, 229, 231), new Color(244, 130, 137)),
                stat("Clientes atendidos", String.valueOf(clientes), new Color(229, 239, 255), new Color(114, 160, 245)),
                stat("Tipo mais realizado", tipoMaisRealizado, new Color(224, 255, 222), new Color(86, 210, 87)),
                stat("Mais consultas", funcionarioMais, new Color(255, 247, 207), new Color(242, 190, 36))
        );
        stats.setPreferredSize(new Dimension(0, 92));
        page.add(stats, BorderLayout.NORTH);
        ComponentesVisuais.RoundPanel chart = panelCard(
                "Consultas por tipo",
                "Quantidade de atendimentos agrupada pelo tipo de consulta");
        chart.add(new HorizontalBarChart(chaves(tiposOrdenados),
                tiposOrdenados.values().stream().mapToDouble(Long::doubleValue).toArray(), false, ComponentesVisuais.BLUE));
        ComponentesVisuais.RoundPanel summary = summaryColumn(
                "Resumo das consultas",
                sessionCard("Mais realizado", "Tipo de consulta", tipoMaisRealizado, ComponentesVisuais.BLUE, "calendar"),
                sessionCard("Atendimentos", "No período", registros(consultas.size(), "consulta", "consultas"),
                        ComponentesVisuais.GREEN, "document"),
                sessionCard("Clientes", "Pessoas atendidas", registros((int) clientes, "cliente", "clientes"),
                        new Color(196, 126, 0), "group")
        );
        Object[][] rows = consultas.stream()
                .map(x -> new Object[]{TelaLivroCaixa.fmt(x.getData()), x.getCliente().getNome(),
                        x.getTipoConsulta().getDescricao(), nomeDe(x.getFuncionario())})
                .toArray(Object[][]::new);
        ComponentesVisuais.RoundPanel table = tableCard(
                "Detalhamento das consultas", new String[]{"Data", "Cliente", "Tipo", "Funcionário"}, rows,
                "");
        page.add(reportWorkspaceEmpilhado(chart, summary, table));
        return page;
    }

    private static JComponent receipts(DadosRelatorio dados) {
        JPanel page = new JPanel(new BorderLayout(0, 10));
        page.setOpaque(false);
        List<Pagamento> entradas = dados.entradas();
        BigDecimal avista = DadosRelatorio.soma(entradas.stream().filter(dados::aVista).map(Pagamento::getValor));
        BigDecimal aprazo = DadosRelatorio.soma(entradas.stream().filter(p -> !dados.aVista(p)).map(Pagamento::getValor));
        JPanel stats = statsRow(
                stat("Total recebido", TelaLivroCaixa.money(dados.totalEntradas()), new Color(255, 229, 231), new Color(244, 130, 137)),
                stat("À vista", TelaLivroCaixa.money(avista), new Color(229, 239, 255), new Color(114, 160, 245)),
                stat("À prazo", TelaLivroCaixa.money(aprazo), new Color(224, 255, 222), new Color(86, 210, 87)),
                stat("Pagamentos registrados", String.valueOf(entradas.size()), new Color(255, 247, 207), new Color(242, 190, 36))
        );
        stats.setPreferredSize(new Dimension(0, 92));
        page.add(stats, BorderLayout.NORTH);
        Map<String, BigDecimal> porForma = totalPor(entradas);
        Map.Entry<String, BigDecimal> maior = porForma.entrySet().stream().findFirst().orElse(null);
        ComponentesVisuais.RoundPanel chart = panelCard(
                "Recebimentos por forma de pagamento",
                "Total recebido em cada meio de pagamento no período");
        chart.add(new HorizontalBarChart(chaves(porForma), valores(porForma), true, ComponentesVisuais.GREEN));
        ComponentesVisuais.RoundPanel summary = summaryColumn(
                "Resumo dos recebimentos",
                sessionCard("Maior forma", maior == null ? "—" : maior.getKey(),
                        maior == null ? "—" : TelaLivroCaixa.money(maior.getValue()), ComponentesVisuais.GREEN, "wallet"),
                sessionCard("À vista", "Total recebido", TelaLivroCaixa.money(avista), ComponentesVisuais.BLUE, "coins"),
                sessionCard("À prazo", "Total recebido", TelaLivroCaixa.money(aprazo), new Color(196, 126, 0), "calendar")
        );
        Object[][] rows = entradas.stream()
                .map(p -> new Object[]{TelaLivroCaixa.fmt(p.getData()),
                        TelaLivroCaixa.JanelaPrincipal.nomeDoCliente(p.getParcela()),
                        TelaFaturamento.rotuloDaParcela(p.getParcela()), dados.aVista(p) ? "À vista" : "À prazo",
                        p.getFormaPagamento() == null ? "—" : p.getFormaPagamento().getDescricao(),
                        TelaLivroCaixa.money(p.getValor())})
                .toArray(Object[][]::new);
        ComponentesVisuais.RoundPanel table = tableCard(
                "Detalhamento dos recebimentos", new String[]{"Data", "Cliente", "Origem", "Tipo", "Forma de pagamento", "Valor"},
                rows, "");
        page.add(reportWorkspaceEmpilhado(chart, summary, table));
        return page;
    }

    /** Visão geral: gráfico e resumo lado a lado em cima; a tabela de movimentações usa a largura toda embaixo. */
    private static JComponent reportWorkspaceEmpilhado(JComponent chart, JComponent summary, JComponent table) {
        JPanel workspace = new JPanel(new GridBagLayout());
        workspace.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.fill = GridBagConstraints.BOTH;
        g.gridy = 0;
        g.weighty = .46;
        g.gridx = 0;
        g.weightx = .62;
        g.insets = new Insets(0, 0, 10, 10);
        workspace.add(chart, g);
        g.gridx = 1;
        g.weightx = .38;
        g.insets = new Insets(0, 0, 10, 0);
        workspace.add(summary, g);
        g.gridy = 1;
        g.gridx = 0;
        g.gridwidth = 2;
        g.weightx = 1;
        g.weighty = .54;
        g.insets = new Insets(0, 0, 0, 0);
        workspace.add(table, g);
        return workspace;
    }

    private static ComponentesVisuais.RoundPanel summaryColumn(String title, JComponent... cards) {
        ComponentesVisuais.RoundPanel summary = panelCard(title);
        JPanel content = new JPanel(new GridLayout(cards.length, 1, 0, 8));
        content.setOpaque(false);
        for (JComponent card : cards) content.add(card);
        summary.add(content);
        return summary;
    }

    static JComponent buildSettings(TelaLivroCaixa.JanelaPrincipal frame) {
        JPanel root = TelaLivroCaixa.page();
        root.setBorder(new EmptyBorder(16, 16, 16, 16));
        ComponentesVisuais.RoundPanel body = new ComponentesVisuais.RoundPanel(17).fill(new Color(249, 251, 255));
        body.setLayout(new BorderLayout(0, 22));
        body.setBorder(new EmptyBorder(22, 22, 22, 22));
        JPanel heading = new JPanel();
        heading.setOpaque(false);
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        heading.add(TelaLivroCaixa.title("Configurações do sistema", 34));
        JLabel sub = new JLabel("Gerencie usuários e cadastros auxiliares");
        sub.setFont(new Font("Segoe UI", Font.PLAIN, 20));
        heading.add(Box.createVerticalStrut(4));
        heading.add(sub);
        body.add(heading, BorderLayout.NORTH);

        JPanel cards = new JPanel(new GridLayout(1, 5, 12, 0));
        cards.setOpaque(false);
        if (frame.pode(Permissao.FUNCIONARIOS_GERENCIAR)) {
            cards.add(settingsCard(frame, "Funcionários", frame.ctx.funcionarios.listar().size() + " cadastrados", "group",
                    new Color(227, 255, 225), new Color(95, 212, 98), 0));
        }
        if (frame.pode(Permissao.PERFIS_GERENCIAR)) {
            cards.add(settingsCard(frame, "Perfis", frame.ctx.perfis.listar().size() + " cadastrados", "shield",
                    new Color(255, 230, 231), new Color(239, 128, 132), 1));
        }
        if (frame.pode(Permissao.TIPOS_CONSULTA_GERENCIAR)) {
            cards.add(settingsCard(frame, "Tipos de consulta", frame.ctx.tiposConsulta.listar().size() + " cadastrados",
                    "calendar", new Color(231, 239, 255), new Color(115, 154, 238), 2));
        }
        if (frame.pode(Permissao.TIPOS_SAIDA_GERENCIAR)) {
            cards.add(settingsCard(frame, "Tipos de saída", frame.ctx.tiposSaida.listar().size() + " cadastrados",
                    "logout", new Color(255, 247, 210), new Color(235, 189, 49), 3));
        }
        if (frame.pode(Permissao.FORMAS_PAGAMENTO_GERENCIAR)) {
            cards.add(settingsCard(frame, "Formas de pagamento", frame.ctx.formasPagamento.listar().size() + " cadastradas",
                    "card", new Color(239, 232, 255), new Color(162, 125, 231), 4));
        }
        // Os cartões mantêm sempre a mesma largura, mesmo quando o perfil enxerga só alguns.
        for (int vazio = cards.getComponentCount(); vazio < 5; vazio++) {
            JPanel espaco = new JPanel();
            espaco.setOpaque(false);
            cards.add(espaco);
        }
        cards.setMinimumSize(new Dimension(0, 315));
        cards.setPreferredSize(new Dimension(0, 390));
        JPanel cardsArea = new JPanel(new GridBagLayout());
        cardsArea.setOpaque(false);
        GridBagConstraints cardsPosition = new GridBagConstraints();
        cardsPosition.gridx = 0;
        cardsPosition.gridy = 0;
        cardsPosition.weightx = 1;
        cardsPosition.weighty = 1;
        cardsPosition.fill = GridBagConstraints.HORIZONTAL;
        cardsPosition.anchor = GridBagConstraints.FIRST_LINE_START;
        cardsArea.add(cards, cardsPosition);
        body.add(cardsArea);

        ComponentesVisuais.RoundPanel info = new ComponentesVisuais.RoundPanel(13).fill(new Color(231, 240, 255)).shadow(false);
        info.setLayout(new FlowLayout(FlowLayout.LEFT, 14, 12));
        JLabel infoLabel = new JLabel("Cadastros em uso não podem ser excluídos.",
                ComponentesVisuais.vectorIcon("info", 28, ComponentesVisuais.BLUE), SwingConstants.LEFT);
        infoLabel.setIconTextGap(16);
        infoLabel.setFont(new Font("Segoe UI", Font.PLAIN, 17));
        info.add(infoLabel);
        body.add(info, BorderLayout.SOUTH);
        root.add(body);
        return root;
    }

    private static JComponent settingsCard(TelaLivroCaixa.JanelaPrincipal frame, String name, String count,
                                           String icon, Color fill, Color line, int route) {
        ComponentesVisuais.RoundPanel card = new ComponentesVisuais.RoundPanel(18).fill(fill).line(line).shadow(false);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(new EmptyBorder(20, 14, 18, 14));
        JLabel glyph = new JLabel(ComponentesVisuais.vectorIcon(icon, 52, new Color(23, 46, 176)));
        glyph.setAlignmentX(.5f);
        String displayName = switch (name) {
            case "Tipos de consulta" -> "Tipos de<br>consulta";
            case "Tipos de saída" -> "Tipos de<br>saída";
            case "Formas de pagamento" -> "Formas de<br>pagamento";
            default -> name;
        };
        JLabel title = TelaLivroCaixa.title(
                "<html><center>" + displayName + "</center></html>", 20);
        title.setAlignmentX(.5f);
        title.setHorizontalAlignment(SwingConstants.CENTER);
        title.setMinimumSize(new Dimension(0, 52));
        title.setPreferredSize(new Dimension(180, 52));
        title.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));
        JLabel amount = new JLabel(count);
        amount.setFont(new Font("Segoe UI", Font.PLAIN, 17));
        amount.setAlignmentX(.5f);
        JButton manage = ComponentesVisuais.primary("Gerenciar", "gear");
        manage.setAlignmentX(.5f);
        manage.setFont(new Font("Segoe UI", Font.BOLD, 15));
        manage.setIconTextGap(6);
        manage.setBorder(new EmptyBorder(10, 6, 10, 6));
        manage.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        manage.setPreferredSize(new Dimension(0, 48));
        manage.addActionListener(e -> {
            if (route == 0) {
                frame.showCustom("Configurações", funcionarios(frame, null));
            } else if (route == 1) {
                frame.showCustom("Configurações", perfis(frame, null));
            } else {
                frame.showCustom("Configurações", auxiliary(frame, route - 2));
            }
        });
        card.add(glyph);
        card.add(Box.createVerticalStrut(14));
        card.add(title);
        card.add(Box.createVerticalStrut(8));
        card.add(amount);
        card.add(Box.createVerticalGlue());
        card.add(manage);
        return card;
    }

    // ------------------------------------------------------------------ funcionários

    /** Tela de Funcionários: lista com busca à esquerda, formulário de cadastro/edição à direita. */
    static JComponent funcionarios(TelaLivroCaixa.JanelaPrincipal frame, Funcionario emEdicao) {
        JPanel root = TelaLivroCaixa.page();
        ComponentesVisuais.RoundPanel body = new ComponentesVisuais.RoundPanel(17).fill(new Color(249, 251, 255));
        body.setLayout(new BorderLayout(0, 14));
        body.setBorder(new EmptyBorder(18, 20, 18, 20));
        body.add(cabecalho("Funcionários", "Cadastre quem usa o sistema e escolha o perfil de cada um.", frame), BorderLayout.NORTH);

        JPanel content = new JPanel(new GridBagLayout());
        content.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.fill = GridBagConstraints.BOTH;
        g.weighty = 1;
        g.gridx = 0;
        g.weightx = 1.55;
        g.insets = new Insets(0, 0, 0, 20);
        content.add(employeeList(frame), g);
        g.gridx = 1;
        g.weightx = 1;
        g.insets = new Insets(0, 0, 0, 0);
        content.add(employeeForm(frame, emEdicao), g);
        body.add(content);
        root.add(body);
        return root;
    }

    private static JComponent cabecalho(String titulo, String subtitulo, TelaLivroCaixa.JanelaPrincipal frame) {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        JPanel texto = new JPanel();
        texto.setOpaque(false);
        texto.setLayout(new BoxLayout(texto, BoxLayout.Y_AXIS));
        JLabel t = TelaLivroCaixa.title(titulo, 32);
        t.setAlignmentX(Component.LEFT_ALIGNMENT);
        texto.add(t);
        JLabel sub = new JLabel(subtitulo);
        sub.setFont(new Font("Segoe UI", Font.PLAIN, 17));
        sub.setForeground(ComponentesVisuais.MUTED);
        sub.setAlignmentX(Component.LEFT_ALIGNMENT);
        texto.add(sub);
        bar.add(texto);
        JButton voltar = ComponentesVisuais.secondary("Voltar", "back");
        voltar.setPreferredSize(new Dimension(150, 46));
        voltar.addActionListener(e -> frame.showPage("Configurações"));
        bar.add(voltar, BorderLayout.EAST);
        return bar;
    }

    private static JComponent employeeList(TelaLivroCaixa.JanelaPrincipal frame) {
        ComponentesVisuais.RoundPanel card = panelCard("Funcionários cadastrados");
        JPanel search = new JPanel(new BorderLayout(10, 0));
        search.setOpaque(false);
        JTextField field = TelaLivroCaixa.modernField("");
        field.setFont(new Font("Segoe UI", Font.PLAIN, 17));
        search.add(field);
        JButton find = ComponentesVisuais.primary("Buscar", "search");
        find.setPreferredSize(new Dimension(140, 46));
        search.add(find, BorderLayout.EAST);

        List<Funcionario> todos = new ArrayList<>(frame.ctx.funcionarios.listar());
        List<Funcionario> funcionarios = new ArrayList<>(todos);
        String[] colunas = {"Código", "Nome", "Perfil", "Ações"};
        DefaultTableModel model = ComponentesVisuais.readOnlyModel(employeeRows(funcionarios), colunas);
        Runnable filtrar = () -> {
            String termo = Campos.normalizar(field.getText());
            funcionarios.clear();
            todos.stream().filter(f -> termo.isEmpty() || Campos.normalizar(f.getNome()).contains(termo))
                    .forEach(funcionarios::add);
            model.setRowCount(0);
            for (Object[] linha : employeeRows(funcionarios)) model.addRow(linha);
        };
        find.addActionListener(e -> filtrar.run());
        ComponentesVisuais.onDocumentChange(field.getDocument(), filtrar);
        JTable table = ComponentesVisuais.modernTable(model);
        table.setRowHeight(46);
        installActions(table, row -> false,
                row -> frame.showCustom("Configurações", funcionarios(frame, funcionarios.get(row))),
                row -> {
            Funcionario alvo = funcionarios.get(row);
            if (TelaLivroCaixa.confirm(frame, "Excluir o funcionário \"" + alvo.getNome() + "\"?")) {
                try {
                    frame.ctx.funcionarios.excluir(alvo.getId());
                    todos.remove(alvo);
                    filtrar.run();
                } catch (RuntimeException exception) {
                    TelaLivroCaixa.error(frame, TelaLivroCaixa.mensagemDe(exception));
                }
            }
        });
        JPanel holder = new JPanel(new BorderLayout(0, 12));
        holder.setOpaque(false);
        holder.add(search, BorderLayout.NORTH);
        holder.add(new JScrollPane(table));
        card.add(holder);
        return card;
    }

    private static JComponent employeeForm(TelaLivroCaixa.JanelaPrincipal frame, Funcionario emEdicao) {
        ComponentesVisuais.RoundPanel p = panelCard(emEdicao == null ? "Novo funcionário" : "Editar funcionário");
        p.setBorder(new EmptyBorder(14, 16, 14, 16));
        JPanel fields = new JPanel();
        fields.setOpaque(false);
        fields.setLayout(new BoxLayout(fields, BoxLayout.Y_AXIS));
        JTextField name = TelaLivroCaixa.modernField(emEdicao == null ? "" : emEdicao.getNome());
        Campos.CampoBusca<Perfil> profile = TelaLivroCaixa.searchBox(frame.ctx.perfis.listar(), Perfil::getDescricao);
        profile.setDica("Digite para buscar o perfil");
        if (emEdicao != null && emEdicao.getPerfil() != null) {
            for (Perfil perfil : frame.ctx.perfis.listar()) {
                if (Objects.equals(perfil.getId(), emEdicao.getPerfil().getId())) profile.setSelectedItem(perfil);
            }
        }
        JPasswordField password = TelaLivroCaixa.modernPassword("");

        JComponent profileLine = profile;
        if (frame.pode(Permissao.PERFIS_GERENCIAR)) {
            JButton novoPerfil = TelasConsultas.largeSecondary("Novo perfil", "plus", 170);
            novoPerfil.addActionListener(e -> TelaLivroCaixa.quickEntry(
                    frame, "Novo perfil",
                    "O novo perfil começa com todas as permissões liberadas; ajuste em Configurações > Perfis.",
                    new String[]{"Nome do perfil"},
                    valores -> profile.adicionar(frame.ctx.perfis.criar(valores[0]))));
            profileLine = TelasConsultas.lineWithButton(profile, novoPerfil);
        }
        fields.add(blocoCampo("Nome", name));
        fields.add(Box.createVerticalStrut(14));
        fields.add(blocoCampo("Perfil", profileLine));
        fields.add(Box.createVerticalStrut(14));
        fields.add(blocoCampo(emEdicao == null ? "Senha" : "Nova senha (em branco mantém a atual)", password));
        fields.add(Box.createVerticalGlue());
        p.add(fields);

        JPanel actions = new JPanel(new GridLayout(1, 2, 10, 0));
        actions.setOpaque(false);
        JButton cancel = ComponentesVisuais.secondary("Cancelar", "close");
        JButton save = ComponentesVisuais.primary("Salvar", "save");
        for (JButton button : new JButton[]{cancel, save}) {
            button.setFont(new Font("Segoe UI", Font.BOLD, 16));
            button.setIconTextGap(6);
            button.setPreferredSize(new Dimension(0, 50));
        }
        cancel.addActionListener(e -> {
            if (emEdicao != null) {
                frame.showCustom("Configurações", funcionarios(frame, null));
                return;
            }
            name.setText("");
            password.setText("");
            profile.setSelectedItem(null);
        });
        save.addActionListener(e -> {
            try {
                Perfil escolhido = profile.getSelectedItem();
                if (escolhido == null) throw new br.com.livrocaixa.exception.ValidacaoException(
                        "Escolha o perfil na lista (ou crie um novo).");
                if (emEdicao == null) {
                    Funcionario novo = new Funcionario();
                    novo.setNome(name.getText().trim());
                    novo.setSenha(new String(password.getPassword()));
                    novo.setPerfil(escolhido);
                    frame.ctx.funcionarios.salvar(novo);
                } else {
                    frame.ctx.funcionarios.atualizar(emEdicao.getId(), name.getText(),
                            escolhido, new String(password.getPassword()));
                }
                TelaLivroCaixa.info(frame, "Funcionário salvo com sucesso.");
                frame.showCustom("Configurações", funcionarios(frame, null));
            } catch (RuntimeException exception) {
                TelaLivroCaixa.error(frame, TelaLivroCaixa.mensagemDe(exception));
            }
        });
        actions.add(cancel);
        actions.add(save);
        p.add(actions, BorderLayout.SOUTH);
        return p;
    }

    /** Rótulo em negrito acima do campo, sem alturas fixas (os campos já têm altura própria). */
    private static JComponent blocoCampo(String label, JComponent field) {
        JPanel p = new JPanel(new BorderLayout(0, 6));
        p.setOpaque(false);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel l = new JLabel(label);
        l.setFont(new Font("Segoe UI", Font.BOLD, 16));
        p.add(l, BorderLayout.NORTH);
        p.add(field);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 82));
        return p;
    }

    // ------------------------------------------------------------------ perfis

    /** Tela de Perfis: lista à esquerda; à direita, novo perfil ou edição do nome e das permissões. */
    static JComponent perfis(TelaLivroCaixa.JanelaPrincipal frame, Perfil emEdicao) {
        JPanel root = TelaLivroCaixa.page();
        ComponentesVisuais.RoundPanel body = new ComponentesVisuais.RoundPanel(17).fill(new Color(249, 251, 255));
        body.setLayout(new BorderLayout(0, 14));
        body.setBorder(new EmptyBorder(18, 20, 18, 20));
        body.add(cabecalho("Perfis", "Defina o que cada perfil pode ver e fazer no sistema.", frame), BorderLayout.NORTH);

        JPanel content = new JPanel(new GridBagLayout());
        content.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.fill = GridBagConstraints.BOTH;
        g.weighty = 1;
        g.gridx = 0;
        g.weightx = 1;
        g.insets = new Insets(0, 0, 0, 20);
        content.add(profileList(frame), g);
        g.gridx = 1;
        g.weightx = 1.2;
        g.insets = new Insets(0, 0, 0, 0);
        content.add(emEdicao == null ? novoPerfilForm(frame) : edicaoDePerfil(frame, emEdicao), g);
        body.add(content);
        root.add(body);
        return root;
    }

    private static JComponent profileList(TelaLivroCaixa.JanelaPrincipal frame) {
        ComponentesVisuais.RoundPanel card = panelCard("Perfis cadastrados");
        List<Perfil> lista = new ArrayList<>(frame.ctx.perfis.listar());
        DefaultTableModel model = ComponentesVisuais.readOnlyModel(profileRows(lista), "Código", "Perfil", "Ações");
        JTable table = ComponentesVisuais.modernTable(model);
        table.setRowHeight(46);
        table.getColumnModel().getColumn(0).setPreferredWidth(70);
        table.getColumnModel().getColumn(1).setPreferredWidth(200);
        installActions(table, row -> false,
                row -> frame.showCustom("Configurações", perfis(frame, lista.get(row))),
                row -> {
            Perfil alvo = lista.get(row);
            if (TelaLivroCaixa.confirm(frame, "Excluir o perfil \"" + alvo.getDescricao() + "\"?")) {
                try {
                    frame.ctx.perfis.excluir(alvo.getId());
                    frame.showCustom("Configurações", perfis(frame, null));
                } catch (RuntimeException exception) {
                    TelaLivroCaixa.error(frame, TelaLivroCaixa.mensagemDe(exception));
                }
            }
        });
        card.add(new JScrollPane(table));
        return card;
    }

    private static Object[][] profileRows(List<Perfil> perfis) {
        return perfis.stream()
                .map(x -> new Object[]{String.format("%03d", x.getId()), x.getDescricao(), ""})
                .toArray(Object[][]::new);
    }

    private static JComponent novoPerfilForm(TelaLivroCaixa.JanelaPrincipal frame) {
        ComponentesVisuais.RoundPanel p = panelCard("Novo perfil");
        p.setBorder(new EmptyBorder(14, 16, 14, 16));
        JPanel fields = new JPanel();
        fields.setOpaque(false);
        fields.setLayout(new BoxLayout(fields, BoxLayout.Y_AXIS));
        JTextField name = TelaLivroCaixa.modernField("");
        fields.add(blocoCampo("Nome do perfil", name));
        fields.add(Box.createVerticalStrut(14));
        fields.add(flowTip("O perfil novo começa com todas as permissões liberadas.", "info", ComponentesVisuais.BLUE));
        fields.add(Box.createVerticalStrut(6));
        fields.add(flowTip("Depois de criar, use Editar na lista para desmarcar o que ele não deve acessar.", "edit",
                ComponentesVisuais.BLUE));
        p.add(fields);

        JPanel actions = new JPanel(new GridLayout(1, 2, 10, 0));
        actions.setOpaque(false);
        JButton cancel = ComponentesVisuais.secondary("Limpar", "close");
        JButton save = ComponentesVisuais.primary("Criar perfil", "save");
        for (JButton button : new JButton[]{cancel, save}) {
            button.setFont(new Font("Segoe UI", Font.BOLD, 16));
            button.setPreferredSize(new Dimension(0, 50));
        }
        cancel.addActionListener(e -> name.setText(""));
        save.addActionListener(e -> {
            try {
                Perfil criado = frame.ctx.perfis.criar(name.getText());
                TelaLivroCaixa.info(frame, "Perfil criado com todas as permissões liberadas.");
                frame.showCustom("Configurações", perfis(frame, criado));
            } catch (RuntimeException exception) {
                TelaLivroCaixa.error(frame, TelaLivroCaixa.mensagemDe(exception));
            }
        });
        actions.add(cancel);
        actions.add(save);
        p.add(actions, BorderLayout.SOUTH);
        return p;
    }

    /** Nome do perfil e lista de permissões (checkbox + descrição), agrupadas por tela. */
    private static JComponent edicaoDePerfil(TelaLivroCaixa.JanelaPrincipal frame, Perfil perfil) {
        ComponentesVisuais.RoundPanel p = panelCard("Editar perfil");
        p.setBorder(new EmptyBorder(14, 16, 14, 16));
        boolean admin = perfil.isAdministrador();
        JTextField name = TelaLivroCaixa.modernField(perfil.getDescricao());
        name.setEnabled(!admin);

        Map<Permissao, JCheckBox> caixas = new java.util.EnumMap<>(Permissao.class);
        Campos.PainelRolavel lista = new Campos.PainelRolavel(null);
        lista.setLayout(new BoxLayout(lista, BoxLayout.Y_AXIS));
        lista.setBorder(new EmptyBorder(4, 2, 4, 8));
        for (Map.Entry<String, List<Permissao>> grupo : Permissao.porGrupo().entrySet()) {
            JLabel titulo = TelaLivroCaixa.title(grupo.getKey(), 18);
            titulo.setForeground(new Color(23, 54, 178));
            titulo.setAlignmentX(Component.LEFT_ALIGNMENT);
            titulo.setBorder(new EmptyBorder(8, 0, 4, 0));
            lista.add(titulo);
            for (Permissao permissao : grupo.getValue()) {
                JCheckBox caixa = new JCheckBox(permissao.getDescricao());
                caixa.setOpaque(false);
                Campos.estilizarCaixa(caixa);
                caixa.setBorder(new EmptyBorder(3, 0, 3, 0));
                caixa.setFont(new Font("Segoe UI", Font.PLAIN, 16));
                caixa.setForeground(ComponentesVisuais.INK);
                caixa.setSelected(perfil.temPermissao(permissao));
                caixa.setEnabled(!admin);
                caixa.setAlignmentX(Component.LEFT_ALIGNMENT);
                caixa.setCursor(Cursor.getPredefinedCursor(admin ? Cursor.DEFAULT_CURSOR : Cursor.HAND_CURSOR));
                caixas.put(permissao, caixa);
                lista.add(caixa);
            }
        }
        JScrollPane rolagem = Campos.rolagemVertical(lista);
        rolagem.setBorder(new LineBorder(new Color(206, 218, 238), 1, true));
        rolagem.setOpaque(true);
        rolagem.getViewport().setOpaque(true);
        rolagem.getViewport().setBackground(Color.WHITE);

        JPanel topo = new JPanel(new BorderLayout(0, 8));
        topo.setOpaque(false);
        topo.add(blocoCampo("Nome do perfil", name), BorderLayout.NORTH);
        JPanel marcadores = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        marcadores.setOpaque(false);
        if (admin) {
            marcadores.add(flowTip("O Administrador sempre possui todas as permissões.", "shield", ComponentesVisuais.BLUE));
        } else {
            JLabel titulo = TelaLivroCaixa.title("Permissões", 20);
            titulo.setBorder(new EmptyBorder(0, 0, 0, 12));
            marcadores.add(titulo);
            JButton todas = ComponentesVisuais.secondary("Marcar todas", "check");
            JButton nenhuma = ComponentesVisuais.secondary("Desmarcar todas", "close");
            todas.addActionListener(e -> caixas.values().forEach(c -> c.setSelected(true)));
            nenhuma.addActionListener(e -> caixas.values().forEach(c -> c.setSelected(false)));
            for (JButton b : new JButton[]{todas, nenhuma}) {
                b.setFont(new Font("Segoe UI", Font.BOLD, 14));
                b.setPreferredSize(new Dimension(b == todas ? 190 : 205, 40));
                marcadores.add(b);
            }
        }
        topo.add(marcadores, BorderLayout.SOUTH);
        p.add(topo, BorderLayout.NORTH);
        p.add(rolagem);

        JPanel actions = new JPanel(new GridLayout(1, 2, 10, 0));
        actions.setOpaque(false);
        JButton cancel = ComponentesVisuais.secondary("Cancelar", "close");
        JButton save = ComponentesVisuais.primary("Salvar perfil", "save");
        for (JButton button : new JButton[]{cancel, save}) {
            button.setFont(new Font("Segoe UI", Font.BOLD, 16));
            button.setPreferredSize(new Dimension(0, 50));
        }
        cancel.addActionListener(e -> frame.showCustom("Configurações", perfis(frame, null)));
        save.addActionListener(e -> {
            try {
                if (!admin) {
                    frame.ctx.perfis.salvar(new Perfil(perfil.getId(), name.getText().trim()));
                    List<Permissao> marcadas = new ArrayList<>();
                    caixas.forEach((permissao, caixa) -> { if (caixa.isSelected()) marcadas.add(permissao); });
                    frame.ctx.perfis.atualizarPermissoes(perfil.getId(), marcadas);
                }
                TelaLivroCaixa.info(frame, admin ? "O perfil Administrador não tem o que alterar."
                        : "Perfil salvo. As permissões valem a partir do próximo acesso de quem usa este perfil.");
                frame.showCustom("Configurações", perfis(frame, null));
            } catch (RuntimeException exception) {
                TelaLivroCaixa.error(frame, TelaLivroCaixa.mensagemDe(exception));
            }
        });
        actions.add(cancel);
        actions.add(save);
        p.add(actions, BorderLayout.SOUTH);
        return p;
    }

    static JComponent auxiliary(TelaLivroCaixa.JanelaPrincipal frame, int selected) {
        JPanel root = TelaLivroCaixa.page();
        ComponentesVisuais.RoundPanel body = new ComponentesVisuais.RoundPanel(17).fill(new Color(249, 251, 255));
        body.setLayout(new BorderLayout(0, 14));
        body.setBorder(new EmptyBorder(14, 16, 14, 16));
        JPanel heading = new JPanel();
        heading.setOpaque(false);
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        heading.add(TelaLivroCaixa.title("Cadastros auxiliares", 32));
        heading.add(new JLabel("Escolha uma categoria, preencha o formulário ao lado e salve."));
        JPanel headingBar = new JPanel(new BorderLayout());
        headingBar.setOpaque(false);
        headingBar.add(heading);
        boolean viaConfiguracoes = frame.podeConfigurar();
        JButton back = ComponentesVisuais.secondary(
                viaConfiguracoes ? "Voltar para configurações" : "Voltar para saídas", "back");
        back.setPreferredSize(new Dimension(340, 48));
        back.addActionListener(e -> frame.showPage(viaConfiguracoes ? "Configurações" : "Saídas"));
        headingBar.add(back, BorderLayout.EAST);
        body.add(headingBar, BorderLayout.NORTH);

        // Cada aba aparece só para quem tem a permissão do cadastro; "selected" usa 0=consulta, 1=saída, 2=pagamento.
        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(new Font("Segoe UI", Font.BOLD, 18));
        String[] titulos = {"Tipos de consulta", "Tipos de saída", "Formas de pagamento"};
        if (frame.pode(Permissao.TIPOS_CONSULTA_GERENCIAR)) {
            tabs.addTab(titulos[0], categoryEditor(
                    frame,
                    new FonteCategoria() {
                        public List<? extends DominioSimples> listar() { return frame.ctx.tiposConsulta.listar(); }
                        public void salvar(Integer id, String descricao) { frame.ctx.tiposConsulta.salvar(new TipoConsulta(id, descricao)); }
                        public void excluir(Integer id) { frame.ctx.tiposConsulta.excluir(id); }
                    },
                    "tipo de consulta",
                    "Estas opções aparecem no cadastro de consultas."));
        }
        if (frame.pode(Permissao.TIPOS_SAIDA_GERENCIAR)) {
            tabs.addTab(titulos[1], categoryEditor(
                    frame,
                    new FonteCategoria() {
                        public List<? extends DominioSimples> listar() { return frame.ctx.tiposSaida.listar(); }
                        public void salvar(Integer id, String descricao) { frame.ctx.tiposSaida.salvar(new TipoSaida(id, descricao)); }
                        public void excluir(Integer id) { frame.ctx.tiposSaida.excluir(id); }
                    },
                    "tipo de saída",
                    "Estas opções aparecem no cadastro de saídas."));
        }
        if (frame.pode(Permissao.FORMAS_PAGAMENTO_GERENCIAR)) {
            tabs.addTab(titulos[2], categoryEditor(
                    frame,
                    new FonteCategoria() {
                        public List<? extends DominioSimples> listar() { return frame.ctx.formasPagamento.listar(); }
                        public void salvar(Integer id, String descricao) { frame.ctx.formasPagamento.salvar(new FormaPagamento(id, descricao)); }
                        public void excluir(Integer id) { frame.ctx.formasPagamento.excluir(id); }
                    },
                    "forma de pagamento",
                    "Estas opções aparecem no registro de pagamentos."));
        }
        for (int i = 0; i < tabs.getTabCount(); i++) {
            if (tabs.getTitleAt(i).equals(titulos[Math.max(0, Math.min(selected, 2))])) tabs.setSelectedIndex(i);
        }
        body.add(tabs);

        ComponentesVisuais.RoundPanel tips = new ComponentesVisuais.RoundPanel(12).fill(new Color(231, 240, 255)).shadow(false);
        tips.setLayout(new GridLayout(1, 4, 10, 0));
        tips.setBorder(new EmptyBorder(10, 14, 10, 14));
        tips.add(flowTip("Registros em uso são protegidos", "shield", ComponentesVisuais.RED));
        tips.add(flowTip("Escolha uma categoria", "card", new Color(111, 76, 205)));
        tips.add(flowTip("Preencha o formulário ou clique em Editar", "edit", ComponentesVisuais.BLUE));
        tips.add(flowTip("Salve as alterações", "save", ComponentesVisuais.GREEN));
        body.add(tips, BorderLayout.SOUTH);
        root.add(body);
        return root;
    }

    /** Operações de um cadastro auxiliar, ligadas ao Controller correspondente. */
    private interface FonteCategoria {
        List<? extends DominioSimples> listar();
        void salvar(Integer id, String descricao);
        void excluir(Integer id);
    }

    private static JComponent categoryEditor(TelaLivroCaixa.JanelaPrincipal frame, FonteCategoria fonte,
                                             String singular, String hint) {
        JPanel content = new JPanel(new GridLayout(1, 2, 18, 0));
        content.setBorder(new EmptyBorder(14, 8, 14, 8));
        content.setOpaque(false);

        List<DominioSimples> itens = new ArrayList<>(fonte.listar());
        ComponentesVisuais.RoundPanel left = panelCard(capitalize(singular) + " cadastrados");
        JLabel helper = new JLabel(
                hint, ComponentesVisuais.vectorIcon("info", 22, ComponentesVisuais.BLUE), SwingConstants.LEFT);
        helper.setForeground(new Color(23, 54, 178));
        left.add(helper, BorderLayout.NORTH);
        DefaultTableModel model = ComponentesVisuais.readOnlyModel(listRows(itens), "Código", "Descrição", "Ações");
        JTable table = ComponentesVisuais.modernTable(model);
        left.add(new JScrollPane(table));

        JLabel formTitle = TelaLivroCaixa.title("Novo " + singular, 20);
        ComponentesVisuais.RoundPanel right = panelCard("");
        right.add(formTitle, BorderLayout.NORTH);
        JPanel form = new JPanel();
        form.setOpaque(false);
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        JTextField description = TelaLivroCaixa.modernField("");
        form.add(fieldBlock("Descrição", description));
        right.add(form);
        JPanel actions = new JPanel(new GridLayout(1, 2, 10, 0));
        actions.setOpaque(false);
        JButton cancel = ComponentesVisuais.secondary("Cancelar", "close");
        JButton save = ComponentesVisuais.primary("Salvar", "save");
        actions.add(cancel);
        actions.add(save);
        right.add(actions, BorderLayout.SOUTH);

        Runnable recarregar = () -> {
            itens.clear();
            itens.addAll(fonte.listar());
            model.setDataVector(listRows(itens), new String[]{"Código", "Descrição", "Ações"});
        };
        final Integer[] editing = {null};
        cancel.addActionListener(e -> {
            editing[0] = null;
            description.setText("");
            formTitle.setText("Novo " + singular);
        });
        save.addActionListener(e -> {
            try {
                fonte.salvar(editing[0], description.getText().trim());
                recarregar.run();
                editing[0] = null;
                description.setText("");
                formTitle.setText("Novo " + singular);
            } catch (RuntimeException exception) {
                TelaLivroCaixa.error(frame, TelaLivroCaixa.mensagemDe(exception));
            }
        });
        // A proteção de registros em uso é feita pelo Controller ao excluir.
        installActions(
                table,
                row -> false,
                row -> {
                    editing[0] = itens.get(row).getId();
                    description.setText(itens.get(row).getDescricao());
                    formTitle.setText("Editar " + singular);
                    description.requestFocusInWindow();
                },
                row -> {
                    if (TelaLivroCaixa.confirm(frame,
                            "Excluir o cadastro \"" + itens.get(row).getDescricao() + "\"?")) {
                        try {
                            fonte.excluir(itens.get(row).getId());
                            recarregar.run();
                        } catch (RuntimeException exception) {
                            TelaLivroCaixa.error(frame, TelaLivroCaixa.mensagemDe(exception));
                        }
                    }
                });
        content.add(left);
        content.add(right);
        return content;
    }

    private static JLabel flowTip(String text, String icon, Color color) {
        JLabel tip = new JLabel(text, ComponentesVisuais.vectorIcon(icon, 22, color), SwingConstants.LEFT);
        tip.setIconTextGap(9);
        tip.setFont(new Font("Segoe UI", Font.BOLD, 14));
        tip.setForeground(ComponentesVisuais.INK);
        return tip;
    }

    private static void installActions(JTable table, IntPredicate locked,
                                       java.util.function.IntConsumer edit,
                                       java.util.function.IntConsumer delete) {
        int col = table.getColumnCount() - 1;
        table.getColumnModel().getColumn(col).setCellRenderer(new ActionRenderer(locked));
        table.getColumnModel().getColumn(col).setMinWidth(150);
        table.getColumnModel().getColumn(col).setPreferredWidth(170);
        ComponentesVisuais.onClick(table, e -> {
            int view = table.rowAtPoint(e.getPoint());
            int column = table.columnAtPoint(e.getPoint());
            if (view < 0 || column != col) return;
            int model = table.convertRowIndexToModel(view);
            Rectangle r = table.getCellRect(view, column, true);
            if (e.getX() - r.x < r.width / 2) {
                edit.accept(model);
            } else {
                delete.accept(model);
            }
        });
    }

    private static Object[][] employeeRows(List<Funcionario> funcionarios) {
        return funcionarios.stream()
                .map(x -> new Object[]{String.format("%03d", x.getId()), x.getNome(),
                        x.getPerfil() == null ? "—" : x.getPerfil().getDescricao(), ""})
                .toArray(Object[][]::new);
    }

    private static Object[][] listRows(List<DominioSimples> itens) {
        return itens.stream()
                .map(x -> new Object[]{String.format("%03d", x.getId()), x.getDescricao(), ""})
                .toArray(Object[][]::new);
    }

    private static JPanel statsRow(JComponent... cards) {
        JPanel row = new JPanel(new GridLayout(1, cards.length, 10, 0));
        row.setOpaque(false);
        for (JComponent c : cards) row.add(c);
        return row;
    }

    private static JComponent stat(String title, String value, Color fill, Color line) {
        ComponentesVisuais.RoundPanel p = new ComponentesVisuais.RoundPanel(14).fill(fill).line(line).shadow(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(10, 18, 10, 18));
        JLabel t = TelaLivroCaixa.title(title, 18);
        JLabel v = TelaLivroCaixa.title(value, 22);
        v.setForeground(new Color(20, 40, 184));
        p.add(t);
        p.add(Box.createVerticalStrut(5));
        p.add(v);
        return p;
    }

    private static ComponentesVisuais.RoundPanel panelCard(String title) {
        return panelCard(title, "");
    }

    private static ComponentesVisuais.RoundPanel panelCard(String title, String subtitle) {
        ComponentesVisuais.RoundPanel p = new ComponentesVisuais.RoundPanel(14).fill(Color.WHITE).shadow(false);
        p.setLayout(new BorderLayout(0, 8));
        p.setBorder(new EmptyBorder(10, 12, 10, 12));
        if (!title.isBlank()) {
            JPanel heading = new JPanel();
            heading.setOpaque(false);
            heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
            heading.add(TelaLivroCaixa.title(title, 20));
            if (!subtitle.isBlank()) {
                heading.add(Box.createVerticalStrut(2));
                JLabel explanation = new JLabel(subtitle);
                explanation.setFont(new Font("Segoe UI", Font.PLAIN, 14));
                explanation.setForeground(ComponentesVisuais.MUTED);
                heading.add(explanation);
            }
            p.add(heading, BorderLayout.NORTH);
        }
        return p;
    }

    private static JComponent sessionCard(String title, String first, String second,
                                          Color color, String icon) {
        ComponentesVisuais.RoundPanel p = new ComponentesVisuais.RoundPanel(13)
                .fill(new Color(color.getRed(), color.getGreen(), color.getBlue(), 23))
                .line(new Color(color.getRed(), color.getGreen(), color.getBlue(), 115))
                .shadow(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(14, 10, 14, 10));
        JLabel h = new JLabel(title, ComponentesVisuais.vectorIcon(icon, 24, color), SwingConstants.LEFT);
        h.setIconTextGap(6);
        h.setFont(new Font("Segoe UI", Font.BOLD, 16));
        p.add(h);
        p.add(Box.createVerticalStrut(13));
        JLabel firstLabel = new JLabel(first);
        firstLabel.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        p.add(firstLabel);
        JLabel value = TelaLivroCaixa.title(second, second.length() > 16 ? 14 : 17);
        value.setForeground(new Color(18, 39, 185));
        p.add(Box.createVerticalStrut(5));
        p.add(value);
        return p;
    }

    private static ComponentesVisuais.RoundPanel tableCard(String title, String[] columns,
                                               Object[][] rows, String footer) {
        return tableCard(title, columns, rows, footer, 10);
    }

    /** Tabela com altura para {@code linhasVisiveis} linhas; o que passar disso rola dentro do cartão. */
    private static ComponentesVisuais.RoundPanel tableCard(String title, String[] columns,
                                               Object[][] rows, String footer, int linhasVisiveis) {
        ComponentesVisuais.RoundPanel p = panelCard(title);
        JTable table = ComponentesVisuais.modernTable(ComponentesVisuais.readOnlyModel(rows, columns));
        table.setRowHeight(32);
        ajustarLarguras(table);
        JScrollPane rolagem = new JScrollPane(table);
        rolagem.setPreferredSize(new Dimension(0, 36 + 32 * linhasVisiveis + 4));
        rolagem.setMinimumSize(new Dimension(0, 120));
        p.add(rolagem);
        if (!footer.isBlank()) {
            JLabel f = new JLabel(footer);
            f.setFont(new Font("Segoe UI", Font.BOLD, 14));
            f.setOpaque(true);
            f.setBackground(new Color(232, 238, 248));
            f.setBorder(new EmptyBorder(6, 8, 6, 8));
            p.add(f, BorderLayout.SOUTH);
        }
        return p;
    }

    private static JComponent blocoFixo(JComponent bloco, int largura) {
        bloco.setPreferredSize(new Dimension(largura, 72));
        bloco.setMinimumSize(new Dimension(largura, 72));
        return bloco;
    }

    /** Dá a cada coluna a largura do seu conteúdo (limitada), para a tabela encolher de forma proporcional. */
    private static void ajustarLarguras(JTable table) {
        FontMetrics metrics = table.getFontMetrics(table.getFont());
        for (int column = 0; column < table.getColumnCount(); column++) {
            int largura = metrics.stringWidth(String.valueOf(table.getColumnName(column)));
            for (int row = 0; row < Math.min(table.getRowCount(), 60); row++) {
                largura = Math.max(largura, metrics.stringWidth(String.valueOf(table.getValueAt(row, column))));
            }
            table.getColumnModel().getColumn(column).setPreferredWidth(Math.min(largura + 22, 260));
        }
    }

    private static JComponent fieldBlock(String label, JComponent field) {
        JPanel p = new JPanel(new BorderLayout(0, 4));
        p.setOpaque(false);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.setMinimumSize(new Dimension(0, 72));
        p.setPreferredSize(new Dimension(250, 72));
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 72));
        field.setPreferredSize(new Dimension(250, 46));
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        JLabel l = new JLabel(label);
        l.setFont(new Font("Segoe UI", Font.BOLD, 15));
        p.add(l, BorderLayout.NORTH);
        p.add(field);
        return p;
    }
    private static String capitalize(String s) { return Character.toUpperCase(s.charAt(0)) + s.substring(1); }


    private static final class ReportTabButton extends JButton {
        private boolean selected;

        ReportTabButton(String text, Icon icon) {
            super(text, icon);
            setIconTextGap(12);
            setFont(new Font("Segoe UI", Font.BOLD, 19));
            setForeground(ComponentesVisuais.INK);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(0, 58));
        }

        @Override
        public void setSelected(boolean selected) {
            super.setSelected(selected);
            this.selected = selected;
            setForeground(selected ? Color.WHITE : ComponentesVisuais.INK);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            ComponentesVisuais.antialias(g);
            g.setColor(selected ? ComponentesVisuais.BLUE : new Color(237, 242, 250));
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
            g.setColor(selected ? ComponentesVisuais.BLUE : new Color(167, 186, 218));
            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    private static final class ActionRenderer implements TableCellRenderer {
        private final IntPredicate locked;

        ActionRenderer(IntPredicate locked) {
            this.locked = locked;
        }

        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                       boolean focus, int row, int column) {
            JPanel p = new JPanel(new GridBagLayout());
            p.setBorder(new EmptyBorder(3, 4, 3, 4));
            p.setBackground(selected ? table.getSelectionBackground()
                    : row % 2 == 0 ? Color.WHITE : new Color(249, 251, 255));
            JButton edit = new ComponentesVisuais.RoundButton(
                    "Editar", ComponentesVisuais.vectorIcon("edit", 15, ComponentesVisuais.BLUE),
                    new Color(231, 240, 255), ComponentesVisuais.BLUE);
            boolean isLocked = locked.test(table.convertRowIndexToModel(row));
            JButton del = new ComponentesVisuais.RoundButton(
                    isLocked ? "Em uso" : "Excluir",
                    ComponentesVisuais.vectorIcon("trash", 15, isLocked ? Color.GRAY : ComponentesVisuais.RED),
                    isLocked ? new Color(235, 235, 235) : new Color(255, 235, 237),
                    isLocked ? Color.GRAY : ComponentesVisuais.RED);
            edit.setFont(new Font("Segoe UI", Font.BOLD, 12));
            del.setFont(new Font("Segoe UI", Font.BOLD, 12));
            edit.setIconTextGap(5);
            del.setIconTextGap(5);
            edit.setBorder(new EmptyBorder(4, 6, 4, 6));
            del.setBorder(new EmptyBorder(4, 6, 4, 6));
            ComponentesVisuais.addActionPair(p, edit, del);
            return p;
        }
    }

    private static final class HorizontalBarChart extends JComponent {
        private final String[] labels;
        private final double[] values;
        private final boolean money;
        private final Color accent;

        HorizontalBarChart(String[] labels, double[] values, boolean money, Color accent) {
            this.labels = labels;
            this.values = values;
            this.money = money;
            this.accent = accent;
            setPreferredSize(new Dimension(0, 230));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            ComponentesVisuais.antialias(g);
            int left = 215;
            int right = 100;
            int top = 28;
            int bottom = 14;
            int w = getWidth() - left - right;
            int h = getHeight() - top - bottom;
            double max = 1;
            for (double v : values) max = Math.max(max, v);
            int row = Math.max(18, h / Math.max(1, values.length));
            int barHeight = Math.min(18, Math.max(12, row - 4));
            int chartWidth = Math.max(1, w - 20);

            g.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            g.setColor(ComponentesVisuais.MUTED);
            g.drawString("0", left, 15);
            String maximum = formatChartValue(max, money);
            FontMetrics scaleMetrics = g.getFontMetrics();
            g.drawString(maximum, left + chartWidth - scaleMetrics.stringWidth(maximum), 15);
            g.setColor(new Color(225, 232, 243));
            for (int step = 0; step <= 4; step++) {
                int x = left + chartWidth * step / 4;
                g.drawLine(x, top - 3, x, getHeight() - bottom);
            }

            for (int i = 0; i < values.length; i++) {
                int y = top + i * row + 2;
                int bw = (int) (values[i] / max * chartWidth);
                g.setColor(ComponentesVisuais.INK);
                g.setFont(new Font("Segoe UI", Font.BOLD, 13));
                FontMetrics fm = g.getFontMetrics();
                g.drawString(labels[i], left - 12 - fm.stringWidth(labels[i]), y + barHeight - 2);
                g.setColor(new Color(235, 240, 247));
                g.fillRoundRect(left, y, chartWidth, barHeight, 8, 8);
                Color end = accent.darker();
                g.setPaint(new GradientPaint(left, y, accent, left + bw, y, end));
                g.fillRoundRect(left, y, Math.max(8, bw), barHeight, 8, 8);
                String val = formatChartValue(values[i], money);
                g.setColor(ComponentesVisuais.INK);
                g.setFont(new Font("Segoe UI", Font.BOLD, 13));
                int valueX = Math.min(left + bw + 10, getWidth() - right + 12);
                g.drawString(val, valueX, y + barHeight - 2);
            }
            g.dispose();
        }

        private static String formatChartValue(double value, boolean money) {
            if (!money) return String.format("%.0f", value);
            return "R$ " + String.format("%,.2f", value)
                    .replace(',', 'X').replace('.', ',').replace('X', '.');
        }
    }

    private static final class TwoBarChart extends JComponent {
        final double income, expense;

        TwoBarChart(double income, double expense) {
            this.income = income;
            this.expense = expense;
            setPreferredSize(new Dimension(0, 190));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            ComponentesVisuais.antialias(g);
            int top = 30;
            int bottom = 30;
            int base = getHeight() - bottom;
            int maxH = base - top;
            double max = Math.max(1, Math.max(income, expense));
            int bar = Math.min(120, getWidth() / 5);
            int gap = 70;
            int total = bar * 2 + gap;
            int start = (getWidth() - total) / 2;
            g.setFont(new Font("Segoe UI",Font.PLAIN,11));
            for (int step=0;step<=4;step++) {
                int y=base-(maxH-22)*step/4;
                g.setColor(new Color(226,233,243));
                g.drawLine(28,y,getWidth()-18,y);
                g.setColor(ComponentesVisuais.MUTED);
                String scale="R$ "+String.format("%,.0f",max*step/4)
                        .replace(',', 'X').replace('.', ',').replace('X', '.');
                g.drawString(scale,32,y-3);
            }
            paintBar(g,start,base,bar,maxH,income,max,new Color(22,158,76),"Entradas");
            paintBar(g,start+bar+gap,base,bar,maxH,expense,max,new Color(225,55,65),"Saídas");
            g.dispose();
        }

        private void paintBar(Graphics2D g, int x, int base, int w, int maxH,
                              double value, double max, Color color, String label) {
            int h = (int) (value / max * (maxH - 22));
            g.setPaint(new GradientPaint(x, base - h, color.brighter(), x + w, base - h, color));
            g.fillRoundRect(x,base-h,w,h,12,12);
            g.setColor(ComponentesVisuais.INK);
            g.setFont(new Font("Segoe UI", Font.BOLD, 14));
            String v = "R$ " + String.format("%,.2f", value)
                    .replace(',', 'X').replace('.', ',').replace('X', '.');
            FontMetrics fm = g.getFontMetrics();
            g.drawString(v, x + (w - fm.stringWidth(v)) / 2, base - h - 6);
            g.drawString(label, x + (w - fm.stringWidth(label)) / 2, base + 20);
        }
    }
}
