<#
  Livro Caixa - funções comuns do backup (usado por backup-banco.ps1, configurar-backup.ps1 e restaurar-backup.ps1).

  Nuvem: Google Drive de uma conta só para backups, acessada pela API com uma autorização (refresh token)
  dada uma única vez. Escopo drive.file: o sistema só enxerga os arquivos que ele mesmo criou nessa conta.
#>

$PastaConfig = Join-Path $env:ProgramData 'LivroCaixa'
$PastaBackup = Join-Path $PastaConfig 'backup'                  # acesso só de SYSTEM e Administradores
$PastaArquivos = Join-Path $PastaBackup 'arquivos'              # cópias locais
$ArquivoConfigBackup = Join-Path $PastaBackup 'backup.json'     # autorização do Google e retenção
$ArquivoStatus = Join-Path $PastaBackup 'ultimo-backup.txt'
$ArquivoDbProperties = Join-Path $PastaConfig 'db.properties'

$NomeTarefa = 'Livro Caixa - Backup diario'
$NomePastaNuvem = 'Livro Caixa - Backups'
$EscopoDrive = 'https://www.googleapis.com/auth/drive.file'
$UrlDrive = 'https://www.googleapis.com/drive/v3'
$UrlToken = 'https://oauth2.googleapis.com/token'

# O PowerShell 5.1 nem sempre oferece TLS 1.2 por padrão; o Google exige.
[Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12

# --------------------------------------------------------------------------- configuração
function Read-Propriedades([string]$arquivo) {
    # Formato .properties do Java (como o sistema grava): chave=valor, com escapes \\, \:, \uXXXX...
    $p = @{}
    foreach ($linha in [IO.File]::ReadAllLines($arquivo, [Text.Encoding]::UTF8)) {
        $l = $linha.TrimStart()
        if ($l -eq '' -or $l.StartsWith('#') -or $l.StartsWith('!')) { continue }
        $i = 0
        $chave = New-Object Text.StringBuilder
        while ($i -lt $l.Length) {
            $c = $l[$i]
            if ($c -eq '\' -and $i + 1 -lt $l.Length) { [void]$chave.Append($l[$i + 1]); $i += 2; continue }
            if ($c -eq '=' -or $c -eq ':' -or $c -eq ' ' -or $c -eq "`t") { break }
            [void]$chave.Append($c); $i++
        }
        while ($i -lt $l.Length -and ($l[$i] -eq ' ' -or $l[$i] -eq "`t")) { $i++ }
        if ($i -lt $l.Length -and ($l[$i] -eq '=' -or $l[$i] -eq ':')) { $i++ }
        while ($i -lt $l.Length -and ($l[$i] -eq ' ' -or $l[$i] -eq "`t")) { $i++ }
        $p[$chave.ToString()] = ConvertFrom-EscapeJava $l.Substring($i)
    }
    return $p
}

function ConvertFrom-EscapeJava([string]$s) {
    $r = New-Object Text.StringBuilder
    for ($i = 0; $i -lt $s.Length; $i++) {
        $c = $s[$i]
        if ($c -ne '\' -or $i + 1 -ge $s.Length) { [void]$r.Append($c); continue }
        $i++
        switch -CaseSensitive ($s[$i]) {
            't' { [void]$r.Append("`t") }
            'n' { [void]$r.Append("`n") }
            'r' { [void]$r.Append("`r") }
            'f' { [void]$r.Append("`f") }
            'u' {
                if ($i + 4 -lt $s.Length) {
                    [void]$r.Append([char][Convert]::ToInt32($s.Substring($i + 1, 4), 16)); $i += 4
                }
            }
            default { [void]$r.Append($s[$i]) }
        }
    }
    return $r.ToString()
}

function Read-ConexaoBanco([string]$arquivo = $ArquivoDbProperties) {
    if (-not (Test-Path $arquivo)) {
        throw "Configuração do banco não encontrada ($arquivo). O backup deve ser configurado na máquina SERVIDOR."
    }
    $p = Read-Propriedades $arquivo
    $c = [pscustomobject]@{
        Host    = if ($p['db.host']) { $p['db.host'] } else { 'localhost' }
        Porta   = if ($p['db.port']) { $p['db.port'] } else { '3306' }
        Banco   = $p['db.name']
        Usuario = $p['db.user']
        Senha   = $p['db.password']
    }
    if (-not $c.Banco -or -not $c.Usuario) { throw "db.name e db.user precisam estar preenchidos em $arquivo." }
    if ($c.Banco -notmatch '^[A-Za-z0-9_]+$') { throw "Nome de banco inválido em ${arquivo}: $($c.Banco)" }
    return $c
}

function Read-ConfigBackup {
    $padrao = [pscustomobject]@{ manterDias = 30; manterMeses = 12; manterLocalDias = 7; google = $null }
    if (-not (Test-Path $ArquivoConfigBackup)) { return $padrao }
    $cfg = Get-Content $ArquivoConfigBackup -Raw -Encoding UTF8 | ConvertFrom-Json
    foreach ($campo in 'manterDias', 'manterMeses', 'manterLocalDias') {
        if (-not $cfg.$campo) { $cfg | Add-Member -NotePropertyName $campo -NotePropertyValue $padrao.$campo -Force }
    }
    if (-not ($cfg.PSObject.Properties.Name -contains 'google')) { $cfg | Add-Member -NotePropertyName google -NotePropertyValue $null }
    return $cfg
}

function Save-ConfigBackup($cfg) {
    $tmp = "$ArquivoConfigBackup.tmp"
    [IO.File]::WriteAllText($tmp, ($cfg | ConvertTo-Json -Depth 5), (New-Object Text.UTF8Encoding $false))
    Move-Item -Force $tmp $ArquivoConfigBackup
}

function Protect-PastaBackup {
    # Backups têm dados de clientes e o backup.json dá acesso à nuvem: só SYSTEM e Administradores.
    New-Item -ItemType Directory -Force $PastaBackup, $PastaArquivos | Out-Null
    $ErrorActionPreference = 'Continue'
    & icacls.exe $PastaBackup /inheritance:r /grant:r '*S-1-5-18:(OI)(CI)F' '*S-1-5-32-544:(OI)(CI)F' /T /C /Q 2>&1 | Out-Null
    $codigo = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    if ($codigo -ne 0) { throw "Não foi possível restringir as permissões de $PastaBackup (icacls $codigo)." }
}

# --------------------------------------------------------------------------- MySQL
function Find-MySql {
    $servicos = Get-CimInstance Win32_Service | Where-Object { $_.PathName -match 'mysqld(\.exe)?' }
    if (-not $servicos) { return $null }
    $s = ($servicos | Where-Object State -eq 'Running' | Select-Object -First 1)
    if (-not $s) { $s = $servicos | Select-Object -First 1 }
    $exe = if ($s.PathName -match '^"([^"]+)"') { $Matches[1] } else { ($s.PathName -split ' ')[0] }
    $bin = Split-Path $exe -Parent
    return [pscustomobject]@{
        Servico = $s.Name; Bin = $bin
        Cliente = (Join-Path $bin 'mysql.exe'); Dump = (Join-Path $bin 'mysqldump.exe')
    }
}

function Invoke-MySqlDump([object]$mysql, [string]$hostDb, [string]$porta, [string]$usuario, [string]$senha,
                          [string]$banco, [string]$destinoSql) {
    # --single-transaction: cópia consistente sem travar o sistema (InnoDB), basta o privilégio SELECT.
    # A senha vai por variável de ambiente para não aparecer na lista de processos.
    $env:MYSQL_PWD = $senha
    try {
        $ErrorActionPreference = 'Continue'
        $saida = & $mysql.Dump "--user=$usuario" "--host=$hostDb" "--port=$porta" --protocol=TCP `
            --single-transaction --no-tablespaces --set-gtid-purged=OFF --hex-blob --default-character-set=utf8mb4 `
            "--result-file=$destinoSql" --databases $banco 2>&1
        $codigo = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = 'Stop'
        Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue
    }
    $texto = (($saida | ForEach-Object { "$_" }) -join ' ').Trim()
    if ($codigo -ne 0) { throw "mysqldump falhou (código $codigo): $texto" }
    if (-not (Test-DumpCompleto $destinoSql)) { throw 'O arquivo gerado pelo mysqldump está incompleto.' }
}

function Test-DumpCompleto([string]$arquivoSql) {
    # O mysqldump termina o arquivo com "-- Dump completed"; sem isso o dump foi interrompido.
    if (-not (Test-Path $arquivoSql) -or (Get-Item $arquivoSql).Length -lt 100) { return $false }
    $fs = [IO.File]::OpenRead($arquivoSql)
    try {
        $n = [Math]::Min(512, $fs.Length)
        [void]$fs.Seek(-$n, 'End')
        $buf = New-Object byte[] $n
        [void]$fs.Read($buf, 0, $n)
    } finally { $fs.Dispose() }
    return [Text.Encoding]::ASCII.GetString($buf) -match '-- Dump completed'
}

# --------------------------------------------------------------------------- retenção
function Get-DataBackup([string]$nome, [string]$banco) {
    $rx = '^' + [regex]::Escape($banco) + '_(\d{4}-\d{2}-\d{2})_(\d{2})-(\d{2})\.zip$'
    if ($nome -notmatch $rx) { return $null }
    return [datetime]::ParseExact("$($Matches[1]) $($Matches[2]):$($Matches[3])", 'yyyy-MM-dd HH:mm',
                                  [Globalization.CultureInfo]::InvariantCulture)
}

function Select-BackupsParaRemover([string[]]$nomes, [string]$banco, [datetime]$hoje, [int]$dias, [int]$meses) {
    # Mantém: tudo dos últimos $dias dias + o último backup de cada mês dos últimos $meses meses.
    # Arquivos com outro padrão de nome nunca são removidos.
    $itens = @(foreach ($n in $nomes) {
        $d = Get-DataBackup $n $banco
        if ($d) { [pscustomobject]@{ Nome = $n; Data = $d } }
    })
    $limiteDias = $hoje.Date.AddDays(-$dias)
    $limiteMeses = (New-Object DateTime $hoje.Year, $hoje.Month, 1).AddMonths(-$meses)
    $ultimoDoMes = @{}
    foreach ($i in $itens) {
        $k = $i.Data.ToString('yyyy-MM')
        if (-not $ultimoDoMes.ContainsKey($k) -or $i.Data -gt $ultimoDoMes[$k].Data) { $ultimoDoMes[$k] = $i }
    }
    foreach ($i in $itens) {
        if ($i.Data -ge $limiteDias) { continue }
        if ($i.Data -ge $limiteMeses -and $ultimoDoMes[$i.Data.ToString('yyyy-MM')].Nome -eq $i.Nome) { continue }
        $i.Nome
    }
}

# --------------------------------------------------------------------------- Google Drive
function Get-DetalheErro($erro) {
    if ($erro.ErrorDetails -and $erro.ErrorDetails.Message) { return $erro.ErrorDetails.Message }
    return $erro.Exception.Message
}

function Invoke-Google {
    param([string]$Metodo, [string]$Url, [string]$Token, $Corpo = $null, [hashtable]$Cabecalhos = @{},
          [string]$Arquivo = '', [string]$Tipo = 'application/json; charset=UTF-8', [switch]$Bruto)
    $cab = @{ Authorization = "Bearer $Token" }
    foreach ($k in $Cabecalhos.Keys) { $cab[$k] = $Cabecalhos[$k] }
    $p = @{ Method = $Metodo; Uri = $Url; Headers = $cab; UseBasicParsing = $true; TimeoutSec = 600 }
    if ($Arquivo) { $p.InFile = $Arquivo; $p.ContentType = $Tipo }
    elseif ($null -ne $Corpo) {
        $p.Body = [Text.Encoding]::UTF8.GetBytes((ConvertTo-Json -InputObject $Corpo -Depth 5 -Compress))
        $p.ContentType = $Tipo
    }
    for ($tentativa = 1; ; $tentativa++) {
        try {
            if ($Bruto) { return Invoke-WebRequest @p }
            return Invoke-RestMethod @p
        } catch {
            $status = 0
            if ($_.Exception.Response) { $status = [int]$_.Exception.Response.StatusCode }
            # Falha de rede, limite de uso ou erro temporário do Google: tenta de novo.
            if ($tentativa -lt 4 -and ($status -eq 0 -or $status -eq 429 -or $status -ge 500)) {
                Start-Sleep -Seconds (15 * $tentativa); continue
            }
            $e = New-Object Exception ("Google Drive ($Metodo, HTTP $status): " + (Get-DetalheErro $_))
            $e.Data['status'] = $status
            throw $e
        }
    }
}

function Get-TokenAcesso($google) {
    $corpo = @{ client_id = $google.clientId; client_secret = $google.clientSecret
                refresh_token = $google.refreshToken; grant_type = 'refresh_token' }
    for ($tentativa = 1; ; $tentativa++) {
        try {
            return (Invoke-RestMethod -Method Post -Uri $UrlToken -Body $corpo -UseBasicParsing -TimeoutSec 60).access_token
        } catch {
            $det = Get-DetalheErro $_
            if ($det -match 'invalid_grant') {
                throw ('A autorização do Google Drive expirou ou foi revogada. No servidor, execute ' +
                       '"Livro Caixa - Configurar backup (Google Drive)" e autorize de novo.')
            }
            if ($det -match 'invalid_client|unauthorized_client') {
                throw "Client ID / Client secret do Google não aceitos: $det"
            }
            if ($tentativa -ge 4) { throw "Não foi possível conectar ao Google: $det" }
            Start-Sleep -Seconds (15 * $tentativa)
        }
    }
}

function Get-ContaGoogle([string]$token) {
    return Invoke-Google GET "$UrlDrive/about?fields=user(emailAddress),storageQuota(limit,usage)" $token
}

function Get-PastaNuvem([string]$token, [string]$id) {
    if ($id) {
        try {
            $f = Invoke-Google GET "$UrlDrive/files/$($id)?fields=id,trashed" $token
            if (-not $f.trashed) { return $id }
        } catch { if ($_.Exception.Data['status'] -ne 404) { throw } }
    }
    $q = "name = '$NomePastaNuvem' and mimeType = 'application/vnd.google-apps.folder' and trashed = false"
    $r = Invoke-Google GET "$UrlDrive/files?q=$([uri]::EscapeDataString($q))&fields=files(id)&spaces=drive" $token
    if (@($r.files).Count -gt 0) { return @($r.files)[0].id }
    $f = Invoke-Google POST "$UrlDrive/files?fields=id" $token @{ name = $NomePastaNuvem; mimeType = 'application/vnd.google-apps.folder' }
    return $f.id
}

function Get-ArquivosNuvem([string]$token, [string]$pastaId) {
    $lista = @()
    $pagina = ''
    $q = [uri]::EscapeDataString("'$pastaId' in parents and trashed = false")
    do {
        $url = "$UrlDrive/files?q=$q&fields=nextPageToken,files(id,name,size)&pageSize=1000&spaces=drive"
        if ($pagina) { $url += '&pageToken=' + [uri]::EscapeDataString($pagina) }
        $r = Invoke-Google GET $url $token
        $lista += @($r.files)
        $pagina = $r.nextPageToken
    } while ($pagina)
    return $lista
}

function Send-ArquivoNuvem([string]$token, [string]$pastaId, [string]$arquivo) {
    # Upload "resumable": abre a sessão com os metadados e envia o arquivo; depois confere o MD5.
    $item = Get-Item $arquivo
    $ini = Invoke-Google POST "https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable" $token `
        @{ name = $item.Name; parents = @($pastaId) } `
        -Cabecalhos @{ 'X-Upload-Content-Type' = 'application/zip'; 'X-Upload-Content-Length' = "$($item.Length)" } -Bruto
    $sessao = $ini.Headers['Location']
    if (-not $sessao) { throw 'O Google não abriu a sessão de envio.' }
    $f = Invoke-Google PUT $sessao $token -Arquivo $arquivo -Tipo 'application/zip'
    $conf = Invoke-Google GET "$UrlDrive/files/$($f.id)?fields=id,size,md5Checksum" $token
    $md5 = (Get-FileHash $arquivo -Algorithm MD5).Hash.ToLowerInvariant()
    if ($conf.md5Checksum -ne $md5) {
        try { Remove-ArquivoNuvem $token $f.id } catch { }
        throw "O arquivo $($item.Name) chegou diferente no Google Drive (MD5); será reenviado no próximo backup."
    }
    return $f.id
}

function Remove-ArquivoNuvem([string]$token, [string]$id) {
    # Vai para a lixeira do Drive (some de lá sozinho após 30 dias).
    Invoke-Google PATCH "$UrlDrive/files/$($id)" $token @{ trashed = $true } | Out-Null
}

# --------------------------------------------------------------------------- autorização (feita uma vez)
function ConvertTo-Base64Url([byte[]]$bytes) {
    [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}

function New-TextoAleatorio([int]$bytes) {
    $b = New-Object byte[] $bytes
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($b) } finally { $rng.Dispose() }
    ConvertTo-Base64Url $b
}

function Open-NavegadorAnonimo([string]$url) {
    # Janela anônima: o login da conta de backup não fica salvo no navegador desta máquina.
    $edge = @("${env:ProgramFiles(x86)}\Microsoft\Edge\Application\msedge.exe",
              "$env:ProgramFiles\Microsoft\Edge\Application\msedge.exe") | Where-Object { Test-Path $_ } | Select-Object -First 1
    $chrome = @("$env:ProgramFiles\Google\Chrome\Application\chrome.exe",
                "${env:ProgramFiles(x86)}\Google\Chrome\Application\chrome.exe",
                "$env:LOCALAPPDATA\Google\Chrome\Application\chrome.exe") | Where-Object { Test-Path $_ } | Select-Object -First 1
    if ($edge) { Start-Process $edge -ArgumentList '--inprivate', "`"$url`"" }
    elseif ($chrome) { Start-Process $chrome -ArgumentList '--incognito', "`"$url`"" }
    else { Start-Process $url }
}

function ConvertFrom-QueryString([string]$q) {
    $r = @{}
    foreach ($par in $q.Split('&')) {
        if (-not $par) { continue }
        $i = $par.IndexOf('=')
        $k = if ($i -ge 0) { $par.Substring(0, $i) } else { $par }
        $v = if ($i -ge 0) { $par.Substring($i + 1) } else { '' }
        $r[[uri]::UnescapeDataString($k.Replace('+', ' '))] = [uri]::UnescapeDataString($v.Replace('+', ' '))
    }
    return $r
}

function Wait-RetornoGoogle([Net.Sockets.TcpListener]$escuta, [string]$estado, [int]$segundos) {
    # Recebe o redirecionamento do Google em http://127.0.0.1:<porta>/?code=...
    $limite = (Get-Date).AddSeconds($segundos)
    while ((Get-Date) -lt $limite) {
        if (-not $escuta.Pending()) { Start-Sleep -Milliseconds 300; continue }
        $cliente = $escuta.AcceptTcpClient()
        try {
            $fluxo = $cliente.GetStream()
            $fluxo.ReadTimeout = 5000
            $leitor = New-Object IO.StreamReader($fluxo, [Text.Encoding]::ASCII, $false, 4096, $true)
            try { $linha = $leitor.ReadLine() } catch { continue }   # conexão antecipada do navegador, sem pedido
            if ($linha -notmatch '^GET\s+(\S+)\s') { continue }
            $alvo = $Matches[1]
            $qs = if ($alvo.Contains('?')) { ConvertFrom-QueryString $alvo.Substring($alvo.IndexOf('?') + 1) } else { @{} }
            $valido = $qs.ContainsKey('code') -and $qs['state'] -eq $estado
            if (-not $valido -and -not $qs.ContainsKey('error')) {
                $resp = [Text.Encoding]::ASCII.GetBytes("HTTP/1.1 404 Not Found`r`nContent-Length: 0`r`nConnection: close`r`n`r`n")
                $fluxo.Write($resp, 0, $resp.Length); continue
            }
            $msg = if ($valido) { 'Autorização concluída. Pode fechar esta janela e voltar para a janela do PowerShell.' }
                   else { 'A autorização NÃO foi concluída. Volte para a janela do PowerShell.' }
            $html = [Text.Encoding]::UTF8.GetBytes(
                "<!doctype html><meta charset=utf-8><title>Livro Caixa</title><body style='font-family:Segoe UI,sans-serif;padding:40px'><h2>Livro Caixa - backup</h2><p>$msg</p>")
            $cab = [Text.Encoding]::ASCII.GetBytes(
                "HTTP/1.1 200 OK`r`nContent-Type: text/html; charset=utf-8`r`nContent-Length: $($html.Length)`r`nConnection: close`r`n`r`n")
            $fluxo.Write($cab, 0, $cab.Length); $fluxo.Write($html, 0, $html.Length); $fluxo.Flush()
            if ($qs.ContainsKey('error')) { throw "O Google não concluiu a autorização: $($qs['error'])" }
            return $qs['code']
        } finally { $cliente.Close() }
    }
    throw 'Tempo esgotado esperando a autorização no navegador (10 minutos).'
}

function Request-AutorizacaoGoogle {
    Write-Host ''
    Write-Host 'Informe as credenciais do projeto criado no Google Cloud com a CONTA DE BACKUP' -ForegroundColor Cyan
    Write-Host '(passo a passo em LEIA-ME-BACKUP.txt, na pasta banco do Livro Caixa).'
    $clientId = (Read-Host 'Client ID').Trim()
    if ($clientId -notmatch '^[\w-]+\.apps\.googleusercontent\.com$') { throw 'Client ID inválido (termina em .apps.googleusercontent.com).' }
    $secret = (Read-Host 'Client secret').Trim()
    if (-not $secret) { throw 'Informe o Client secret.' }

    $verificador = New-TextoAleatorio 48
    $sha = [Security.Cryptography.SHA256]::Create()
    try { $desafio = ConvertTo-Base64Url ($sha.ComputeHash([Text.Encoding]::ASCII.GetBytes($verificador))) } finally { $sha.Dispose() }
    $estado = New-TextoAleatorio 18

    $escuta = New-Object Net.Sockets.TcpListener ([Net.IPAddress]::Loopback), 0
    $escuta.Start()
    try {
        $redirect = "http://127.0.0.1:$(([Net.IPEndPoint]$escuta.LocalEndpoint).Port)"
        $params = [ordered]@{
            client_id = $clientId; redirect_uri = $redirect; response_type = 'code'; scope = $EscopoDrive
            access_type = 'offline'; prompt = 'consent'; code_challenge = $desafio; code_challenge_method = 'S256'; state = $estado
        }
        $url = 'https://accounts.google.com/o/oauth2/v2/auth?' +
               (($params.Keys | ForEach-Object { "$_=$([uri]::EscapeDataString($params[$_]))" }) -join '&')
        Write-Host ''
        Write-Host 'Abrindo uma janela ANÔNIMA do navegador. Entre com a CONTA DE BACKUP e clique em Continuar/Permitir.' -ForegroundColor Yellow
        Write-Host 'Se aparecer "O Google não verificou este app", clique em Avançado > Acessar (é o seu próprio projeto).'
        Write-Host "Se o navegador não abrir, copie este endereço numa janela anônima:`n$url"
        Open-NavegadorAnonimo $url
        $codigo = Wait-RetornoGoogle $escuta $estado 600
    } finally { $escuta.Stop() }

    try {
        $r = Invoke-RestMethod -Method Post -Uri $UrlToken -UseBasicParsing -TimeoutSec 60 -Body @{
            code = $codigo; client_id = $clientId; client_secret = $secret; redirect_uri = $redirect
            grant_type = 'authorization_code'; code_verifier = $verificador }
    } catch { throw "O Google recusou a autorização: $(Get-DetalheErro $_)" }
    if (-not $r.refresh_token) { throw 'O Google não devolveu a autorização permanente (refresh token). Tente de novo.' }
    if ($r.scope -and $r.scope -notmatch [regex]::Escape($EscopoDrive)) {
        throw 'A permissão de acesso ao Google Drive não foi concedida (marque a caixa do Drive na tela do Google).'
    }
    $conta = (Get-ContaGoogle $r.access_token).user.emailAddress
    return [pscustomobject]@{ clientId = $clientId; clientSecret = $secret; refreshToken = $r.refresh_token; conta = $conta }
}

function Format-Tamanho([double]$bytes) {
    if ($bytes -ge 1GB) { return '{0:N1} GB' -f ($bytes / 1GB) }
    if ($bytes -ge 1MB) { return '{0:N1} MB' -f ($bytes / 1MB) }
    return '{0:N0} KB' -f [Math]::Max(1, $bytes / 1KB)
}
