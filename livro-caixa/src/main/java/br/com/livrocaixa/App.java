package br.com.livrocaixa;

import br.com.livrocaixa.view.CoordenadorTelas;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/** Ponto de entrada que preserva o front visual aprovado durante a integração MVC. */
public class App {
    private static final Logger LOG = Logger.getLogger(App.class.getName());

    public static void main(String[] args) {
        // A aplicação abre no banco MySQL; para demonstração em memória: -Dlivrocaixa.modo=demo
        System.setProperty("livrocaixa.modo", System.getProperty("livrocaixa.modo", "banco"));
        configurarLog();
        Thread.setDefaultUncaughtExceptionHandler((thread, erro) -> {
            LOG.log(Level.SEVERE, "Erro não tratado em " + thread.getName(), erro);
            avisarErroInesperado();
        });
        LOG.info("Livro Caixa iniciado (modo " + System.getProperty("livrocaixa.modo") + ", Java "
                + System.getProperty("java.version") + ")");
        SwingUtilities.invokeLater(() -> new CoordenadorTelas().iniciar());
    }

    private static final AtomicBoolean AVISO_ABERTO = new AtomicBoolean();

    /**
     * Mostra um único aviso por vez. Se o próprio aviso falhar, só registra no log: sem isso, um erro ao abrir a
     * caixa de mensagem voltaria a este tratador e entraria em laço, enchendo os arquivos de log.
     */
    private static void avisarErroInesperado() {
        if (GraphicsEnvironment.isHeadless() || !AVISO_ABERTO.compareAndSet(false, true)) return;
        SwingUtilities.invokeLater(() -> {
            try {
                JOptionPane.showMessageDialog(null, "Ocorreu um erro inesperado. Detalhes em:\n" + pastaDeLogs(),
                        "Livro Caixa", JOptionPane.ERROR_MESSAGE);
            } catch (RuntimeException falhaNoAviso) {
                LOG.log(Level.WARNING, "Não foi possível exibir o aviso de erro", falhaNoAviso);
            } finally {
                AVISO_ABERTO.set(false);
            }
        });
    }

    /** Pasta dos logs: %LOCALAPPDATA%\LivroCaixa\logs (no Windows); ~/.livrocaixa/logs nos demais. */
    static Path pastaDeLogs() {
        String local = System.getenv("LOCALAPPDATA");
        return local != null && !local.isBlank()
                ? Path.of(local, "LivroCaixa", "logs")
                : Path.of(System.getProperty("user.home"), ".livrocaixa", "logs");
    }

    /** Grava os avisos e erros (inclusive os já registrados pelas telas) em arquivo, com rotação de 5 x 1 MB. */
    private static void configurarLog() {
        // Ex.: 2026-11-29 13:23:46 GRAVE br.com.livrocaixa.App mensagem
        System.setProperty("java.util.logging.SimpleFormatter.format",
                System.getProperty("java.util.logging.SimpleFormatter.format", "%1$tF %1$tT %4$s %2$s%n  %5$s%6$s%n"));
        try {
            Path pasta = pastaDeLogs();
            Files.createDirectories(pasta);
            FileHandler arquivo = new FileHandler(pasta.resolve("livro-caixa.%g.log").toString(), 1_000_000, 5, true);
            arquivo.setEncoding(StandardCharsets.UTF_8.name());
            arquivo.setFormatter(new SimpleFormatter());
            arquivo.setLevel(Level.INFO);
            Logger.getLogger("").addHandler(arquivo);
        } catch (IOException | SecurityException e) {
            // Sem log em arquivo o sistema continua funcionando; o console ainda recebe as mensagens.
            LOG.log(Level.WARNING, "Não foi possível criar o arquivo de log", e);
        }
    }
}
