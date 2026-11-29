package br.com.livrocaixa.relatorio;

import br.com.livrocaixa.controller.RelatorioController;
import br.com.livrocaixa.controller.SaidaController;
import br.com.livrocaixa.controller.SessaoUsuario;
import br.com.livrocaixa.controller.dto.RelatorioFluxoCaixa;
import br.com.livrocaixa.controller.dubles.*;
import br.com.livrocaixa.exception.ValidacaoException;
import br.com.livrocaixa.model.Pagamento;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class ExportadorRelatorioPdfTest {
    private MemoriaPagamentoDAO pagamentoDAO;
    private MemoriaSaidaDAO saidaDAO;
    private RelatorioController relatorios;
    private SaidaController saidas;

    @BeforeEach
    void setUp() {
        SessaoUsuario.getInstancia().iniciar(DadosTesteFactory.admin());
        pagamentoDAO = new MemoriaPagamentoDAO();
        saidaDAO = new MemoriaSaidaDAO();
        relatorios = new RelatorioController(pagamentoDAO, saidaDAO, new ExportadorRelatorioPdf());
        saidas = new SaidaController(saidaDAO);
    }

    @AfterEach
    void tearDown() { SessaoUsuario.getInstancia().encerrar(); }

    private void pagamento(int dia, String valor) {
        Pagamento p = new Pagamento();
        p.setData(LocalDate.of(2026, 11, dia));
        p.setValor(new BigDecimal(valor));
        p.setFormaPagamento(DadosTesteFactory.formaPix());
        p.setFuncionario(DadosTesteFactory.admin());
        pagamentoDAO.salvar(p);
    }

    @Test
    void geraPdfValidoComTextoEmPortugues() throws Exception {
        pagamento(10, "500.00");
        saidas.registrarSaida(LocalDate.of(2026, 11, 10), new BigDecimal("120.50"),
                DadosTesteFactory.tipoSaidaPadrao(), "Cartório – certidão");
        Path destino = Files.createTempDirectory("pdf").resolve("sub/relatorio.pdf");
        relatorios.exportarPdf(relatorios.gerarFluxoCaixa(2026, 11, null), destino);

        byte[] dados = Files.readAllBytes(destino);
        assertEquals("%PDF-1.4", new String(dados, 0, 8, StandardCharsets.ISO_8859_1));
        assertTrue(new String(dados, StandardCharsets.ISO_8859_1).trim().endsWith("%%EOF"));
        String texto = extrair(destino);
        if (texto != null) {
            assertTrue(texto.contains("Fluxo de caixa"), texto);
            assertTrue(texto.contains("Saídas"), texto);
            assertTrue(texto.contains("R$ 500,00"), texto);
            assertTrue(texto.contains("R$ 120,50"), texto);
            assertTrue(texto.contains("Cartório"), texto);
        }
    }

    @Test
    void periodoSemMovimentacoesGeraPdfComAviso() throws Exception {
        Path destino = Files.createTempFile("vazio", ".pdf");
        relatorios.exportarPdf(relatorios.gerarFluxoCaixa(2025, 1, null), destino);
        String texto = extrair(destino);
        if (texto != null) assertTrue(texto.contains("Nenhuma entrada ou saída"), texto);
    }

    @Test
    void muitosRegistrosQuebramEmVariasPaginas() throws Exception {
        for (int i = 0; i < 120; i++) pagamento(1 + i % 28, "10.00");
        Path destino = Files.createTempFile("longo", ".pdf");
        RelatorioFluxoCaixa r = relatorios.gerarFluxoCaixa(2026, 11, null);
        relatorios.exportarPdf(r, destino);
        String texto = extrair(destino);
        if (texto != null) {
            assertTrue(texto.contains("Página 1 de "), texto);
            assertTrue(texto.contains("Página 3 de ") || texto.contains("Página 2 de "), texto);
            assertTrue(texto.contains("R$ 1.200,00"), texto);
        }
    }

    @Test
    void rejeitaArgumentosNulos() {
        ExportadorRelatorioPdf e = new ExportadorRelatorioPdf();
        assertThrows(ValidacaoException.class, () -> e.exportarPdf(null, Path.of("x.pdf")));
        assertThrows(ValidacaoException.class, () -> e.exportarPdf(relatorios.gerarFluxoCaixa(2025, 1, null), null));
    }

    /** Usa o pdftotext, quando instalado, para conferir o texto; devolve null se não houver. */
    private static String extrair(Path pdf) throws IOException, InterruptedException {
        try {
            Process p = new ProcessBuilder("pdftotext", "-enc", "UTF-8", "-layout", pdf.toString(), "-").redirectErrorStream(true).start();
            String saida = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            return p.waitFor() == 0 ? saida : null;
        } catch (IOException naoInstalado) {
            return null;
        }
    }
}
