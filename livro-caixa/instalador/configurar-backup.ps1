<#
  Livro Caixa - configura o backup automático do banco (executar no SERVIDOR).

  - Autoriza, UMA vez, a conta do Google exclusiva para backups (o sistema só acessa os arquivos que ele mesmo cria
    nessa conta). A autorização pode ser feita nesta máquina, numa janela anônima do navegador (nada fica salvo),
    ou em outro computador, gerando um arquivo:  configurar-backup.ps1 -SomenteAutorizar
  - Cria a tarefa "Livro Caixa - Backup diario" no Agendador de Tarefas (todos os dias, 10:00, conta SYSTEM;
    se o computador estiver desligado nesse horário, o backup roda assim que ele for ligado).
  - Faz um primeiro backup para testar.

  Uso: menu Iniciar > "Livro Caixa - Configurar backup (Google Drive)", ou
      powershell -ExecutionPolicy Bypass -File "C:\Program Files\Livro Caixa\banco\configurar-backup.ps1"
#>
param(
    [switch]$SomenteAutorizar,          # gera autorizacao-google-drive.json (em outro computador) e termina
    [string]$ArquivoAutorizacao = '',   # usa a autorização gerada com -SomenteAutorizar
    [switch]$ManterConta,               # mantém a conta já autorizada (recria a tarefa e testa)
    [switch]$SemNuvem,                  # só backup local, sem Google Drive
    [string]$Horario = '10:00',
    [switch]$ArquivoTemporario,         # uso interno: o arquivo de autorização foi criado por este script e deve ser apagado
    [switch]$SemTeste
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
. (Join-Path $PSScriptRoot 'backup-comum.ps1')

function Wait-Fechar { Write-Host ''; Read-Host 'Pressione Enter para fechar' | Out-Null }

function Test-Admin {
    ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole(
        [Security.Principal.WindowsBuiltInRole]::Administrator)
}

function Save-Autorizacao($aut, [string]$arquivo) {
    [IO.File]::WriteAllText($arquivo, ($aut | ConvertTo-Json), (New-Object Text.UTF8Encoding $false))
}

try {
    if ($Horario -notmatch '^([01]\d|2[0-3]):[0-5]\d$') { throw "Horário inválido: $Horario (use HH:MM, ex.: 10:00)." }
    Write-Host '=== Livro Caixa: backup automático do banco de dados ===' -ForegroundColor Cyan

    # ---------------------------------------------------------------- só gerar a autorização (outro computador)
    if ($SomenteAutorizar) {
        $aut = Request-AutorizacaoGoogle
        $destino = Join-Path ([Environment]::GetFolderPath('Desktop')) 'autorizacao-google-drive.json'
        Save-Autorizacao $aut $destino
        Write-Host ''
        Write-Host "Conta autorizada: $($aut.conta)" -ForegroundColor Green
        Write-Host "Arquivo gerado: $destino"
        Write-Host 'Leve-o ao SERVIDOR (pendrive), execute "Livro Caixa - Configurar backup (Google Drive)", opção 2,'
        Write-Host 'e depois APAGUE o arquivo do pendrive: ele dá acesso à pasta de backups.'
        Wait-Fechar
        exit 0
    }

    # ---------------------------------------------------------------- parte sem elevação: escolher e autorizar
    # (o menu aparece também quando o PowerShell já foi aberto como administrador)
    if (-not (Test-Path $ArquivoDbProperties)) {
        throw 'Esta máquina não está configurada como SERVIDOR do Livro Caixa. Configure o backup na máquina servidor.'
    }
    $extra = @()
    if (-not $ArquivoAutorizacao -and -not $ManterConta -and -not $SemNuvem) {
            Write-Host ''
            Write-Host 'Onde guardar o backup diário?'
            Write-Host '  1 - Google Drive: autorizar a conta de backup AGORA, neste computador (janela anônima; nada fica salvo)'
            Write-Host '  2 - Google Drive: usar o arquivo de autorização gerado em outro computador'
            Write-Host '  3 - Google Drive: manter a conta já autorizada (só refazer a tarefa e testar)'
            Write-Host '  4 - Somente nesta máquina (sem nuvem - NÃO recomendado)'
            $opcao = (Read-Host 'Opção').Trim()
            switch ($opcao) {
                '1' {
                    $aut = Request-AutorizacaoGoogle
                    Write-Host "Conta autorizada: $($aut.conta)" -ForegroundColor Green
                    $ArquivoAutorizacao = Join-Path $env:TEMP ('lc-autorizacao-' + [guid]::NewGuid().ToString('N') + '.json')
                    Save-Autorizacao $aut $ArquivoAutorizacao
                    $ArquivoTemporario = $true
                    $extra += '-ArquivoTemporario'
                }
                '2' {
                    Add-Type -AssemblyName System.Windows.Forms
                    $dlg = New-Object System.Windows.Forms.OpenFileDialog
                    $dlg.Title = 'Arquivo de autorização do Google Drive'
                    $dlg.Filter = 'Autorização do Livro Caixa (*.json)|*.json'
                    if ($dlg.ShowDialog() -ne 'OK') { throw 'Nenhum arquivo escolhido.' }
                    $ArquivoAutorizacao = $dlg.FileName
                }
                '3' { $ManterConta = $true }
                '4' { $SemNuvem = $true }
                default { throw 'Opção inválida.' }
            }
    }
    if (-not (Test-Admin)) {
        if ($ArquivoAutorizacao) { $extra += '-ArquivoAutorizacao', "`"$ArquivoAutorizacao`"" }
        if ($ManterConta) { $extra += '-ManterConta' }
        if ($SemNuvem) { $extra += '-SemNuvem' }
        if ($SemTeste) { $extra += '-SemTeste' }
        Write-Host ''
        Write-Host 'Continuando como administrador (confirme a pergunta do Windows)...'
        Start-Process powershell.exe -Verb RunAs -ArgumentList (@('-NoProfile', '-ExecutionPolicy', 'Bypass',
                '-File', "`"$PSCommandPath`"", '-Horario', $Horario) + $extra)
        exit 0
    }

    # ---------------------------------------------------------------- parte administrador: gravar, agendar, testar
    $db = Read-ConexaoBanco
    $mysql = Find-MySql
    if (-not $mysql -or -not (Test-Path $mysql.Dump)) { throw 'MySQL/mysqldump não encontrado. Configure o backup na máquina SERVIDOR.' }
    Protect-PastaBackup
    $cfg = Read-ConfigBackup

    if ($ArquivoAutorizacao) {
        $aut = Get-Content $ArquivoAutorizacao -Raw -Encoding UTF8 | ConvertFrom-Json
        if (-not $aut.clientId -or -not $aut.clientSecret -or -not $aut.refreshToken) { throw 'Arquivo de autorização inválido.' }
        $pastaAnterior = if ($cfg.google -and $cfg.google.clientId -eq $aut.clientId) { $cfg.google.pastaId } else { '' }
        $cfg.google = [pscustomobject]@{ clientId = $aut.clientId; clientSecret = $aut.clientSecret
                                         refreshToken = $aut.refreshToken; conta = $aut.conta; pastaId = $pastaAnterior }
        if ($ArquivoTemporario) { Remove-Item -Force $ArquivoAutorizacao }
    } elseif ($SemNuvem) {
        $cfg.google = $null
    } elseif (-not $cfg.google) {
        throw 'Ainda não há conta do Google Drive autorizada. Execute de novo e escolha a opção 1 ou 2.'
    }

    if ($cfg.google) {
        Write-Host 'Conferindo o acesso ao Google Drive...'
        $token = Get-TokenAcesso $cfg.google
        $info = Get-ContaGoogle $token
        $cfg.google.conta = $info.user.emailAddress
        $pastaId = Get-PastaNuvem $token $cfg.google.pastaId
        $cfg.google | Add-Member -NotePropertyName pastaId -NotePropertyValue $pastaId -Force
        Write-Host "Google Drive OK: conta $($cfg.google.conta), pasta '$NomePastaNuvem'." -ForegroundColor Green
        if ($info.storageQuota.limit) {
            Write-Host "Espaço usado: $(Format-Tamanho $info.storageQuota.usage) de $(Format-Tamanho $info.storageQuota.limit)."
        }
    }
    Save-ConfigBackup $cfg
    if ($ArquivoAutorizacao -and -not $ArquivoTemporario -and (Test-Path $ArquivoAutorizacao)) {
        $resp = Read-Host "Apagar o arquivo de autorização '$ArquivoAutorizacao'? Ele não é mais necessário (S/n)"
        if ($resp -notmatch '^[nN]') { Remove-Item -Force $ArquivoAutorizacao; Write-Host 'Arquivo apagado.' }
    }

    # Tarefa agendada (conta SYSTEM: roda mesmo sem ninguém conectado ao Windows)
    $sistema = (New-Object Security.Principal.SecurityIdentifier 'S-1-5-18').Translate([Security.Principal.NTAccount]).Value
    $ps = Join-Path $env:SystemRoot 'System32\WindowsPowerShell\v1.0\powershell.exe'
    $script = Join-Path $PSScriptRoot 'backup-banco.ps1'
    $acao = New-ScheduledTaskAction -Execute $ps -Argument "-NoProfile -NonInteractive -ExecutionPolicy Bypass -File `"$script`""
    $gatilho = New-ScheduledTaskTrigger -Daily -At ([datetime]::ParseExact($Horario, 'HH:mm', $null))
    $ajustes = New-ScheduledTaskSettingsSet -StartWhenAvailable -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries `
        -ExecutionTimeLimit (New-TimeSpan -Hours 2) -MultipleInstances IgnoreNew
    $principal = New-ScheduledTaskPrincipal -UserId $sistema -LogonType ServiceAccount -RunLevel Highest
    Register-ScheduledTask -TaskName $NomeTarefa -Action $acao -Trigger $gatilho -Settings $ajustes -Principal $principal `
        -Description 'Backup diário do banco do Livro Caixa (local + Google Drive). Registro em C:\ProgramData\LivroCaixa\backup\backup.log' `
        -Force | Out-Null
    Write-Host "Tarefa '$NomeTarefa' agendada: todos os dias às $Horario." -ForegroundColor Green

    if (-not $SemTeste) {
        Write-Host ''
        Write-Host 'Fazendo o primeiro backup para testar...'
        $inicio = Get-Date
        Start-ScheduledTask -TaskName $NomeTarefa
        do {
            Start-Sleep -Seconds 2
            $estado = (Get-ScheduledTask -TaskName $NomeTarefa).State
            $decorrido = ((Get-Date) - $inicio).TotalSeconds
        } while ((($estado -eq 'Running' -or $estado -eq 'Queued') -and $decorrido -lt 1800) -or $decorrido -lt 4)
        $resultado = (Get-ScheduledTaskInfo -TaskName $NomeTarefa).LastTaskResult
        Write-Host ''
        if (Test-Path $ArquivoStatus) { Get-Content $ArquivoStatus -Encoding UTF8 | ForEach-Object { Write-Host "  $_" } }
        if ($resultado -eq 0) {
            Write-Host ''
            Write-Host 'Backup automático configurado e testado com sucesso.' -ForegroundColor Green
        } else {
            Write-Host ''
            Write-Host "O teste terminou com código $resultado. Veja $PastaBackup\backup.log" -ForegroundColor Red
        }
    }
    Write-Host ''
    Write-Host "Cópias locais: $PastaArquivos (últimos $($cfg.manterLocalDias) dias)"
    Write-Host 'Para restaurar: menu Iniciar > "Livro Caixa - Restaurar backup".'
    Wait-Fechar
    exit 0
} catch {
    Write-Host ''
    Write-Host "ERRO: $($_.Exception.Message)" -ForegroundColor Red
    Wait-Fechar
    exit 1
}
