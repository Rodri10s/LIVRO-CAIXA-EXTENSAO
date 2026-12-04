; Livro Caixa - instalador (Inno Setup 6)
; Gerado por instalador\gerar-instalador.ps1, que antes monta o programa com o jpackage (Java embutido).
; Opções: SERVIDOR (instala/usa o MySQL, cria o banco e o usuário do sistema) ou CLIENTE (só o programa).

#ifndef AppVersao
  #define AppVersao "1.2.2"
#endif
#ifndef OrigemApp
  #define OrigemApp "..\target\instalador\Livro Caixa"
#endif

[Setup]
AppId={{C2D0592C-C764-4F3F-874B-59CCA4778765}
AppName=Livro Caixa
AppVersion={#AppVersao}
AppVerName=Livro Caixa {#AppVersao}
AppPublisher=Escritório de Advocacia JR
AppCopyright=Escritório de Advocacia JR
DefaultDirName={autopf}\Livro Caixa
DefaultGroupName=Livro Caixa
DisableProgramGroupPage=yes
OutputDir=..\target\instalador
OutputBaseFilename=Livro Caixa-{#AppVersao}-instalador
SetupIconFile=livro-caixa.ico
UninstallDisplayIcon={app}\Livro Caixa.exe
UninstallDisplayName=Livro Caixa
Compression=lzma2/max
SolidCompression=yes
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
PrivilegesRequired=admin
WizardStyle=modern
CloseApplications=yes
VersionInfoVersion={#AppVersao}
VersionInfoCompany=Escritório de Advocacia JR
VersionInfoDescription=Instalador do Livro Caixa

[Languages]
Name: "pt"; MessagesFile: "compiler:Languages\BrazilianPortuguese.isl"

[Tasks]
Name: "atalhodesktop"; Description: "Criar atalho na área de trabalho"; GroupDescription: "Atalhos:"

[Files]
; Programa montado pelo jpackage (Java embutido + pasta banco\ com schema_completo.sql e configurar-servidor.ps1)
Source: "{#OrigemApp}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs overwritereadonly uninsremovereadonly
; Cópia usada só para conferir as senhas antes de instalar (não é instalada)
Source: "configurar-servidor.ps1"; Flags: dontcopy

[Icons]
Name: "{autoprograms}\Livro Caixa"; Filename: "{app}\Livro Caixa.exe"
Name: "{autodesktop}\Livro Caixa"; Filename: "{app}\Livro Caixa.exe"; Tasks: atalhodesktop
Name: "{autoprograms}\Livro Caixa - Configurar servidor (MySQL)"; Filename: "{sys}\WindowsPowerShell\v1.0\powershell.exe"; \
  Parameters: "-NoProfile -ExecutionPolicy Bypass -NoExit -File ""{app}\banco\configurar-servidor.ps1"""; \
  WorkingDir: "{app}\banco"; IconFilename: "{app}\Livro Caixa.exe"; Check: EhServidor
Name: "{autoprograms}\Livro Caixa - Configurar backup (Google Drive)"; Filename: "{sys}\WindowsPowerShell\v1.0\powershell.exe"; \
  Parameters: "-NoProfile -ExecutionPolicy Bypass -File ""{app}\banco\configurar-backup.ps1"""; \
  WorkingDir: "{app}\banco"; IconFilename: "{app}\Livro Caixa.exe"; Check: EhServidor
Name: "{autoprograms}\Livro Caixa - Restaurar backup"; Filename: "{sys}\WindowsPowerShell\v1.0\powershell.exe"; \
  Parameters: "-NoProfile -ExecutionPolicy Bypass -File ""{app}\banco\restaurar-backup.ps1"""; \
  WorkingDir: "{app}\banco"; IconFilename: "{app}\Livro Caixa.exe"; Check: EhServidor

[Run]
Filename: "{app}\Livro Caixa.exe"; Description: "Abrir o Livro Caixa"; Flags: nowait postinstall skipifsilent
; Executado como o usuário (não elevado) para o navegador abrir normalmente; o script pede elevação depois.
Filename: "{sys}\WindowsPowerShell\v1.0\powershell.exe"; \
  Parameters: "-NoProfile -ExecutionPolicy Bypass -File ""{app}\banco\configurar-backup.ps1"""; \
  WorkingDir: "{app}\banco"; Description: "Configurar agora o backup automático diário (Google Drive)"; \
  Flags: nowait postinstall skipifsilent runasoriginaluser; Check: BackupPendente

[UninstallRun]
Filename: "{sys}\schtasks.exe"; Parameters: "/Delete /TN ""Livro Caixa - Backup diario"" /F"; Flags: runhidden; \
  RunOnceId: "RemoverTarefaBackup"

[Code]
const
  SW_SHOWNORMAL_ = 1;

var
  PaginaTipo: TInputOptionWizardPage;
  PaginaSenhas: TInputQueryWizardPage;
  MySqlExiste: Boolean;
  ResumoServidor: String;
  FalhaServidor: Boolean;

function EhServidor: Boolean;
begin
  Result := (PaginaTipo <> nil) and PaginaTipo.Values[0];
end;

{ Servidor configurado e ainda sem a tarefa de backup: oferece configurar ao terminar a instalação. }
function BackupPendente: Boolean;
begin
  Result := EhServidor and not FalhaServidor and
    not RegKeyExists(HKLM64, 'SOFTWARE\Microsoft\Windows NT\CurrentVersion\Schedule\TaskCache\Tree\Livro Caixa - Backup diario');
end;

{ ---------------------------------------------------------------- MySQL já instalado? }
function ProcurarMySql: Boolean;
var
  Servicos: TArrayOfString;
  I: Integer;
  Caminho: String;
begin
  Result := False;
  if RegGetSubkeyNames(HKLM, 'SYSTEM\CurrentControlSet\Services', Servicos) then
    for I := 0 to GetArrayLength(Servicos) - 1 do
      if RegQueryStringValue(HKLM, 'SYSTEM\CurrentControlSet\Services\' + Servicos[I], 'ImagePath', Caminho) then
        if Pos('mysqld', Lowercase(Caminho)) > 0 then
        begin
          Result := True;
          Exit;
        end;
end;

{ ---------------------------------------------------------------- versão antiga (MSI do jpackage) }
function CodigoMsiAntigo: String;
var
  Chaves: TArrayOfString;
  I: Integer;
  Nome: String;
  EhMsi: Cardinal;
  Base: String;
begin
  Result := '';
  Base := 'SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall';
  if RegGetSubkeyNames(HKLM64, Base, Chaves) then
    for I := 0 to GetArrayLength(Chaves) - 1 do
      if (Copy(Chaves[I], 1, 1) = '{') and
         RegQueryStringValue(HKLM64, Base + '\' + Chaves[I], 'DisplayName', Nome) and (Nome = 'Livro Caixa') and
         RegQueryDWordValue(HKLM64, Base + '\' + Chaves[I], 'WindowsInstaller', EhMsi) and (EhMsi = 1) then
      begin
        Result := Chaves[I];
        Exit;
      end;
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
var
  Codigo: String;
  Retorno: Integer;
begin
  Result := '';
  Codigo := CodigoMsiAntigo;
  if Codigo <> '' then
  begin
    WizardForm.PreparingLabel.Caption := 'Removendo a versão anterior do Livro Caixa (a configuração e os dados são mantidos)...';
    if not Exec(ExpandConstant('{sys}\msiexec.exe'), '/x ' + Codigo + ' /qn /norestart', '', SW_HIDE,
                ewWaitUntilTerminated, Retorno) or not ((Retorno = 0) or (Retorno = 1605) or (Retorno = 3010)) then
      Result := 'Não foi possível remover a versão anterior do Livro Caixa (código ' + IntToStr(Retorno) + '). ' +
                'Desinstale-a em Configurações > Aplicativos e execute este instalador de novo.';
  end;
end;

{ ---------------------------------------------------------------- páginas }
procedure InitializeWizard;
var
  Explicacao: String;
begin
  MySqlExiste := ProcurarMySql;

  PaginaTipo := CreateInputOptionPage(wpSelectTasks,
    'Tipo de instalação', 'Esta máquina será o servidor ou um cliente?',
    'O SERVIDOR guarda o banco de dados (MySQL) e deve ficar ligado enquanto o sistema é usado. ' +
    'Instale como servidor em apenas UMA máquina; nas demais, escolha cliente.',
    True, False);
  PaginaTipo.Add('Servidor - instala o MySQL (se necessário) e cria o banco de dados do Livro Caixa');
  PaginaTipo.Add('Cliente - instala só o programa (a conexão com o servidor é configurada ao abrir o sistema)');
  { Já foi servidor, ou há MySQL nesta máquina: sugere Servidor (evita reinstalar o servidor como cliente por engano) }
  if (GetPreviousData('TipoInstalacao', '') = 'servidor') or
     ((GetPreviousData('TipoInstalacao', '') = '') and MySqlExiste) or
     (MySqlExiste and FileExists(ExpandConstant('{commonappdata}\LivroCaixa\instalacao-servidor.log'))) then
    PaginaTipo.SelectedValueIndex := 0
  else PaginaTipo.SelectedValueIndex := 1;

  if MySqlExiste then
    Explicacao := 'Foi encontrado um MySQL nesta máquina. Informe a senha ATUAL do root (usada só agora, para configurar). ' +
      'Se o usuário "livrocaixa" já existir, informe a senha atual dele.'
  else
    Explicacao := 'O MySQL não está instalado: ele será baixado do site oficial (cerca de 280 MB, precisa de internet) e instalado. ' +
      'Defina a senha do root e GUARDE-A. Use letras sem acento, números e símbolos (mínimo 6).';
  PaginaSenhas := CreateInputQueryPage(PaginaTipo.ID, 'Senhas do banco de dados',
    'Usadas para configurar o MySQL e o acesso do sistema', Explicacao);
  PaginaSenhas.Add('Senha do administrador do MySQL (root):', True);
  PaginaSenhas.Add('Confirme a senha do root:', True);
  PaginaSenhas.Add('Senha do usuário "livrocaixa" (usado pelo sistema em todas as máquinas):', True);
  PaginaSenhas.Add('Confirme a senha do usuário "livrocaixa":', True);
  if MySqlExiste then
  begin
    PaginaSenhas.PromptLabels[1].Visible := False;
    PaginaSenhas.Edits[1].Visible := False;
  end;
end;

procedure RegisterPreviousData(PreviousDataKey: Integer);
begin
  if EhServidor then SetPreviousData(PreviousDataKey, 'TipoInstalacao', 'servidor')
  else SetPreviousData(PreviousDataKey, 'TipoInstalacao', 'cliente');
end;

function ShouldSkipPage(PageID: Integer): Boolean;
begin
  Result := (PageID = PaginaSenhas.ID) and not EhServidor;
end;

function SenhaValida(const Senha, Nome: String; var Erro: String): Boolean;
var
  I: Integer;
begin
  Result := False;
  if Length(Senha) < 6 then begin Erro := 'A senha do ' + Nome + ' deve ter pelo menos 6 caracteres.'; Exit; end;
  for I := 1 to Length(Senha) do
    if (Ord(Senha[I]) < 33) or (Ord(Senha[I]) > 126) then
    begin
      Erro := 'A senha do ' + Nome + ' deve usar apenas letras sem acento, números e símbolos (sem espaços).';
      Exit;
    end;
  Result := True;
end;

{ Grava as senhas num arquivo temporário (o script lê e apaga na hora) e chama configurar-servidor.ps1. }
function ExecutarConfiguracao(const Script, Modo, Extra: String; Janela: Integer; var Mensagem: String): Integer;
var
  ArqSenhas, ArqResultado: String;
  Texto: AnsiString;
  Codigo: Integer;
begin
  ArqSenhas := ExpandConstant('{tmp}\senhas-' + Modo + '.txt');
  ArqResultado := ExpandConstant('{tmp}\resultado-' + Modo + '.txt');
  DeleteFile(ArqResultado);
  SaveStringToFile(ArqSenhas, 'root=' + PaginaSenhas.Values[0] + #13#10 + 'app=' + PaginaSenhas.Values[2], False);
  if not Exec(ExpandConstant('{sys}\WindowsPowerShell\v1.0\powershell.exe'),
       '-NoProfile -ExecutionPolicy Bypass -File "' + Script + '" -Modo ' + Modo +
       ' -ArquivoSenhas "' + ArqSenhas + '" -ArquivoResultado "' + ArqResultado + '"' + Extra,
       '', Janela, ewWaitUntilTerminated, Codigo) then
    Codigo := -1;
  DeleteFile(ArqSenhas); { garantia: o script já apaga ao ler }
  Mensagem := '';
  if LoadStringFromFile(ArqResultado, Texto) then Mensagem := String(Texto);
  if (Mensagem = '') and (Codigo <> 0) then
    Mensagem := 'Falha ao executar a configuração (código ' + IntToStr(Codigo) + ').';
  Result := Codigo;
end;

function NextButtonClick(CurPageID: Integer): Boolean;
var
  Erro, Mensagem: String;
begin
  Result := True;
  if (CurPageID <> PaginaSenhas.ID) or not EhServidor then Exit;

  if not SenhaValida(PaginaSenhas.Values[0], 'root', Erro) or
     not SenhaValida(PaginaSenhas.Values[2], 'usuário livrocaixa', Erro) then
  begin
    MsgBox(Erro, mbError, MB_OK);
    Result := False;
    Exit;
  end;
  if (not MySqlExiste) and (PaginaSenhas.Values[0] <> PaginaSenhas.Values[1]) then
  begin
    MsgBox('A confirmação da senha do root não confere.', mbError, MB_OK);
    Result := False;
    Exit;
  end;
  if PaginaSenhas.Values[2] <> PaginaSenhas.Values[3] then
  begin
    MsgBox('A confirmação da senha do usuário livrocaixa não confere.', mbError, MB_OK);
    Result := False;
    Exit;
  end;

  { Confere as senhas no MySQL existente antes de instalar qualquer coisa }
  if MySqlExiste then
  begin
    WizardForm.NextButton.Enabled := False;
    try
      ExtractTemporaryFile('configurar-servidor.ps1');
      if ExecutarConfiguracao(ExpandConstant('{tmp}\configurar-servidor.ps1'), 'Verificar', '', SW_HIDE, Mensagem) <> 0 then
      begin
        MsgBox(Mensagem, mbError, MB_OK);
        Result := False;
      end;
    finally
      WizardForm.NextButton.Enabled := True;
    end;
  end;
end;

function UpdateReadyMemo(Space, NewLine, MemoUserInfoInfo, MemoDirInfo, MemoTypeInfo, MemoComponentsInfo,
  MemoGroupInfo, MemoTasksInfo: String): String;
begin
  Result := MemoDirInfo + NewLine + NewLine;
  if EhServidor then
  begin
    Result := Result + 'Tipo: SERVIDOR' + NewLine;
    if MySqlExiste then Result := Result + Space + 'Usar o MySQL já instalado nesta máquina' + NewLine
    else Result := Result + Space + 'Baixar e instalar o MySQL 8.4 (cerca de 280 MB)' + NewLine;
    Result := Result + Space + 'Criar o banco livro_caixa (se ainda não existir; um banco existente não é alterado)' + NewLine +
              Space + 'Criar o usuário livrocaixa e liberar a porta 3306 para a rede local' + NewLine +
              Space + 'Backup diário no Google Drive: configurado ao final (atalho no menu Iniciar)' + NewLine;
  end
  else
    Result := Result + 'Tipo: CLIENTE (somente o programa)' + NewLine;
  if MemoTasksInfo <> '' then Result := Result + NewLine + MemoTasksInfo;
end;

procedure CurStepChanged(CurStep: TSetupStep);
var
  Mensagem: String;
begin
  if (CurStep <> ssPostInstall) or not EhServidor then Exit;
  WizardForm.StatusLabel.Caption := 'Configurando o servidor (MySQL e banco de dados). Isto pode levar alguns minutos...';
  WizardForm.FilenameLabel.Caption := 'Acompanhe o andamento na janela do PowerShell que foi aberta.';
  if ExecutarConfiguracao(ExpandConstant('{app}\banco\configurar-servidor.ps1'), 'Configurar',
       ' -Schema "' + ExpandConstant('{app}\banco\schema_completo.sql') + '"', SW_SHOWNORMAL_, Mensagem) = 0 then
    ResumoServidor := Mensagem
  else
  begin
    FalhaServidor := True;
    ResumoServidor := Mensagem;
    MsgBox('O programa foi instalado, mas a configuração do servidor não terminou:' + #13#10#13#10 + Mensagem + #13#10#13#10 +
           'Corrija o problema e execute "Livro Caixa - Configurar servidor (MySQL)" no menu Iniciar.' + #13#10 +
           'Registro detalhado: ' + ExpandConstant('{commonappdata}\LivroCaixa\instalacao-servidor.log'),
           mbError, MB_OK);
  end;
end;

procedure CurPageChanged(CurPageID: Integer);
begin
  if (CurPageID = wpFinished) and EhServidor and (ResumoServidor <> '') then
  begin
    if FalhaServidor then
      WizardForm.FinishedLabel.Caption := 'O Livro Caixa foi instalado, mas a configuração do servidor precisa ser concluída ' +
        '(menu Iniciar > "Livro Caixa - Configurar servidor (MySQL)").'
    else
      WizardForm.FinishedLabel.Caption := ResumoServidor;
  end;
end;
