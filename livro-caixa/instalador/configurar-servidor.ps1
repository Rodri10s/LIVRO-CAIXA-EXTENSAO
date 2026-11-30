<#
  Livro Caixa - prepara a máquina SERVIDOR.

  1. Usa o MySQL já instalado (qualquer serviço mysqld) ou, se não houver, baixa e instala o MySQL 8.4 LTS
     como serviço do Windows (com o Visual C++ necessário), definindo a senha do root.
  2. Cria o banco livro_caixa com o schema_completo.sql (se ele já existir, NÃO é alterado).
  3. Cria o usuário 'livrocaixa' (localhost e rede) só com SELECT/INSERT/UPDATE/DELETE no livro_caixa.
  4. Libera a porta 3306 no Firewall do Windows (somente para a rede local).
  5. Grava C:\ProgramData\LivroCaixa\db.properties para o próprio servidor.

  É chamado pelo instalador (opção "Servidor"), mas também pode ser executado à mão, como administrador:
      powershell -ExecutionPolicy Bypass -File "C:\Program Files\Livro Caixa\banco\configurar-servidor.ps1"
  Sem -ArquivoSenhas, as senhas são perguntadas na tela.

  Códigos de saída: 0 ok | 10 senha do root incorreta | 11 usuário livrocaixa existe com outra senha
                    | 12 senha inválida | 20 falha no download | 21 porta 3306 ocupada | 30 outro erro
#>
param(
    [ValidateSet('Configurar', 'Verificar')]
    [string]$Modo = 'Configurar',
    [string]$ArquivoSenhas = '',      # arquivo temporário com linhas root=... e app=... (é apagado ao ler)
    [string]$ArquivoResultado = '',   # mensagem final para o instalador mostrar
    [string]$Schema = '',
    # Os parâmetros abaixo existem para testes; na instalação ficam com o padrão.
    [string]$Banco = 'livro_caixa',
    [string]$UsuarioApp = 'livrocaixa',
    [string]$PastaConfig = (Join-Path $env:ProgramData 'LivroCaixa'),
    [switch]$SemFirewall
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

# Execução manual sem ser administrador: reabre o script pedindo elevação (instalar serviço, firewall, ProgramData).
$admin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole(
        [Security.Principal.WindowsBuiltInRole]::Administrator)
if (-not $admin) {
    if ($ArquivoSenhas) { Write-Error 'Execute como administrador.'; exit 30 }
    Start-Process powershell.exe -Verb RunAs -ArgumentList '-NoProfile', '-ExecutionPolicy', 'Bypass', '-NoExit',
            '-File', "`"$PSCommandPath`"", '-Modo', $Modo
    exit 0
}

# --------------------------------------------------------------------------- versão do MySQL a instalar
$MysqlVersao = '8.4.11'
$MysqlZip = "mysql-$MysqlVersao-winx64.zip"
$MysqlUrls = @(
    "https://cdn.mysql.com/Downloads/MySQL-8.4/$MysqlZip",
    "https://downloads.mysql.com/archives/get/p/23/file/$MysqlZip"
)
$MysqlSha256 = 'A492371D687D2BAB088B0062581144A0044B8964BAEFDF4FAA579292B423D25C'
$MysqlServico = 'MySQL84'
$MysqlBase = Join-Path $env:ProgramFiles 'MySQL\MySQL Server 8.4'
$MysqlDados = Join-Path $env:ProgramData 'MySQL\MySQL Server 8.4'
$VcRedistUrl = 'https://aka.ms/vs/17/release/vc_redist.x64.exe'

if ($Banco -notmatch '^[A-Za-z0-9_]+$' -or $UsuarioApp -notmatch '^[A-Za-z0-9_]+$') { throw 'Banco/usuário inválido.' }
$Porta = 3306
$Log = Join-Path $PastaConfig 'instalacao-servidor.log'
if (-not $Schema) { $Schema = Join-Path $PSScriptRoot 'schema_completo.sql' }

New-Item -ItemType Directory -Force $PastaConfig | Out-Null

function Write-Etapa([string]$texto) {
    $linha = "[{0:HH:mm:ss}] {1}" -f (Get-Date), $texto
    Write-Host $linha
    Add-Content -Path $Log -Value $linha -Encoding UTF8
}

class FalhaInstalacao : System.Exception {
    [int]$Codigo
    FalhaInstalacao([string]$mensagem, [int]$codigo) : base($mensagem) { $this.Codigo = $codigo }
}

function Stop-Falha([string]$mensagem, [int]$codigo = 30) { throw [FalhaInstalacao]::new($mensagem, $codigo) }

function Set-Resultado([string]$texto) {
    # Codificação ANSI do Windows: é a que o instalador (Inno Setup) lê sem estragar os acentos.
    if ($ArquivoResultado) { [IO.File]::WriteAllText($ArquivoResultado, $texto, [Text.Encoding]::Default) }
}

# --------------------------------------------------------------------------- senhas
function Test-SenhaValida([string]$senha, [string]$nome) {
    if ([string]::IsNullOrEmpty($senha) -or $senha.Length -lt 6) { Stop-Falha "A senha do $nome deve ter pelo menos 6 caracteres." 12 }
    if ($senha -notmatch '^[\x21-\x7E]+$') {
        Stop-Falha "A senha do $nome deve usar apenas letras sem acento, números e símbolos (sem espaços)." 12
    }
}

function Read-Senhas {
    if ($ArquivoSenhas) {
        $linhas = [IO.File]::ReadAllLines($ArquivoSenhas, [Text.Encoding]::UTF8)
        Remove-Item -Force $ArquivoSenhas -ErrorAction SilentlyContinue
        $s = @{}
        foreach ($l in $linhas) { $i = $l.IndexOf('='); if ($i -gt 0) { $s[$l.Substring(0, $i)] = $l.Substring($i + 1) } }
        return $s
    }
    function Read-Oculta([string]$p) {
        $seg = Read-Host -AsSecureString $p
        [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($seg))
    }
    return @{ root = (Read-Oculta 'Senha do root do MySQL (atual, ou a nova se o MySQL ainda não existir)');
              app  = (Read-Oculta "Senha do usuário '$UsuarioApp' do sistema") }
}

# --------------------------------------------------------------------------- MySQL: localizar
function Find-MySql {
    $servicos = Get-CimInstance Win32_Service | Where-Object { $_.PathName -match 'mysqld(\.exe)?' }
    if (-not $servicos) { return $null }
    $s = ($servicos | Where-Object State -eq 'Running' | Select-Object -First 1)
    if (-not $s) { $s = $servicos | Select-Object -First 1 }
    $exe = if ($s.PathName -match '^"([^"]+)"') { $Matches[1] } else { ($s.PathName -split ' ')[0] }
    $bin = Split-Path $exe -Parent
    return [pscustomobject]@{ Servico = $s.Name; Bin = $bin; Cliente = (Join-Path $bin 'mysql.exe') }
}

function Invoke-Sql([object]$mysql, [string]$usuario, [string]$senha, [string]$sql, [switch]$SemErro) {
    # O SQL vai num arquivo (evita problemas de aspas na linha de comando); a senha vai por variável de ambiente.
    $arq = Join-Path $env:TEMP ("lc-" + [guid]::NewGuid().ToString('N') + '.sql')
    [IO.File]::WriteAllText($arq, $sql, (New-Object Text.UTF8Encoding $false))
    $env:MYSQL_PWD = $senha
    try {
        $ErrorActionPreference = 'Continue'
        $saida = & $mysql.Cliente "--user=$usuario" --host=127.0.0.1 "--port=$Porta" --protocol=TCP `
            --default-character-set=utf8mb4 --batch --skip-column-names "--execute=source $($arq.Replace('\','/'))" 2>&1
        $codigo = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = 'Stop'
        Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue
        Remove-Item -Force $arq -ErrorAction SilentlyContinue
    }
    $texto = ($saida | ForEach-Object { "$_" }) -join "`n"
    if ($codigo -ne 0 -and -not $SemErro) { Stop-Falha "Erro do MySQL: $texto" }
    return [pscustomobject]@{ Ok = ($codigo -eq 0); Saida = $texto.Trim() }
}

function Test-Login([object]$mysql, [string]$usuario, [string]$senha) {
    (Invoke-Sql $mysql $usuario $senha 'SELECT 1;' -SemErro).Ok
}

function Wait-MySql([object]$mysql, [int]$segundos = 90) {
    $admin = Join-Path $mysql.Bin 'mysqladmin.exe'
    for ($i = 0; $i -lt $segundos; $i++) {
        $ErrorActionPreference = 'Continue'
        & $admin --host=127.0.0.1 "--port=$Porta" --protocol=TCP --user=root ping 2>&1 | Out-Null
        $ok = ($LASTEXITCODE -eq 0)
        $ErrorActionPreference = 'Stop'
        # "ping" responde mesmo sem senha certa (Access denied conta como servidor no ar)
        if ($ok -or (Test-NetConnection -ComputerName 127.0.0.1 -Port $Porta -InformationLevel Quiet -WarningAction SilentlyContinue)) { return }
        Start-Sleep -Seconds 1
    }
    Stop-Falha "O MySQL não respondeu na porta $Porta após $segundos segundos."
}

function Sql-Texto([string]$s) { "'" + $s.Replace('\', '\\').Replace("'", "''") + "'" }

# --------------------------------------------------------------------------- MySQL: instalar
function Install-VcRedist {
    $chave = 'HKLM:\SOFTWARE\Microsoft\VisualStudio\14.0\VC\Runtimes\X64'
    $vc = Get-ItemProperty $chave -ErrorAction SilentlyContinue
    if ($vc -and $vc.Installed -eq 1 -and $vc.Minor -ge 30) { Write-Etapa "Visual C++ já instalado ($($vc.Version))."; return }
    Write-Etapa 'Baixando o Visual C++ Redistributable (necessário para o MySQL)...'
    $exe = Join-Path $env:TEMP 'vc_redist.x64.exe'
    & curl.exe -L --fail --progress-bar -o $exe $VcRedistUrl
    if ($LASTEXITCODE -ne 0) { Stop-Falha 'Não foi possível baixar o Visual C++ Redistributable. Verifique a internet.' 20 }
    $assinatura = Get-AuthenticodeSignature $exe
    if ($assinatura.Status -ne 'Valid' -or $assinatura.SignerCertificate.Subject -notmatch 'Microsoft') {
        Stop-Falha 'O instalador do Visual C++ baixado não tem assinatura válida da Microsoft.'
    }
    Write-Etapa 'Instalando o Visual C++ Redistributable...'
    $p = Start-Process $exe -ArgumentList '/install', '/quiet', '/norestart' -Wait -PassThru
    if ($p.ExitCode -notin 0, 1638, 3010) { Stop-Falha "Falha ao instalar o Visual C++ (código $($p.ExitCode))." }
}

function Install-MySql([string]$senhaRoot) {
    if (Get-NetTCPConnection -LocalPort $Porta -State Listen -ErrorAction SilentlyContinue) {
        Stop-Falha "A porta $Porta já está em uso por outro programa. Libere-a ou instale o MySQL manualmente." 21
    }
    Install-VcRedist

    $zip = Join-Path $env:TEMP $MysqlZip
    $baixado = $false
    foreach ($url in $MysqlUrls) {
        Write-Etapa "Baixando o MySQL $MysqlVersao (cerca de 250 MB)... $url"
        & curl.exe -L --fail --progress-bar --retry 2 -o $zip $url
        if ($LASTEXITCODE -eq 0) { $baixado = $true; break }
    }
    if (-not $baixado) { Stop-Falha 'Não foi possível baixar o MySQL. Verifique a conexão com a internet e tente de novo.' 20 }
    $hash = (Get-FileHash $zip -Algorithm SHA256).Hash
    if ($hash -ne $MysqlSha256) {
        Remove-Item -Force $zip
        Stop-Falha "O arquivo do MySQL baixado está corrompido ou foi alterado (SHA-256 $hash). Tente de novo." 20
    }

    Write-Etapa "Extraindo o MySQL para $MysqlBase..."
    $tmp = Join-Path $env:TEMP 'lc-mysql-extrair'
    if (Test-Path $tmp) { Remove-Item -Recurse -Force $tmp }
    New-Item -ItemType Directory -Force $tmp | Out-Null
    & tar.exe -xf $zip -C $tmp
    if ($LASTEXITCODE -ne 0) { Stop-Falha 'Falha ao extrair o MySQL.' }
    New-Item -ItemType Directory -Force (Split-Path $MysqlBase) | Out-Null
    if (Test-Path $MysqlBase) { Stop-Falha "A pasta $MysqlBase já existe, mas nenhum serviço MySQL foi encontrado. Remova-a e tente de novo." }
    Move-Item (Join-Path $tmp "mysql-$MysqlVersao-winx64") $MysqlBase
    Remove-Item -Recurse -Force $tmp, $zip -ErrorAction SilentlyContinue

    $dados = Join-Path $MysqlDados 'Data'
    New-Item -ItemType Directory -Force $MysqlDados | Out-Null
    $ini = Join-Path $MysqlDados 'my.ini'
    @"
[mysqld]
basedir="$($MysqlBase.Replace('\','/'))"
datadir="$($dados.Replace('\','/'))"
port=$Porta
bind-address=0.0.0.0
character-set-server=utf8mb4
collation-server=utf8mb4_0900_ai_ci
max_connections=151

[client]
port=$Porta
default-character-set=utf8mb4
"@ | Set-Content -Path $ini -Encoding Ascii

    $mysqld = Join-Path $MysqlBase 'bin\mysqld.exe'
    Write-Etapa 'Inicializando o banco de dados do MySQL...'
    $ErrorActionPreference = 'Continue'
    & $mysqld "--defaults-file=$ini" --initialize-insecure --console 2>&1 | ForEach-Object { Add-Content $Log "  $_" }
    $codigo = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    if ($codigo -ne 0) { Stop-Falha "Falha ao inicializar o MySQL (veja $Log)." }

    Write-Etapa "Registrando o serviço $MysqlServico (inicia com o Windows)..."
    $ErrorActionPreference = 'Continue'
    & $mysqld --install $MysqlServico "--defaults-file=$ini" 2>&1 | ForEach-Object { Add-Content $Log "  $_" }
    $codigo = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    if ($codigo -ne 0) { Stop-Falha 'Falha ao registrar o serviço do MySQL.' }
    Start-Service $MysqlServico

    $mysql = [pscustomobject]@{ Servico = $MysqlServico; Bin = (Join-Path $MysqlBase 'bin'); Cliente = (Join-Path $MysqlBase 'bin\mysql.exe') }
    Wait-MySql $mysql
    Write-Etapa 'Definindo a senha do root...'
    Invoke-Sql $mysql 'root' '' "ALTER USER 'root'@'localhost' IDENTIFIED BY $(Sql-Texto $senhaRoot);" | Out-Null
    return $mysql
}

# --------------------------------------------------------------------------- execução
try {
    Write-Etapa "=== Livro Caixa: configuração do servidor ($Modo) ==="
    $senhas = Read-Senhas
    Test-SenhaValida $senhas.root 'root'
    Test-SenhaValida $senhas.app "usuário $UsuarioApp"

    $mysql = Find-MySql
    if ($mysql) {
        Write-Etapa "MySQL encontrado: serviço $($mysql.Servico) em $($mysql.Bin)."
        if ((Get-Service $mysql.Servico).Status -ne 'Running') {
            if ($Modo -eq 'Configurar') { Write-Etapa 'Iniciando o serviço do MySQL...'; Start-Service $mysql.Servico }
            else { Start-Service $mysql.Servico }
        }
        Wait-MySql $mysql 30
        if (-not (Test-Login $mysql 'root' $senhas.root)) { Stop-Falha 'A senha do root do MySQL está incorreta.' 10 }
        $existeApp = (Invoke-Sql $mysql 'root' $senhas.root "SELECT COUNT(*) FROM mysql.user WHERE user='$UsuarioApp';").Saida -ne '0'
        if ($existeApp -and -not (Test-Login $mysql $UsuarioApp $senhas.app)) {
            Stop-Falha "O usuário '$UsuarioApp' já existe no MySQL com outra senha. Informe a senha atual dele (as outras máquinas já usam essa senha)." 11
        }
    } elseif ($Modo -eq 'Verificar') {
        Write-Etapa 'MySQL não encontrado: será baixado e instalado.'
    }

    if ($Modo -eq 'Verificar') {
        Write-Etapa 'Verificação concluída.'
        Set-Resultado 'ok'
        exit 0
    }

    if (-not $mysql) { $mysql = Install-MySql $senhas.root }
    $versao = (Invoke-Sql $mysql 'root' $senhas.root 'SELECT VERSION();').Saida
    Write-Etapa "MySQL $versao pronto."

    # Banco
    $existeBanco = (Invoke-Sql $mysql 'root' $senhas.root "SELECT COUNT(*) FROM information_schema.SCHEMATA WHERE SCHEMA_NAME='$Banco';").Saida -ne '0'
    if ($existeBanco) {
        Write-Etapa "O banco $Banco já existe: mantido como está (nenhum dado foi alterado)."
        $notaBanco = "O banco $Banco já existia e foi mantido."
    } else {
        if (-not (Test-Path $Schema)) { Stop-Falha "Script do banco não encontrado: $Schema" }
        Write-Etapa "Criando o banco $Banco (schema_completo.sql)..."
        $sqlBanco = Get-Content $Schema -Raw -Encoding UTF8
        if ($Banco -ne 'livro_caixa') { $sqlBanco = $sqlBanco -replace '(?m)^(CREATE DATABASE|USE)\s+livro_caixa\b', "`$1 $Banco" }
        Invoke-Sql $mysql 'root' $senhas.root $sqlBanco | Out-Null
        $notaBanco = "Banco $Banco criado. Acesso inicial: Administrador / admin123 (troque no primeiro acesso)."
    }

    # Usuário do sistema
    Write-Etapa "Configurando o usuário '$UsuarioApp' (acesso só ao banco $Banco)..."
    $senhaSql = Sql-Texto $senhas.app
    Invoke-Sql $mysql 'root' $senhas.root @"
CREATE USER IF NOT EXISTS '$UsuarioApp'@'localhost' IDENTIFIED BY $senhaSql;
CREATE USER IF NOT EXISTS '$UsuarioApp'@'%' IDENTIFIED BY $senhaSql;
GRANT SELECT, INSERT, UPDATE, DELETE ON ``$Banco``.* TO '$UsuarioApp'@'localhost';
GRANT SELECT, INSERT, UPDATE, DELETE ON ``$Banco``.* TO '$UsuarioApp'@'%';
"@ | Out-Null
    if (-not (Test-Login $mysql $UsuarioApp $senhas.app)) { Stop-Falha "O usuário '$UsuarioApp' foi criado, mas não conseguiu entrar no MySQL." }

    # Rede
    $bind = (Invoke-Sql $mysql 'root' $senhas.root 'SELECT @@bind_address;').Saida
    $notaRede = ''
    if ($bind -in '127.0.0.1', 'localhost', '::1') {
        $notaRede = "ATENÇÃO: este MySQL só aceita conexões da própria máquina (bind-address=$bind). Para as outras máquinas conectarem, altere bind-address para 0.0.0.0 no my.ini e reinicie o serviço $($mysql.Servico)."
        Write-Etapa $notaRede
    }
    $regra = 'Livro Caixa - MySQL (TCP 3306)'
    if (-not $SemFirewall -and -not (Get-NetFirewallRule -DisplayName $regra -ErrorAction SilentlyContinue)) {
        Write-Etapa 'Liberando a porta 3306 no Firewall do Windows (somente rede local)...'
        New-NetFirewallRule -DisplayName $regra -Direction Inbound -Protocol TCP -LocalPort $Porta -Action Allow `
            -RemoteAddress LocalSubnet -Profile Any | Out-Null
    }

    # Configuração do próprio servidor
    $props = Join-Path $PastaConfig 'db.properties'
    if (Test-Path $props) { Copy-Item $props "$props.anterior" -Force }
    $conteudo = @"
# Livro Caixa - conexao com o banco (gerado pela instalacao do servidor)
db.host=localhost
db.port=$Porta
db.name=$Banco
db.user=$UsuarioApp
db.password=$($senhas.app.Replace('\','\\'))
db.connectTimeoutMs=5000
"@
    [IO.File]::WriteAllText($props, $conteudo, (New-Object Text.UTF8Encoding $false))
    Write-Etapa "Configuração gravada em $props."

    $ips = (Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
            Where-Object { $_.IPAddress -notlike '127.*' -and $_.IPAddress -notlike '169.254.*' -and $_.PrefixOrigin -ne 'WellKnown' } |
            Select-Object -ExpandProperty IPAddress) -join ', '
    $resumo = @(
        "Servidor configurado (MySQL $versao).",
        $notaBanco,
        "Nas outras máquinas, use em 'Configurar conexão com o servidor':",
        "  Servidor: $ips   Porta: $Porta   Banco: $Banco   Usuário: $UsuarioApp",
        $notaRede
    ) | Where-Object { $_ }
    Write-Etapa 'Concluído.'
    Set-Resultado ($resumo -join "`r`n")
    exit 0
} catch [FalhaInstalacao] {
    Write-Etapa "ERRO: $($_.Exception.Message)"
    Set-Resultado $_.Exception.Message
    exit $_.Exception.Codigo
} catch {
    Write-Etapa "ERRO inesperado: $($_.Exception.Message)"
    Add-Content $Log ($_.ScriptStackTrace) -Encoding UTF8
    Set-Resultado "Erro inesperado: $($_.Exception.Message) (detalhes em $Log)"
    exit 30
}
