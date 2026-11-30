<#
  Livro Caixa - restaura um backup do banco (executar no SERVIDOR, como administrador).

  Aceita o .zip gerado pelo backup diário (pasta local C:\ProgramData\LivroCaixa\backup\arquivos ou baixado do
  Google Drive) ou o .sql de dentro dele. Antes de restaurar, guarda uma cópia do banco atual em
  C:\ProgramData\LivroCaixa\backup\antes-de-restaurar. Precisa da senha do root do MySQL.

  Servidor novo: instale o Livro Caixa como SERVIDOR primeiro (cria o MySQL, o banco e o usuário) e depois restaure.
#>
param([string]$Arquivo = '')

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

$admin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole(
        [Security.Principal.WindowsBuiltInRole]::Administrator)
if (-not $admin) {
    $a = @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', "`"$PSCommandPath`"")
    if ($Arquivo) { $a += '-Arquivo', "`"$Arquivo`"" }
    Start-Process powershell.exe -Verb RunAs -ArgumentList $a
    exit 0
}

. (Join-Path $PSScriptRoot 'backup-comum.ps1')
function Wait-Fechar { Write-Host ''; Read-Host 'Pressione Enter para fechar' | Out-Null }

function Invoke-MySqlRoot([object]$mysql, [string]$porta, [string]$senha, [string]$comando) {
    $env:MYSQL_PWD = $senha
    try {
        $ErrorActionPreference = 'Continue'
        $saida = & $mysql.Cliente --user=root --host=127.0.0.1 "--port=$porta" --protocol=TCP --default-character-set=utf8mb4 `
            --batch --skip-column-names "--execute=$comando" 2>&1
        $codigo = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = 'Stop'
        Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue
    }
    return [pscustomobject]@{ Ok = ($codigo -eq 0); Saida = (($saida | ForEach-Object { "$_" }) -join "`n").Trim() }
}

$tmp = Join-Path $PastaBackup ('restaurar-' + [guid]::NewGuid().ToString('N').Substring(0, 8))
try {
    Write-Host '=== Livro Caixa: restaurar backup do banco de dados ===' -ForegroundColor Cyan
    $db = Read-ConexaoBanco
    $mysql = Find-MySql
    if (-not $mysql) { throw 'MySQL não encontrado nesta máquina. A restauração é feita no SERVIDOR.' }
    if ((Get-Service $mysql.Servico).Status -ne 'Running') { Start-Service $mysql.Servico }
    Protect-PastaBackup

    if (-not $Arquivo) {
        Add-Type -AssemblyName System.Windows.Forms
        $dlg = New-Object System.Windows.Forms.OpenFileDialog
        $dlg.Title = 'Escolha o backup do Livro Caixa a restaurar'
        $dlg.Filter = 'Backup do Livro Caixa (*.zip;*.sql)|*.zip;*.sql'
        $dlg.InitialDirectory = $PastaArquivos
        if ($dlg.ShowDialog() -ne 'OK') { throw 'Nenhum arquivo escolhido.' }
        $Arquivo = $dlg.FileName
    }
    if (-not (Test-Path $Arquivo)) { throw "Arquivo não encontrado: $Arquivo" }

    # Extrai e confere o arquivo
    New-Item -ItemType Directory -Force $tmp | Out-Null
    if ($Arquivo -match '\.zip$') {
        Expand-Archive -Path $Arquivo -DestinationPath $tmp -Force
        $sqls = @(Get-ChildItem $tmp -Filter *.sql -Recurse)
        if ($sqls.Count -ne 1) { throw 'O .zip deve conter exatamente um arquivo .sql (backup do Livro Caixa).' }
        $sql = $sqls[0].FullName
    } else {
        $sql = Join-Path $tmp 'backup.sql'
        Copy-Item $Arquivo $sql
    }
    $cabecalho = (Get-Content $sql -TotalCount 40 -Encoding UTF8) -join "`n"
    if ($cabecalho -notmatch 'MySQL dump') { throw 'O arquivo não é um backup gerado pelo mysqldump.' }
    if (-not (Test-DumpCompleto $sql)) { throw 'O backup está incompleto (o arquivo foi cortado). Escolha outro.' }
    $linhaBanco = Select-String -Path $sql -Pattern 'CREATE DATABASE .*?`([A-Za-z0-9_]+)`' -List | Select-Object -First 1
    if (-not $linhaBanco) { throw 'O backup não contém o banco completo (CREATE DATABASE). Use os backups gerados pelo Livro Caixa.' }
    $bancoBackup = $linhaBanco.Matches[0].Groups[1].Value
    if ($bancoBackup -ne $db.Banco) {
        throw "O backup é do banco '$bancoBackup', mas este servidor usa '$($db.Banco)'."
    }

    $data = Get-DataBackup ([IO.Path]::GetFileName($Arquivo)) $db.Banco
    Write-Host ''
    Write-Host "Arquivo: $Arquivo"
    if ($data) { Write-Host ("Backup de: {0:dd/MM/yyyy HH:mm}" -f $data) }
    Write-Host "Banco:   $bancoBackup (MySQL serviço $($mysql.Servico))"
    Write-Host ''
    Write-Host 'ATENÇÃO: todos os dados ATUAIS do banco serão substituídos pelos do backup.' -ForegroundColor Yellow
    Write-Host 'Feche o Livro Caixa em TODAS as máquinas antes de continuar.' -ForegroundColor Yellow
    Write-Host '(Uma cópia do banco atual será guardada antes, para desfazer se necessário.)'
    Write-Host ''

    $seg = Read-Host -AsSecureString 'Senha do root do MySQL'
    $senhaRoot = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($seg))
    $porta = $db.Porta
    if (-not (Invoke-MySqlRoot $mysql $porta $senhaRoot 'SELECT 1;').Ok) { throw 'Senha do root incorreta.' }
    if ((Read-Host 'Digite RESTAURAR para confirmar') -cne 'RESTAURAR') { throw 'Restauração cancelada. Nada foi alterado.' }

    # Cópia de segurança do banco atual
    $existe = (Invoke-MySqlRoot $mysql $porta $senhaRoot "SELECT COUNT(*) FROM information_schema.SCHEMATA WHERE SCHEMA_NAME='$($db.Banco)';").Saida -ne '0'
    if ($existe) {
        $pastaAntes = Join-Path $PastaBackup 'antes-de-restaurar'
        New-Item -ItemType Directory -Force $pastaAntes | Out-Null
        $nomeAntes = '{0}_antes-de-restaurar_{1:yyyy-MM-dd_HH-mm-ss}' -f $db.Banco, (Get-Date)
        $sqlAntes = Join-Path $tmp "$nomeAntes.sql"
        Write-Host 'Guardando uma cópia do banco atual...'
        Invoke-MySqlDump $mysql '127.0.0.1' $porta 'root' $senhaRoot $db.Banco $sqlAntes
        Compress-Archive -Path $sqlAntes -DestinationPath (Join-Path $pastaAntes "$nomeAntes.zip") -Force
        Remove-Item -Force $sqlAntes
        Write-Host "Cópia do banco atual: $(Join-Path $pastaAntes "$nomeAntes.zip")"
    }

    Write-Host 'Restaurando... (não feche esta janela)'
    $r = Invoke-MySqlRoot $mysql $porta $senhaRoot "source $($sql.Replace('\', '/'))"
    if (-not $r.Ok) { throw "O MySQL recusou a restauração: $($r.Saida)" }
    $func = Invoke-MySqlRoot $mysql $porta $senhaRoot "SELECT COUNT(*) FROM ``$($db.Banco)``.Funcionario;"
    if (-not $func.Ok) { throw "Restaurado, mas a conferência falhou: $($func.Saida)" }

    Write-Host ''
    Write-Host "Backup restaurado com sucesso ($($func.Saida) funcionário(s) no banco)." -ForegroundColor Green
    Write-Host 'O Livro Caixa já pode ser aberto nas máquinas.'
    Wait-Fechar
    exit 0
} catch {
    Write-Host ''
    Write-Host "ERRO: $($_.Exception.Message)" -ForegroundColor Red
    Wait-Fechar
    exit 1
} finally {
    if (Test-Path $tmp) { Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue }
}
