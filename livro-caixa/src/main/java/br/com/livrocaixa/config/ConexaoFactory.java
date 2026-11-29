package br.com.livrocaixa.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

/**
 * Fornece conexões MySQL. O mesmo .jar roda no servidor e no cliente; o que muda é o
 * arquivo "db.properties" (host = localhost no servidor, IP do servidor no cliente).
 * <p>
 * Ordem de busca do arquivo (o primeiro que existir vence):
 * <ol>
 *   <li>{@code -Dlivrocaixa.config=caminho} (se informado, o arquivo precisa existir);</li>
 *   <li>{@code db.properties} na pasta de onde o programa foi aberto (uso no VS Code);</li>
 *   <li>{@code %ProgramData%\LivroCaixa\db.properties} — local recomendado na instalação: não é apagado ao
 *       atualizar/reinstalar o sistema;</li>
 *   <li>{@code db.properties} na pasta do .jar e na pasta acima dela (instalação feita com jpackage);</li>
 *   <li>{@code /db.properties} no classpath.</li>
 * </ol>
 * O arquivo é lido em UTF-8 (senhas com acento funcionam).
 */
public final class ConexaoFactory {
    private static final String ARQUIVO = "db.properties";
    private static Properties props;

    private ConexaoFactory() {}

    public static Connection getConexao() throws SQLException {
        Properties p = carregar();
        String url = "jdbc:mysql://" + p.getProperty("db.host", "localhost").trim() + ":" + p.getProperty("db.port", "3306").trim()
                + "/" + p.getProperty("db.name", "livro_caixa").trim()
                + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=America/Recife&characterEncoding=UTF-8"
                // Sem limite, um servidor desligado/inalcançável trava a tela ~21 s (timeout TCP do Windows).
                + "&connectTimeout=" + p.getProperty("db.connectTimeoutMs", "5000").trim();
        return DriverManager.getConnection(url, p.getProperty("db.user"), p.getProperty("db.password"));
    }

    private static synchronized Properties carregar() {
        if (props != null) {
            return props;
        }
        Properties p = new Properties();
        try {
            String explicito = System.getProperty("livrocaixa.config");
            if (explicito != null && !explicito.isBlank()) {
                Path arquivo = Path.of(explicito);
                if (!Files.isRegularFile(arquivo)) {
                    throw new IllegalStateException("Arquivo de configuração não encontrado: " + arquivo.toAbsolutePath());
                }
                ler(arquivo, p);
            } else {
                Path encontrado = candidatos().stream().filter(Files::isRegularFile).findFirst().orElse(null);
                if (encontrado != null) {
                    ler(encontrado, p);
                } else {
                    try (InputStream in = ConexaoFactory.class.getResourceAsStream("/" + ARQUIVO)) {
                        if (in == null) {
                            throw new IllegalStateException("Arquivo " + ARQUIVO + " não encontrado. Procurado em: "
                                    + candidatos() + ". Copie db.properties.example e ajuste.");
                        }
                        p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
                    }
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Falha ao ler " + ARQUIVO, e);
        }
        props = p;
        return props;
    }

    /** Locais procurados, na ordem (sem duplicatas). */
    static List<Path> candidatos() {
        Set<Path> locais = new LinkedHashSet<>();
        locais.add(Path.of(ARQUIVO).toAbsolutePath());
        String programData = System.getenv("ProgramData");
        if (programData != null && !programData.isBlank()) {
            locais.add(Path.of(programData, "LivroCaixa", ARQUIVO));
        }
        Path pastaJar = pastaDoJar();
        if (pastaJar != null) {
            locais.add(pastaJar.resolve(ARQUIVO));
            if (pastaJar.getParent() != null) locais.add(pastaJar.getParent().resolve(ARQUIVO));
        }
        return new ArrayList<>(locais);
    }

    private static Path pastaDoJar() {
        try {
            var origem = ConexaoFactory.class.getProtectionDomain().getCodeSource();
            if (origem == null) return null;
            Path local = Path.of(origem.getLocation().toURI());
            return Files.isRegularFile(local) ? local.getParent() : null; // só quando roda a partir de um .jar
        } catch (URISyntaxException | SecurityException | IllegalArgumentException e) {
            return null;
        }
    }

    private static void ler(Path arquivo, Properties p) throws IOException {
        try (Reader in = Files.newBufferedReader(arquivo, StandardCharsets.UTF_8)) {
            p.load(in);
        }
    }
}
