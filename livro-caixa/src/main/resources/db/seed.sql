-- OBSOLETO para bancos novos: use schema_completo.sql. Este arquivo só complementa o script antigo (MODELAGEM_FISICA).
USE livro_caixa;

INSERT INTO Perfil (descricao) VALUES ('Administrador'), ('Recepcionista');
INSERT INTO FormaPagamento (descricao) VALUES ('Espécie'), ('PIX'), ('RPV');
