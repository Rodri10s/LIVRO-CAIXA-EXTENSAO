package br.com.livrocaixa.config;

import br.com.livrocaixa.exception.ValidacaoException;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.Writer;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Fornece conexões MySQL. O mesmo programa roda no servidor e nos clientes; o que muda é o
 * arquivo "db.properties" (host = localhost no servidor, IP do servidor nos clientes).
 * <p>
 * Ordem de busca do arquivo (o primeiro que existir vence):
 * <ol>
 *   <li>{@code -Dlivrocaixa.config=caminho} (se informado, o arquivo precisa existir);</li>
 *   <li>{@code db.properties} na pasta de onde o programa foi aberto (uso no VS Code);</li>
 *   <li>{@code %APPDATA%\LivroCaixa\db.properties} — configuração só deste usuário do Windows;</li>
 *   <li>{@code %ProgramData%\LivroCaixa\db.properties} — configuração da máquina (padrão ao salvar pela tela);</li>
 *   <li>{@code db.properties} na pasta do .jar e na pasta acima dela;</li>
 *   <li>{@code /db.properties} no classpath.</li>
 * </ol>
 * O arquivo é lido e gravado em UTF-8 (senhas com acento funcionam). A tela "Configurar conexão" usa
 * {@link #testar} e {@link #salvar}; depois de salvar, as próximas conexões já usam os novos dados.
 */
public final class ConexaoFactory {
    private static final String ARQUIVO = "db.properties";
    private static final String PASTA = "LivroCaixa";

    private static ConfiguracaoConexao configuracao;
    private static Path origem; // arquivo de onde a configuração foi lida (null = classpath)
    /** Conexões reaproveitadas (abrir uma conexão pela rede custa caro); recriado quando a configuração muda. */
    private static PoolConexoes pool;
    private static final int MAX_CONEXOES_OCIOSAS = 4;

    private ConexaoFactory() {}

    /** Conexão com o banco; ao ser fechada ela volta ao pool para a próxima operação. */
    public static Connection getConexao() throws SQLException {
        return pool().emprestar();
    }

    private static synchronized PoolConexoes pool() {
        if (pool == null) {
            ConfiguracaoConexao c = carregar();
            // O IP escolhido fica guardado; se uma conexão nova falhar, o nome é resolvido de novo na próxima.
            AtomicReference<String> endereco = new AtomicReference<>();
            pool = new PoolConexoes(() -> {
                String atual = endereco.get();
                if (atual == null) {
                    atual = EnderecoServidor.resolver(c.host(), c.porta(), c.timeoutMs());
                    endereco.set(atual);
                }
                try {
                    return DriverManager.getConnection(c.url(atual), c.usuario(), c.senha());
                } catch (SQLException e) {
                    endereco.set(null);
                    throw e;
                }
            }, MAX_CONEXOES_OCIOSAS);
        }
        return pool;
    }

    /** Configuração em uso, ou {@code null} se ainda não existe nenhum db.properties. */
    public static synchronized ConfiguracaoConexao configuracaoAtual() {
        try {
            return carregar();
        } catch (IllegalStateException semArquivo) {
            return null;
        }
    }

    /** Arquivo de onde veio a configuração em uso (para mostrar na tela); null se não houver. */
    public static synchronized Path arquivoEmUso() {
        configuracaoAtual();
        return origem;
    }

    /**
     * Conecta com os dados informados e confere se o banco tem as tabelas do Livro Caixa.
     *
     * @throws ValidacaoException com uma mensagem para o usuário quando algo impede o acesso
     */
    public static void testar(ConfiguracaoConexao c) {
        c.validar();
        try (Connection conexao = DriverManager.getConnection(
                     c.url(EnderecoServidor.resolver(c.host(), c.porta(), c.timeoutMs())), c.usuario(), c.senha());
             Statement st = conexao.createStatement()) {
            st.executeQuery("SELECT COUNT(*) FROM Permissao").close();
            st.executeQuery("SELECT COUNT(*) FROM Funcionario").close();
        } catch (SQLException e) {
            throw new ValidacaoException(explicar(c, e));
        }
    }

    /**
     * Testa e grava a configuração. Grava no arquivo em uso quando possível; senão em
     * {@code %ProgramData%\LivroCaixa} (vale para todos os usuários da máquina) e, se o Windows não permitir,
     * em {@code %APPDATA%\LivroCaixa} (só este usuário).
     *
     * @return arquivo gravado
     */
    public static synchronized Path salvar(ConfiguracaoConexao c) {
        testar(c);
        List<Path> destinos = new ArrayList<>();
        Path atual = arquivoEmUso();
        if (atual != null) destinos.add(atual);
        pastaPrograma(System.getenv("ProgramData")).ifPresent(p -> destinos.add(p.resolve(ARQUIVO)));
        pastaPrograma(System.getenv("APPDATA")).ifPresent(p -> destinos.add(p.resolve(ARQUIVO)));
        if (destinos.isEmpty()) destinos.add(Path.of(ARQUIVO).toAbsolutePath());

        IOException ultimaFalha = null;
        for (Path destino : destinos) {
            try {
                gravar(c, destino);
            } catch (AccessDeniedException negado) {
                ultimaFalha = negado;
                continue;
            } catch (IOException e) {
                ultimaFalha = e;
                continue;
            }
            recarregar();
            if (!destino.toAbsolutePath().equals(arquivoEmUso() == null ? null : arquivoEmUso().toAbsolutePath())) {
                // Outro arquivo com prioridade maior continua valendo (ex.: -Dlivrocaixa.config).
                throw new ValidacaoException("A configuração foi salva em " + destino + ", mas o sistema está usando "
                        + arquivoEmUso() + ". Altere ou apague esse arquivo.");
            }
            return destino;
        }
        throw new ValidacaoException("Não foi possível salvar a configuração (sem permissão de gravação). "
                + (ultimaFalha == null ? "" : ultimaFalha.getMessage()));
    }

    /** Esquece a configuração lida; a próxima conexão relê o arquivo. */
    public static synchronized void recarregar() {
        configuracao = null;
        origem = null;
        if (pool != null) {
            pool.fechar();
            pool = null;
        }
    }

    static void gravar(ConfiguracaoConexao c, Path destino) throws IOException {
        if (destino.getParent() != null) Files.createDirectories(destino.getParent());
        Path temporario = destino.resolveSibling(ARQUIVO + ".tmp");
        try (Writer out = Files.newBufferedWriter(temporario, StandardCharsets.UTF_8)) {
            c.paraProperties().store(out, "Livro Caixa - conexao com o banco (gerado pela tela Configurar conexao)");
        }
        Files.move(temporario, destino, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    static ConfiguracaoConexao ler(Path arquivo) throws IOException {
        Properties p = new Properties();
        try (Reader in = Files.newBufferedReader(arquivo, StandardCharsets.UTF_8)) {
            p.load(in);
        }
        return ConfiguracaoConexao.de(p);
    }

    private static synchronized ConfiguracaoConexao carregar() {
        if (configuracao != null) {
            return configuracao;
        }
        try {
            String explicito = System.getProperty("livrocaixa.config");
            if (explicito != null && !explicito.isBlank()) {
                Path arquivo = Path.of(explicito).toAbsolutePath();
                if (!Files.isRegularFile(arquivo)) {
                    throw new IllegalStateException("Arquivo de configuração não encontrado: " + arquivo);
                }
                configuracao = ler(arquivo);
                origem = arquivo;
                return configuracao;
            }
            for (Path candidato : candidatos()) {
                if (Files.isRegularFile(candidato)) {
                    configuracao = ler(candidato);
                    origem = candidato;
                    return configuracao;
                }
            }
            try (InputStream in = ConexaoFactory.class.getResourceAsStream("/" + ARQUIVO)) {
                if (in == null) {
                    throw new IllegalStateException("A conexão com o servidor ainda não foi configurada "
                            + "(use \"Configurar conexão\" na tela de acesso).");
                }
                Properties p = new Properties();
                p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
                configuracao = ConfiguracaoConexao.de(p);
                origem = null;
                return configuracao;
            }
        } catch (IOException e) {
            throw new IllegalStateException("Falha ao ler " + ARQUIVO + ": " + e.getMessage(), e);
        }
    }

    /** Locais procurados, na ordem (sem duplicatas). */
    static List<Path> candidatos() {
        Set<Path> locais = new LinkedHashSet<>();
        locais.add(Path.of(ARQUIVO).toAbsolutePath());
        pastaPrograma(System.getenv("APPDATA")).ifPresent(p -> locais.add(p.resolve(ARQUIVO)));
        pastaPrograma(System.getenv("ProgramData")).ifPresent(p -> locais.add(p.resolve(ARQUIVO)));
        Path pastaJar = pastaDoJar();
        if (pastaJar != null) {
            locais.add(pastaJar.resolve(ARQUIVO));
            if (pastaJar.getParent() != null) locais.add(pastaJar.getParent().resolve(ARQUIVO));
        }
        return new ArrayList<>(locais);
    }

    private static java.util.Optional<Path> pastaPrograma(String base) {
        return base == null || base.isBlank() ? java.util.Optional.empty() : java.util.Optional.of(Path.of(base, PASTA));
    }

    private static Path pastaDoJar() {
        try {
            var fonte = ConexaoFactory.class.getProtectionDomain().getCodeSource();
            if (fonte == null) return null;
            Path local = Path.of(fonte.getLocation().toURI());
            return Files.isRegularFile(local) ? local.getParent() : null; // só quando roda a partir de um .jar
        } catch (URISyntaxException | SecurityException | IllegalArgumentException e) {
            return null;
        }
    }

    /** Traduz o erro do MySQL numa orientação para quem está configurando. */
    static String explicar(ConfiguracaoConexao c, SQLException e) {
        if (e instanceof EnderecoServidor.Falha) return e.getMessage();
        for (Throwable causa = e.getCause(); causa != null; causa = causa.getCause()) {
            if (causa instanceof java.net.UnknownHostException) {
                return "O nome \"" + c.host() + "\" não foi encontrado na rede. Confira se está escrito certo; "
                        + "se continuar assim, use o IP do servidor.";
            }
        }
        String estado = e.getSQLState() == null ? "" : e.getSQLState();
        int codigo = e.getErrorCode();
        if (codigo == 1045 || estado.equals("28000")) {
            return "O servidor recusou o usuário ou a senha \"" + c.usuario() + "\". Confira os dados "
                    + "(o usuário precisa ter sido criado para esta máquina no MySQL).";
        }
        if (codigo == 1049) return "O banco \"" + c.banco() + "\" não existe no servidor " + c.host() + ".";
        if (codigo == 1044 || codigo == 1142) {
            return "O usuário \"" + c.usuario() + "\" não tem permissão no banco \"" + c.banco() + "\".";
        }
        if (codigo == 1146) {
            return "Conectou, mas o banco \"" + c.banco() + "\" não tem as tabelas do Livro Caixa "
                    + "(rode o schema_completo.sql no servidor).";
        }
        if (estado.startsWith("08")) {
            return "Não foi possível alcançar o servidor " + c.host() + ":" + c.porta() + ". Verifique se o endereço "
                    + "está correto, se o servidor está ligado e se a porta " + c.porta() + " está liberada no firewall.";
        }
        return "Falha ao conectar: " + e.getMessage();
    }
}
