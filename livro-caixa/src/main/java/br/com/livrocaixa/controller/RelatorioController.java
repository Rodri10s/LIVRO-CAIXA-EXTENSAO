package br.com.livrocaixa.controller;

import br.com.livrocaixa.controller.dto.RelatorioConsultas;
import br.com.livrocaixa.controller.dto.RelatorioEntradas;
import br.com.livrocaixa.controller.dto.RelatorioFluxoCaixa;
import br.com.livrocaixa.controller.dto.RelatorioSaidas;
import br.com.livrocaixa.dao.ConsultaDAO;
import br.com.livrocaixa.dao.PagamentoDAO;
import br.com.livrocaixa.dao.SaidaDAO;
import br.com.livrocaixa.exception.ValidacaoException;
import br.com.livrocaixa.model.Consulta;
import br.com.livrocaixa.model.Funcionario;
import br.com.livrocaixa.model.Permissao;
import br.com.livrocaixa.model.Pagamento;
import br.com.livrocaixa.model.Saida;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;

/**
 * Controller responsável pela geração de relatórios consolidados de fluxo de caixa
 * (entradas, saídas e saldo) por ano, mês ou data específica e pela delegação da
 * exportação em PDF (UC006, RF11, RNF003, RNF006).
 * <p>
 * Acesso <strong>exclusivo</strong> do perfil Administrador.
 */
public class RelatorioController extends ControllerBase {

    private static final DateTimeFormatter FORMATO_DATA_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final PagamentoDAO pagamentoDAO;
    private final SaidaDAO saidaDAO;
    private final ConsultaDAO consultaDAO; // opcional: só o relatório de consultas precisa dele
    private final ExportadorRelatorio exportadorRelatorio;

    public RelatorioController(PagamentoDAO pagamentoDAO, SaidaDAO saidaDAO) {
        this(pagamentoDAO, saidaDAO, null, null, SessaoUsuario.getInstancia());
    }

    public RelatorioController(
            PagamentoDAO pagamentoDAO,
            SaidaDAO saidaDAO,
            ExportadorRelatorio exportadorRelatorio) {
        this(pagamentoDAO, saidaDAO, null, exportadorRelatorio, SessaoUsuario.getInstancia());
    }

    public RelatorioController(
            PagamentoDAO pagamentoDAO,
            SaidaDAO saidaDAO,
            ConsultaDAO consultaDAO,
            ExportadorRelatorio exportadorRelatorio) {
        this(pagamentoDAO, saidaDAO, consultaDAO, exportadorRelatorio, SessaoUsuario.getInstancia());
    }

    public RelatorioController(
            PagamentoDAO pagamentoDAO,
            SaidaDAO saidaDAO,
            ExportadorRelatorio exportadorRelatorio,
            SessaoUsuario sessao) {
        this(pagamentoDAO, saidaDAO, null, exportadorRelatorio, sessao);
    }

    public RelatorioController(
            PagamentoDAO pagamentoDAO,
            SaidaDAO saidaDAO,
            ConsultaDAO consultaDAO,
            ExportadorRelatorio exportadorRelatorio,
            SessaoUsuario sessao) {
        super(sessao);
        this.pagamentoDAO = Objects.requireNonNull(pagamentoDAO, "PagamentoDAO não pode ser nulo.");
        this.saidaDAO = Objects.requireNonNull(saidaDAO, "SaidaDAO não pode ser nulo.");
        this.consultaDAO = consultaDAO;
        this.exportadorRelatorio = exportadorRelatorio;
    }

    // ------------------------------------------------------------ relatórios por aba (com filtro de funcionário)

    /**
     * Fluxo de caixa do intervalo, opcionalmente só com os lançamentos de um funcionário
     * (mesmo filtro da tela de relatórios). {@code funcionario} nulo = todos.
     */
    public RelatorioFluxoCaixa gerarFluxoCaixaFiltrado(LocalDate inicio, LocalDate fim, Funcionario funcionario) {
        RelatorioFluxoCaixa todos = gerarFluxoCaixa(inicio, fim);
        if (funcionario == null) return todos;
        List<Pagamento> entradas = todos.getEntradas().stream().filter(p -> doFuncionario(p.getFuncionario(), funcionario)).toList();
        List<Saida> saidas = todos.getSaidas().stream().filter(s -> doFuncionario(s.getFuncionario(), funcionario)).toList();
        BigDecimal totalEntradas = somar(entradas.stream().map(Pagamento::getValor).toList());
        BigDecimal totalSaidas = somar(saidas.stream().map(Saida::getValor).toList());
        return new RelatorioFluxoCaixa(inicio, fim, todos.getDescricaoPeriodo(), totalEntradas, totalSaidas,
                totalEntradas.subtract(totalSaidas), entradas, saidas, filtro(funcionario));
    }

    /** Saídas do intervalo (aba "Saídas"). */
    public RelatorioSaidas gerarSaidas(LocalDate inicio, LocalDate fim, Funcionario funcionario) {
        exigirAlguma(Permissao.RELATORIOS_VER);
        validarPeriodo(inicio, fim);
        List<Saida> saidas = saidaDAO.listarPorPeriodo(inicio, fim).stream()
                .filter(s -> funcionario == null || doFuncionario(s.getFuncionario(), funcionario)).toList();
        return new RelatorioSaidas(inicio, fim, descricao(inicio, fim), filtro(funcionario), saidas);
    }

    /** Entradas (pagamentos recebidos) do intervalo (aba "Recebimentos"). */
    public RelatorioEntradas gerarEntradas(LocalDate inicio, LocalDate fim, Funcionario funcionario) {
        exigirAlguma(Permissao.RELATORIOS_VER);
        validarPeriodo(inicio, fim);
        List<Pagamento> entradas = pagamentoDAO.listarPorPeriodo(inicio, fim).stream()
                .filter(p -> funcionario == null || doFuncionario(p.getFuncionario(), funcionario)).toList();
        return new RelatorioEntradas(inicio, fim, descricao(inicio, fim), filtro(funcionario), entradas);
    }

    /** Consultas realizadas no intervalo (aba "Consultas"). */
    public RelatorioConsultas gerarConsultas(LocalDate inicio, LocalDate fim, Funcionario funcionario) {
        exigirAlguma(Permissao.RELATORIOS_VER);
        validarPeriodo(inicio, fim);
        if (consultaDAO == null) {
            throw new ValidacaoException("O relatório de consultas não está disponível nesta configuração.");
        }
        List<Consulta> consultas = consultaDAO.listarPorPeriodo(inicio, fim).stream()
                .filter(c -> funcionario == null || doFuncionario(c.getFuncionario(), funcionario)).toList();
        return new RelatorioConsultas(inicio, fim, descricao(inicio, fim), filtro(funcionario), consultas);
    }

    public void exportarSaidasPdf(RelatorioSaidas relatorio, Path destino) {
        exigirExportacao(relatorio, destino);
        exportadorRelatorio.exportarSaidasPdf(relatorio, destino);
    }

    public void exportarConsultasPdf(RelatorioConsultas relatorio, Path destino) {
        exigirExportacao(relatorio, destino);
        exportadorRelatorio.exportarConsultasPdf(relatorio, destino);
    }

    public void exportarEntradasPdf(RelatorioEntradas relatorio, Path destino) {
        exigirExportacao(relatorio, destino);
        exportadorRelatorio.exportarEntradasPdf(relatorio, destino);
    }

    private void exigirExportacao(Object relatorio, Path destino) {
        exigirAlguma(Permissao.RELATORIOS_EXPORTAR);
        if (relatorio == null) throw new ValidacaoException("Gere o relatório antes de exportar.");
        if (destino == null) throw new ValidacaoException("Informe o caminho de destino para exportação do PDF.");
        if (exportadorRelatorio == null) throw new ValidacaoException("Exportador de PDF ainda não foi configurado no sistema.");
    }

    private static boolean doFuncionario(Funcionario autor, Funcionario filtro) {
        return autor != null && Objects.equals(autor.getId(), filtro.getId());
    }

    private static String filtro(Funcionario funcionario) {
        return funcionario == null ? null : "Funcionário: " + funcionario.getNome();
    }

    /** "01/11/2026 a 30/11/2026"; com datas em branco na tela (1900 / 9999): "Todo o período", "Até ...", "A partir de ...". */
    static String descricao(LocalDate inicio, LocalDate fim) {
        boolean semInicio = inicio.getYear() <= 1900;
        boolean semFim = fim.getYear() >= 9999;
        if (semInicio && semFim) return "Todo o período";
        if (semInicio) return "Até " + fim.format(FORMATO_DATA_BR);
        if (semFim) return "A partir de " + inicio.format(FORMATO_DATA_BR);
        return inicio.format(FORMATO_DATA_BR) + " a " + fim.format(FORMATO_DATA_BR);
    }

    private static BigDecimal somar(List<BigDecimal> valores) {
        return valores.stream().filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Consolida as entradas (pagamentos), saídas e saldo para o nível de período informado:
     * <ul>
     *   <li>Apenas {@code data}: relatório de uma data específica;</li>
     *   <li>{@code ano} e {@code mes}: relatório mensal completo;</li>
     *   <li>Apenas {@code ano}: relatório anual completo.</li>
     * </ul>
     * Caso o período não possua movimentações, retorna o DTO com listas vazias e valores zerados
     * (UC006 Exceção 3a).
     *
     * @param ano  ano desejado (opcional se {@code data} for informada)
     * @param mes  mês desejado de 1 a 12 (exige {@code ano}; opcional)
     * @param data data específica (mutuamente exclusiva com {@code ano}/{@code mes})
     * @return relatório consolidado de fluxo de caixa
     */
    public RelatorioFluxoCaixa gerarFluxoCaixa(Integer ano, Integer mes, LocalDate data) {
        exigirAlguma(Permissao.RELATORIOS_VER, Permissao.PAINEL_VER, Permissao.RECEBER_VER);
        return consolidar(resolverPeriodo(ano, mes, data));
    }

    /**
     * Consolida entradas, saídas e saldo para um intervalo livre de datas {@code [inicio, fim]}
     * (filtro por período das telas). Período sem movimentação devolve tudo zerado.
     */
    public RelatorioFluxoCaixa gerarFluxoCaixa(LocalDate inicio, LocalDate fim) {
        exigirAlguma(Permissao.RELATORIOS_VER, Permissao.PAINEL_VER, Permissao.RECEBER_VER);
        validarPeriodo(inicio, fim);
        return consolidar(new PeriodoConsultado(inicio, fim, descricao(inicio, fim)));
    }

    private RelatorioFluxoCaixa consolidar(PeriodoConsultado periodo) {
        List<Pagamento> entradas = pagamentoDAO.listarPorPeriodo(periodo.inicio(), periodo.fim());
        List<Saida> saidas = saidaDAO.listarPorPeriodo(periodo.inicio(), periodo.fim());

        // Entrada de caixa = dinheiro recebido (Pagamento.valor); descontos da parcela não são entrada.
        BigDecimal totalEntradas = entradas.stream()
                .map(Pagamento::getValor)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalSaidas = saidas.stream()
                .map(Saida::getValor)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new RelatorioFluxoCaixa(
                periodo.inicio(),
                periodo.fim(),
                periodo.descricao(),
                totalEntradas,
                totalSaidas,
                totalEntradas.subtract(totalSaidas),
                entradas,
                saidas);
    }

    /**
     * Exporta um relatório já gerado para PDF delegando ao {@link ExportadorRelatorio} configurado
     * (RNF006).
     *
     * @param relatorio relatório consolidado gerado por {@link #gerarFluxoCaixa}
     * @param destino   caminho do arquivo PDF a ser salvo
     */
    public void exportarPdf(RelatorioFluxoCaixa relatorio, Path destino) {
        exigirAlguma(Permissao.RELATORIOS_EXPORTAR);
        if (relatorio == null) {
            throw new ValidacaoException("O relatório de fluxo de caixa deve ser informado para exportação.");
        }
        if (destino == null) {
            throw new ValidacaoException("Informe o caminho de destino para exportação do PDF.");
        }
        if (exportadorRelatorio == null) {
            throw new ValidacaoException("Exportador de PDF ainda não foi configurado no sistema.");
        }
        exportadorRelatorio.exportarPdf(relatorio, destino);
    }

    private PeriodoConsultado resolverPeriodo(Integer ano, Integer mes, LocalDate data) {
        if (data != null) {
            if (ano != null || mes != null) {
                throw new ValidacaoException(
                        "Informe apenas uma data específica OU ano/mês, não ambos ao mesmo tempo.");
            }
            return new PeriodoConsultado(data, data, "Dia " + data.format(FORMATO_DATA_BR));
        }

        if (mes != null && ano == null) {
            throw new ValidacaoException("Para consultar por mês, informe também o ano.");
        }

        if (ano == null) {
            throw new ValidacaoException(
                    "Informe um ano, um ano e mês, ou uma data específica para gerar o relatório.");
        }

        if (ano < 1900 || ano > 9999) {
            throw new ValidacaoException("Ano informado inválido: " + ano + ".");
        }

        if (mes != null) {
            if (mes < 1 || mes > 12) {
                throw new ValidacaoException("O mês deve estar entre 1 e 12.");
            }
            YearMonth ym = YearMonth.of(ano, mes);
            String desc = String.format("%02d/%04d", mes, ano);
            return new PeriodoConsultado(ym.atDay(1), ym.atEndOfMonth(), "Mês " + desc);
        }

        return new PeriodoConsultado(
                LocalDate.of(ano, 1, 1),
                LocalDate.of(ano, 12, 31),
                "Ano " + ano);
    }

    private record PeriodoConsultado(LocalDate inicio, LocalDate fim, String descricao) {
    }
}
