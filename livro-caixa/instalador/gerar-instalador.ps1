<#
  Gera o instalador do Livro Caixa com o jpackage (vem no JDK 17+).

  Uso (PowerShell, na pasta livro-caixa):
      .\instalador\gerar-instalador.ps1              # instalador .exe (precisa do WiX Toolset)
      .\instalador\gerar-instalador.ps1 -Tipo msi    # instalador .msi (precisa do WiX Toolset)
      .\instalador\gerar-instalador.ps1 -Tipo app-image   # só a pasta do programa, sem instalador (não precisa do WiX)

  Resultado em target\instalador\. O Java vai embutido: as máquinas não precisam ter Java instalado.
  Para uma nova versão, aumente -Versao (ex.: 1.0.1); o instalador novo substitui o antigo
  (mesmo UpgradeUuid) e a configuração em C:\ProgramData\LivroCaixa é preservada.
#>
param(
    [ValidateSet('exe', 'msi', 'app-image')]
    [string]$Tipo = 'exe',
    [string]$Versao = '1.0.0',
    [string]$Maven = '',
    [switch]$PularTestes
)

$ErrorActionPreference = 'Stop'
$raiz = Split-Path -Parent $PSScriptRoot          # pasta livro-caixa
$instalador = $PSScriptRoot
$alvo = Join-Path $raiz 'target'
$entrada = Join-Path $alvo 'jpackage-entrada'
$conteudo = Join-Path $alvo 'jpackage-conteudo\banco'
$saida = Join-Path $alvo 'instalador'

# Identificador fixo do produto: NUNCA mude, senão o Windows trata versões novas como outro programa.
$upgradeUuid = '42ef193b-e209-456a-9603-4c502fb32e8b'

# Módulos do Java embutido (jdeps + localedata para R$/datas em pt-BR + charsets).
$modulos = 'java.base,java.desktop,java.logging,java.management,java.naming,java.security.sasl,java.sql,jdk.unsupported,jdk.localedata,jdk.charsets'

function Get-Comando([string]$nome, [string[]]$alternativas) {
    $c = Get-Command $nome -ErrorAction SilentlyContinue
    if ($c) { return $c.Source }
    foreach ($a in $alternativas) { if ($a -and (Test-Path $a)) { return $a } }
    return $null
}

if (-not $Maven) {
    $Maven = Get-Comando 'mvn' @((Get-ChildItem 'C:\tools\Maven\*\bin\mvn.cmd' -ErrorAction SilentlyContinue | Select-Object -Last 1).FullName)
}
if (-not $Maven) { throw 'Maven não encontrado. Informe -Maven <caminho do mvn.cmd>.' }
$jpackage = Get-Comando 'jpackage' @()
if (-not $jpackage) { throw 'jpackage não encontrado. Instale um JDK 17+ e coloque o bin no PATH.' }

if ($Tipo -ne 'app-image') {
    $wix3 = Get-Command 'candle.exe' -ErrorAction SilentlyContinue
    $wix4 = Get-Command 'wix.exe' -ErrorAction SilentlyContinue
    if (-not ($wix3 -or $wix4)) {
        # Instalado há pouco (ex.: winget) o WiX ainda não está no PATH desta janela: procura no local padrão.
        $binWix = Get-ChildItem "${env:ProgramFiles(x86)}\WiX Toolset v3*\bin\candle.exe", "$env:ProgramFiles\WiX Toolset v3*\bin\candle.exe" -ErrorAction SilentlyContinue |
                Select-Object -Last 1
        if ($binWix) { $env:PATH = "$($binWix.DirectoryName);$env:PATH"; $wix3 = $binWix }
    }
    if (-not ($wix3 -or $wix4)) {
        throw 'WiX Toolset não encontrado (necessário para .exe/.msi). Instale o WiX (https://wixtoolset.org) ou use -Tipo app-image.'
    }
}

Write-Host "== 1/3 Compilando (mvn package)" -ForegroundColor Cyan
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

Write-Host "== 2/3 Preparando arquivos" -ForegroundColor Cyan
foreach ($d in @($entrada, (Split-Path $conteudo), $saida)) {
    if (Test-Path $d) { Remove-Item -Recurse -Force $d }
}
New-Item -ItemType Directory -Force $entrada, $conteudo, $saida | Out-Null
Copy-Item (Join-Path $alvo 'livro-caixa.jar') $entrada
Copy-Item (Join-Path $raiz 'src\main\resources\db\schema_completo.sql') $conteudo
Copy-Item (Join-Path $instalador 'LEIA-ME-SERVIDOR.txt') $conteudo

Write-Host "== 3/3 jpackage ($Tipo, versão $Versao)" -ForegroundColor Cyan
$argsJp = @(
    '--type', $Tipo,
    '--name', 'Livro Caixa',
    '--app-version', $Versao,
    '--vendor', 'Escritório de Advocacia JR',
    '--description', 'Livro Caixa - controle financeiro',
    '--copyright', "Escritório de Advocacia JR",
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
if ($Tipo -ne 'app-image') {
    $argsJp += @(
        '--win-upgrade-uuid', $upgradeUuid,
        '--win-menu', '--win-menu-group', 'Livro Caixa',
        '--win-shortcut', '--win-shortcut-prompt',
        '--win-dir-chooser'
    )
}
$ErrorActionPreference = 'Continue'
& $jpackage @argsJp 2>&1 | ForEach-Object { "$_" }
$codigo = $LASTEXITCODE
$ErrorActionPreference = 'Stop'
if ($codigo -ne 0) { throw "jpackage falhou ($codigo)." }

Write-Host ""
Write-Host "Pronto:" -ForegroundColor Green
Get-ChildItem $saida | ForEach-Object { Write-Host "  $($_.FullName)" }
