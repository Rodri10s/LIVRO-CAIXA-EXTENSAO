package br.com.livrocaixa.config;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.UnknownHostException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

/**
 * Converte o nome do servidor (ex.: {@code SERVIDOR}) no IP que de fato responde.
 * <p>
 * Uma máquina com VPN ou placas virtuais tem vários IPs, e o Windows pode entregar primeiro um que a outra
 * máquina não alcança (ex.: o da VPN). O driver do MySQL tenta só o primeiro e desiste quando ele não responde;
 * aqui todos os endereços IPv4 são testados ao mesmo tempo e vence o primeiro que aceitar a conexão na porta.
 * IP digitado diretamente e {@code localhost} são usados como estão.
 */
final class EnderecoServidor {

    /** Falha com mensagem já pronta para o usuário (nome não encontrado ou nenhum IP respondendo). */
    static final class Falha extends SQLException {
        Falha(String mensagem, Throwable causa) {
            super(mensagem, "08001", causa);
        }
    }

    private EnderecoServidor() {}

    static String resolver(String host, int porta, int timeoutMs) throws SQLException {
        if (host.equalsIgnoreCase("localhost") || ehIp(host)) return host;

        InetAddress[] todos;
        try {
            todos = InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            throw new Falha("O nome \"" + host + "\" não foi encontrado na rede. Confira se está escrito certo e se as "
                    + "duas máquinas estão na mesma rede; se continuar assim, use o IP do servidor.", e);
        }
        // O MySQL do servidor escuta em IPv4 (bind-address=0.0.0.0); IPv6 só se não houver nenhum IPv4.
        List<InetAddress> candidatos = Arrays.stream(todos).filter(a -> a instanceof Inet4Address).toList();
        if (candidatos.isEmpty()) candidatos = Arrays.asList(todos);
        return escolher(host, candidatos, porta, timeoutMs);
    }

    /** Testa os endereços ao mesmo tempo e devolve (no formato da URL) o primeiro que aceitar conexão. */
    static String escolher(String host, List<InetAddress> candidatos, int porta, int timeoutMs) throws SQLException {
        if (candidatos.size() == 1) return paraUrl(candidatos.get(0));

        ExecutorService testes = Executors.newFixedThreadPool(candidatos.size(), r -> {
            Thread t = new Thread(r, "teste-endereco-servidor");
            t.setDaemon(true);
            return t;
        });
        try {
            List<Callable<InetAddress>> tentativas = new ArrayList<>();
            for (InetAddress a : candidatos) tentativas.add(() -> responde(a, porta, timeoutMs));
            return paraUrl(testes.invokeAny(tentativas, timeoutMs + 500L, TimeUnit.MILLISECONDS));
        } catch (ExecutionException | TimeoutException e) {
            String lista = candidatos.stream().map(InetAddress::getHostAddress).collect(Collectors.joining(", "));
            throw new Falha("O servidor \"" + host + "\" foi encontrado (endereços " + lista + "), mas nenhum respondeu "
                    + "na porta " + porta + ". Verifique se o servidor está ligado, se o MySQL está rodando e se a porta "
                    + porta + " está liberada no firewall.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SQLException("Conexão interrompida.", "08001", e);
        } finally {
            testes.shutdownNow();
        }
    }

    private static InetAddress responde(InetAddress endereco, int porta, int timeoutMs) throws IOException {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(endereco, porta), timeoutMs);
            return endereco;
        }
    }

    static boolean ehIp(String host) {
        return host.matches("\\d{1,3}(\\.\\d{1,3}){3}") || host.contains(":");
    }

    private static String paraUrl(InetAddress a) {
        return a instanceof Inet4Address ? a.getHostAddress() : "[" + a.getHostAddress().replace("%", "%25") + "]";
    }
}
