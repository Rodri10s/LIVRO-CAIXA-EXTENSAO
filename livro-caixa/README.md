# Livro Caixa (desktop – Java + MySQL)

Sistema desktop para controle financeiro do Escritório de Advocacia JR (entradas de consultas, parcelas, saídas e relatórios de fluxo de caixa), desenvolvido em **Java 17**, **Maven** e **MySQL 8** (JDBC puro).

## Estrutura (MVC + DAO)
```
src/main/java/br/com/livrocaixa/
├── App.java            ponto de entrada (abre a tela de login)
├── config/             ConexaoFactory (JDBC, lê db.properties)
├── model/              entidades + regras de domínio                        ✔ pronto
├── dao/                interfaces (contratos de persistência)               ✔ pronto
│   └── jdbc/           implementações MySQL (JDBC puro, transações)         ✔ etapa 3
├── controller/         regras de aplicação, sessão, permissões e dto/       ✔ pronto
├── view/               telas Swing; TODAS falam apenas com os controllers (AppContext)     ✔ pronto
├── dev/                ArmazenamentoMemoria: DAOs em memória do modo demonstração
├── relatorio/          ExportadorRelatorioPdf (PDF próprio, sem biblioteca externa)  ✔ etapa 3
├── exception/          ValidacaoException, AcessoNegadoException,
│                       PersistenciaException                                ✔ pronto
└── util/               CpfValidator, Validacao                              ✔ pronto
src/main/resources/
├── db.properties.example   modelo da configuração de rede
└── db/schema_completo.sql  banco NOVO completo (tabelas, desconto, permissões, perfis, formas, admin inicial)
    db/migracao_*.sql       só para bancos que já existem (veja abaixo)
src/test/java/br/com/livrocaixa/
├── controller/         testes unitários (JUnit 5) e dublês em memória       ✔ pronto
└── view/, model/       testes de modelo e de apoio das telas                ✔ pronto
```

## Camada Controller e Contratos DAO (implementado)
- **Autenticação e permissões (RNF001):** `SessaoUsuario` (singleton de sessão), `ControllerBase` (validação centralizada `exigirLogin`, `exigirAdministrador`, `exigirAdministradorOuRecepcionista` e tradução de erros de integridade referencial) e `AutenticacaoController`.
  - **Administrador:** acesso integral ao sistema.
  - **Recepcionista:** acesso restrito a registro de saídas (`SaidaController`) e manutenção de tipos de saída (`TipoSaidaController`).
- **Cadastros básicos (UC002):** `PerfilController`, `FormaPagamentoController`, `TipoConsultaController`, `TipoSaidaController`, `FuncionarioController` e `ClienteController` (com validação de integridade e unicidade de CPF).
- **Consultas, saídas e parcelamentos (UC003–UC005, UC007):**
  - `ConsultaController`: prepara consulta/fatura e parcelas (à vista ou a prazo, com ou sem entrada), permite edição manual de valores de parcelas antes do salvamento transacional e delega cadastros rápidos de cliente/tipo de consulta.
  - `SaidaController`: registra gastos vinculados ao funcionário logado e permite cadastro rápido de tipo de saída.
  - `ParcelamentoController`: consulta histórico por cliente, parcelas atrasadas, movimentações por funcionário (`MovimentacoesFuncionario`), baixa parcial/integral, estorno (`desfazerBaixa`) e cancelamento definitivo de parcela.
- **Relatórios (UC006):** `RelatorioController` gera o DTO imutável `RelatorioFluxoCaixa` por ano, mês ou data específica (retornando valores zerados quando sem movimentações) e delega a exportação PDF para a interface `ExportadorRelatorio`.
- **Edição de funcionários:** `FuncionarioController.atualizar` altera nome, perfil e (opcionalmente) a senha; não deixa o usuário logado mudar o próprio perfil nem rebaixar o único Administrador.
- **Contratos DAO (`dao/`):** 10 interfaces (`PerfilDAO`, `FormaPagamentoDAO`, `TipoConsultaDAO`, `TipoSaidaDAO`, `FuncionarioDAO`, `ClienteDAO`, `ConsultaDAO`, `ParcelaDAO`, `SaidaDAO`, `PagamentoDAO`) sem acoplamento a JDBC/SQL, utilizando `PersistenciaException` (unchecked) e documentando operações transacionais e carregamento de pagamentos das parcelas.
- **Exceções (`exception/`):** adicionadas `AcessoNegadoException` (bloqueios de permissão/autenticação) e `PersistenciaException` (encapsulamento de erros de banco e violações de chave estrangeira `ON DELETE RESTRICT`).

## Banco de dados (máquina SERVIDOR)
1. **Banco novo:** rode `src/main/resources/db/schema_completo.sql` (apaga e recria `livro_caixa`). Ele já cria todas as
   tabelas, `Parcela.desconto`, o nome de funcionário único, as permissões, os perfis Administrador e Recepcionista,
   as formas de pagamento (Espécie, PIX, RPV) e **um funcionário inicial: `Administrador` / senha `admin123`**.
   **Troque essa senha no primeiro acesso** (Configurações → Funcionários). Tipos de consulta e de saída começam vazios.
   - **Banco que já existe** (criado com o script antigo): faça backup (`mysqldump`) e rode, nesta ordem,
     `migracao_desconto_na_parcela.sql` e `migracao_permissoes_e_funcionario_unico.sql`. `seed.sql` só serve para o
     script antigo.
2. Crie um usuário de rede (ajuste a faixa de IP da sua rede):
```sql
CREATE USER 'livrocaixa'@'192.168.%' IDENTIFIED BY 'senha_forte';
GRANT SELECT, INSERT, UPDATE, DELETE ON livro_caixa.* TO 'livrocaixa'@'192.168.%';
```
3. No `my.ini`/`my.cnf` do MySQL: `bind-address = 0.0.0.0` e reinicie o serviço.
4. Libere a porta **3306** no firewall do servidor e dê um **IP fixo** a essa máquina.

## Configuração do app
Copie `db.properties.example` para `db.properties` e ajuste:
- servidor: `db.host=localhost`
- cliente: `db.host=<IP do servidor>`
- opcional: `db.connectTimeoutMs` (padrão 5000) — tempo máximo para conectar antes de avisar que o banco está fora do ar.

O arquivo é lido em UTF-8 e procurado nesta ordem (o primeiro que existir vence):
1. `-Dlivrocaixa.config=<caminho>` (se informado, o arquivo precisa existir);
2. `db.properties` na pasta de onde o programa foi aberto (ao rodar pelo VS Code, a pasta aberta no editor);
3. **`C:\ProgramData\LivroCaixa\db.properties`** — local recomendado nas máquinas instaladas: não é apagado ao
   atualizar ou reinstalar o sistema;
4. `db.properties` na pasta do `.jar` ou na pasta acima dela.

Se não encontrar, o login mostra os caminhos procurados.

## Logs
Avisos e erros são gravados em `%LOCALAPPDATA%\LivroCaixa\logs\livro-caixa.0.log` (5 arquivos de até 1 MB, em rodízio).
Em caso de problema numa máquina instalada, peça esse arquivo.

## VS Code, compilação e testes
Instale o *Extension Pack for Java* (sugerido em `.vscode/extensions.json`) e o JDK 17+.

- Compilar o projeto: `mvn -q compile`
- Executar os testes (controllers, modelo e apoio das telas) (JUnit 5 + dublês em memória, não exige MySQL ativo; o teste de integração fica desligado sem `livrocaixa.it.url`): `mvn test`
- Gerar o executável: `mvn package` → `target/livro-caixa.jar`
- Executar: `java -jar target/livro-caixa.jar`

## Modos de execução
- **Banco (padrão):** `java -jar livro-caixa.jar` — usa o MySQL configurado em `db.properties`. Se o banco não estiver
  acessível, o login mostra "Não foi possível conectar ao banco de dados."
- **Demonstração (sem banco):** `java -Dlivrocaixa.modo=demo -jar livro-caixa.jar` — dados só em memória, somem ao fechar
  (começam vazios; usuários `Administrador` e `Recepcionista`, senha `123456`).

## Exportação do relatório em PDF
`relatorio/ExportadorRelatorioPdf` gera um PDF A4 (resumo do período, entradas, saídas e totais por forma de pagamento e
por tipo de saída, com cabeçalhos repetidos e numeração de páginas). Não usa biblioteca externa: as fontes são as
padrão do PDF (Helvetica), então não há dependência nova no `pom.xml`.

## Testes de integração com o MySQL
`BancoIntegracaoTest` exercita todos os DAOs JDBC contra um MySQL real e **só roda se você informar um banco de teste**
(sem a propriedade, termina sem fazer nada). Crie um banco de teste com `schema_completo.sql` (troque o nome do banco no
script) e rode:
```
mvn test -Dtest=BancoIntegracaoTest -Dlivrocaixa.it.url="jdbc:mysql://localhost:3306/livro_caixa_teste?useSSL=false&allowPublicKeyRetrieval=true" -Dlivrocaixa.it.user=root -Dlivrocaixa.it.password=SENHA
```
Os dados criados pelo teste são apagados ao final. **Nunca aponte para o banco de produção.**

## Permissões e perfis
As permissões ficam no enum `model/Permissao` (uma por funcionalidade: ver/gerenciar clientes, registrar consultas,
receber/desfazer pagamentos, saídas próprias ou de todos, relatórios, configurações etc.). Cada `Perfil` guarda o
conjunto que possui; o **Administrador sempre tem todas** e não pode ser alterado nem excluído. Um perfil novo nasce com
**todas ligadas** e é ajustado em *Configurações → Perfis*. Os controllers exigem a permissão de cada operação
(`ControllerBase.exigirPermissao/exigirAlguma`) e o menu lateral mostra só as telas liberadas. Mudanças de permissão
valem a partir do próximo acesso do usuário. O nome do funcionário é único (sem diferenciar maiúsculas e acentos).
No banco: `schema_completo.sql` (banco novo) ou `migracao_permissoes_e_funcionario_unico.sql` (banco existente) criam as tabelas
`Permissao` e `PerfilPermissao` e o `UNIQUE` em `Funcionario.nome`.

## Estado do desenvolvimento
1. Modelo, controllers e contratos DAO com testes — concluído.
2. Telas ligadas aos controllers, sem a camada de dados do protótipo (`view/dados` removida) — concluído. Ajustes 2D (menu retrátil, campos com máscara/busca, faturamento, relatórios, perfis e permissões) — concluído.
3. DAOs em MySQL (JDBC), script de banco completo, exportação em PDF e modo banco como padrão — concluído e validado contra MySQL 8.0 (`BancoIntegracaoTest`). Preparação para o instalador (config em `%ProgramData%`, logs, jar `livro-caixa.jar`) — concluída.
