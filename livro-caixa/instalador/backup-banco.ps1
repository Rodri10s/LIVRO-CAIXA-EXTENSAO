<#
  Livro Caixa - backup do banco de dados (executado todo dia pela tarefa "Livro Caixa - Backup diario").

  1. mysqldump do banco configurado em C:\ProgramData\LivroCaixa\db.properties (cópia consistente, sem parar o sistema).
  2. Compacta em <banco>_AAAA-MM-DD_HH-MM.zip e guarda em C:\ProgramData\LivroCaixa\backup\arquivos.
  3. Envia ao Google Drive da conta de backup (pasta "Livro Caixa - Backups"), incluindo arquivos que
     ficaram pendentes por falta de internet, e confere a integridade (MD5).
  4. Retenção: últimos 30 dias + o último backup de cada mês por 12 meses. Na máquina ficam só os últimos 7 dias
     (ou a retenção completa, se a nuvem não estiver configurada).

  Registro: C:\ProgramData\LivroCaixa\backup\backup.log   Resumo: ...\backup\ultimo-backup.txt
  Códigos de saída: 0 ok | 1 o backup não foi gerado | 2 backup gerado, mas o envio à nuvem falhou
#>
param(
    [string]$ArquivoDb = '',       # padrão: C:\ProgramData\LivroCaixa\db.properties
    [switch]$SemNuvem              # só a cópia local (testes)
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
. (Join-Path $PSScriptRoot 'backup-comum.ps1')
if (-not $ArquivoDb) { $ArquivoDb = $ArquivoDbProperties }

$Log = Join-Path $PastaBackup 'backup.log'

function Write-Log([string]$texto) {
    $linha = "[{0:yyyy-MM-dd HH:mm:ss}] {1}" -f (Get-Date), $texto
    Write-Host $linha
    Add-Content -Path $Log -Value $linha -Encoding UTF8
}

function Write-Status([string[]]$linhas) {
    $texto = (@("Backup de {0:dd/MM/yyyy HH:mm}" -f (Get-Date)) + $linhas) -join "`r`n"
    [IO.File]::WriteAllText($ArquivoStatus, $texto, (New-Object Text.UTF8Encoding $true))
}

New-Item -ItemType Directory -Force $PastaArquivos | Out-Null
if ((Test-Path $Log) -and (Get-Item $Log).Length -gt 2MB) { Move-Item -Force $Log "$Log.1" }

$temporaria = $null
try {
    Write-Log '=== Backup do Livro Caixa ==='
    $cfg = Read-ConfigBackup
    $db = Read-ConexaoBanco $ArquivoDb
    $mysql = Find-MySql
    if (-not $mysql -or -not (Test-Path $mysql.Dump)) { throw 'MySQL/mysqldump não encontrado nesta máquina (o backup roda no SERVIDOR).' }

    # 1-2. Dump + zip
    $nome = '{0}_{1:yyyy-MM-dd_HH-mm}' -f $db.Banco, (Get-Date)
    $temporaria = Join-Path $PastaBackup "tmp-$nome"
    New-Item -ItemType Directory -Force $temporaria | Out-Null
    $sql = Join-Path $temporaria "$nome.sql"
    # Sempre pela própria máquina: o db.host pode ter sido trocado pelo IP de rede/VPN do servidor.
    Write-Log "Gerando o backup do banco $($db.Banco) ($($db.Usuario)@127.0.0.1:$($db.Porta))..."
    Invoke-MySqlDump $mysql '127.0.0.1' $db.Porta $db.Usuario $db.Senha $db.Banco $sql
    $zip = Join-Path $PastaArquivos "$nome.zip"
    Compress-Archive -Path $sql -DestinationPath $zip -CompressionLevel Optimal -Force
    Remove-Item -Recurse -Force $temporaria; $temporaria = $null
    $tamanho = Format-Tamanho (Get-Item $zip).Length
    Write-Log "Backup local: $zip ($tamanho)."

    $locais = @(Get-ChildItem $PastaArquivos -Filter "$($db.Banco)_*.zip" | Where-Object { Get-DataBackup $_.Name $db.Banco })
    $hoje = Get-Date

    # 3. Nuvem
    if ($SemNuvem -or -not $cfg.google) {
        $aviso = 'Nuvem NÃO configurada: o backup ficou só nesta máquina.'
        Write-Log $aviso
        foreach ($n in (Select-BackupsParaRemover ($locais | ForEach-Object Name) $db.Banco $hoje $cfg.manterDias $cfg.manterMeses)) {
            Remove-Item -Force (Join-Path $PastaArquivos $n); Write-Log "Removido (retenção): $n"
        }
        Write-Status @("OK - $nome.zip ($tamanho)", $aviso, "Pasta local: $PastaArquivos")
        exit 0
    }

    try {
        $token = Get-TokenAcesso $cfg.google
        $pastaId = Get-PastaNuvem $token $cfg.google.pastaId
        if ($pastaId -ne $cfg.google.pastaId) {
            $cfg.google | Add-Member -NotePropertyName pastaId -NotePropertyValue $pastaId -Force
            Save-ConfigBackup $cfg
            Write-Log "Pasta '$NomePastaNuvem' (re)criada no Google Drive."
        }
        $naNuvem = @{}
        foreach ($f in (Get-ArquivosNuvem $token $pastaId)) { $naNuvem[$f.name] = $f.id }

        # Envia o de hoje e os que ficaram pendentes (ex.: sem internet em dias anteriores)
        $enviados = 0
        foreach ($arq in ($locais | Sort-Object Name)) {
            if ($naNuvem.ContainsKey($arq.Name)) { continue }
            Write-Log "Enviando $($arq.Name) ao Google Drive ($($cfg.google.conta))..."
            $naNuvem[$arq.Name] = Send-ArquivoNuvem $token $pastaId $arq.FullName
            $enviados++
        }

        $remover = @(Select-BackupsParaRemover @($naNuvem.Keys) $db.Banco $hoje $cfg.manterDias $cfg.manterMeses)
        foreach ($n in $remover) {
            Remove-ArquivoNuvem $token $naNuvem[$n]; $naNuvem.Remove($n); Write-Log "Removido da nuvem (retenção): $n"
        }

        # 4. Na máquina: só os últimos dias, e apenas o que já está na nuvem (ou saiu da retenção)
        $limiteLocal = $hoje.Date.AddDays(-$cfg.manterLocalDias)
        foreach ($arq in $locais) {
            if ((Get-DataBackup $arq.Name $db.Banco) -ge $limiteLocal) { continue }
            if ($naNuvem.ContainsKey($arq.Name) -or $remover -contains $arq.Name) { Remove-Item -Force $arq.FullName }
        }

        $uso = ''
        try {
            $q = (Get-ContaGoogle $token).storageQuota
            if ($q.limit) { $uso = "Espaço usado no Google Drive: $(Format-Tamanho $q.usage) de $(Format-Tamanho $q.limit)." }
        } catch { }
        Write-Log "Nuvem OK: $enviados arquivo(s) enviado(s), $($naNuvem.Count) backup(s) na pasta '$NomePastaNuvem'. $uso"
        Write-Status @("OK - $nome.zip ($tamanho)", "Google Drive ($($cfg.google.conta)): $($naNuvem.Count) backup(s) guardados.", $uso)
        exit 0
    } catch {
        $msg = $_.Exception.Message
        Write-Log "ERRO no envio ao Google Drive: $msg"
        Write-Log 'O backup local foi gerado e será enviado no próximo backup.'
        Write-Status @("ATENÇÃO - backup local gerado ($nome.zip), mas o envio ao Google Drive falhou:", $msg)
        exit 2
    }
} catch {
    $msg = $_.Exception.Message
    Write-Log "ERRO: o backup NÃO foi gerado: $msg"
    if ($_.ScriptStackTrace) { Add-Content $Log $_.ScriptStackTrace -Encoding UTF8 }
    try { Write-Status @('ERRO - o backup NÃO foi gerado:', $msg) } catch { }
    exit 1
} finally {
    if ($temporaria -and (Test-Path $temporaria)) { Remove-Item -Recurse -Force $temporaria -ErrorAction SilentlyContinue }
}
