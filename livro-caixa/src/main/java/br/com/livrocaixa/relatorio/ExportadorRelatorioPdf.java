package br.com.livrocaixa.relatorio;

import br.com.livrocaixa.controller.ExportadorRelatorio;
import br.com.livrocaixa.controller.dto.RelatorioConsultas;
import br.com.livrocaixa.controller.dto.RelatorioEntradas;
import br.com.livrocaixa.controller.dto.RelatorioFluxoCaixa;
import br.com.livrocaixa.controller.dto.RelatorioSaidas;
import br.com.livrocaixa.exception.ValidacaoException;
import br.com.livrocaixa.model.Consulta;
import br.com.livrocaixa.model.Funcionario;
import br.com.livrocaixa.model.Pagamento;
import br.com.livrocaixa.model.Parcela;
import br.com.livrocaixa.model.Saida;
import br.com.livrocaixa.model.TipoParcela;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Exporta os relatórios em PDF A4 (RNF006), um para cada aba da tela de relatórios:
 * fluxo de caixa (visão geral), saídas, consultas e entradas. Implementação própria sobre {@link PdfSimples}.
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
    private static final float CORPO = 9.5f;
    private static final float ENTRELINHA = 12f;

    // ------------------------------------------------------------------ relatórios

    @Override
    public void exportarPdf(RelatorioFluxoCaixa r, Path destino) {
        exigir(r);
        gravar(destino, "Fluxo de caixa - " + r.getDescricaoPeriodo(), doc -> {
            doc.cabecalho("Fluxo de caixa", r.getDescricaoPeriodo(), r.getDataInicio(), r.getDataFim(), r.getFiltro());
            doc.cartoes(new String[]{"Entradas", "Saídas", "Saldo"},
                    new String[]{dinheiro(r.getTotalEntradas()), dinheiro(r.getTotalSaidas()), dinheiro(r.getSaldo())},
                    new float[][]{VERDE, VERMELHO, r.getSaldo().signum() < 0 ? VERMELHO : AZUL});
            doc.nota("Recebido à vista: " + dinheiro(r.getTotalEntradasAVista())
                    + "   •   Recebido a prazo: " + dinheiro(r.getTotalEntradasAPrazo()));
            if (r.isSemMovimentacoes()) doc.aviso("Nenhuma entrada ou saída registrada no período.");
            tabelaEntradas(doc, "Entradas (pagamentos recebidos)", r.getEntradas());
            tabelaSaidas(doc, "Saídas", r.getSaidas());
            doc.totais("Entradas por forma de pagamento", emDinheiro(r.getEntradasPorFormaPagamento()), VERDE);
            doc.totais("Saídas por tipo", emDinheiro(r.getSaidasPorTipo()), VERMELHO);
        });
    }

    @Override
    public void exportarSaidasPdf(RelatorioSaidas r, Path destino) {
        exigir(r);
        gravar(destino, "Saídas - " + r.descricaoPeriodo(), doc -> {
            doc.cabecalho("Relatório de saídas", r.descricaoPeriodo(), r.dataInicio(), r.dataFim(), r.filtro());
            doc.cartoes(new String[]{"Total de saídas", "Saídas registradas", "Média por saída"},
                    new String[]{dinheiro(r.total()), String.valueOf(r.saidas().size()), dinheiro(r.media())},
                    new float[][]{VERMELHO, AZUL, TINTA});
            if (r.saidas().isEmpty()) doc.aviso("Nenhuma saída registrada no período.");
            tabelaSaidas(doc, "Detalhamento das saídas", r.saidas());
            doc.totais("Saídas por tipo", emDinheiro(r.porTipo()), VERMELHO);
        });
    }

    @Override
    public void exportarEntradasPdf(RelatorioEntradas r, Path destino) {
        exigir(r);
        gravar(destino, "Entradas - " + r.descricaoPeriodo(), doc -> {
            doc.cabecalho("Relatório de entradas", r.descricaoPeriodo(), r.dataInicio(), r.dataFim(), r.filtro());
            doc.cartoes(new String[]{"Total recebido", "Recebido à vista", "Recebido a prazo"},
                    new String[]{dinheiro(r.total()), dinheiro(r.totalAVista()), dinheiro(r.totalAPrazo())},
                    new float[][]{VERDE, AZUL, AZUL});
            doc.nota(quantidade(r.entradas().size(), "pagamento recebido", "pagamentos recebidos") + " no período");
            if (r.entradas().isEmpty()) doc.aviso("Nenhum pagamento recebido no período.");
            float[] larguras = {62, 128, 50, 56, 72, 79, 68};
            String[] titulos = {"Data", "Cliente", "Origem", "Tipo", "Forma", "Funcionário", "Valor"};
            Runnable cabecalho = () -> doc.cabecalhoTabela(titulos, larguras);
            doc.secao("Detalhamento das entradas", cabecalho);
            for (Pagamento p : r.entradas()) {
                doc.linha(new String[]{data(p.getData()), cliente(p), origem(p.getParcela()),
                        RelatorioEntradas.isAVista(p) ? "À vista" : "A prazo",
                        p.getFormaPagamento() == null ? "—" : p.getFormaPagamento().getDescricao(),
                        nome(p.getFuncionario()), dinheiro(p.getValor())}, larguras, -1,
                        "Detalhamento das entradas (continuação)", cabecalho);
            }
            if (r.entradas().isEmpty()) doc.vazio();
            doc.espaco();
            doc.totais("Entradas por forma de pagamento", emDinheiro(r.porFormaPagamento()), VERDE);
        });
    }

    @Override
    public void exportarConsultasPdf(RelatorioConsultas r, Path destino) {
        exigir(r);
        gravar(destino, "Consultas - " + r.descricaoPeriodo(), doc -> {
            doc.cabecalho("Relatório de consultas", r.descricaoPeriodo(), r.dataInicio(), r.dataFim(), r.filtro());
            doc.cartoes(new String[]{"Consultas realizadas", "Clientes atendidos", "Valor faturado"},
                    new String[]{String.valueOf(r.consultas().size()), String.valueOf(r.clientesAtendidos()),
                            dinheiro(r.totalFaturado())},
                    new float[][]{AZUL, AZUL, VERDE});
            doc.nota("Valor faturado = soma das faturas das consultas (recebido ou não).");
            if (r.consultas().isEmpty()) doc.aviso("Nenhuma consulta registrada no período.");
            float[] larguras = {62, 40, 138, 112, 95, 68};
            String[] titulos = {"Data", "Nº", "Cliente", "Tipo de consulta", "Funcionário", "Valor"};
            Runnable cabecalho = () -> doc.cabecalhoTabela(titulos, larguras);
            doc.secao("Detalhamento das consultas", cabecalho);
            for (Consulta c : r.consultas()) {
                String obs = c.getObservacao() == null || c.getObservacao().isBlank() ? null : c.getObservacao().trim();
                doc.linhaComObservacao(new String[]{data(c.getData()), c.getId() == null ? "—" : String.valueOf(c.getId()),
                                c.getCliente() == null ? "—" : c.getCliente().getNome(),
                                c.getTipoConsulta() == null ? "—" : c.getTipoConsulta().getDescricao(),
                                nome(c.getFuncionario()), dinheiro(RelatorioConsultas.valor(c))},
                        larguras, obs, "Detalhamento das consultas (continuação)", cabecalho);
            }
            if (r.consultas().isEmpty()) doc.vazio();
            doc.espaco();
            Map<String, BigDecimal> valores = r.valorPorTipo();
            Map<String, String> porTipo = new LinkedHashMap<>();
            r.quantidadePorTipo().forEach((tipo, qtd) -> porTipo.put(tipo,
                    quantidade(qtd.intValue(), "consulta", "consultas") + "  •  "
                            + dinheiro(valores.getOrDefault(tipo, BigDecimal.ZERO))));
            doc.totais("Consultas por tipo", porTipo, AZUL);
        });
    }

    // ------------------------------------------------------------------ partes comuns

    private static void tabelaEntradas(Documento doc, String titulo, List<Pagamento> entradas) {
        float[] larguras = {66, 124, 52, 76, 100, 97};
        String[] titulos = {"Data", "Cliente", "Origem", "Forma", "Funcionário", "Valor"};
        Runnable cabecalho = () -> doc.cabecalhoTabela(titulos, larguras);
        doc.secao(titulo, cabecalho);
        for (Pagamento p : entradas) {
            doc.linha(new String[]{data(p.getData()), cliente(p), origem(p.getParcela()),
                    p.getFormaPagamento() == null ? "—" : p.getFormaPagamento().getDescricao(),
                    nome(p.getFuncionario()), dinheiro(p.getValor())}, larguras, -1, titulo + " (continuação)", cabecalho);
        }
        if (entradas.isEmpty()) doc.vazio();
        doc.espaco();
    }

    /** A observação (até 500 caracteres) quebra em várias linhas em vez de ser cortada. */
    private static void tabelaSaidas(Documento doc, String titulo, List<Saida> saidas) {
        float[] larguras = {62, 100, 186, 89, 78};
        String[] titulos = {"Data", "Tipo", "Observação", "Funcionário", "Valor"};
        Runnable cabecalho = () -> doc.cabecalhoTabela(titulos, larguras);
        doc.secao(titulo, cabecalho);
        for (Saida s : saidas) {
            doc.linha(new String[]{data(s.getData()),
                    s.getTipoSaida() == null ? "—" : s.getTipoSaida().getDescricao(),
                    s.getObservacao() == null || s.getObservacao().isBlank() ? "—" : s.getObservacao().trim(),
                    nome(s.getFuncionario()), dinheiro(s.getValor())}, larguras, 2, titulo + " (continuação)", cabecalho);
        }
        if (saidas.isEmpty()) doc.vazio();
        doc.espaco();
    }

    private static void exigir(Object relatorio) {
        if (relatorio == null) throw new ValidacaoException("Não há relatório para exportar.");
    }

    private static void gravar(Path destino, String tituloDoArquivo, Consumer<Documento> montagem) {
        if (destino == null) throw new ValidacaoException("Informe o arquivo de destino do PDF.");
        try {
            Path pasta = destino.toAbsolutePath().getParent();
            if (pasta != null) Files.createDirectories(pasta);
            Documento doc = new Documento();
            montagem.accept(doc);
            doc.rodapes();
            try (OutputStream saida = Files.newOutputStream(destino)) {
                doc.pdf.gravar(saida, tituloDoArquivo);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Não foi possível gravar o PDF em " + destino + ".", e);
        }
    }

    // ------------------------------------------------------------------ layout

    static final class Documento {
        final PdfSimples pdf = new PdfSimples();
        float y = PdfSimples.ALTURA - MARGEM;

        void cabecalho(String titulo, String periodo, LocalDate inicio, LocalDate fim, String filtro) {
            float[] branco = {1, 1, 1};
            float[] claro = {0.86f, 0.92f, 1f};
            pdf.retangulo(0, PdfSimples.ALTURA - 78, PdfSimples.LARGURA, 78, AZUL);
            pdf.texto(MARGEM, PdfSimples.ALTURA - 38, titulo, true, 22, branco);
            pdf.texto(MARGEM, PdfSimples.ALTURA - 58, "Livro Caixa  •  Escritório de Advocacia JR", false, 11, claro);
            pdf.textoADireita(PdfSimples.LARGURA - MARGEM, PdfSimples.ALTURA - 38, periodo, true, 12, branco);
            List<String> detalhes = new ArrayList<>();
            String datas = DATA.format(inicio) + " a " + DATA.format(fim);
            boolean aberto = inicio.getYear() <= 1900 || fim.getYear() >= 9999;
            if (!aberto && !datas.equals(periodo)) detalhes.add(datas);
            if (filtro != null) detalhes.add(filtro);
            if (!detalhes.isEmpty()) {
                pdf.textoADireita(PdfSimples.LARGURA - MARGEM, PdfSimples.ALTURA - 58,
                        PdfSimples.caber(String.join("  •  ", detalhes), false, 10, 260), false, 10, claro);
            }
            y = PdfSimples.ALTURA - 78 - 28;
        }

        void cartoes(String[] nomes, String[] valores, float[][] cores) {
            int n = nomes.length;
            float largura = (LARGURA_UTIL - (n - 1) * 10) / n;
            for (int i = 0; i < n; i++) {
                float x = MARGEM + i * (largura + 10);
                pdf.retangulo(x, y - 46, largura, 46, FUNDO);
                pdf.texto(x + 10, y - 16, nomes[i], false, 10, CINZA);
                pdf.texto(x + 10, y - 37, PdfSimples.caber(valores[i], true, 16, largura - 20), true, 16, cores[i]);
            }
            y -= 46 + 14;
        }

        void nota(String texto) {
            pdf.texto(MARGEM, y, texto, false, 10, CINZA);
            y -= 26;
        }

        void aviso(String texto) {
            y -= 2;
            pdf.texto(MARGEM, y, texto, false, 12, CINZA);
            y -= 22;
        }

        /** Título de seção + cabeçalho da tabela, sem deixar o título sozinho no fim da página. */
        void secao(String titulo, Runnable cabecalhoTabela) {
            garantir(24 + 2 * ALTURA_LINHA + 4, null);
            titulo(titulo);
            cabecalhoTabela.run();
        }

        void titulo(String texto) {
            pdf.texto(MARGEM, y - 12, texto, true, 13, TINTA);
            y -= 24;
        }

        void cabecalhoTabela(String[] titulos, float[] larguras) {
            pdf.retangulo(MARGEM, y - ALTURA_LINHA, LARGURA_UTIL, ALTURA_LINHA, FUNDO);
            float x = MARGEM;
            for (int i = 0; i < titulos.length; i++) {
                if (i == titulos.length - 1) pdf.textoADireita(x + larguras[i] - 6, y - 12, titulos[i], true, CORPO, TINTA);
                else pdf.texto(x + 6, y - 12, PdfSimples.caber(titulos[i], true, CORPO, larguras[i] - 12), true, CORPO, TINTA);
                x += larguras[i];
            }
            y -= ALTURA_LINHA;
        }

        /**
         * Uma linha da tabela. A coluna {@code colunaQueQuebra} (ou -1 para nenhuma) ocupa quantas linhas o
         * texto precisar; as demais são cortadas com reticências. A última coluna (valor) vai à direita, em negrito.
         */
        void linha(String[] celulas, float[] larguras, int colunaQueQuebra, String tituloContinuacao, Runnable cabecalho) {
            List<String> linhasDaColuna = colunaQueQuebra < 0 ? List.of()
                    : quebrar(celulas[colunaQueQuebra], larguras[colunaQueQuebra] - 12, false, CORPO);
            int linhas = Math.max(1, linhasDaColuna.size());
            float altura = ALTURA_LINHA + (linhas - 1) * ENTRELINHA;
            garantir(altura, () -> { titulo(tituloContinuacao); cabecalho.run(); });
            float x = MARGEM;
            for (int i = 0; i < celulas.length; i++) {
                if (i == colunaQueQuebra) {
                    for (int l = 0; l < linhasDaColuna.size(); l++) {
                        pdf.texto(x + 6, y - 12 - l * ENTRELINHA, linhasDaColuna.get(l), false, CORPO, TINTA);
                    }
                } else if (i == celulas.length - 1) {
                    pdf.textoADireita(x + larguras[i] - 6, y - 12,
                            PdfSimples.caber(celulas[i], true, CORPO, larguras[i] - 12), true, CORPO, TINTA);
                } else {
                    pdf.texto(x + 6, y - 12, PdfSimples.caber(celulas[i], false, CORPO, larguras[i] - 12), false, CORPO, TINTA);
                }
                x += larguras[i];
            }
            pdf.linha(MARGEM, y - altura, MARGEM + LARGURA_UTIL, y - altura, 0.5f, LINHA);
            y -= altura;
        }

        /** Linha da tabela seguida da observação completa (em cinza, na largura toda), quando houver. */
        void linhaComObservacao(String[] celulas, float[] larguras, String observacao, String tituloContinuacao,
                                Runnable cabecalho) {
            if (observacao == null) {
                linha(celulas, larguras, -1, tituloContinuacao, cabecalho);
                return;
            }
            List<String> obs = quebrar("Obs.: " + observacao, LARGURA_UTIL - 24, false, 8.5f);
            float alturaObs = obs.size() * 11 + 6;
            float altura = ALTURA_LINHA + alturaObs;
            garantir(altura, () -> { titulo(tituloContinuacao); cabecalho.run(); });
            float yLinha = y;
            float x = MARGEM;
            for (int i = 0; i < celulas.length; i++) {
                if (i == celulas.length - 1) {
                    pdf.textoADireita(x + larguras[i] - 6, yLinha - 12,
                            PdfSimples.caber(celulas[i], true, CORPO, larguras[i] - 12), true, CORPO, TINTA);
                } else {
                    pdf.texto(x + 6, yLinha - 12, PdfSimples.caber(celulas[i], false, CORPO, larguras[i] - 12), false, CORPO, TINTA);
                }
                x += larguras[i];
            }
            for (int l = 0; l < obs.size(); l++) {
                pdf.texto(MARGEM + 18, yLinha - ALTURA_LINHA - 8 - l * 11, obs.get(l), false, 8.5f, CINZA);
            }
            pdf.linha(MARGEM, y - altura, MARGEM + LARGURA_UTIL, y - altura, 0.5f, LINHA);
            y -= altura;
        }

        void totais(String titulo, Map<String, String> mapa, float[] cor) {
            if (mapa.isEmpty()) return;
            garantir(24 + ALTURA_LINHA + 4, null);
            titulo(titulo);
            for (Map.Entry<String, String> e : mapa.entrySet()) {
                garantir(ALTURA_LINHA + 4, () -> titulo(titulo + " (continuação)"));
                pdf.texto(MARGEM + 6, y - 12, PdfSimples.caber(e.getKey(), false, 10, 300), false, 10, TINTA);
                pdf.textoADireita(MARGEM + LARGURA_UTIL - 6, y - 12, e.getValue(), true, 10, cor);
                pdf.linha(MARGEM, y - ALTURA_LINHA, MARGEM + LARGURA_UTIL, y - ALTURA_LINHA, 0.5f, LINHA);
                y -= ALTURA_LINHA;
            }
            y -= 14;
        }

        void vazio() {
            pdf.texto(MARGEM + 6, y - 12, "Nenhum registro.", false, CORPO, CINZA);
            y -= ALTURA_LINHA;
        }

        void espaco() {
            y -= 14;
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
    }

    /**
     * Quebra o texto em linhas que cabem na largura (por palavras; palavras maiores que a linha são partidas).
     * Respeita as quebras de linha digitadas.
     */
    static List<String> quebrar(String texto, float largura, boolean negrito, float tamanho) {
        List<String> linhas = new ArrayList<>();
        if (texto == null || texto.isBlank()) {
            linhas.add("");
            return linhas;
        }
        for (String paragrafo : texto.replace("\r", "").split("\n")) {
            StringBuilder atual = new StringBuilder();
            for (String palavra : paragrafo.trim().split("\\s+")) {
                if (palavra.isEmpty()) continue;
                String tentativa = atual.isEmpty() ? palavra : atual + " " + palavra;
                if (PdfSimples.largura(tentativa, negrito, tamanho) <= largura) {
                    atual.setLength(0);
                    atual.append(tentativa);
                    continue;
                }
                if (!atual.isEmpty()) {
                    linhas.add(atual.toString());
                    atual.setLength(0);
                }
                String resto = palavra;
                while (PdfSimples.largura(resto, negrito, tamanho) > largura && resto.length() > 1) {
                    int corte = resto.length() - 1;
                    while (corte > 1 && PdfSimples.largura(resto.substring(0, corte), negrito, tamanho) > largura) corte--;
                    linhas.add(resto.substring(0, corte));
                    resto = resto.substring(corte);
                }
                atual.append(resto);
            }
            linhas.add(atual.toString());
        }
        return linhas;
    }

    // ------------------------------------------------------------------ formatação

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

    private static String nome(Funcionario f) {
        return f == null ? "—" : f.getNome();
    }

    private static String data(LocalDate d) {
        return d == null ? "—" : DATA.format(d);
    }

    private static String quantidade(int n, String singular, String plural) {
        return n == 1 ? "1 " + singular : n + " " + plural;
    }

    private static Map<String, String> emDinheiro(Map<String, BigDecimal> mapa) {
        Map<String, String> m = new LinkedHashMap<>();
        mapa.forEach((k, v) -> m.put(k, dinheiro(v)));
        return m;
    }

    static String dinheiro(BigDecimal valor) {
        return NumberFormat.getCurrencyInstance(PT_BR)
                .format(valor == null ? BigDecimal.ZERO : valor.setScale(2, RoundingMode.HALF_UP))
                .replace(' ', ' ');
    }
}
