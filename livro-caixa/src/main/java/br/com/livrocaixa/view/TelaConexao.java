package br.com.livrocaixa.view;

import br.com.livrocaixa.config.ConexaoFactory;
import br.com.livrocaixa.config.ConfiguracaoConexao;
import br.com.livrocaixa.exception.ValidacaoException;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.nio.file.Path;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Janela "Configurar conexão": define o servidor MySQL desta máquina sem editar o db.properties à mão.
 * Só grava depois de um teste de conexão bem-sucedido.
 */
final class TelaConexao extends JDialog {
    private static final Logger LOG = Logger.getLogger(TelaConexao.class.getName());

    private final JTextField host = TelaLivroCaixa.modernField("");
    private final JTextField porta = TelaLivroCaixa.modernField("");
    private final JTextField banco = TelaLivroCaixa.modernField("");
    private final JTextField usuario = TelaLivroCaixa.modernField("");
    private final JPasswordField senha = TelaLivroCaixa.modernPassword("");
    private final JButton testar;
    private final JButton salvar;
    private final JButton cancelar;
    private boolean salvo;

    /** Abre a janela; devolve true se uma nova configuração foi salva. */
    static boolean abrir(Component dono) {
        TelaConexao tela = new TelaConexao(dono instanceof Window w ? w : SwingUtilities.getWindowAncestor(dono));
        tela.setVisible(true);
        return tela.salvo;
    }

    private TelaConexao(Window dono) {
        super(dono, "Configurar conexão com o servidor", ModalityType.APPLICATION_MODAL);
        setIconImage(TelaLivroCaixa.appIcon());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        ConfiguracaoConexao atual = ConexaoFactory.configuracaoAtual();
        ConfiguracaoConexao inicial = atual != null ? atual : ConfiguracaoConexao.padrao();
        host.setText(inicial.host());
        porta.setText(String.valueOf(inicial.porta()));
        banco.setText(inicial.banco());
        usuario.setText(inicial.usuario());
        senha.setText(inicial.senha());

        JPanel corpo = new JPanel();
        corpo.setLayout(new BoxLayout(corpo, BoxLayout.Y_AXIS));
        corpo.setBackground(Color.WHITE);
        corpo.setBorder(new EmptyBorder(24, 30, 22, 30));

        JLabel titulo = TelaLivroCaixa.title("Conexão com o servidor", 24);
        titulo.setAlignmentX(LEFT_ALIGNMENT);
        corpo.add(titulo);
        corpo.add(Box.createVerticalStrut(6));
        corpo.add(dica("Na máquina servidor use localhost. Nas demais, o IP fixo ou o nome do servidor (ex.: 192.168.0.10 ou SERVIDOR)."));
        corpo.add(Box.createVerticalStrut(16));

        JPanel linhaServidor = new JPanel(new BorderLayout(12, 0));
        linhaServidor.setOpaque(false);
        linhaServidor.setAlignmentX(LEFT_ALIGNMENT);
        linhaServidor.add(TelaLivroCaixa.labeled("Servidor (IP ou nome)", host));
        JPanel grupoPorta = TelaLivroCaixa.labeled("Porta", porta);
        grupoPorta.setPreferredSize(new Dimension(120, 82));
        linhaServidor.add(grupoPorta, BorderLayout.EAST);
        linhaServidor.setMaximumSize(new Dimension(Integer.MAX_VALUE, 82));
        corpo.add(linhaServidor);
        corpo.add(Box.createVerticalStrut(8));
        corpo.add(TelaLivroCaixa.labeled("Banco de dados", banco));
        corpo.add(Box.createVerticalStrut(8));
        corpo.add(TelaLivroCaixa.labeled("Usuário do banco", usuario));
        corpo.add(Box.createVerticalStrut(8));
        corpo.add(TelaLivroCaixa.labeled("Senha do banco", senha));

        JCheckBox mostrar = new JCheckBox("Mostrar senha");
        mostrar.setOpaque(false);
        mostrar.setAlignmentX(LEFT_ALIGNMENT);
        mostrar.addActionListener(e -> senha.setEchoChar(mostrar.isSelected() ? (char) 0 : '•'));
        corpo.add(mostrar);
        corpo.add(Box.createVerticalStrut(6));
        Path arquivo = ConexaoFactory.arquivoEmUso();
        corpo.add(dica(arquivo == null ? "Ainda não há configuração salva nesta máquina."
                : "Configuração atual: " + arquivo));
        corpo.add(Box.createVerticalStrut(18));

        testar = new ComponentesVisuais.RoundButton("Testar", ComponentesVisuais.vectorIcon("refresh", 20, ComponentesVisuais.INK),
                new Color(235, 241, 250), ComponentesVisuais.INK);
        salvar = new ComponentesVisuais.RoundButton("Salvar", ComponentesVisuais.vectorIcon("save", 20, Color.WHITE),
                TelaLivroCaixa.BLUE, Color.WHITE);
        cancelar = new ComponentesVisuais.RoundButton("Cancelar", ComponentesVisuais.vectorIcon("close", 18, ComponentesVisuais.INK),
                new Color(235, 241, 250), ComponentesVisuais.INK);
        for (JButton b : new JButton[]{testar, salvar, cancelar}) b.setPreferredSize(new Dimension(150, 48));
        JPanel botoes = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        botoes.setOpaque(false);
        botoes.setAlignmentX(LEFT_ALIGNMENT);
        botoes.add(testar);
        botoes.add(cancelar);
        botoes.add(salvar);
        botoes.setMaximumSize(new Dimension(Integer.MAX_VALUE, 54));
        corpo.add(botoes);

        testar.addActionListener(e -> executar(() -> {
            ConexaoFactory.testar(lerCampos());
            return null;
        }, r -> TelaLivroCaixa.info(this, "Conexão bem-sucedida.")));
        salvar.addActionListener(e -> executar(() -> ConexaoFactory.salvar(lerCampos()), destino -> {
            salvo = true;
            LOG.info("Configuração de conexão salva em " + destino);
            TelaLivroCaixa.info(this, "Conexão testada e salva.\n" + destino);
            dispose();
        }));
        cancelar.addActionListener(e -> dispose());

        setContentPane(corpo);
        getRootPane().setDefaultButton(salvar);
        setSize(640, 660);
        setResizable(false);
        setLocationRelativeTo(getOwner());
    }

    private ConfiguracaoConexao lerCampos() {
        int numeroPorta;
        try {
            numeroPorta = Integer.parseInt(porta.getText().trim());
        } catch (NumberFormatException e) {
            throw new ValidacaoException("A porta deve ser um número (normalmente 3306).");
        }
        return new ConfiguracaoConexao(host.getText(), numeroPorta, banco.getText(), usuario.getText(),
                new String(senha.getPassword()), ConfiguracaoConexao.TIMEOUT_PADRAO_MS);
    }

    /** Roda o teste/gravação fora da thread da tela (pode levar alguns segundos se o servidor não responder). */
    private <T> void executar(Supplier<T> acao, java.util.function.Consumer<T> sucesso) {
        ConfiguracaoConexao validar;
        try {
            validar = lerCampos();
            validar.validar();
        } catch (ValidacaoException e) {
            TelaLivroCaixa.error(this, e.getMessage());
            return;
        }
        ocupado(true);
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() {
                return acao.get();
            }

            @Override
            protected void done() {
                ocupado(false);
                try {
                    sucesso.accept(get());
                } catch (ExecutionException e) {
                    Throwable causa = e.getCause();
                    if (causa instanceof ValidacaoException v) {
                        TelaLivroCaixa.error(TelaConexao.this, v.getMessage());
                    } else {
                        LOG.log(Level.WARNING, "Falha ao configurar a conexão", causa);
                        TelaLivroCaixa.error(TelaConexao.this, "Não foi possível concluir: " + causa.getMessage());
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }

    private void ocupado(boolean sim) {
        setCursor(sim ? Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR) : null);
        testar.setEnabled(!sim);
        salvar.setEnabled(!sim);
        cancelar.setEnabled(!sim);
        testar.setText(sim ? "Aguarde..." : "Testar");
    }

    private static JComponent dica(String texto) {
        JTextArea area = new JTextArea(texto);
        area.setEditable(false);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        area.setForeground(new Color(100, 112, 132));
        area.setAlignmentX(LEFT_ALIGNMENT);
        area.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        return area;
    }
}
