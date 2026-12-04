package br.com.livrocaixa.config;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Reaproveita conexões com o MySQL entre as operações dos DAOs.
 * <p>
 * Abrir uma conexão pela rede é caro (TCP, autenticação e, no servidor, a resolução do nome da máquina cliente,
 * que no Windows pode levar segundos). Os DAOs abrem e fecham uma conexão a cada operação; aqui o
 * {@code close()} apenas devolve a conexão para ser usada de novo. Antes de entregar uma conexão guardada, ela é
 * testada com {@link Connection#isValid(int)} (um "ping" rápido): se o servidor reiniciou ou derrubou a conexão
 * por inatividade, ela é descartada e outra é aberta.
 */
final class PoolConexoes {

    @FunctionalInterface
    interface Abridor {
        Connection abrir() throws SQLException;
    }

    private static final int SEGUNDOS_VALIDACAO = 2;

    private final Abridor abridor;
    private final int maxOciosas;
    private final Deque<Connection> ociosas = new ArrayDeque<>();
    private boolean fechado;

    PoolConexoes(Abridor abridor, int maxOciosas) {
        this.abridor = abridor;
        this.maxOciosas = maxOciosas;
    }

    /** Entrega uma conexão pronta; o {@code close()} dela a devolve ao pool. */
    Connection emprestar() throws SQLException {
        Connection real;
        while ((real = retirarOciosa()) != null) {
            if (valida(real)) return embrulhar(real);
            fecharQuieto(real);
        }
        return embrulhar(abridor.abrir());
    }

    /** Fecha as conexões guardadas; as que estiverem emprestadas são fechadas ao serem devolvidas. */
    void fechar() {
        Deque<Connection> paraFechar;
        synchronized (this) {
            fechado = true;
            paraFechar = new ArrayDeque<>(ociosas);
            ociosas.clear();
        }
        paraFechar.forEach(PoolConexoes::fecharQuieto);
    }

    synchronized int quantidadeOciosas() {
        return ociosas.size();
    }

    private synchronized Connection retirarOciosa() {
        return ociosas.pollFirst();
    }

    private void devolver(Connection real) {
        try {
            if (real.isClosed()) return;
            if (!real.getAutoCommit()) { // transação deixada aberta: descarta o que não foi confirmado
                real.rollback();
                real.setAutoCommit(true);
            }
        } catch (SQLException e) {
            fecharQuieto(real);
            return;
        }
        synchronized (this) {
            if (!fechado && ociosas.size() < maxOciosas) {
                ociosas.addFirst(real); // a mais recente é a mais provável de ainda estar viva
                return;
            }
        }
        fecharQuieto(real);
    }

    private static boolean valida(Connection c) {
        try {
            return !c.isClosed() && c.isValid(SEGUNDOS_VALIDACAO);
        } catch (SQLException e) {
            return false;
        }
    }

    private static void fecharQuieto(Connection c) {
        try {
            c.close();
        } catch (SQLException ignorada) {
            // conexão já perdida; nada a fazer
        }
    }

    /** Envolve a conexão real: {@code close()} devolve ao pool e o uso após devolver é recusado. */
    private Connection embrulhar(Connection real) {
        boolean[] devolvida = {false};
        return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(), new Class<?>[]{Connection.class},
                (proxy, metodo, args) -> {
                    switch (metodo.getName()) {
                        case "close" -> {
                            if (!devolvida[0]) {
                                devolvida[0] = true;
                                devolver(real);
                            }
                            return null;
                        }
                        case "isClosed" -> {
                            return devolvida[0] || real.isClosed();
                        }
                        case "equals" -> {
                            return proxy == args[0];
                        }
                        case "hashCode" -> {
                            return System.identityHashCode(proxy);
                        }
                        case "toString" -> {
                            return "Conexão do pool (" + real + ")";
                        }
                        default -> {
                            if (devolvida[0]) throw new SQLException("A conexão já foi fechada.", "08003");
                        }
                    }
                    try {
                        return metodo.invoke(real, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }
}
