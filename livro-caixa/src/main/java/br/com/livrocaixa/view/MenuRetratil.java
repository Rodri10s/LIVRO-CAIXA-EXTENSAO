package br.com.livrocaixa.view;

import javax.swing.*;
import java.awt.*;

/**
 * Menu lateral retrátil: em repouso mostra só os ícones (84 px); ao passar o mouse expande com
 * animação, por cima do conteúdo (como um degrau acima), e recolhe ao sair. O menu interno mantém
 * sempre a largura total e é apenas recortado, então os ícones não se mexem durante a animação.
 */
final class MenuRetratil {
    private MenuRetratil() {}

    static JLayeredPane montar(JComponent conteudo, JComponent menu) {
        int recolhido = TelaLivroCaixa.MENU_RECOLHIDO;
        int expandido = TelaLivroCaixa.MENU_EXPANDIDO;

        // O recorte mostra só a parte esquerda do menu, que mantém sempre a largura expandida.
        JPanel recorte = new JPanel(null) {
            @Override public void doLayout() { menu.setBounds(0, 0, expandido, getHeight()); }
        };
        recorte.setOpaque(false);
        recorte.add(menu);

        // Sombra à direita: dá a impressão de o menu estar num degrau acima do conteúdo.
        JComponent sombra = new JComponent() {
            @Override protected void paintComponent(Graphics g) {
                float expansao = Math.max(0f, Math.min(1f, (recorte.getWidth() - recolhido) / (float) (expandido - recolhido)));
                if (expansao <= 0f) return;
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setPaint(new GradientPaint(0, 0, new Color(0, 20, 50, (int) (85 * expansao)),
                        getWidth(), 0, new Color(0, 20, 50, 0)));
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.dispose();
            }
        };
        sombra.setOpaque(false);

        JLayeredPane camadas = new JLayeredPane() {
            @Override public void doLayout() {
                conteudo.setBounds(0, 0, getWidth(), getHeight());
                recorte.setBounds(0, 0, recorte.getWidth() == 0 ? recolhido : recorte.getWidth(), getHeight());
                sombra.setBounds(recorte.getWidth(), 0, 14, getHeight());
            }
        };
        camadas.add(conteudo, JLayeredPane.DEFAULT_LAYER);
        camadas.add(recorte, JLayeredPane.PALETTE_LAYER);
        camadas.add(sombra, JLayeredPane.PALETTE_LAYER);
        recorte.setSize(recolhido, 0);
        TelaLivroCaixa.larguraVisivel = recolhido;

        if (!GraphicsEnvironment.isHeadless()) {
            // Consulta a posição do ponteiro a cada quadro: funciona mesmo com o mouse sobre os botões internos.
            Timer animacao = new Timer(15, null);
            animacao.addActionListener(e -> {
                if (!camadas.isShowing()) return;
                PointerInfo ponteiro = MouseInfo.getPointerInfo();
                if (ponteiro == null) return;
                Point local = ponteiro.getLocation();
                SwingUtilities.convertPointFromScreen(local, camadas);
                boolean dentro = local.y >= 0 && local.y < camadas.getHeight() && local.x >= 0
                        && local.x <= recorte.getWidth();
                int alvo = dentro ? expandido : recolhido;
                int atual = recorte.getWidth();
                if (atual == alvo) return;
                int passo = Math.max(6, Math.abs(alvo - atual) / 4);
                int novo = atual < alvo ? Math.min(alvo, atual + passo) : Math.max(alvo, atual - passo);
                recorte.setSize(novo, camadas.getHeight());
                TelaLivroCaixa.larguraVisivel = novo;
                sombra.setLocation(novo, 0);
                recorte.revalidate();
                camadas.repaint();
            });
            animacao.start();
        }
        return camadas;
    }
}
