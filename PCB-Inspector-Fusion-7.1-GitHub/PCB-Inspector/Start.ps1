# Windows PowerShell 5.1+. All files stay under the current user's LocalAppData.
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

function Test-InspectorJava([string]$Path) {
    if (!$Path -or !(Test-Path -LiteralPath $Path -PathType Leaf)) { return $false }
    try {
        $p = New-Object System.Diagnostics.Process
        $p.StartInfo.FileName = $Path
        $p.StartInfo.Arguments = '--list-modules'
        $p.StartInfo.UseShellExecute = $false
        $p.StartInfo.RedirectStandardOutput = $true
        $p.StartInfo.RedirectStandardError = $true
        $p.StartInfo.CreateNoWindow = $true
        [void]$p.Start()
        $output = $p.StandardOutput.ReadToEndAsync()
        $errors = $p.StandardError.ReadToEndAsync()
        if (!$p.WaitForExit(15000)) { $p.Kill(); return $false }
        $list = $output.Result
        if ($p.ExitCode -ne 0 -or $list -notmatch '(?m)^java\.base@(\d+)') { return $false }
        $major = [int]$Matches[1]
        return ($major -ge 17 -and $list -match '(?m)^java\.desktop@' -and $list -match '(?m)^jdk\.httpserver@')
    } catch { return $false } finally { if ($p) { $p.Dispose() } }
}

function Find-InspectorJava([string]$Root) {
    $paths = @()
    if ($env:JAVA_HOME) { $paths += Join-Path $env:JAVA_HOME 'bin\java.exe' }
    $paths += @(Get-Command java.exe -CommandType Application -All -ErrorAction SilentlyContinue | ForEach-Object { $_.Source })
    $paths += @(Get-ChildItem -LiteralPath $Root -Directory -Filter 'temurin-*' -ErrorAction SilentlyContinue |
        Sort-Object LastWriteTime -Descending | ForEach-Object { Join-Path $_.FullName 'bin\java.exe' })
    foreach ($vendor in 'Eclipse Adoptium','Java','Microsoft','Amazon Corretto','Zulu') {
        $dir = Join-Path $env:ProgramFiles $vendor
        $paths += @(Get-ChildItem -LiteralPath $dir -Directory -ErrorAction SilentlyContinue |
            ForEach-Object { Join-Path $_.FullName 'bin\java.exe' })
    }
    foreach ($candidate in ($paths | Select-Object -Unique)) {
        if (Test-InspectorJava $candidate) { return $candidate }
    }
}

function Expand-InspectorJava([string]$Zip, [string]$Hash, [string]$Stage) {
    if ($Hash -notmatch '^[a-fA-F0-9]{64}$' -or (Get-FileHash -Algorithm SHA256 -LiteralPath $Zip).Hash -ne $Hash) {
        throw 'Java download failed SHA-256 verification. No installation performed.'
    }
    Expand-Archive -LiteralPath $Zip -DestinationPath $Stage
    $dirs = @(Get-ChildItem -LiteralPath $Stage -Directory)
    if ($dirs.Count -ne 1) { throw 'Unexpected Java archive structure.' }
    return $dirs[0].FullName
}

function Install-InspectorJava([string]$Root) {
    $arch = if ($env:PROCESSOR_ARCHITEW6432) { $env:PROCESSOR_ARCHITEW6432 } else { $env:PROCESSOR_ARCHITECTURE }
    if ($arch -ne 'AMD64') { throw 'Automatic installation requires Windows x64. Install Java 17+ for your CPU manually.' }
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    $id = [guid]::NewGuid().ToString('N')
    $work = Join-Path $Root "setup-$id"
    [void][IO.Directory]::CreateDirectory($work)
    try {
        Write-Host 'Downloading Eclipse Temurin JRE 21 x64 from Adoptium...'
        $url = 'https://api.adoptium.net/v3/assets/latest/21/hotspot?architecture=x64&image_type=jre&os=windows'
        $assets = Invoke-RestMethod -Uri $url -TimeoutSec 60
        $pkg = @($assets)[0].binary.package
        if ($pkg.link -notmatch '^https://github\.com/adoptium/temurin21-binaries/releases/download/[^/]+/OpenJDK21U-jre_x64_windows_hotspot_[a-zA-Z0-9_.+-]+\.zip$') {
            throw 'Unexpected Adoptium package URL.'
        }
        $zip = Join-Path $work 'runtime.zip'
        Invoke-WebRequest -UseBasicParsing -Uri $pkg.link -OutFile $zip -TimeoutSec 600
        Write-Host 'Verifying SHA-256 and preparing the private runtime...'
        $folder = Expand-InspectorJava $zip $pkg.checksum (Join-Path $work 'unpacked')
        if (!(Test-InspectorJava (Join-Path $folder 'bin\java.exe'))) { throw 'Downloaded Java failed the module check.' }
        $dest = Join-Path $Root "temurin-21-$id"
        [IO.Directory]::Move($folder,$dest)
        return (Join-Path $dest 'bin\java.exe')
    } finally {
        if (Test-Path -LiteralPath $work) { Remove-Item -LiteralPath $work -Force -Recurse }
    }
}

if ($MyInvocation.InvocationName -ne '.') {
    try {
        Set-Location -LiteralPath $PSScriptRoot
        if (!(Test-Path -LiteralPath '.\PCB-Inspector.jar')) { throw 'Extract the entire project ZIP first.' }
        $root = Join-Path $env:LOCALAPPDATA 'PCB-Inspector\runtime'
        $java = Find-InspectorJava $root
        if (!$java) { $java = Install-InspectorJava $root }
        Write-Host "Java: $java"
        Write-Host 'Keep this window open. Stop with Ctrl+C.'
        & $java -jar PCB-Inspector.jar
        exit $LASTEXITCODE
    } catch {
        Write-Host $_.Exception.Message -ForegroundColor Red
        exit 1
    }
}
