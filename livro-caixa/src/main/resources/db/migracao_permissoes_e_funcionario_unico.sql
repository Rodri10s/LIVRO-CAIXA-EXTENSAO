-- =============================================================================
-- Livro Caixa — permissões por perfil e nome de funcionário único
-- =============================================================================
-- O que faz:
--   1. Cria a tabela Permissao (catálogo das funcionalidades) e preenche com as permissões do sistema.
--   2. Cria a tabela PerfilPermissao (quais permissões cada perfil possui; ligada a Perfil).
--   3. Dá ao Administrador todas as permissões e à Recepcionista só as de saídas (o que ela já fazia).
--   4. Cria o índice UNIQUE em Funcionario.nome (se não houver nomes repetidos; se houver, avisa e não cria).
-- É seguro rodar mais de uma vez.
--
-- Os códigos de Permissao precisam ser iguais aos do enum br.com.livrocaixa.model.Permissao.
-- ANTES DE RODAR: faça backup (mysqldump livro_caixa > backup_livro_caixa.sql).
-- ATENÇÃO: o MySQL confirma ALTER/CREATE TABLE automaticamente (não há ROLLBACK de DDL).
-- OBS.: o nome da coluna chave de Perfil é descoberto automaticamente (information_schema).
-- =============================================================================

USE livro_caixa;

-- 1) Catálogo de permissões ----------------------------------------------------
CREATE TABLE IF NOT EXISTS Permissao (
    id        INT          NOT NULL AUTO_INCREMENT,
    codigo    VARCHAR(40)  NOT NULL,
    grupo     VARCHAR(40)  NOT NULL,
    descricao VARCHAR(200) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_permissao_codigo (codigo)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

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
    ('FORMAS_PAGAMENTO_GERENCIAR', 'Configurações',    'Manter as formas de pagamento')
ON DUPLICATE KEY UPDATE grupo = VALUES(grupo), descricao = VALUES(descricao);

-- 2) Permissões de cada perfil ---------------------------------------------------
SET @pk_perfil := (
    SELECT COLUMN_NAME FROM information_schema.KEY_COLUMN_USAGE
     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'Perfil' AND CONSTRAINT_NAME = 'PRIMARY'
     ORDER BY ORDINAL_POSITION LIMIT 1);

SET @sql := CONCAT(
    'CREATE TABLE IF NOT EXISTS PerfilPermissao (',
    '  perfil_id    INT NOT NULL,',
    '  permissao_id INT NOT NULL,',
    '  PRIMARY KEY (perfil_id, permissao_id),',
    '  CONSTRAINT fk_perfilpermissao_perfil FOREIGN KEY (perfil_id) REFERENCES Perfil (`', @pk_perfil, '`) ON DELETE CASCADE,',
    '  CONSTRAINT fk_perfilpermissao_permissao FOREIGN KEY (permissao_id) REFERENCES Permissao (id) ON DELETE RESTRICT',
    ') ENGINE = InnoDB DEFAULT CHARSET = utf8mb4');
PREPARE passo FROM @sql; EXECUTE passo; DEALLOCATE PREPARE passo;

-- 3) Permissões iniciais dos perfis que já existem -------------------------------
SET @sql := CONCAT(
    'INSERT IGNORE INTO PerfilPermissao (perfil_id, permissao_id) ',
    'SELECT p.`', @pk_perfil, '`, m.id FROM Perfil p CROSS JOIN Permissao m ',
    'WHERE p.descricao = ''Administrador''');
PREPARE passo FROM @sql; EXECUTE passo; DEALLOCATE PREPARE passo;

SET @sql := CONCAT(
    'INSERT IGNORE INTO PerfilPermissao (perfil_id, permissao_id) ',
    'SELECT p.`', @pk_perfil, '`, m.id FROM Perfil p JOIN Permissao m ',
    'ON m.codigo IN (''SAIDAS_REGISTRAR'', ''TIPOS_SAIDA_GERENCIAR'') ',
    'WHERE p.descricao = ''Recepcionista''');
PREPARE passo FROM @sql; EXECUTE passo; DEALLOCATE PREPARE passo;

-- 4) Nome de funcionário único ----------------------------------------------------
-- (a ordenação padrão do MySQL ignora maiúsculas e acentos, como a regra do sistema)
SET @repetidos := (
    SELECT COUNT(*) FROM (SELECT nome FROM Funcionario GROUP BY nome HAVING COUNT(*) > 1) r);
SET @ja_tem_indice := (
    SELECT COUNT(*) FROM information_schema.STATISTICS
     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'Funcionario'
       AND INDEX_NAME = 'uk_funcionario_nome');

SET @sql := IF(@ja_tem_indice > 0,
    'SELECT ''uk_funcionario_nome ja existe - passo 4 ignorado'' AS aviso',
    IF(@repetidos > 0,
        'SELECT ''ATENCAO: ha funcionarios com nome repetido; renomeie-os e rode o script de novo'' AS aviso',
        'ALTER TABLE Funcionario ADD UNIQUE KEY uk_funcionario_nome (nome)'));
PREPARE passo FROM @sql; EXECUTE passo; DEALLOCATE PREPARE passo;
