-- =============================================================================
-- Livro Caixa — mover o DESCONTO da tabela Pagamento para a tabela Parcela
-- =============================================================================
-- O que faz:
--   1. Cria Parcela.desconto  DECIMAL(10,2) NOT NULL DEFAULT 0.00   (se ainda não existir)
--   2. Se Pagamento.desconto existir, copia para Parcela a SOMA dos descontos de cada parcela
--      (nenhum valor lançado é perdido) e só então...
--   3. ...remove Pagamento.desconto.
-- É seguro rodar mais de uma vez (cada passo verifica o estado atual).
--
-- ANTES DE RODAR: faça backup (mysqldump livro_caixa > backup_livro_caixa.sql).
-- ATENÇÃO: ALTER TABLE no MySQL confirma automaticamente (não há ROLLBACK de DDL).
--
-- Para bancos NOVOS, basta criar a tabela Parcela já com a coluna:
--     desconto DECIMAL(10,2) NOT NULL DEFAULT 0.00,
-- (e NÃO criar a coluna desconto em Pagamento).
-- =============================================================================

USE livro_caixa;

-- O MySQL Workbench roda com "Safe Updates" (erro 1175) e bloqueia UPDATE sem WHERE em coluna-chave.
-- Desligamos SÓ nesta sessão e restauramos o valor original no final.
SET @safe_updates_original := @@SQL_SAFE_UPDATES;
SET SQL_SAFE_UPDATES = 0;

-- Situação atual ----------------------------------------------------------------
SET @tem_desconto_parcela := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'Parcela' AND COLUMN_NAME = 'desconto');
SET @tem_desconto_pagamento := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'Pagamento' AND COLUMN_NAME = 'desconto');

-- 1) Adicionar Parcela.desconto ---------------------------------------------------
SET @sql := IF(@tem_desconto_parcela = 0,
    'ALTER TABLE Parcela ADD COLUMN desconto DECIMAL(10,2) NOT NULL DEFAULT 0.00',
    'SELECT ''Parcela.desconto ja existe - passo 1 ignorado'' AS aviso');
PREPARE passo FROM @sql; EXECUTE passo; DEALLOCATE PREPARE passo;

-- 2) Preservar descontos já gravados em Pagamento (soma por parcela) --------------
SET @sql := IF(@tem_desconto_pagamento = 1,
    'UPDATE Parcela pa
       JOIN (SELECT id_parcela, SUM(desconto) AS total
               FROM Pagamento
              GROUP BY id_parcela
             HAVING SUM(desconto) > 0) x ON x.id_parcela = pa.id_parcela
        SET pa.desconto = x.total
      WHERE pa.id_parcela > 0',
    'SELECT ''Pagamento.desconto nao existe - passo 2 ignorado'' AS aviso');
PREPARE passo FROM @sql; EXECUTE passo; DEALLOCATE PREPARE passo;

-- 3) Remover Pagamento.desconto ----------------------------------------------------
SET @sql := IF(@tem_desconto_pagamento = 1,
    'ALTER TABLE Pagamento DROP COLUMN desconto',
    'SELECT ''Pagamento.desconto nao existe - passo 3 ignorado'' AS aviso');
PREPARE passo FROM @sql; EXECUTE passo; DEALLOCATE PREPARE passo;

-- Restaura o modo de segurança da sessão ------------------------------------------
SET SQL_SAFE_UPDATES = @safe_updates_original;

-- Conferência: deve listar a coluna em Parcela e NÃO listar em Pagamento ----------
SELECT TABLE_NAME, COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT
  FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE() AND COLUMN_NAME = 'desconto';
