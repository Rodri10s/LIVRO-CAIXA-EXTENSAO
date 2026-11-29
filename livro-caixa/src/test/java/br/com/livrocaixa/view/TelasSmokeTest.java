package br.com.livrocaixa.view;

import br.com.livrocaixa.AppContext;
import br.com.livrocaixa.controller.dto.RecebimentoInicial;
import br.com.livrocaixa.model.Cliente;
import br.com.livrocaixa.model.FormaPagamento;
import br.com.livrocaixa.model.Parcela;
import br.com.livrocaixa.model.TipoConsulta;
import br.com.livrocaixa.model.TipoSaida;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Abre a janela principal com dados reais de memória e visita todas as telas, inclusive as de
 * pagamento e fatura, só para garantir que nenhuma lança exceção ao ser montada. Precisa de ambiente
 * gráfico; em máquina sem tela (CI) o teste simplesmente não faz nada.
 */
class TelasSmokeTest {

    @Test
    void todasAsTelasMontamComDadosReais() throws Exception {
        if (GraphicsEnvironment.isHeadless()) return;

        CoordenadorTelas coordenador = new CoordenadorTelas();
        coordenador.autenticar("Administrador", "123456");
        AppContext ctx = coordenador.getContext();
        LocalDate hoje = LocalDate.now();

        Cliente cliente = new Cliente();
        cliente.setNome("Cliente Fumaça");
        cliente.setCpf("52998224725");
        ctx.clientes.salvar(cliente);
        TipoConsulta tipo = ctx.tiposConsulta.salvar(new TipoConsulta(null, "Consulta"));
        TipoSaida tipoSaida = ctx.tiposSaida.salvar(new TipoSaida(null, "Aluguel"));
        FormaPagamento pix = ctx.formasPagamento.listar().get(1);
        ctx.saidas.registrarSaida(hoje, new BigDecimal("100.00"), tipoSaida, "x");
        ctx.faturamento.registrarConsulta(ctx.consultas.prepararConsulta(cliente, tipo, hoje.minusDays(5), null,
                new BigDecimal("400.00"), false, 2, hoje.minusDays(1), new BigDecimal("100.00")),
                List.of(new RecebimentoInicial(pix, new BigDecimal("100.00"), hoje)));
        Parcela aberta = ctx.parcelamentos.listarParcelasDoCliente(cliente).stream()
                .filter(p -> !p.isPaga()).findFirst().orElseThrow();

        TelaLivroCaixa.JanelaPrincipal[] janela = new TelaLivroCaixa.JanelaPrincipal[1];
        Throwable[] erro = new Throwable[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                janela[0] = new TelaLivroCaixa.JanelaPrincipal(coordenador, "Administrador");
                for (String pagina : List.of("Painel", "Clientes", "Consultas", "Contas a receber", "Saídas",
                        "Relatórios", "Configurações")) {
                    janela[0].showPage(pagina);
                }
                janela[0].paymentDialog(aberta);
                ctx.parcelamentos.baixarParcela(aberta.getId(), new BigDecimal("50.00"), pix, hoje);
                janela[0].paymentConfirmed(ctx.parcelamentos.buscarParcela(aberta.getId()));
                TelaPagamentoConfirmado.showInvoice(janela[0], ctx.parcelamentos.buscarParcela(aberta.getId()));
            } catch (Throwable t) {
                erro[0] = t;
            } finally {
                if (janela[0] != null) janela[0].dispose();
            }
        });
        coordenador.encerrarSessao();
        assertTrue(erro[0] == null, "tela falhou: " + erro[0]);
    }
}
