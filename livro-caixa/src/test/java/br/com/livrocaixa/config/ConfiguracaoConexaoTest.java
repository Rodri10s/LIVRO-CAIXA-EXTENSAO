package br.com.livrocaixa.config;

import br.com.livrocaixa.exception.ValidacaoException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

class ConfiguracaoConexaoTest {

    @TempDir
    Path pasta;

    private static ConfiguracaoConexao config(String host, int porta, String banco, String usuario, String senha) {
        return new ConfiguracaoConexao(host, porta, banco, usuario, senha, 5000);
    }

    @Test
    void gravaELeEmUtf8ComCaracteresEspeciais() throws Exception {
        ConfiguracaoConexao original = config(" 192.168.0.10 ", 3307, "livro_caixa", "livrocaixa", "açúcar=#:!\\ senha");
        Path arquivo = pasta.resolve("sub").resolve("db.properties");
        ConexaoFactory.gravar(original, arquivo);

        assertTrue(Files.isRegularFile(arquivo));
        assertFalse(Files.exists(pasta.resolve("sub").resolve("db.properties.tmp")), "temporário removido");
        ConfiguracaoConexao lida = ConexaoFactory.ler(arquivo);
        assertEquals("192.168.0.10", lida.host());
        assertEquals(3307, lida.porta());
        assertEquals("açúcar=#:!\\ senha", lida.senha());
        assertEquals(original, lida);
    }

    @Test
    void leArquivoEscritoAMaoComValoresPadrao() throws Exception {
        Path arquivo = pasta.resolve("db.properties");
        Files.writeString(arquivo, "db.host=servidor\ndb.user=livrocaixa\ndb.password=sênha\n");
        ConfiguracaoConexao lida = ConexaoFactory.ler(arquivo);
        assertEquals("servidor", lida.host());
        assertEquals(3306, lida.porta());
        assertEquals("livro_caixa", lida.banco());
        assertEquals("sênha", lida.senha());
        assertEquals(5000, lida.timeoutMs());
    }

    @Test
    void portaInvalidaNoArquivoGeraMensagemClara() {
        Properties p = new Properties();
        p.setProperty("db.port", "33o6");
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> ConfiguracaoConexao.de(p));
        assertTrue(e.getMessage().contains("db.port"));
    }

    @Test
    void validaCampos() {
        assertDoesNotThrow(() -> config("192.168.0.10", 3306, "livro_caixa", "u", "").validar());
        assertThrows(ValidacaoException.class, () -> config(" ", 3306, "livro_caixa", "u", "").validar());
        assertThrows(ValidacaoException.class, () -> config("192.168.0.10/x", 3306, "livro_caixa", "u", "").validar());
        assertThrows(ValidacaoException.class, () -> config("h", 0, "livro_caixa", "u", "").validar());
        assertThrows(ValidacaoException.class, () -> config("h", 70000, "livro_caixa", "u", "").validar());
        assertThrows(ValidacaoException.class, () -> config("h", 3306, "livro caixa;", "u", "").validar());
        assertThrows(ValidacaoException.class, () -> config("h", 3306, "livro_caixa", "", "").validar());
    }

    @Test
    void naoExpoeSenhaNoToString() {
        assertFalse(config("h", 3306, "b", "u", "segredo123").toString().contains("segredo123"));
    }

    @Test
    void urlTemTimeoutDeConexao() {
        assertTrue(config("10.0.0.5", 3306, "livro_caixa", "u", "").url()
                .startsWith("jdbc:mysql://10.0.0.5:3306/livro_caixa?"));
        assertTrue(config("h", 3306, "b", "u", "").url().contains("connectTimeout=5000"));
    }

    @Test
    void explicaErrosComunsDoMySql() {
        ConfiguracaoConexao c = config("192.168.0.10", 3306, "livro_caixa", "livrocaixa", "x");
        assertTrue(ConexaoFactory.explicar(c, new SQLException("x", "28000", 1045)).contains("usuário ou a senha"));
        assertTrue(ConexaoFactory.explicar(c, new SQLException("x", "42000", 1049)).contains("não existe"));
        assertTrue(ConexaoFactory.explicar(c, new SQLException("x", "42000", 1044)).contains("não tem permissão"));
        assertTrue(ConexaoFactory.explicar(c, new SQLException("x", "42S02", 1146)).contains("schema_completo.sql"));
        assertTrue(ConexaoFactory.explicar(c, new SQLException("x", "08S01", 0)).contains("firewall"));
    }
}
