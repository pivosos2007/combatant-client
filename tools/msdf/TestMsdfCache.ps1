<#
This file is part of the Combatant Client distribution.
Copyright (c) 2026 pivosos2007.
Licensed under the GNU General Public License v3.0.
#>

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'MsdfCache.ps1')
$root = Join-Path ([System.IO.Path]::GetTempPath()) ('combatant-msdf-test-' + [Guid]::NewGuid().ToString('N'))
$png = Join-Path $root 'atlas.png'
$json = Join-Path $root 'atlas.json'
$source = Join-Path $root 'input.svg'
$marker = Join-Path $root 'cache/atlas.sha256'
[System.IO.Directory]::CreateDirectory($root) | Out-Null

function Assert-CacheHit {
    param([string]$Fingerprint, [bool]$Expected)
    $actual = Test-MsdfCacheEntry -Marker $marker -Fingerprint $Fingerprint -Png $png -Json $json
    if ($actual -ne $Expected) { throw "MSDF cache hit: expected $Expected, got $actual" }
}

try {
    [System.IO.File]::WriteAllText($source, '<svg/>')
    [System.IO.File]::WriteAllBytes($png, [byte[]]@(137, 80, 78, 71))
    [System.IO.File]::WriteAllText($json, '{"glyphs":[1]}')
    $key = Get-MsdfFingerprint -Parts @('test', (Get-MsdfFileHash $source))
    Assert-CacheHit $key $false
    Save-MsdfCacheEntry -Marker $marker -Fingerprint $key -Png $png -Json $json
    Assert-CacheHit $key $true

    [System.IO.File]::AppendAllText($source, '<!-- changed -->')
    $changedKey = Get-MsdfFingerprint -Parts @('test', (Get-MsdfFileHash $source))
    if ($changedKey -eq $key) { throw 'Source edit did not invalidate fingerprint' }
    Assert-CacheHit $changedKey $false

    [System.IO.File]::AppendAllText($json, 'corruption')
    Assert-CacheHit $key $false
    [System.IO.File]::WriteAllText($json, '{"glyphs":[1]}')
    Assert-CacheHit $key $true

    [System.IO.File]::Delete($png)
    Assert-CacheHit $key $false
    [System.IO.File]::WriteAllBytes($png, [byte[]]@(137, 80, 78, 71))
    Assert-CacheHit $key $true

    [System.IO.File]::WriteAllText($marker, 'broken')
    Assert-CacheHit $key $false
    Save-MsdfCacheEntry -Marker $marker -Fingerprint $key -Png $png -Json $json
    Assert-CacheHit $key $true

    Write-Host 'MsdfCache smoke test passed.' -ForegroundColor Green
} finally {
    Remove-Item -LiteralPath $root -Recurse -Force -ErrorAction SilentlyContinue
}
