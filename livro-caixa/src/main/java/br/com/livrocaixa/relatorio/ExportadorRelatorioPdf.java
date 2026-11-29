package br.com.livrocaixa.relatorio;

import br.com.livrocaixa.controller.ExportadorRelatorio;
import br.com.livrocaixa.controller.dto.RelatorioFluxoCaixa;
import br.com.livrocaixa.exception.ValidacaoException;
import br.com.livrocaixa.model.Pagamento;
import br.com.livrocaixa.model.Parcela;
import br.com.livrocaixa.model.Saida;
import br.com.livrocaixa.model.TipoParcela;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Exporta o relatório de fluxo de caixa (RNF006) em PDF A4: resumo do período, entradas, saídas e
 * totais por forma de pagamento e por tipo de saída. Implementação própria sobre {@link PdfSimples}.
 */
public final class ExportadorRelatorioPdf implements ExportadorRelatorio {
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");

    private static final float[] AZUL = {0.00f, 0.37f, 0.96f};
    private static final float[] TINTA = {0.04f, 0.10f, 0.20f};
    private static final float[] CINZA = {0.42f, 0.48f, 0.58f};
    private static final float[] LINHA = {0.82f, 0.87f, 0.94f};
    private static final float[] FUNDO = {0.90f, 0.94f, 0.99f};
    private static final float[] VERDE = {0.03f, 0.47f, 0.11f};
    private static final float[] VERMELHO = {0.78f, 0.08f, 0.11f};

    private static final float MARGEM = 40f;
    private static final float LARGURA_UTIL = PdfSimples.LARGURA - 2 * MARGEM;
    private static final float RODAPE = 50f;
    private static final float ALTURA_LINHA = 18f;

    @Override
    public void exportarPdf(RelatorioFluxoCaixa relatorio, Path destino) {
        if (relatorio == null) throw new ValidacaoException("Não há relatório para exportar.");
        if (destino == null) throw new ValidacaoException("Informe o arquivo de destino do PDF.");
        try {
            Path pasta = destino.toAbsolutePath().getParent();
            if (pasta != null) Files.createDirectories(pasta);
            Documento doc = new Documento(relatorio);
            doc.montar();
            try (OutputStream saida = Files.newOutputStream(destino)) {
                doc.pdf.gravar(saida, "Fluxo de caixa - " + relatorio.getDescricaoPeriodo());
            }
        } catch (IOException e) {
            throw new IllegalStateException("Não foi possível gravar o PDF em " + destino + ".", e);
        }
    }

    // ------------------------------------------------------------------ layout

    private static final class Documento {
        final PdfSimples pdf = new PdfSimples();
        final RelatorioFluxoCaixa r;
        float y = PdfSimples.ALTURA - MARGEM;

        Documento(RelatorioFluxoCaixa r) { this.r = r; }

        void montar() {
            cabecalho();
            resumo();
            if (r.isSemMovimentacoes()) {
                y -= 12;
                pdf.texto(MARGEM, y, "Nenhuma entrada ou saída registrada no período.", false, 12, CINZA);
                y -= 20;
            }
            tabelaEntradas();
            tabelaSaidas();
            totais("Entradas por forma de pagamento", r.getEntradasPorFormaPagamento(), VERDE);
            totais("Saídas por tipo", r.getSaidasPorTipo(), VERMELHO);
            rodapes();
        }

        void cabecalho() {
            pdf.retangulo(0, PdfSimples.ALTURA - 78, PdfSimples.LARGURA, 78, AZUL);
            pdf.texto(MARGEM, PdfSimples.ALTURA - 38, "Fluxo de caixa", true, 22, new float[]{1, 1, 1});
            pdf.texto(MARGEM, PdfSimples.ALTURA - 58, "Livro Caixa  •  Escritório de Advocacia JR", false, 11,
                    new float[]{0.86f, 0.92f, 1f});
            pdf.textoADireita(PdfSimples.LARGURA - MARGEM, PdfSimples.ALTURA - 38, r.getDescricaoPeriodo(), true, 12,
                    new float[]{1, 1, 1});
            pdf.textoADireita(PdfSimples.LARGURA - MARGEM, PdfSimples.ALTURA - 58,
                    DATA.format(r.getDataInicio()) + " a " + DATA.format(r.getDataFim()), false, 10,
                    new float[]{0.86f, 0.92f, 1f});
            y = PdfSimples.ALTURA - 78 - 28;
        }

        void resumo() {
            String[] nomes = {"Entradas", "Saídas", "Saldo"};
            BigDecimal[] valores = {r.getTotalEntradas(), r.getTotalSaidas(), r.getSaldo()};
            float[][] cores = {VERDE, VERMELHO, r.getSaldo().signum() < 0 ? VERMELHO : AZUL};
            float largura = (LARGURA_UTIL - 2 * 10) / 3;
            for (int i = 0; i < 3; i++) {
                float x = MARGEM + i * (largura + 10);
                pdf.retangulo(x, y - 46, largura, 46, FUNDO);
                pdf.texto(x + 10, y - 16, nomes[i], false, 10, CINZA);
                pdf.texto(x + 10, y - 37, dinheiro(valores[i]), true, 16, cores[i]);
            }
            y -= 46 + 14;
            pdf.texto(MARGEM, y, "Recebido à vista: " + dinheiro(r.getTotalEntradasAVista())
                    + "   •   Recebido a prazo: " + dinheiro(r.getTotalEntradasAPrazo()), false, 10, CINZA);
            y -= 26;
        }

        void tabelaEntradas() {
            float[] larguras = {66, 124, 52, 76, 100, 97};
            String[] titulos = {"Data", "Cliente", "Origem", "Forma", "Funcionário", "Valor"};
            titulo("Entradas (pagamentos recebidos)");
            cabecalhoTabela(titulos, larguras);
            List<Pagamento> entradas = r.getEntradas();
            for (Pagamento p : entradas) {
                garantir(ALTURA_LINHA + 4, () -> { titulo("Entradas (continuação)"); cabecalhoTabela(titulos, larguras); });
                String[] celulas = {
                        p.getData() == null ? "—" : DATA.format(p.getData()),
                        cliente(p), origem(p.getParcela()),
                        p.getFormaPagamento() == null ? "—" : p.getFormaPagamento().getDescricao(),
                        p.getFuncionario() == null ? "—" : p.getFuncionario().getNome(),
                        dinheiro(p.getValor())};
                linha(celulas, larguras);
            }
            if (entradas.isEmpty()) vazio();
            y -= 14;
        }

        void tabelaSaidas() {
            float[] larguras = {66, 110, 138, 100, 101};
            String[] titulos = {"Data", "Tipo", "Observação", "Funcionário", "Valor"};
            garantir(80, null);
            titulo("Saídas");
            cabecalhoTabela(titulos, larguras);
            List<Saida> saidas = r.getSaidas();
            for (Saida s : saidas) {
                garantir(ALTURA_LINHA + 4, () -> { titulo("Saídas (continuação)"); cabecalhoTabela(titulos, larguras); });
                String[] celulas = {
                        s.getData() == null ? "—" : DATA.format(s.getData()),
                        s.getTipoSaida() == null ? "—" : s.getTipoSaida().getDescricao(),
                        s.getObservacao() == null || s.getObservacao().isBlank() ? "—" : s.getObservacao(),
                        s.getFuncionario() == null ? "—" : s.getFuncionario().getNome(),
                        dinheiro(s.getValor())};
                linha(celulas, larguras);
            }
            if (saidas.isEmpty()) vazio();
            y -= 14;
        }

        void totais(String titulo, Map<String, BigDecimal> mapa, float[] cor) {
            if (mapa.isEmpty()) return;
            garantir(60, null);
            titulo(titulo);
            for (Map.Entry<String, BigDecimal> e : mapa.entrySet()) {
                garantir(ALTURA_LINHA + 4, () -> titulo(titulo + " (continuação)"));
                pdf.texto(MARGEM + 6, y - 12, PdfSimples.caber(e.getKey(), false, 10, 300), false, 10, TINTA);
                pdf.textoADireita(MARGEM + LARGURA_UTIL - 6, y - 12, dinheiro(e.getValue()), true, 10, cor);
                pdf.linha(MARGEM, y - ALTURA_LINHA, MARGEM + LARGURA_UTIL, y - ALTURA_LINHA, 0.5f, LINHA);
                y -= ALTURA_LINHA;
            }
            y -= 14;
        }

        void titulo(String texto) {
            pdf.texto(MARGEM, y - 12, texto, true, 13, TINTA);
            y -= 24;
        }

        void cabecalhoTabela(String[] titulos, float[] larguras) {
            pdf.retangulo(MARGEM, y - ALTURA_LINHA, LARGURA_UTIL, ALTURA_LINHA, FUNDO);
            float x = MARGEM;
            for (int i = 0; i < titulos.length; i++) {
                if (i == titulos.length - 1) pdf.textoADireita(x + larguras[i] - 6, y - 12, titulos[i], true, 9.5f, TINTA);
                else pdf.texto(x + 6, y - 12, titulos[i], true, 9.5f, TINTA);
                x += larguras[i];
            }
            y -= ALTURA_LINHA;
        }

        void linha(String[] celulas, float[] larguras) {
            float x = MARGEM;
            for (int i = 0; i < celulas.length; i++) {
                float util = larguras[i] - 12;
                String texto = PdfSimples.caber(celulas[i], false, 9.5f, util);
                if (i == celulas.length - 1) pdf.textoADireita(x + larguras[i] - 6, y - 12, texto, true, 9.5f, TINTA);
                else pdf.texto(x + 6, y - 12, texto, false, 9.5f, TINTA);
                x += larguras[i];
            }
            pdf.linha(MARGEM, y - ALTURA_LINHA, MARGEM + LARGURA_UTIL, y - ALTURA_LINHA, 0.5f, LINHA);
            y -= ALTURA_LINHA;
        }

        void vazio() {
            pdf.texto(MARGEM + 6, y - 12, "Nenhum registro.", false, 9.5f, CINZA);
            y -= ALTURA_LINHA;
        }

        /** Abre nova página quando não há espaço; {@code aoAbrir} repete títulos/cabeçalhos. */
        void garantir(float altura, Runnable aoAbrir) {
            if (y - altura < RODAPE) {
                pdf.novaPagina();
                y = PdfSimples.ALTURA - MARGEM;
                if (aoAbrir != null) aoAbrir.run();
            }
        }

        void rodapes() {
            int total = pdf.totalDePaginas();
            for (int i = 1; i <= total; i++) {
                pdf.paginaAtual(i - 1);
                pdf.linha(MARGEM, 34, PdfSimples.LARGURA - MARGEM, 34, 0.5f, LINHA);
                pdf.texto(MARGEM, 22, "Gerado em " + DATA.format(LocalDate.now()) + " pelo Livro Caixa", false, 8.5f, CINZA);
                pdf.textoADireita(PdfSimples.LARGURA - MARGEM, 22, "Página " + i + " de " + total, false, 8.5f, CINZA);
            }
        }

        static String cliente(Pagamento p) {
            Parcela parcela = p.getParcela();
            if (parcela == null || parcela.getFatura() == null || parcela.getFatura().getConsulta() == null
                    || parcela.getFatura().getConsulta().getCliente() == null) return "—";
            return parcela.getFatura().getConsulta().getCliente().getNome();
        }

        static String origem(Parcela p) {
            if (p == null || p.getTipoParcela() == null) return "—";
            Integer tipo = p.getTipoParcela().getId();
            if (Integer.valueOf(TipoParcela.ID_ENTRADA).equals(tipo)) return "Entrada";
            if (Integer.valueOf(TipoParcela.ID_A_VISTA).equals(tipo)) return "À vista";
            return p.getPosicaoParcela() + "/" + p.getNumParcelas();
        }

        static String dinheiro(BigDecimal valor) {
            return NumberFormat.getCurrencyInstance(PT_BR).format(valor == null ? BigDecimal.ZERO : valor)
                    .replace(' ', ' ');
        }
    }
}
