<#
  Gera o instalador do Livro Caixa.

  Uso (PowerShell, na pasta livro-caixa):
      .\instalador\gerar-instalador.ps1                     # instalador completo (Servidor/Cliente) - precisa do Inno Setup 6
      .\instalador\gerar-instalador.ps1 -Versao 1.1.1       # próxima versão (substitui a anterior ao instalar)
      .\instalador\gerar-instalador.ps1 -Tipo app-image     # só a pasta do programa, sem instalador

  Etapas: compila (Maven) -> monta o programa com Java embutido (jpackage) -> gera o instalador (Inno Setup).
  Resultado em target\instalador\. As máquinas que recebem o sistema não precisam ter Java instalado.
  A configuração em C:\ProgramData\LivroCaixa é preservada nas atualizações.
#>
param(
    [ValidateSet('completo', 'app-image')]
    [string]$Tipo = 'completo',
    [string]$Versao = '1.2.2',
    [string]$Maven = '',
    [switch]$PularTestes,
    [switch]$NaoAbrirPasta    # não abre o Explorador ao terminar (ex.: em scripts automáticos)
)

$ErrorActionPreference = 'Stop'
$raiz = Split-Path -Parent $PSScriptRoot          # pasta livro-caixa
$instalador = $PSScriptRoot
$alvo = Join-Path $raiz 'target'
$entrada = Join-Path $alvo 'jpackage-entrada'
$conteudo = Join-Path $alvo 'jpackage-conteudo\banco'
$saida = Join-Path $alvo 'instalador'
$appImage = Join-Path $saida 'Livro Caixa'

# Módulos do Java embutido (jdeps + localedata para R$/datas em pt-BR + charsets).
$modulos = 'java.base,java.desktop,java.logging,java.management,java.naming,java.security.sasl,java.sql,jdk.unsupported,jdk.localedata,jdk.charsets'

function Get-Comando([string]$nome, [string[]]$alternativas) {
    $c = Get-Command $nome -ErrorAction SilentlyContinue
    if ($c) { return $c.Source }
    foreach ($a in $alternativas) { if ($a -and (Test-Path $a)) { return $a } }
    return $null
}

if ($Versao -notmatch '^\d+\.\d+\.\d+$') { throw "Versão inválida: $Versao (use o formato 1.2.3)." }
if (-not $Maven) {
    $Maven = Get-Comando 'mvn' @((Get-ChildItem 'C:\tools\Maven\*\bin\mvn.cmd' -ErrorAction SilentlyContinue | Select-Object -Last 1).FullName)
}
if (-not $Maven) { throw 'Maven não encontrado. Informe -Maven <caminho do mvn.cmd>.' }
$jpackage = Get-Comando 'jpackage' @()
if (-not $jpackage) { throw 'jpackage não encontrado. Instale um JDK 17+ e coloque o bin no PATH.' }
$iscc = $null
if ($Tipo -eq 'completo') {
    $iscc = Get-Comando 'ISCC.exe' @("${env:ProgramFiles(x86)}\Inno Setup 6\ISCC.exe", "$env:ProgramFiles\Inno Setup 6\ISCC.exe",
                                     "$env:LOCALAPPDATA\Programs\Inno Setup 6\ISCC.exe")
    if (-not $iscc) {
        throw 'Inno Setup 6 não encontrado. Instale com:  winget install JRSoftware.InnoSetup   (ou use -Tipo app-image).'
    }
}

Write-Host "== 1/4 Compilando (mvn package)" -ForegroundColor Cyan
# O jpackage cria o .exe como somente leitura, o que impede o "mvn clean" de apagar a saída anterior.
if (Test-Path $saida) {
    Get-ChildItem $saida -Recurse -File | Where-Object IsReadOnly | ForEach-Object { $_.IsReadOnly = $false }
    Remove-Item -Recurse -Force $saida
}
$argsMaven = @('-B', '-q', 'clean', 'package')
if ($PularTestes) { $argsMaven += '-DskipTests' }
Push-Location $raiz
try {
    # Programas externos escrevem avisos no stderr; no PowerShell 5.1 isso não pode virar erro fatal.
    $ErrorActionPreference = 'Continue'
    $log = & $Maven @argsMaven 2>&1 | ForEach-Object { "$_" }
    if ($LASTEXITCODE -ne 0) {
        $log | Where-Object { $_ -match '^\[ERROR\]' } | Select-Object -First 15 | ForEach-Object { Write-Host $_ -ForegroundColor Red }
        throw "mvn package falhou ($LASTEXITCODE). Se o erro for 'Failed to delete', feche o Livro Caixa aberto a partir de target\instalador."
    }
}
finally { $ErrorActionPreference = 'Stop'; Pop-Location }

Write-Host "== 2/4 Preparando arquivos" -ForegroundColor Cyan
foreach ($d in @($entrada, (Split-Path $conteudo))) {
    if (Test-Path $d) { Remove-Item -Recurse -Force $d }
}
New-Item -ItemType Directory -Force $entrada, $conteudo, $saida | Out-Null
Copy-Item (Join-Path $alvo 'livro-caixa.jar') $entrada
Copy-Item (Join-Path $raiz 'src\main\resources\db\schema_completo.sql') $conteudo
Copy-Item (Join-Path $instalador 'LEIA-ME-SERVIDOR.txt') $conteudo
Copy-Item (Join-Path $instalador 'configurar-servidor.ps1') $conteudo
foreach ($f in 'backup-comum.ps1', 'backup-banco.ps1', 'configurar-backup.ps1', 'restaurar-backup.ps1', 'LEIA-ME-BACKUP.txt') {
    Copy-Item (Join-Path $instalador $f) $conteudo
}

Write-Host "== 3/4 Montando o programa com Java embutido (jpackage) - pode levar 1 a 2 minutos..." -ForegroundColor Cyan
$argsJp = @(
    '--type', 'app-image',
    '--name', 'Livro Caixa',
    '--app-version', $Versao,
    '--vendor', 'Escritório de Advocacia JR',
    '--description', 'Livro Caixa - controle financeiro',
    '--copyright', 'Escritório de Advocacia JR',
    '--icon', (Join-Path $instalador 'livro-caixa.ico'),
    '--input', $entrada,
    '--main-jar', 'livro-caixa.jar',
    '--main-class', 'br.com.livrocaixa.App',
    '--add-modules', $modulos,
    '--jlink-options', '--strip-native-commands --strip-debug --no-man-pages --no-header-files --include-locales=pt,pt-BR,en',
    '--java-options', '-Dfile.encoding=UTF-8',
    # JNA (janela "Salvar como" do Windows) carrega código nativo; sem isto o Java 22+ emite aviso
    '--java-options', '--enable-native-access=ALL-UNNAMED',
    '--app-content', $conteudo,
    '--dest', $saida
)
$ErrorActionPreference = 'Continue'
& $jpackage @argsJp 2>&1 | ForEach-Object { "$_" }
$codigo = $LASTEXITCODE
$ErrorActionPreference = 'Stop'
if ($codigo -ne 0) { throw "jpackage falhou ($codigo)." }

if ($Tipo -eq 'completo') {
    Write-Host "== 4/4 Gerando o instalador (Inno Setup)..." -ForegroundColor Cyan
    $ErrorActionPreference = 'Continue'
    $log = & $iscc '/Q' "/DAppVersao=$Versao" "/DOrigemApp=$appImage" (Join-Path $instalador 'livro-caixa.iss') 2>&1 | ForEach-Object { "$_" }
    $codigo = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    if ($codigo -ne 0) { $log | ForEach-Object { Write-Host $_ -ForegroundColor Red }; throw "Inno Setup falhou ($codigo)." }
    $gerado = Get-Item (Join-Path $saida "Livro Caixa-$Versao-instalador.exe")
} else {
    $gerado = Get-Item $appImage
}

Write-Host ""
Write-Host "==========================================================" -ForegroundColor Green
Write-Host " INSTALADOR GERADO COM SUCESSO" -ForegroundColor Green
Write-Host "==========================================================" -ForegroundColor Green
Write-Host "  Arquivo: $($gerado.FullName)"
if (-not $gerado.PSIsContainer) { Write-Host ("  Tamanho: {0:N1} MB" -f ($gerado.Length / 1MB)) }
Write-Host ""
if ($Tipo -eq 'app-image') {
    Write-Host "  Para abrir o sistema sem instalar: '$($gerado.FullName)\Livro Caixa.exe'"
} else {
    Write-Host "  Este script só GERA o instalador. Para instalar, dê dois cliques no arquivo acima"
    Write-Host "  (ou copie-o para as outras máquinas e execute lá). Na instalação, escolha"
    Write-Host "  SERVIDOR em uma única máquina e CLIENTE nas demais."
}
Write-Host ""
if (-not $NaoAbrirPasta) {
    # Abre o Explorador com o instalador selecionado
    Start-Process explorer.exe -ArgumentList "/select,`"$($gerado.FullName)`""
}
