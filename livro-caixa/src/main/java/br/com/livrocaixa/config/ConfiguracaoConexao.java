package br.com.livrocaixa.config;

import br.com.livrocaixa.exception.ValidacaoException;

import java.util.Properties;

/** Dados de acesso ao MySQL guardados no {@code db.properties}. */
public record ConfiguracaoConexao(String host, int porta, String banco, String usuario, String senha, int timeoutMs) {

    public static final int PORTA_PADRAO = 3306;
    public static final int TIMEOUT_PADRAO_MS = 5000;

    public ConfiguracaoConexao {
        host = host == null ? "" : host.trim();
        banco = banco == null ? "" : banco.trim();
        usuario = usuario == null ? "" : usuario.trim();
        senha = senha == null ? "" : senha;
    }

    /** Valores sugeridos quando ainda não há configuração (máquina servidor). */
    public static ConfiguracaoConexao padrao() {
        return new ConfiguracaoConexao("localhost", PORTA_PADRAO, "livro_caixa", "livrocaixa", "", TIMEOUT_PADRAO_MS);
    }

    public void validar() {
        if (host.isEmpty()) throw new ValidacaoException("Informe o endereço (IP) do servidor.");
        if (host.contains("/") || host.contains("?") || host.contains(" ")) {
            throw new ValidacaoException("Endereço do servidor inválido. Use só o IP ou o nome, ex.: 192.168.0.10");
        }
        if (porta < 1 || porta > 65535) throw new ValidacaoException("A porta deve estar entre 1 e 65535.");
        if (banco.isEmpty() || !banco.matches("[A-Za-z0-9_]+")) {
            throw new ValidacaoException("Nome do banco inválido (use letras, números e _).");
        }
        if (usuario.isEmpty()) throw new ValidacaoException("Informe o usuário do banco de dados.");
        if (timeoutMs < 1000) throw new ValidacaoException("O tempo de conexão deve ser de pelo menos 1000 ms.");
    }

    String url() {
        return url(host);
    }

    /** URL usando {@code endereco} (o IP escolhido por {@link EnderecoServidor}) no lugar do host configurado. */
    String url(String endereco) {
        return "jdbc:mysql://" + endereco + ":" + porta + "/" + banco
                + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=America/Recife&characterEncoding=UTF-8"
                // Sem limite, um servidor desligado/inalcançável trava a tela ~21 s (timeout TCP do Windows).
                + "&connectTimeout=" + timeoutMs;
    }

    static ConfiguracaoConexao de(Properties p) {
        return new ConfiguracaoConexao(
                p.getProperty("db.host", "localhost"),
                inteiro(p.getProperty("db.port"), PORTA_PADRAO, "db.port"),
                p.getProperty("db.name", "livro_caixa"),
                p.getProperty("db.user", ""),
                p.getProperty("db.password", ""),
                inteiro(p.getProperty("db.connectTimeoutMs"), TIMEOUT_PADRAO_MS, "db.connectTimeoutMs"));
    }

    Properties paraProperties() {
        Properties p = new Properties();
        p.setProperty("db.host", host);
        p.setProperty("db.port", String.valueOf(porta));
        p.setProperty("db.name", banco);
        p.setProperty("db.user", usuario);
        p.setProperty("db.password", senha);
        p.setProperty("db.connectTimeoutMs", String.valueOf(timeoutMs));
        return p;
    }

    private static int inteiro(String valor, int padrao, String chave) {
        if (valor == null || valor.isBlank()) return padrao;
        try {
            return Integer.parseInt(valor.trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("Valor inválido para " + chave + " no db.properties: " + valor);
        }
    }

    @Override
    public String toString() { // nunca expõe a senha em logs
        return "ConfiguracaoConexao[" + usuario + "@" + host + ":" + porta + "/" + banco + "]";
    }
}
