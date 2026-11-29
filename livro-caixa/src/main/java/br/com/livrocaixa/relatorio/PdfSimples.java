package br.com.livrocaixa.relatorio;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/**
 * Gerador mínimo de PDF (A4, fontes padrão Helvetica / Helvetica-Bold, texto, linhas e retângulos).
 * Não depende de nenhuma biblioteca: as fontes são as 14 padrão do formato PDF e o texto é gravado em
 * WinAnsi (cp1252), o que cobre acentos e "ç" do português.
 */
final class PdfSimples {
    static final float LARGURA = 595f;
    static final float ALTURA = 842f;

    private static final Charset WIN_ANSI = Charset.forName("windows-1252");

    /** Larguras AFM (por mil) dos caracteres 32..126 da Helvetica e da Helvetica-Bold. */
    private static final int[] REGULAR = {
            278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278,
            556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,
            1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778,
            667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,
            333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556,
            556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584};
    private static final int[] NEGRITO = {
            278, 333, 474, 556, 556, 889, 722, 238, 333, 333, 389, 584, 278, 333, 278, 278,
            556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 333, 333, 584, 584, 584, 611,
            975, 722, 722, 722, 722, 667, 611, 778, 722, 278, 556, 722, 611, 833, 722, 778,
            667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 333, 278, 333, 584, 556,
            333, 556, 611, 556, 611, 556, 333, 611, 611, 278, 278, 556, 278, 889, 611, 611,
            611, 611, 389, 556, 333, 611, 556, 778, 556, 556, 500, 389, 280, 389, 584};

    private final List<StringBuilder> paginas = new ArrayList<>();

    PdfSimples() {
        novaPagina();
    }

    int totalDePaginas() { return paginas.size(); }

    void novaPagina() { paginas.add(new StringBuilder()); indiceAtual = paginas.size() - 1; }

    private int indiceAtual = 0;

    /** Passa a desenhar na página de índice dado (usado para os rodapés, depois de montar tudo). */
    void paginaAtual(int indice) { indiceAtual = indice; }

    private StringBuilder atual() { return paginas.get(indiceAtual); }

    /** Largura do texto em pontos. */
    static float largura(String texto, boolean negrito, float tamanho) {
        int[] tabela = negrito ? NEGRITO : REGULAR;
        int soma = 0;
        for (char ch : texto.toCharArray()) {
            if (ch >= 32 && ch <= 126) {
                soma += tabela[ch - 32];
            } else {
                // letras acentuadas medem o mesmo que a letra base
                String base = Normalizer.normalize(String.valueOf(ch), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
                char b = base.isEmpty() ? '?' : base.charAt(0);
                soma += (b >= 32 && b <= 126) ? tabela[b - 32] : 556;
            }
        }
        return soma * tamanho / 1000f;
    }

    /** Corta o texto (com reticências) para caber na largura. */
    static String caber(String texto, boolean negrito, float tamanho, float larguraMax) {
        if (texto == null) return "";
        if (largura(texto, negrito, tamanho) <= larguraMax) return texto;
        String t = texto;
        while (t.length() > 1 && largura(t + "…", negrito, tamanho) > larguraMax) t = t.substring(0, t.length() - 1);
        return t + "…";
    }

    /** Escreve texto com a linha de base em (x, y); a origem do PDF é o canto inferior esquerdo. */
    void texto(float x, float y, String texto, boolean negrito, float tamanho, float[] rgb) {
        if (texto == null || texto.isEmpty()) return;
        StringBuilder sb = atual();
        sb.append(cor(rgb, true)).append("BT /").append(negrito ? "F2" : "F1").append(' ').append(num(tamanho))
                .append(" Tf ").append(num(x)).append(' ').append(num(y)).append(" Td <");
        for (byte b : texto.replace('…', '.').getBytes(WIN_ANSI)) sb.append(String.format("%02X", b & 0xFF));
        sb.append("> Tj ET\n");
    }

    void textoADireita(float xDireita, float y, String texto, boolean negrito, float tamanho, float[] rgb) {
        texto(xDireita - largura(texto, negrito, tamanho), y, texto, negrito, tamanho, rgb);
    }

    void retangulo(float x, float y, float largura, float altura, float[] rgb) {
        atual().append(cor(rgb, true)).append(num(x)).append(' ').append(num(y)).append(' ')
                .append(num(largura)).append(' ').append(num(altura)).append(" re f\n");
    }

    void linha(float x1, float y1, float x2, float y2, float espessura, float[] rgb) {
        atual().append(cor(rgb, false)).append(num(espessura)).append(" w ").append(num(x1)).append(' ')
                .append(num(y1)).append(" m ").append(num(x2)).append(' ').append(num(y2)).append(" l S\n");
    }

    private static String cor(float[] rgb, boolean preenchimento) {
        return num(rgb[0]) + " " + num(rgb[1]) + " " + num(rgb[2]) + (preenchimento ? " rg " : " RG ");
    }

    private static String num(float v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    /** Monta o arquivo PDF. */
    void gravar(OutputStream saida, String titulo) throws IOException {
        List<byte[]> objetos = new ArrayList<>();
        int n = paginas.size();
        // 1 catálogo, 2 páginas, 3 e 4 fontes, depois (página, conteúdo) para cada página, e o Info no fim
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < n; i++) kids.append(5 + 2 * i).append(" 0 R ");
        objetos.add(bytes("<< /Type /Catalog /Pages 2 0 R >>"));
        objetos.add(bytes("<< /Type /Pages /Kids [" + kids + "] /Count " + n + " >>"));
        objetos.add(bytes("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"));
        objetos.add(bytes("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>"));
        for (int i = 0; i < n; i++) {
            objetos.add(bytes("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] "
                    + "/Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents " + (6 + 2 * i) + " 0 R >>"));
            byte[] conteudo = paginas.get(i).toString().getBytes(WIN_ANSI);
            ByteArrayOutputStream comprimido = new ByteArrayOutputStream();
            try (DeflaterOutputStream d = new DeflaterOutputStream(comprimido, new Deflater(Deflater.BEST_COMPRESSION))) {
                d.write(conteudo);
            }
            ByteArrayOutputStream stream = new ByteArrayOutputStream();
            stream.write(bytes("<< /Length " + comprimido.size() + " /Filter /FlateDecode >>\nstream\n"));
            stream.write(comprimido.toByteArray());
            stream.write(bytes("\nendstream"));
            objetos.add(stream.toByteArray());
        }
        String tituloHex = hex(titulo);
        objetos.add(bytes("<< /Title <FEFF" + tituloHex + "> /Producer (Livro Caixa) >>"));

        ByteArrayOutputStream arquivo = new ByteArrayOutputStream();
        arquivo.write(bytes("%PDF-1.4\n%âãÏÓ\n"));
        int[] posicoes = new int[objetos.size()];
        for (int i = 0; i < objetos.size(); i++) {
            posicoes[i] = arquivo.size();
            arquivo.write(bytes((i + 1) + " 0 obj\n"));
            arquivo.write(objetos.get(i));
            arquivo.write(bytes("\nendobj\n"));
        }
        int inicioXref = arquivo.size();
        StringBuilder xref = new StringBuilder("xref\n0 " + (objetos.size() + 1) + "\n0000000000 65535 f \n");
        for (int p : posicoes) xref.append(String.format(Locale.ROOT, "%010d 00000 n \n", p));
        xref.append("trailer\n<< /Size ").append(objetos.size() + 1).append(" /Root 1 0 R /Info ")
                .append(objetos.size()).append(" 0 R >>\nstartxref\n").append(inicioXref).append("\n%%EOF\n");
        arquivo.write(bytes(xref.toString()));
        saida.write(arquivo.toByteArray());
    }

    private static String hex(String texto) {
        StringBuilder sb = new StringBuilder();
        for (byte b : texto.getBytes(StandardCharsets.UTF_16BE)) sb.append(String.format("%02X", b & 0xFF));
        return sb.toString();
    }

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.ISO_8859_1);
    }
}
