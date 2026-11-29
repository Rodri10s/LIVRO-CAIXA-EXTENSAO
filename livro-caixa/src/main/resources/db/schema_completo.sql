-- =============================================================================
-- Livro Caixa — SCRIPT COMPLETO PARA UM BANCO NOVO (MySQL 8)
-- =============================================================================
-- Único script do banco (substitui o antigo "MODELAGEM_FISICA - LIVRO CAIXA.sql", o seed e as migrações).
-- Ele já inclui: Parcela.desconto, nome de funcionário único, permissões por perfil, os perfis
-- Administrador e Recepcionista, as formas de pagamento iniciais e UM funcionário administrador inicial.
--
-- Cria o banco livro_caixa. Se ele JÁ EXISTIR o script para logo na primeira linha com o erro
-- "database exists" e nada é alterado (proteção contra apagar dados por engano).
-- Para recriar do zero (ex.: banco de teste), apague o banco antes, conscientemente: DROP DATABASE livro_caixa;
--
-- Funcionário inicial: nome "Administrador", senha "admin123"  -> TROQUE a senha no primeiro acesso
-- (Configurações > Funcionários). Os tipos de consulta e de saída começam vazios (cadastre no sistema).
-- Os códigos de Permissao precisam ser iguais aos do enum br.com.livrocaixa.model.Permissao.
-- =============================================================================

CREATE DATABASE livro_caixa CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE livro_caixa;

-- =======================================================
-- Tabelas Independentes (Nível 0 - Sem chaves estrangeiras)
-- =======================================================
CREATE TABLE Perfil (
    id_perfil INT AUTO_INCREMENT PRIMARY KEY,
    descricao VARCHAR(45) NOT NULL
);

CREATE TABLE Cliente (
    id_cliente INT AUTO_INCREMENT PRIMARY KEY,
    nome VARCHAR(45) NOT NULL,
    cpf VARCHAR(14) UNIQUE NOT NULL
);

CREATE TABLE TipoConsulta (
    id_tipo_consulta INT AUTO_INCREMENT PRIMARY KEY,
    descricao VARCHAR(45) NOT NULL
);

CREATE TABLE TipoSaida (
    id_tipo_saida INT AUTO_INCREMENT PRIMARY KEY,
    descricao VARCHAR(45) NOT NULL
);

CREATE TABLE FormaPagamento (
    id_forma_pagamento INT AUTO_INCREMENT PRIMARY KEY,
    descricao VARCHAR(45) NOT NULL
);

CREATE TABLE TipoParcela (
    id_tipo_parcela INT AUTO_INCREMENT PRIMARY KEY,
    descricao VARCHAR(45) NOT NULL
);

CREATE TABLE SituacaoParcela (
    id_situacao_parcela INT AUTO_INCREMENT PRIMARY KEY,
    descricao VARCHAR(45) NOT NULL
);

-- =======================================================
-- Tabelas Dependentes (Nível 1)
-- =======================================================
CREATE TABLE Funcionario (
    id_funcionario INT AUTO_INCREMENT PRIMARY KEY,
    nome VARCHAR(45) NOT NULL,
    senha VARCHAR(45) NOT NULL,
    id_perfil INT NOT NULL,
    UNIQUE KEY uk_funcionario_nome (nome),
    FOREIGN KEY (id_perfil) REFERENCES Perfil(id_perfil) ON DELETE RESTRICT
);

-- =======================================================
-- Tabelas Dependentes (Nível 2)
-- =======================================================
CREATE TABLE Saida (
    id_saida INT AUTO_INCREMENT PRIMARY KEY,
    observacao VARCHAR(500),
    valor DECIMAL(10,2) NOT NULL,
    data DATE NOT NULL,
    id_funcionario INT NOT NULL,
    id_tipo_saida INT NOT NULL,
    FOREIGN KEY (id_funcionario) REFERENCES Funcionario(id_funcionario) ON DELETE RESTRICT,
    FOREIGN KEY (id_tipo_saida) REFERENCES TipoSaida(id_tipo_saida) ON DELETE RESTRICT
);

CREATE TABLE Consulta (
    id_consulta INT AUTO_INCREMENT PRIMARY KEY,
    observacao VARCHAR(500),
    data DATE NOT NULL,
    id_cliente INT NOT NULL,
    id_tipo_consulta INT NOT NULL,
    id_funcionario INT NOT NULL,
    FOREIGN KEY (id_cliente) REFERENCES Cliente(id_cliente) ON DELETE RESTRICT,
    FOREIGN KEY (id_tipo_consulta) REFERENCES TipoConsulta(id_tipo_consulta) ON DELETE RESTRICT,
    FOREIGN KEY (id_funcionario) REFERENCES Funcionario(id_funcionario) ON DELETE RESTRICT
);

-- =======================================================
-- Tabelas Dependentes (Nível 3)
-- =======================================================
CREATE TABLE Fatura (
    id_fatura INT AUTO_INCREMENT PRIMARY KEY,
    valor_total DECIMAL(10,2) NOT NULL,
    data_inicial DATE NOT NULL,
    id_consulta INT UNIQUE NOT NULL,
    FOREIGN KEY (id_consulta) REFERENCES Consulta(id_consulta) ON DELETE CASCADE
);

-- =======================================================
-- Tabelas Dependentes (Nível 4)
-- =======================================================
CREATE TABLE Parcela (
    id_parcela INT AUTO_INCREMENT PRIMARY KEY,
    valor DECIMAL(10,2) NOT NULL,
    desconto DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    data_vencimento DATE NOT NULL,
    num_parcelas INT NOT NULL,
    posicao_parcela INT NOT NULL,
    id_fatura INT NOT NULL,
    id_tipo_parcela INT NOT NULL,
    id_situacao_parcela INT NOT NULL,
    FOREIGN KEY (id_fatura) REFERENCES Fatura(id_fatura) ON DELETE CASCADE,
    FOREIGN KEY (id_tipo_parcela) REFERENCES TipoParcela(id_tipo_parcela) ON DELETE RESTRICT,
    FOREIGN KEY (id_situacao_parcela) REFERENCES SituacaoParcela(id_situacao_parcela) ON DELETE RESTRICT
);

-- =======================================================
-- Tabelas Dependentes (Nível 5 - Entidade Associativa)
-- =======================================================
CREATE TABLE Pagamento (
    id_pagamento INT AUTO_INCREMENT PRIMARY KEY,
    valor DECIMAL(10,2) NOT NULL,
    data DATE NOT NULL,
    id_parcela INT NOT NULL,
    id_forma_pagamento INT NOT NULL,
    id_funcionario INT NOT NULL,
    FOREIGN KEY (id_parcela) REFERENCES Parcela(id_parcela) ON DELETE CASCADE,
    FOREIGN KEY (id_forma_pagamento) REFERENCES FormaPagamento(id_forma_pagamento) ON DELETE RESTRICT,
    FOREIGN KEY (id_funcionario) REFERENCES Funcionario(id_funcionario) ON DELETE RESTRICT
);

-- =======================================================
-- Carga Inicial de Domínios Fixos
-- =======================================================
INSERT INTO TipoParcela (descricao) VALUES
    ('à vista'),
    ('Parcela'),
    ('Entrada');

INSERT INTO SituacaoParcela (descricao) VALUES
    ('Em Aberto'),
    ('Parcial'),
    ('Paga'),
    ('Cancelada');

-- =======================================================
-- Permissões por perfil
-- =======================================================
CREATE TABLE Permissao (
    id        INT          NOT NULL AUTO_INCREMENT PRIMARY KEY,
    codigo    VARCHAR(40)  NOT NULL,
    grupo     VARCHAR(40)  NOT NULL,
    descricao VARCHAR(200) NOT NULL,
    UNIQUE KEY uk_permissao_codigo (codigo)
);

CREATE TABLE PerfilPermissao (
    perfil_id    INT NOT NULL,
    permissao_id INT NOT NULL,
    PRIMARY KEY (perfil_id, permissao_id),
    FOREIGN KEY (perfil_id)    REFERENCES Perfil (id_perfil) ON DELETE CASCADE,
    FOREIGN KEY (permissao_id) REFERENCES Permissao (id)     ON DELETE RESTRICT
);

INSERT INTO Permissao (codigo, grupo, descricao) VALUES
    ('PAINEL_VER',                 'Painel',           'Ver o painel inicial com os resumos do caixa'),
    ('CLIENTES_VER',               'Clientes',         'Consultar a lista de clientes'),
    ('CLIENTES_GERENCIAR',         'Clientes',         'Cadastrar, editar e excluir clientes'),
    ('CONSULTAS_VER',              'Consultas',        'Consultar a lista de consultas e abrir suas faturas'),
    ('CONSULTAS_REGISTRAR',        'Consultas',        'Registrar novas consultas, faturas e recebimentos na hora'),
    ('RECEBER_VER',                'Contas a receber', 'Ver as parcelas a receber e suas faturas'),
    ('RECEBER_BAIXAR',             'Contas a receber', 'Registrar pagamentos e alterar desconto, valor e vencimento das parcelas'),
    ('RECEBER_DESFAZER',           'Contas a receber', 'Desfazer pagamentos e cancelar parcelas'),
    ('SAIDAS_REGISTRAR',           'Saídas',           'Registrar saídas e ver, editar ou excluir as que o próprio funcionário registrou'),
    ('SAIDAS_GERENCIAR_TODAS',     'Saídas',           'Ver, editar e excluir as saídas registradas por qualquer funcionário'),
    ('RELATORIOS_VER',             'Relatórios',       'Consultar os relatórios do período'),
    ('RELATORIOS_EXPORTAR',        'Relatórios',       'Exportar o relatório em PDF'),
    ('FUNCIONARIOS_GERENCIAR',     'Configurações',    'Cadastrar, editar e excluir funcionários'),
    ('PERFIS_GERENCIAR',           'Configurações',    'Criar, editar e excluir perfis e suas permissões'),
    ('TIPOS_CONSULTA_GERENCIAR',   'Configurações',    'Manter os tipos de consulta'),
    ('TIPOS_SAIDA_GERENCIAR',      'Configurações',    'Manter os tipos de saída'),
    ('FORMAS_PAGAMENTO_GERENCIAR', 'Configurações',    'Manter as formas de pagamento');

-- =======================================================
-- Dados iniciais
-- =======================================================
INSERT INTO Perfil (descricao) VALUES ('Administrador'), ('Recepcionista');

INSERT INTO PerfilPermissao (perfil_id, permissao_id)
SELECT p.id_perfil, m.id FROM Perfil p CROSS JOIN Permissao m WHERE p.descricao = 'Administrador';

INSERT INTO PerfilPermissao (perfil_id, permissao_id)
SELECT p.id_perfil, m.id FROM Perfil p JOIN Permissao m
    ON m.codigo IN ('SAIDAS_REGISTRAR', 'TIPOS_SAIDA_GERENCIAR')
WHERE p.descricao = 'Recepcionista';

INSERT INTO FormaPagamento (descricao) VALUES ('Espécie'), ('PIX'), ('RPV');

INSERT INTO Funcionario (nome, senha, id_perfil)
SELECT 'Administrador', 'admin123', id_perfil FROM Perfil WHERE descricao = 'Administrador';
