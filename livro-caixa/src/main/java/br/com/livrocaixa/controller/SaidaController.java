package br.com.livrocaixa.controller;

import br.com.livrocaixa.dao.SaidaDAO;
import br.com.livrocaixa.exception.AcessoNegadoException;
import br.com.livrocaixa.exception.ValidacaoException;
import br.com.livrocaixa.model.Permissao;
import br.com.livrocaixa.model.Funcionario;
import br.com.livrocaixa.model.Saida;
import br.com.livrocaixa.model.TipoSaida;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Controller responsável pelo registro, consulta, edição e exclusão de saídas (gastos) do escritório
 * (UC004, RF05, RNF005). Liberado para Administrador e Recepcionista.
 * <p>
 * Permissões: o Administrador enxerga, edita e exclui qualquer saída; a Recepcionista enxerga, edita
 * e exclui apenas as saídas que ela mesma registrou.
 */
public class SaidaController extends ControllerBase {

    private final SaidaDAO saidaDAO;
    private final TipoSaidaController tipoSaidaController;

    public SaidaController(SaidaDAO saidaDAO) {
        this(saidaDAO, null, SessaoUsuario.getInstancia());
    }

    public SaidaController(SaidaDAO saidaDAO, TipoSaidaController tipoSaidaController) {
        this(saidaDAO, tipoSaidaController, SessaoUsuario.getInstancia());
    }

    public SaidaController(
            SaidaDAO saidaDAO,
            TipoSaidaController tipoSaidaController,
            SessaoUsuario sessao) {
        super(sessao);
        this.saidaDAO = Objects.requireNonNull(saidaDAO, "SaidaDAO não pode ser nulo.");
        this.tipoSaidaController = tipoSaidaController;
    }

    /**
     * Registra uma nova saída no livro caixa associada ao funcionário logado.
     * As regras de campos obrigatórios e valor maior que zero são validadas pelo model {@link Saida}.
     *
     * @param data       data do gasto
     * @param valor      valor retirado do caixa (deve ser > 0)
     * @param tipoSaida  classificação do gasto
     * @param observacao descrição ou observação opcional
     * @return saída persistida
     */
    public Saida registrarSaida(
            LocalDate data,
            BigDecimal valor,
            TipoSaida tipoSaida,
            String observacao) {
        Funcionario usuarioLogado = exigirAlguma(Permissao.SAIDAS_REGISTRAR);

        Saida saida = new Saida();
        saida.setData(data);
        saida.setValor(valor);
        saida.setTipoSaida(tipoSaida);
        saida.setObservacao(observacao);
        saida.setFuncionario(usuarioLogado);

        saida.validar();
        saidaDAO.inserir(saida);
        return saida;
    }

    /**
     * Permite cadastrar um novo tipo de saída durante o registro de uma saída
     * (extensão do diagrama de casos de uso UC004 -> Manter Tipos de Saída).
     */
    public TipoSaida cadastrarTipoSaidaDuranteRegistro(TipoSaida tipoSaida) {
        exigirAlguma(Permissao.SAIDAS_REGISTRAR);
        if (tipoSaidaController == null) {
            throw new ValidacaoException(
                    "Cadastro rápido de tipo de saída não está configurado neste controller.");
        }
        return tipoSaidaController.salvar(tipoSaida);
    }

    /**
     * Lista as saídas do período {@code [inicio, fim]}. O Administrador recebe todas; a Recepcionista
     * recebe somente as que registrou.
     */
    public List<Saida> listarPorPeriodo(LocalDate inicio, LocalDate fim) {
        Funcionario usuario = exigirAlguma(Permissao.SAIDAS_REGISTRAR, Permissao.SAIDAS_GERENCIAR_TODAS);
        validarPeriodo(inicio, fim);
        List<Saida> saidas = saidaDAO.listarPorPeriodo(inicio, fim);
        if (usuario.temPermissao(Permissao.SAIDAS_GERENCIAR_TODAS)) {
            return saidas;
        }
        return saidas.stream().filter(s -> registradaPor(s, usuario)).toList();
    }

    /**
     * Busca uma saída para edição. A Recepcionista só acessa saídas registradas por ela.
     */
    public Saida buscarPorId(Integer idSaida) {
        return carregarSaidaPermitida(idSaida, "consultar");
    }

    /**
     * Atualiza data, valor, tipo e observação de uma saída existente. O autor original do registro é
     * mantido. Os mesmos campos obrigatórios e a regra "valor maior que zero" de
     * {@link #registrarSaida} valem aqui; se a validação falhar nada é gravado.
     */
    public Saida atualizarSaida(
            Integer idSaida,
            LocalDate data,
            BigDecimal valor,
            TipoSaida tipoSaida,
            String observacao) {
        Saida original = carregarSaidaPermitida(idSaida, "editar");

        Saida editada = new Saida();
        editada.setId(original.getId());
        editada.setFuncionario(original.getFuncionario());
        editada.setData(data);
        editada.setValor(valor);
        editada.setTipoSaida(tipoSaida);
        editada.setObservacao(observacao);
        editada.validar();

        saidaDAO.atualizar(editada);
        return editada;
    }

    /**
     * Exclui definitivamente uma saída. A Recepcionista só pode excluir as que registrou.
     * A confirmação da exclusão é responsabilidade da View.
     */
    public void excluirSaida(Integer idSaida) {
        Saida saida = carregarSaidaPermitida(idSaida, "excluir");
        saidaDAO.excluir(saida.getId());
    }

    private Saida carregarSaidaPermitida(Integer idSaida, String acao) {
        Funcionario usuario = exigirAlguma(Permissao.SAIDAS_REGISTRAR, Permissao.SAIDAS_GERENCIAR_TODAS);
        validarIdObrigatorio(idSaida, "a saída");
        Saida saida = saidaDAO.buscarPorId(idSaida)
                .orElseThrow(() -> new ValidacaoException("Saída não encontrada para o identificador informado."));
        if (!usuario.temPermissao(Permissao.SAIDAS_GERENCIAR_TODAS) && !registradaPor(saida, usuario)) {
            throw new AcessoNegadoException(
                    "Acesso negado. Você só pode " + acao + " saídas registradas por você.");
        }
        return saida;
    }

    private boolean registradaPor(Saida saida, Funcionario usuario) {
        return saida.getFuncionario() != null
                && Objects.equals(saida.getFuncionario().getId(), usuario.getId());
    }
}
