package br.com.livrocaixa.config;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EnderecoServidorTest {

    @Test
    void ipELocalhostSaoUsadosComoEstao() throws SQLException {
        assertEquals("192.168.1.105", EnderecoServidor.resolver("192.168.1.105", 3306, 1000));
        assertEquals("localhost", EnderecoServidor.resolver("localhost", 3306, 1000));
        assertTrue(EnderecoServidor.ehIp("10.0.0.5"));
        assertFalse(EnderecoServidor.ehIp("RAMON_SOFTCOM"));
        assertFalse(EnderecoServidor.ehIp("servidor1"));
    }

    @Test
    void nomeInexistenteDaMensagemClara() {
        SQLException e = assertThrows(SQLException.class,
                () -> EnderecoServidor.resolver("nome-que-nao-existe.invalid", 3306, 1000));
        assertInstanceOf(EnderecoServidor.Falha.class, e);
        assertTrue(e.getMessage().contains("não foi encontrado na rede"));
    }

    @Test
    void escolheOEnderecoQueResponde() throws Exception {
        try (ServerSocket servidor = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))) {
            // 10.255.255.1 não responde (simula o IP da VPN que o cliente não alcança)
            List<InetAddress> candidatos = List.of(InetAddress.getByName("10.255.255.1"),
                    InetAddress.getByName("127.0.0.1"));
            assertEquals("127.0.0.1",
                    EnderecoServidor.escolher("SERVIDOR", candidatos, servidor.getLocalPort(), 1500));
        }
    }

    @Test
    void nenhumRespondendoListaOsEnderecos() throws Exception {
        int portaLivre;
        try (ServerSocket s = new ServerSocket(0)) {
            portaLivre = s.getLocalPort();
        }
        List<InetAddress> candidatos = List.of(InetAddress.getByName("127.0.0.2"), InetAddress.getByName("127.0.0.1"));
        SQLException e = assertThrows(SQLException.class,
                () -> EnderecoServidor.escolher("SERVIDOR", candidatos, portaLivre, 1000));
        assertTrue(e.getMessage().contains("127.0.0.1"), e.getMessage());
        assertTrue(e.getMessage().contains("nenhum respondeu"), e.getMessage());
    }
}
