package br.com.livrocaixa.controller;

import br.com.livrocaixa.controller.dto.RelatorioConsultas;
import br.com.livrocaixa.controller.dto.RelatorioEntradas;
import br.com.livrocaixa.controller.dto.RelatorioFluxoCaixa;
import br.com.livrocaixa.controller.dto.RelatorioSaidas;
import br.com.livrocaixa.exception.ValidacaoException;

import java.nio.file.Path;

/**
 * Contrato para exportação dos relatórios em PDF (RNF006): o fluxo de caixa (visão geral) e os relatórios
 * de cada aba (saídas, consultas e entradas). A implementação concreta fica fora do {@link RelatorioController}.
 */
public interface ExportadorRelatorio {

    /**
     * Gera o arquivo PDF do fluxo de caixa no caminho de destino.
     *
     * @param relatorio dados consolidados do fluxo de caixa
     * @param destino   caminho do arquivo PDF a ser criado
     */
    void exportarPdf(RelatorioFluxoCaixa relatorio, Path destino);

    default void exportarSaidasPdf(RelatorioSaidas relatorio, Path destino) {
        throw new ValidacaoException("Este exportador não gera o relatório de saídas.");
    }

    default void exportarConsultasPdf(RelatorioConsultas relatorio, Path destino) {
        throw new ValidacaoException("Este exportador não gera o relatório de consultas.");
    }

    default void exportarEntradasPdf(RelatorioEntradas relatorio, Path destino) {
        throw new ValidacaoException("Este exportador não gera o relatório de entradas.");
    }
}
