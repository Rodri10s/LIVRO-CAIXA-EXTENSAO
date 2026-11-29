package br.com.livrocaixa.view;

import br.com.livrocaixa.AppContext;
import br.com.livrocaixa.model.Cliente;
import br.com.livrocaixa.model.Funcionario;
import br.com.livrocaixa.model.Perfil;
import br.com.livrocaixa.model.Permissao;
import br.com.livrocaixa.model.TipoConsulta;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import javax.swing.table.TableModel;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.Callable;

import static org.junit.jupiter.api.Assertions.*;

/** Fluxos de tela que dependem de ambiente gráfico (em máquina sem tela os testes não fazem nada). */
class TelasFluxoTest {

    private static <T> T naTela(Callable<T> acao) throws Exception {
        Object[] resultado = new Object[1];
        Throwable[] erro = new Throwable[1];
        SwingUtilities.invokeAndWait(() -> {
            try { resultado[0] = acao.call(); } catch (Throwable t) { erro[0] = t; }
        });
        if (erro[0] != null) throw new AssertionError("falha na tela: " + erro[0], erro[0]);
        @SuppressWarnings("unchecked") T valor = (T) resultado[0];
        return valor;
    }

    private static boolean clicar(Container raiz, String texto) {
        for (Component c : raiz.getComponents()) {
            if (c instanceof AbstractButton b && texto.equals(b.getText())) { b.doClick(); return true; }
            if (c instanceof Container filho && clicar(filho, texto)) return true;
        }
        return false;
    }

    private static JTextField campoDoRotulo(Container raiz, String rotulo) {
        for (Component c : raiz.getComponents()) {
            if (c instanceof JLabel l && rotulo.equals(l.getText()) && l.getParent() != null) {
                for (Component irmao : l.getParent().getComponents()) {
                    if (irmao instanceof JTextField t) return t;
                }
            }
            if (c instanceof Container filho) {
                JTextField achado = campoDoRotulo(filho, rotulo);
                if (achado != null) return achado;
            }
        }
        return null;
    }

    private static void tabelas(Container raiz, List<JTable> saida) {
        for (Component c : raiz.getComponents()) {
            if (c instanceof JTable t) saida.add(t);
            if (c instanceof Container filho) tabelas(filho, saida);
        }
    }

    private static JTable tabelaDeParcelas(Container raiz) {
        List<JTable> todas = new ArrayList<>();
        tabelas(raiz, todas);
        return todas.stream().filter(t -> t.getColumnCount() == 5 && "Parcela".equals(t.getColumnName(0)))
                .findFirst().orElseThrow();
    }

    @Test
    void gerarParcelasRefazTodasAsLinhasMesmoComUmaEditadaAMao() throws Exception {
        if (GraphicsEnvironment.isHeadless()) return;
        CoordenadorTelas coordenador = new CoordenadorTelas();
        coordenador.autenticar("Administrador", "123456");
        AppContext ctx = coordenador.getContext();
        Cliente cliente = new Cliente();
        cliente.setNome("Cliente Parcelas");
        cliente.setCpf("52998224725");
        ctx.clientes.salvar(cliente);
        TipoConsulta tipo = ctx.tiposConsulta.salvar(new TipoConsulta(null, "Consulta"));

        TelaLivroCaixa.JanelaPrincipal[] janela = new TelaLivroCaixa.JanelaPrincipal[1];
        try {
            JPanel tela = naTela(() -> {
                janela[0] = new TelaLivroCaixa.JanelaPrincipal(coordenador, "Administrador");
                return TelaFaturamento.montar(janela[0], new RascunhoConsulta(cliente, tipo, LocalDate.of(2026, 11, 28),
                        "", new BigDecimal("900.00")));
            });
            naTela(() -> clicar(tela, "À prazo"));
            JTable tabela = naTela(() -> tabelaDeParcelas(tela));
            TableModel modelo = tabela.getModel();
            // Por padrão o número de parcelas vem em branco e a prévia, vazia.
            JTextField numero = naTela(() -> campoDoRotulo(tela, "Número de parcelas"));
            assertEquals("", numero.getText());
            assertEquals(0, modelo.getRowCount());
            naTela(() -> { numero.setText("2"); return clicar(tela, "Gerar parcelas"); });
            assertEquals(2, modelo.getRowCount());
            assertEquals("1/2", modelo.getValueAt(0, 0));
            assertEquals("Em Aberto", modelo.getValueAt(0, 4));
            assertEquals("2/2", modelo.getValueAt(1, 0));

            // Edita a mão e deixa a célula ainda em edição (o caso que quebrava).
            naTela(() -> {
                clicar(tela, "Manuais");
                tabela.setValueAt("R$ 111,00", 0, 3);
                tabela.editCellAt(1, 3);
                ((JTextField) tabela.getEditorComponent()).setText("R$ 777,00");
                return null;
            });
            naTela(() -> clicar(tela, "Gerar parcelas"));
            assertFalse(tabela.isEditing());
            assertEquals(2, modelo.getRowCount());
            assertTrue(String.valueOf(modelo.getValueAt(0, 3)).contains("450,00"), String.valueOf(modelo.getValueAt(0, 3)));
            assertTrue(String.valueOf(modelo.getValueAt(1, 3)).contains("450,00"), String.valueOf(modelo.getValueAt(1, 3)));
        } finally {
            naTela(() -> { if (janela[0] != null) janela[0].dispose(); return null; });
            coordenador.encerrarSessao();
        }
    }

    @Test
    void cadastroDoClienteMostraConsultasEFinanceiro() throws Exception {
        if (GraphicsEnvironment.isHeadless()) return;
        CoordenadorTelas coordenador = new CoordenadorTelas();
        coordenador.autenticar("Administrador", "123456");
        AppContext ctx = coordenador.getContext();
        Cliente cliente = new Cliente();
        cliente.setNome("Cliente Cadastro");
        cliente.setCpf("52998224725");
        ctx.clientes.salvar(cliente);
        TipoConsulta tipo = ctx.tiposConsulta.salvar(new TipoConsulta(null, "Consulta"));
        LocalDate hoje = LocalDate.now();
        ctx.faturamento.registrarConsulta(ctx.consultas.prepararConsulta(cliente, tipo, hoje, null,
                new BigDecimal("600.00"), false, 2, hoje.plusMonths(1), new BigDecimal("100.00")),
                List.of(new br.com.livrocaixa.controller.dto.RecebimentoInicial(
                        ctx.formasPagamento.listar().get(0), new BigDecimal("100.00"), hoje)));
        TelaLivroCaixa.JanelaPrincipal[] janela = new TelaLivroCaixa.JanelaPrincipal[1];
        try {
            java.awt.Container[] raiz = new java.awt.Container[1];
            naTela(() -> {
                janela[0] = new TelaLivroCaixa.JanelaPrincipal(coordenador, "Administrador");
                TelaCadastroCliente.show(janela[0], cliente);
                raiz[0] = janela[0].getContentPane();
                return null;
            });
            List<JTable> tabelas = new ArrayList<>();
            naTela(() -> { tabelas(raiz[0], tabelas); return null; });
            JTable consultas = tabelas.stream().filter(t -> "Funcionário".equals(t.getColumnName(3))).findFirst().orElseThrow();
            JTable parcelas = tabelas.stream().filter(t -> "Desconto".equals(t.getColumnName(4))).findFirst().orElseThrow();
            JTable pagamentos = tabelas.stream().filter(t -> "Forma de pagamento".equals(t.getColumnName(3))).findFirst().orElseThrow();
            assertEquals(1, consultas.getRowCount());
            assertEquals(3, parcelas.getRowCount()); // entrada + 2 parcelas
            assertEquals(1, pagamentos.getRowCount()); // a entrada recebida
            assertEquals("Entrada", parcelas.getValueAt(0, 1));
        } finally {
            naTela(() -> { if (janela[0] != null) janela[0].dispose(); return null; });
            coordenador.encerrarSessao();
        }
    }

    private static List<String> menuDe(String nome, String senha) throws Exception {
        CoordenadorTelas coordenador = new CoordenadorTelas();
        coordenador.autenticar(nome, senha);
        TelaLivroCaixa.JanelaPrincipal[] janela = new TelaLivroCaixa.JanelaPrincipal[1];
        try {
            return naTela(() -> {
                janela[0] = new TelaLivroCaixa.JanelaPrincipal(coordenador, nome);
                return new ArrayList<>(janela[0].nav.keySet());
            });
        } finally {
            naTela(() -> { if (janela[0] != null) janela[0].dispose(); return null; });
            coordenador.encerrarSessao();
        }
    }

    @Test
    void menuLateralMostraSoOQueOPerfilPermite() throws Exception {
        if (GraphicsEnvironment.isHeadless()) return;
        assertEquals(List.of("Painel", "Clientes", "Consultas", "Contas a receber", "Saídas", "Relatórios",
                "Configurações"), menuDe("Administrador", "123456"));
        assertEquals(List.of("Saídas", "Tipos de saída"), menuDe("Recepcionista", "123456"));

        CoordenadorTelas admin = new CoordenadorTelas();
        admin.autenticar("Administrador", "123456");
        AppContext ctx = admin.getContext();
        Perfil perfil = ctx.perfis.criar("Financeiro");
        ctx.perfis.atualizarPermissoes(perfil.getId(), EnumSet.of(Permissao.RECEBER_VER, Permissao.RELATORIOS_VER));
        Funcionario novo = new Funcionario();
        novo.setNome("Beatriz");
        novo.setSenha("abc123");
        novo.setPerfil(perfil);
        ctx.funcionarios.salvar(novo);
        admin.encerrarSessao();
        // Cada coordenador monta seu próprio contexto; o novo perfil só existe no contexto do administrador.
        CoordenadorTelas mesmo = admin;
        mesmo.autenticar("Beatriz", "abc123");
        TelaLivroCaixa.JanelaPrincipal[] janela = new TelaLivroCaixa.JanelaPrincipal[1];
        try {
            List<String> menu = naTela(() -> {
                janela[0] = new TelaLivroCaixa.JanelaPrincipal(mesmo, "Beatriz");
                return new ArrayList<>(janela[0].nav.keySet());
            });
            assertEquals(List.of("Contas a receber", "Relatórios"), menu);
        } finally {
            naTela(() -> { if (janela[0] != null) janela[0].dispose(); return null; });
            mesmo.encerrarSessao();
        }
    }

    @Test
    void telasDeConfiguracaoMontamComPerfisEPermissoes() throws Exception {
        if (GraphicsEnvironment.isHeadless()) return;
        CoordenadorTelas coordenador = new CoordenadorTelas();
        coordenador.autenticar("Administrador", "123456");
        AppContext ctx = coordenador.getContext();
        Perfil recepcao = ctx.perfis.listar().get(1);
        Cliente cliente = new Cliente();
        cliente.setNome("Cliente Config");
        cliente.setCpf("52998224725");
        ctx.clientes.salvar(cliente); // "Nova consulta" avisa (com diálogo modal) se não houver cliente
        TelaLivroCaixa.JanelaPrincipal[] janela = new TelaLivroCaixa.JanelaPrincipal[1];
        try {
            naTela(() -> {
                janela[0] = new TelaLivroCaixa.JanelaPrincipal(coordenador, "Administrador");
                TelaLivroCaixa.JanelaPrincipal f = janela[0];
                f.showCustom("Configurações", TelasGerenciamento.funcionarios(f, null));
                f.showCustom("Configurações", TelasGerenciamento.funcionarios(f, ctx.funcionarios.listar().get(1)));
                f.showCustom("Configurações", TelasGerenciamento.perfis(f, null));
                f.showCustom("Configurações", TelasGerenciamento.perfis(f, recepcao));
                f.showCustom("Configurações", TelasGerenciamento.perfis(f, ctx.perfis.listar().get(0)));
                for (int i = 0; i < 3; i++) f.showCustom("Configurações", TelasGerenciamento.auxiliary(f, i));
                f.clientDialog(null);
                f.expenseDialog(null);
                f.novaConsulta();
                return null;
            });
        } finally {
            naTela(() -> { if (janela[0] != null) janela[0].dispose(); return null; });
            coordenador.encerrarSessao();
        }
    }
}
