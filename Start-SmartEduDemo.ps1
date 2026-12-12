$ErrorActionPreference = 'Stop'
Set-Location "$PSScriptRoot/Be/demo"
$cloudflared = "${env:ProgramFiles(x86)}\cloudflared\cloudflared.exe"
if (!(Test-Path $cloudflared)) { $cloudflared = (Get-Command cloudflared).Source }
$base = 'http://127.0.0.1:18080'
if (!(Get-NetTCPConnection -State Listen -LocalPort 18080 -ErrorAction SilentlyContinue)) {
    $app = Start-Process java -ArgumentList '-jar target/SmartEdu-web.jar --server.address=127.0.0.1 --server.port=18080 --springdoc.api-docs.enabled=false --springdoc.swagger-ui.enabled=false' -WindowStyle Hidden -PassThru
    for ($i=0; $i -lt 60; $i++) {
        if ($app.HasExited) { throw 'Smart Edu failed to start' }
        try { if ((Invoke-RestMethod "$base/api/health" -TimeoutSec 3).data -eq 'UP') { break } } catch {}
        Start-Sleep -Seconds 1
    }
}
if ((Invoke-RestMethod "$base/api/health").message -ne 'SmartEdu backend is running') { throw 'Check port 18080' }
& $cloudflared tunnel --url $base
