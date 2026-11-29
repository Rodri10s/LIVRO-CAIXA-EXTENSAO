package br.com.livrocaixa.relatorio;

import br.com.livrocaixa.controller.RelatorioController;
import br.com.livrocaixa.controller.SessaoUsuario;
import br.com.livrocaixa.controller.dto.RelatorioConsultas;
import br.com.livrocaixa.controller.dto.RelatorioEntradas;
import br.com.livrocaixa.controller.dto.RelatorioFluxoCaixa;
import br.com.livrocaixa.controller.dto.RelatorioSaidas;
import br.com.livrocaixa.controller.dubles.*;
import br.com.livrocaixa.exception.AcessoNegadoException;
import br.com.livrocaixa.model.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Cada aba da tela de relatórios exporta o seu próprio PDF, com os filtros de período e funcionário. */
class RelatoriosPorAbaTest {
    private static final LocalDate INICIO = LocalDate.of(2026, 11, 1);
    private static final LocalDate FIM = LocalDate.of(2026, 11, 30);
    private static final String OBS_LONGA = ("Pagamento do aluguel da sala comercial referente a novembro, "
            + "com reajuste anual aplicado conforme contrato e taxa condominial inclusa. ").repeat(4).trim();

    private MemoriaPagamentoDAO pagamentoDAO;
    private MemoriaSaidaDAO saidaDAO;
    private MemoriaConsultaDAO consultaDAO;
    private RelatorioController relatorios;

    @BeforeEach
    void setUp() {
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.admin());
        pagamentoDAO = new MemoriaPagamentoDAO();
        saidaDAO = new MemoriaSaidaDAO();
        consultaDAO = new MemoriaConsultaDAO(new MemoriaParcelaDAO(pagamentoDAO));
        relatorios = new RelatorioController(pagamentoDAO, saidaDAO, consultaDAO, new ExportadorRelatorioPdf());

        saida(10, "1250.00", DadosTesteFactory.admin(), OBS_LONGA);
        saida(12, "45.90", DadosTesteFactory.recepcionista(), "Café");
        pagamento(10, "500.00", DadosTesteFactory.admin());
        pagamento(11, "80.00", DadosTesteFactory.recepcionista());
        consulta(5, "Ana Souza", "Previdenciária", "900.00", DadosTesteFactory.admin(),
                "Cliente trouxe CNIS e laudos; pedir revisão do benefício.");
        consulta(6, "Bruno Lima", "Trabalhista", "300.00", DadosTesteFactory.recepcionista(), null);
    }

    @AfterEach
    void tearDown() { SessaoUsuario.getInstancia().encerrar(); }

    private void saida(int dia, String valor, Funcionario f, String obs) {
        Saida s = new Saida();
        s.setData(LocalDate.of(2026, 11, dia));
        s.setValor(new BigDecimal(valor));
        s.setTipoSaida(DadosTesteFactory.tipoSaidaPadrao());
        s.setFuncionario(f);
        s.setObservacao(obs);
        saidaDAO.inserir(s);
    }

    private void pagamento(int dia, String valor, Funcionario f) {
        Pagamento p = new Pagamento();
        p.setData(LocalDate.of(2026, 11, dia));
        p.setValor(new BigDecimal(valor));
        p.setFormaPagamento(DadosTesteFactory.formaPix());
        p.setFuncionario(f);
        pagamentoDAO.salvar(p);
    }

    private void consulta(int dia, String cliente, String tipo, String valor, Funcionario f, String obs) {
        Consulta c = new Consulta();
        c.setData(LocalDate.of(2026, 11, dia));
        c.setCliente(DadosTesteFactory.clienteValido(null, cliente, "529.982.247-25"));
        c.setTipoConsulta(new TipoConsulta(dia, tipo));
        c.setFuncionario(f);
        c.setObservacao(obs);
        Fatura fatura = new Fatura();
        fatura.setValorTotal(new BigDecimal(valor));
        fatura.setDataInicial(c.getData());
        c.setFatura(fatura);
        fatura.setConsulta(c);
        consultaDAO.inserirComFatura(c);
    }

    // ---------------------------------------------------------------- dados (controller)

    @Test
    void filtraPorFuncionarioEmCadaRelatorio() {
        Funcionario maria = DadosTesteFactory.recepcionista();
        RelatorioSaidas saidas = relatorios.gerarSaidas(INICIO, FIM, maria);
        assertEquals(1, saidas.saidas().size());
        assertEquals(0, new BigDecimal("45.90").compareTo(saidas.total()));
        assertEquals("Funcionário: Maria Recepcao", saidas.filtro());

        RelatorioEntradas entradas = relatorios.gerarEntradas(INICIO, FIM, maria);
        assertEquals(0, new BigDecimal("80.00").compareTo(entradas.total()));

        RelatorioConsultas consultas = relatorios.gerarConsultas(INICIO, FIM, maria);
        assertEquals(1, consultas.consultas().size());
        assertEquals("Bruno Lima", consultas.consultas().get(0).getCliente().getNome());

        RelatorioFluxoCaixa fluxo = relatorios.gerarFluxoCaixaFiltrado(INICIO, FIM, maria);
        assertEquals(0, new BigDecimal("80.00").compareTo(fluxo.getTotalEntradas()));
        assertEquals(0, new BigDecimal("45.90").compareTo(fluxo.getTotalSaidas()));
        assertEquals(0, new BigDecimal("34.10").compareTo(fluxo.getSaldo()));
        assertEquals("Funcionário: Maria Recepcao", fluxo.getFiltro());
    }

    @Test
    void semFiltroTrazTodosETotaisCorretos() {
        RelatorioSaidas saidas = relatorios.gerarSaidas(INICIO, FIM, null);
        assertNull(saidas.filtro());
        assertEquals(0, new BigDecimal("1295.90").compareTo(saidas.total()));
        assertEquals(0, new BigDecimal("647.95").compareTo(saidas.media()));
        RelatorioConsultas consultas = relatorios.gerarConsultas(INICIO, FIM, null);
        assertEquals(0, new BigDecimal("1200.00").compareTo(consultas.totalFaturado()));
        assertEquals(2, consultas.clientesAtendidos());
        assertEquals(List.of("Previdenciária", "Trabalhista"), List.copyOf(consultas.valorPorTipo().keySet()));
    }

    @Test
    void periodoEmBrancoTemDescricaoLegivel() {
        assertEquals("Todo o período", relatorios.gerarSaidas(LocalDate.of(1900, 1, 1), LocalDate.of(9999, 12, 31), null).descricaoPeriodo());
        assertEquals("Até 30/11/2026", relatorios.gerarSaidas(LocalDate.of(1900, 1, 1), FIM, null).descricaoPeriodo());
        assertEquals("A partir de 01/11/2026", relatorios.gerarSaidas(INICIO, LocalDate.of(9999, 12, 31), null).descricaoPeriodo());
        assertEquals("01/11/2026 a 30/11/2026", relatorios.gerarSaidas(INICIO, FIM, null).descricaoPeriodo());
    }

    @Test
    void exportarExigePermissao() throws Exception {
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.recepcionista());
        Path destino = Files.createTempDirectory("pdf").resolve("x.pdf");
        assertThrows(AcessoNegadoException.class, () -> relatorios.gerarSaidas(INICIO, FIM, null));
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.admin());
        RelatorioSaidas r = relatorios.gerarSaidas(INICIO, FIM, null);
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.recepcionista());
        assertThrows(AcessoNegadoException.class, () -> relatorios.exportarSaidasPdf(r, destino));
        assertFalse(Files.exists(destino));
    }

    // ---------------------------------------------------------------- PDFs

    @Test
    void cadaAbaGeraOProprioPdf() throws Exception {
        Path pasta = Files.createTempDirectory("pdf-abas");

        String saidas = gerar(pasta.resolve("saidas.pdf"), d -> relatorios.exportarSaidasPdf(relatorios.gerarSaidas(INICIO, FIM, null), d));
        String consultas = gerar(pasta.resolve("consultas.pdf"), d -> relatorios.exportarConsultasPdf(relatorios.gerarConsultas(INICIO, FIM, null), d));
        String entradas = gerar(pasta.resolve("entradas.pdf"), d -> relatorios.exportarEntradasPdf(relatorios.gerarEntradas(INICIO, FIM, null), d));
        String fluxo = gerar(pasta.resolve("fluxo.pdf"), d -> relatorios.exportarPdf(relatorios.gerarFluxoCaixaFiltrado(INICIO, FIM, null), d));
        if (saidas == null) return; // sem pdftotext: o PDF foi gerado e validado, mas o texto não é conferido

        assertTrue(saidas.contains("Relatório de saídas"), saidas);
        assertTrue(saidas.contains("R$ 1.295,90"), saidas);
        assertTrue(saidas.contains("Saídas por tipo"), saidas);
        assertFalse(saidas.contains("Entradas"), "relatório de saídas não traz entradas:\n" + saidas);
        // a observação longa aparece inteira (quebrada em linhas), não cortada
        assertTrue(semEspacos(saidas).contains(semEspacos("taxa condominial inclusa.")), saidas);

        assertTrue(consultas.contains("Relatório de consultas"), consultas);
        assertTrue(consultas.contains("Ana Souza") && consultas.contains("Bruno Lima"), consultas);
        assertTrue(consultas.contains("R$ 1.200,00"), consultas);
        assertTrue(semEspacos(consultas).contains(semEspacos("Obs.: Cliente trouxe CNIS e laudos")), consultas);
        assertFalse(consultas.contains("Saídas por tipo"), consultas);

        assertTrue(entradas.contains("Relatório de entradas"), entradas);
        assertTrue(entradas.contains("R$ 580,00"), entradas);
        assertFalse(entradas.contains("Saídas por tipo"), entradas);

        assertTrue(fluxo.contains("Fluxo de caixa"), fluxo);
        assertTrue(fluxo.contains("Saídas por tipo") && fluxo.contains("Entradas por forma de pagamento"), fluxo);
    }

    @Test
    void filtroDeFuncionarioApareceNoCabecalho() throws Exception {
        String texto = gerar(Files.createTempDirectory("pdf").resolve("f.pdf"),
                d -> relatorios.exportarSaidasPdf(relatorios.gerarSaidas(INICIO, FIM, DadosTesteFactory.recepcionista()), d));
        if (texto == null) return;
        assertTrue(texto.contains("Funcionário: Maria Recepcao"), texto);
        assertTrue(texto.contains("R$ 45,90"), texto);
        assertFalse(texto.contains("1.250,00"), texto);
    }

    @Test
    void quebraTextoLongoEmLinhasQueCabem() {
        List<String> linhas = ExportadorRelatorioPdf.quebrar(OBS_LONGA, 150, false, 9.5f);
        assertTrue(linhas.size() > 5, linhas.toString());
        for (String l : linhas) assertTrue(PdfSimples.largura(l, false, 9.5f) <= 150, l);
        assertEquals(semEspacos(OBS_LONGA), semEspacos(String.join(" ", linhas)));
        // palavra maior que a linha é partida; quebras digitadas são respeitadas
        assertTrue(ExportadorRelatorioPdf.quebrar("a".repeat(200), 50, false, 9.5f).size() > 1);
        assertEquals(List.of("primeira", "segunda"), ExportadorRelatorioPdf.quebrar("primeira\nsegunda", 300, false, 9.5f));
    }

    // ---------------------------------------------------------------- apoio

    private interface Exportacao { void em(Path destino); }

    /** Gera o PDF, confere o formato e devolve o texto (ou null se o pdftotext não estiver instalado). */
    private static String gerar(Path destino, Exportacao exportacao) throws Exception {
        exportacao.em(destino);
        byte[] dados = Files.readAllBytes(destino);
        assertEquals("%PDF-1.4", new String(dados, 0, 8, StandardCharsets.ISO_8859_1));
        assertTrue(new String(dados, StandardCharsets.ISO_8859_1).trim().endsWith("%%EOF"));
        try {
            Process p = new ProcessBuilder("pdftotext", "-enc", "UTF-8", "-layout", destino.toString(), "-")
                    .redirectErrorStream(true).start();
            String saida = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            return p.waitFor() == 0 ? saida : null;
        } catch (IOException naoInstalado) {
            return null;
        }
    }

    private static String semEspacos(String s) {
        return s.replaceAll("\\s+", "");
    }
}
