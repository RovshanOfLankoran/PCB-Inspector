# Local compatibility checks only, no network requests or changes to installed Java.
. (Join-Path $PSScriptRoot '../Start.ps1')
$java = (Get-Command java -CommandType Application -ErrorAction Stop | Select-Object -First 1).Source
if (!(Test-InspectorJava $java)) { throw 'Expected Java 17+ with desktop and HTTP server modules.' }
if (Test-InspectorJava (Join-Path $PSScriptRoot 'absent.exe')) { throw 'Unexpected runtime.' }
$jar = Join-Path $PSScriptRoot '../PCB-Inspector.jar'
try {
    Expand-InspectorJava $jar ('0'*64) (Join-Path $PSScriptRoot 'invalid')
    throw 'Bad checksum accepted.'
} catch {
    if ($_.Exception.Message -notlike '*SHA-256*') { throw }
}
Write-Host 'Runtime checks passed.'
