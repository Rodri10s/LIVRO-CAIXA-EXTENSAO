package br.com.livrocaixa;

import br.com.livrocaixa.controller.dto.RecebimentoInicial;
import br.com.livrocaixa.controller.dto.RelatorioFluxoCaixa;
import br.com.livrocaixa.model.Cliente;
import br.com.livrocaixa.model.Consulta;
import br.com.livrocaixa.model.FormaPagamento;
import br.com.livrocaixa.model.Parcela;
import br.com.livrocaixa.model.TipoConsulta;
import br.com.livrocaixa.model.TipoSaida;
import br.com.livrocaixa.view.CoordenadorTelas;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Fluxo principal de ponta a ponta usando apenas o contexto real da aplicação (sem camada legada). */
class IntegracaoFluxoPrincipalTest {

    @Test
    void cadastroConsultaFaturaBaixaDescontoSaidaERelatorioFecham() {
        CoordenadorTelas coordenador = new CoordenadorTelas();
        coordenador.autenticar("Administrador", "123456");
        AppContext ctx = coordenador.getContext();
        LocalDate hoje = LocalDate.now();

        assertTrue(ctx.clientes.listar().isEmpty(), "memória de desenvolvimento começa sem clientes");
        Cliente cliente = new Cliente();
        cliente.setNome("Cliente Integração");
        cliente.setCpf("52998224725");
        ctx.clientes.salvar(cliente);
        TipoConsulta tipo = ctx.tiposConsulta.salvar(new TipoConsulta(null, "Consulta"));
        TipoSaida tipoSaida = ctx.tiposSaida.salvar(new TipoSaida(null, "Aluguel"));
        FormaPagamento pix = ctx.formasPagamento.listar().get(1);

        // À prazo: 2 parcelas de 300, primeira vence daqui a 30 dias.
        Consulta rascunho = ctx.consultas.prepararConsulta(cliente, tipo, hoje, "obs",
                new BigDecimal("600.00"), false, 2, hoje.plusDays(30), null);
        Consulta salva = ctx.faturamento.registrarConsulta(rascunho, List.of());
        assertNotNull(salva.getId());

        List<Parcela> parcelas = ctx.parcelamentos.listarParcelasDoCliente(cliente);
        assertEquals(2, parcelas.size());
        assertEquals(0, new BigDecimal("600.00").compareTo(ctx.parcelamentos.calcularTotalPendente()));

        // Baixa com desconto: 250 recebidos + 50 de desconto quitam a primeira parcela.
        Parcela primeira = parcelas.get(0);
        ctx.parcelamentos.baixarParcela(primeira.getId(), new BigDecimal("250.00"), new BigDecimal("50.00"), pix, hoje);
        Parcela atual = ctx.parcelamentos.buscarParcela(primeira.getId());
        assertTrue(atual.isPaga());
        assertEquals(0, new BigDecimal("300.00").compareTo(atual.getValorAbatido()));
        assertEquals(0, new BigDecimal("300.00").compareTo(ctx.parcelamentos.calcularTotalPendente()));

        ctx.saidas.registrarSaida(hoje, new BigDecimal("50.00"), tipoSaida, "Integração");

        RelatorioFluxoCaixa relatorio = ctx.relatorios.gerarFluxoCaixa(hoje, hoje);
        assertEquals(0, new BigDecimal("250.00").compareTo(relatorio.getTotalEntradas()), "desconto não é entrada");
        assertEquals(0, new BigDecimal("50.00").compareTo(relatorio.getTotalSaidas()));
        assertEquals(0, new BigDecimal("200.00").compareTo(relatorio.getSaldo()));

        // Desfazer baixa remove o pagamento mas mantém o desconto da parcela.
        ctx.parcelamentos.desfazerBaixa(primeira.getId(), atual.getPagamentos().get(0).getId());
        Parcela desfeita = ctx.parcelamentos.buscarParcela(primeira.getId());
        assertFalse(desfeita.isPaga());
        assertEquals(0, new BigDecimal("250.00").compareTo(desfeita.getSaldo()));
        assertEquals(0, new BigDecimal("0.00").compareTo(ctx.relatorios.gerarFluxoCaixa(hoje, hoje).getTotalEntradas()));

        // À vista com recebimento imediato dividido em duas formas.
        Consulta vista = ctx.consultas.prepararConsulta(cliente, tipo, hoje, null,
                new BigDecimal("200.00"), true, null, null, null);
        ctx.faturamento.registrarConsulta(vista, List.of(
                new RecebimentoInicial(pix, new BigDecimal("120.00"), hoje),
                new RecebimentoInicial(ctx.formasPagamento.listar().get(0), new BigDecimal("80.00"), hoje)));
        RelatorioFluxoCaixa depois = ctx.relatorios.gerarFluxoCaixa(hoje, hoje);
        assertEquals(0, new BigDecimal("200.00").compareTo(depois.getTotalEntradasAVista()));
        assertEquals(2, depois.getEntradasPorFormaPagamento().size());
        coordenador.encerrarSessao();
    }
}
