package br.com.livrocaixa.dao.jdbc;

import br.com.livrocaixa.AppContext;
import br.com.livrocaixa.controller.dto.RecebimentoInicial;
import br.com.livrocaixa.controller.dto.RelatorioFluxoCaixa;
import br.com.livrocaixa.model.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Teste de integração contra um MySQL REAL com o schema_completo.sql carregado.
 * <p>
 * Só roda quando a propriedade {@code livrocaixa.it.url} estiver definida (nos demais casos termina sem fazer
 * nada). Exemplo:
 * <pre>
 * mvn test -Dtest=BancoIntegracaoTest \
 *   -Dlivrocaixa.it.url="jdbc:mysql://localhost:3306/livro_caixa_teste?useSSL=false&amp;allowPublicKeyRetrieval=true" \
 *   -Dlivrocaixa.it.user=root -Dlivrocaixa.it.password=senha
 * </pre>
 * Use um banco DE TESTE (crie com schema_completo.sql trocando o nome). Os dados criados pelo teste são
 * apagados ao final; o funcionário "Administrador"/"admin123" do script precisa existir
 * (ou informe {@code livrocaixa.it.admin} e {@code livrocaixa.it.senha}).
 */
class BancoIntegracaoTest {

    private static final String CPF = "52998224725";
    /** O sistema grava o CPF formatado (529.982.247-25); a limpeza compara só os dígitos. */
    private static final String CPF_SO_DIGITOS = "REPLACE(REPLACE(cpf, '.', ''), '-', '') = ?";

    @Test
    void fluxoCompletoNoMySql() throws Exception {
        String url = System.getProperty("livrocaixa.it.url");
        if (url == null || url.isBlank()) {
            System.out.println("BancoIntegracaoTest ignorado: defina -Dlivrocaixa.it.url para rodar contra o MySQL.");
            return;
        }
        String user = System.getProperty("livrocaixa.it.user", "root");
        String senhaBanco = System.getProperty("livrocaixa.it.password", "");
        FonteConexao fonte = () -> DriverManager.getConnection(url, user, senhaBanco);
        AppContext ctx = new AppContext(fonte);
        String sufixo = String.valueOf(System.currentTimeMillis() % 100000);
        String nomeFunc = "Func IT " + sufixo;
        String nomePerfil = "Perfil IT " + sufixo;
        LocalDate hoje = LocalDate.now();

        limpar(fonte, nomeFunc, nomePerfil);
        try {
            ctx.autenticacao.login(System.getProperty("livrocaixa.it.admin", "Administrador"),
                    System.getProperty("livrocaixa.it.senha", "admin123"));

            // --- perfis, permissões e funcionário único
            Perfil perfil = ctx.perfis.criar(nomePerfil);
            ctx.perfis.atualizarPermissoes(perfil.getId(), Set.of(Permissao.SAIDAS_REGISTRAR, Permissao.CLIENTES_VER));
            Perfil lido = ctx.perfis.buscarPorId(perfil.getId()).orElseThrow();
            assertEquals(Set.of(Permissao.SAIDAS_REGISTRAR, Permissao.CLIENTES_VER), Set.copyOf(lido.getPermissoes()));

            Funcionario f = new Funcionario();
            f.setNome(nomeFunc);
            f.setSenha("abc123");
            f.setPerfil(lido);
            ctx.funcionarios.salvar(f);
            Funcionario repetido = new Funcionario();
            repetido.setNome(nomeFunc.toUpperCase());
            repetido.setSenha("xyz");
            repetido.setPerfil(lido);
            assertThrows(RuntimeException.class, () -> ctx.funcionarios.salvar(repetido), "nome único");

            // --- cliente, consulta parcelada, baixa com desconto, desfazer
            Cliente cliente = new Cliente();
            cliente.setNome("Cliente IT " + sufixo);
            cliente.setCpf(CPF);
            ctx.clientes.salvar(cliente);
            TipoConsulta tipo = ctx.tiposConsulta.salvar(new TipoConsulta(null, "Tipo IT " + sufixo));
            TipoSaida tipoSaida = ctx.tiposSaida.salvar(new TipoSaida(null, "Saída IT " + sufixo));
            FormaPagamento pix = ctx.formasPagamento.listar().get(1);
            FormaPagamento especie = ctx.formasPagamento.listar().get(0);
            BigDecimal pendenteAntes = ctx.parcelamentos.calcularTotalPendente();
            RelatorioFluxoCaixa antes = ctx.relatorios.gerarFluxoCaixa(hoje, hoje);

            // Observações aceitam até 500 caracteres (VARCHAR(500)), inclusive acentuados.
            String observacao = "Observação ção é ü ".repeat(30).substring(0, Consulta.LIMITE_OBSERVACAO);
            Consulta rascunho = ctx.consultas.prepararConsulta(cliente, tipo, hoje, observacao,
                    new BigDecimal("600.00"), false, 2, hoje.plusDays(30), null);
            Consulta salva = ctx.faturamento.registrarConsulta(rascunho, List.of());
            assertNotNull(salva.getId());
            assertEquals(observacao, ctx.consultas.buscarPorId(salva.getId()).orElseThrow().getObservacao());
            List<Parcela> parcelas = ctx.parcelamentos.listarParcelasDoCliente(cliente);
            assertEquals(2, parcelas.size());
            assertEquals(0, pendenteAntes.add(new BigDecimal("600.00"))
                    .compareTo(ctx.parcelamentos.calcularTotalPendente()));

            Parcela primeira = parcelas.get(0);
            ctx.parcelamentos.baixarParcela(primeira.getId(), new BigDecimal("250.00"), new BigDecimal("50.00"), pix, hoje);
            Parcela atual = ctx.parcelamentos.buscarParcela(primeira.getId());
            assertTrue(atual.isPaga());
            assertEquals(0, new BigDecimal("50.00").compareTo(atual.getDesconto()));
            assertEquals(1, atual.getPagamentos().size());

            String obsSaida = "Saída com observação longa ç ".repeat(20).substring(0, Saida.LIMITE_OBSERVACAO);
            Saida saida = ctx.saidas.registrarSaida(hoje, new BigDecimal("50.00"), tipoSaida, obsSaida);
            assertEquals(obsSaida, ctx.saidas.buscarPorId(saida.getId()).getObservacao());
            RelatorioFluxoCaixa meio = ctx.relatorios.gerarFluxoCaixa(hoje, hoje);
            assertEquals(0, antes.getTotalEntradas().add(new BigDecimal("250.00")).compareTo(meio.getTotalEntradas()));
            assertEquals(0, antes.getTotalSaidas().add(new BigDecimal("50.00")).compareTo(meio.getTotalSaidas()));

            ctx.parcelamentos.desfazerBaixa(primeira.getId(), atual.getPagamentos().get(0).getId());
            Parcela desfeita = ctx.parcelamentos.buscarParcela(primeira.getId());
            assertFalse(desfeita.isPaga());
            assertEquals(0, new BigDecimal("250.00").compareTo(desfeita.getSaldo()));

            // --- à vista com duas formas, na mesma transação
            Consulta vista = ctx.consultas.prepararConsulta(cliente, tipo, hoje, null,
                    new BigDecimal("200.00"), true, null, null, null);
            ctx.faturamento.registrarConsulta(vista, List.of(
                    new RecebimentoInicial(pix, new BigDecimal("120.00"), hoje),
                    new RecebimentoInicial(especie, new BigDecimal("80.00"), hoje)));
            RelatorioFluxoCaixa depois = ctx.relatorios.gerarFluxoCaixa(hoje, hoje);
            assertEquals(0, antes.getTotalEntradasAVista().add(new BigDecimal("200.00"))
                    .compareTo(depois.getTotalEntradasAVista()));

            // --- integridade: cliente com consulta não pode ser excluído
            assertThrows(RuntimeException.class, () -> ctx.clientes.excluir(cliente.getId()));
        } finally {
            ctx.autenticacao.logout();
            limpar(fonte, nomeFunc, nomePerfil);
        }
    }

    /** Remove tudo o que o teste cria (inclusive de execuções anteriores interrompidas). */
    private static void limpar(FonteConexao fonte, String nomeFunc, String nomePerfil) throws Exception {
        try (Connection c = fonte.abrir()) {
            String[] sqls = {
                "DELETE FROM Pagamento WHERE id_parcela IN (SELECT p.id_parcela FROM Parcela p JOIN Fatura f ON f.id_fatura = p.id_fatura "
                        + "JOIN Consulta co ON co.id_consulta = f.id_consulta JOIN Cliente cl ON cl.id_cliente = co.id_cliente WHERE " + CPF_SO_DIGITOS.replace("cpf", "cl.cpf") + ")",
                "DELETE FROM Consulta WHERE id_cliente IN (SELECT id_cliente FROM Cliente WHERE " + CPF_SO_DIGITOS + ")",
                "DELETE FROM Cliente WHERE " + CPF_SO_DIGITOS,
                "DELETE FROM Saida WHERE id_tipo_saida IN (SELECT id_tipo_saida FROM TipoSaida WHERE descricao LIKE 'Saída IT %') AND ? IS NOT NULL",
                "DELETE FROM TipoSaida WHERE descricao LIKE 'Saída IT %' AND ? IS NOT NULL",
                "DELETE FROM TipoConsulta WHERE descricao LIKE 'Tipo IT %' AND ? IS NOT NULL",
                "DELETE FROM Funcionario WHERE (nome = ? OR nome LIKE 'Func IT %')",
                "DELETE FROM Perfil WHERE (descricao = ? OR descricao LIKE 'Perfil IT %')"};
            String[] args = {CPF, CPF, CPF, CPF, CPF, CPF, nomeFunc, nomePerfil};
            for (int i = 0; i < sqls.length; i++) {
                try (PreparedStatement ps = c.prepareStatement(sqls[i])) {
                    ps.setString(1, args[i]);
                    ps.executeUpdate();
                }
            }
        }
    }
}
