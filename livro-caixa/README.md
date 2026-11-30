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
1. **Banco novo:** rode `src/main/resources/db/schema_completo.sql` (também vai na pasta `banco\` da instalação).
   Se `livro_caixa` já existir, o script para na primeira linha sem alterar nada. Ele já cria todas as
   tabelas, `Parcela.desconto`, o nome de funcionário único, as permissões, os perfis Administrador e Recepcionista,
   as formas de pagamento (Espécie, PIX, RPV) e **um funcionário inicial: `Administrador` / senha `admin123`**.
   **Troque essa senha no primeiro acesso** (Configurações → Funcionários). Tipos de consulta e de saída começam vazios.
2. Crie um usuário de rede (ajuste a faixa de IP da sua rede):
```sql
CREATE USER 'livrocaixa'@'192.168.%' IDENTIFIED BY 'senha_forte';
GRANT SELECT, INSERT, UPDATE, DELETE ON livro_caixa.* TO 'livrocaixa'@'192.168.%';
```
3. No `my.ini`/`my.cnf` do MySQL: `bind-address = 0.0.0.0` e reinicie o serviço.
4. Libere a porta **3306** no firewall do servidor e dê um **IP fixo** a essa máquina.

## Configuração do app
Em cada máquina, na tela de acesso, clique em **Configurar conexão com o servidor** (a tela também é oferecida
quando o login não consegue conectar): servidor (`localhost` no servidor, o IP do servidor nos clientes), porta,
banco, usuário e senha. **Testar** confere a conexão e as tabelas; **Salvar** só grava depois de um teste
bem-sucedido, em `C:\ProgramData\LivroCaixa\db.properties` (vale para todos os usuários da máquina e não é apagado
ao atualizar o sistema). Se o Windows não permitir gravar ali, grava em `%APPDATA%\LivroCaixa\db.properties`.

Também dá para escrever o arquivo à mão (modelo em `db.properties.example`; opcional `db.connectTimeoutMs`, padrão
5000 ms). Ele é lido em UTF-8 e procurado nesta ordem (o primeiro que existir vence):
1. `-Dlivrocaixa.config=<caminho>` (se informado, o arquivo precisa existir);
2. `db.properties` na pasta de onde o programa foi aberto (ao rodar pelo VS Code, a pasta aberta no editor);
3. `%APPDATA%\LivroCaixa\db.properties` (só este usuário do Windows);
4. `C:\ProgramData\LivroCaixa\db.properties` (a máquina toda);
5. `db.properties` na pasta do `.jar` ou na pasta acima dela.

## Instalador (Windows)
Requisitos na máquina que GERA o instalador: JDK 17+ (com `jpackage`), Maven e Inno Setup 6
(`winget install JRSoftware.InnoSetup`). As máquinas que recebem o sistema não precisam de Java.
```
.\instalador\gerar-instalador.ps1                 # target\instalador\Livro Caixa-1.2.0-instalador.exe
.\instalador\gerar-instalador.ps1 -Versao 1.2.1   # próxima versão (substitui a anterior ao instalar)
.\instalador\gerar-instalador.ps1 -Tipo app-image # só a pasta do programa, sem instalador
```
Na instalação o usuário escolhe:
- **Servidor** (uma única máquina): usa o MySQL existente ou baixa e instala o MySQL 8.4 LTS (download oficial,
  conferido por SHA-256), cria o banco com `schema_completo.sql` (banco existente não é alterado), cria o usuário
  `livrocaixa` só com SELECT/INSERT/UPDATE/DELETE no `livro_caixa`, libera a porta 3306 para a rede local e grava
  `C:\ProgramData\LivroCaixa\db.properties`. As senhas (root e `livrocaixa`) são pedidas na tela e conferidas antes de
  instalar. Quem faz isso é `instalador/configurar-servidor.ps1`, que também fica no menu Iniciar
  ("Livro Caixa - Configurar servidor (MySQL)") para ser executado de novo se algo falhar.
- **Cliente**: só o programa; a conexão é configurada ao abrir o sistema ("Configurar conexão com o servidor").

O programa vai para `C:\Program Files\Livro Caixa` (com Java embutido e a pasta `banco\`). O instalador remove a
versão 1.0.0 (gerada pelo jpackage/WiX) se ela estiver instalada. Arquivos: `instalador/livro-caixa.iss` (Inno Setup),
`instalador/livro-caixa.ico` (ícone). Não mude o `AppId` do `.iss`.

## Backup automático (servidor)
Tarefa agendada **"Livro Caixa - Backup diario"** (todo dia às 10:00, conta SYSTEM, roda ao ligar o PC se o horário
passou): `mysqldump --single-transaction` via 127.0.0.1 com o usuário do `db.properties` (só precisa de SELECT) →
`<banco>_AAAA-MM-DD_HH-MM.zip` em `C:\ProgramData\LivroCaixa\backup\arquivos` (pasta só de SYSTEM/Administradores) →
upload ao Google Drive de uma **conta exclusiva de backup** pela API (OAuth de app para computador, escopo `drive.file`:
só os arquivos criados pelo próprio sistema), com conferência de MD5 e reenvio de pendentes. Retenção: nuvem 30 dias +
último de cada mês por 12 meses; local 7 dias.
- `instalador/configurar-backup.ps1`: autoriza a conta (uma vez; janela anônima no servidor ou `-SomenteAutorizar` em
  outro PC, gerando um arquivo), cria a tarefa e faz o primeiro backup. Atalho no menu Iniciar do servidor.
- `instalador/backup-banco.ps1`: o backup diário (registro em `backup\backup.log`, resumo em `backup\ultimo-backup.txt`).
- `instalador/restaurar-backup.ps1`: restaura um .zip (pede a senha do root; antes copia o banco atual).
- `instalador/backup-comum.ps1`: funções compartilhadas. Passo a passo do Google em `instalador/LEIA-ME-BACKUP.txt`.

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
- **Banco (padrão):** `java -jar livro-caixa.jar` — usa o MySQL configurado em `db.properties` (veja "Configuração do app"). Se o banco não estiver
  acessível, o login avisa e oferece a tela de configuração da conexão.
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
No banco: `schema_completo.sql` cria as tabelas
`Permissao` e `PerfilPermissao` e o `UNIQUE` em `Funcionario.nome`.

## Estado do desenvolvimento
1. Modelo, controllers e contratos DAO com testes — concluído.
2. Telas ligadas aos controllers, sem a camada de dados do protótipo (`view/dados` removida) — concluído. Ajustes 2D (menu retrátil, campos com máscara/busca, faturamento, relatórios, perfis e permissões) — concluído.
3. DAOs em MySQL (JDBC), script de banco completo, exportação em PDF e modo banco como padrão — concluído e validado contra MySQL 8.0 (`BancoIntegracaoTest`). Preparação para o instalador (config em `%ProgramData%`, logs, jar `livro-caixa.jar`) — concluída.
