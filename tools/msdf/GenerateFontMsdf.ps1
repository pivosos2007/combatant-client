<#
This file is part of the Combatant Client distribution.
Copyright (c) 2026 pivosos2007.
Licensed under the GNU General Public License v3.0.
#>

param(
    [string]$FontRoot = "src/modules/client/src/main/resources/assets/combatant/font",
    [string]$OutputRoot = "src/modules/client/src/main/resources/assets/combatant/font/msdf",
    [string]$CacheRoot = ".gradle/combatant/msdf",
    [switch]$GlyphIdAtlas
)

$ErrorActionPreference = "Stop"
$repoRoot = (Resolve-Path "${PSScriptRoot}\..\..").Path
. (Join-Path $PSScriptRoot "MsdfCache.ps1")

function Resolve-RepoPath {
    param([string]$Path)
    if ([System.IO.Path]::IsPathRooted($Path)) { return [System.IO.Path]::GetFullPath($Path) }
    return [System.IO.Path]::GetFullPath((Join-Path $repoRoot $Path))
}

$generator = Join-Path $PSScriptRoot "msdf-atlas-gen.exe"
if (-not (Test-Path -LiteralPath $generator -PathType Leaf)) {
    throw "MSDF atlas generator not found: $generator"
}

$fonts = @(
    @{
        File = "matrix_sans_print.ttf"
        Chars = "[0x20,0x7E], [0xA0,0x17F], [0x400,0x52F], [0x2000,0x206F], [0x20A0,0x20CF]"
    },
    @{ File = "icons.ttf"; Chars = "[0x20,0x7E]" },
    @{ File = "iconsnur.ttf"; Chars = "[0x20,0x7E]" },
    @{ File = "mediaplayer.ttf"; Chars = "[0xEA00,0xEA08]" },
    @{ File = "weather_icons.ttf"; Chars = "[0xEA00,0xEA1F]" },
    @{
        File = "vanilla_symbols.ttf"
        Chars = "[0x20,0x7E], [0xA0,0x17F], [0x370,0x3FF], [0x400,0x52F], " +
                "[0x2000,0x206F], [0x20A0,0x20CF], [0x2100,0x214F], [0x2190,0x21FF], " +
                "[0x2200,0x22FF], [0x2300,0x23FF], [0x2500,0x257F], [0x2580,0x259F], " +
                "[0x25A0,0x25FF], [0x2600,0x26FF], [0x2700,0x27BF], [0x2900,0x29FF], " +
                "[0x2B00,0x2BFF], [0x1F300,0x1F3FF], [0x1F500,0x1F6FF], [0x1FA00,0x1FAFF]"
    }
)

$fontRootPath = Resolve-RepoPath $FontRoot
$outputRootPath = Resolve-RepoPath $OutputRoot
$cacheRootPath = Resolve-RepoPath $CacheRoot
$manifestRoot = Join-Path $cacheRootPath "font"
$workRoot = Join-Path $repoRoot "build/tmp/font-msdf"
New-Item -ItemType Directory -Force -Path $outputRootPath | Out-Null
New-Item -ItemType Directory -Force -Path $workRoot | Out-Null

$lock = Enter-MsdfCacheLock -CacheRoot $cacheRootPath
try {
    $generatorHash = Get-MsdfFileHash $generator
    $scriptHash = Get-MsdfFileHash $PSCommandPath
    $helperHash = Get-MsdfFileHash (Join-Path $PSScriptRoot "MsdfCache.ps1")
    $generated = 0
    $reused = 0

    foreach ($entry in $fonts) {
        $fontFile = $entry.File
        $font = Join-Path $fontRootPath $fontFile
        if (-not (Test-Path -LiteralPath $font -PathType Leaf)) {
            throw "Font source not found: $font"
        }

        $base = [IO.Path]::GetFileNameWithoutExtension($fontFile)
        $png = Join-Path $outputRootPath "$base.png"
        $json = Join-Path $outputRootPath "$base.json"
        $marker = Join-Path $manifestRoot "$base.sha256"
        $selection = if ($GlyphIdAtlas) { @("-allglyphs") } else { @("-chars", $entry.Chars) }
        $fingerprint = Get-MsdfFingerprint -Parts @(
            'font-msdf-v2', $fontFile, (Get-MsdfFileHash $font),
            $generatorHash, $scriptHash, $helperHash,
            [string][bool]$GlyphIdAtlas, $entry.Chars,
            '-type msdf -format png -size 48 -pxrange 6 -potr -yorigin top -threads 0'
        )

        if (Test-MsdfCacheEntry -Marker $marker -Fingerprint $fingerprint -Png $png -Json $json) {
            $reused++
            continue
        }

        $jobDir = Join-Path $workRoot ([System.Guid]::NewGuid().ToString('N'))
        New-Item -ItemType Directory -Force -Path $jobDir | Out-Null
        $stagedPng = Join-Path $jobDir "atlas.png"
        $stagedJson = Join-Path $jobDir "atlas.json"
        try {
            $previousErrorAction = $ErrorActionPreference
            $ErrorActionPreference = "Continue"
            try {
                & $generator `
                    -font $font `
                    @selection `
                    -type msdf `
                    -format png `
                    -size 48 `
                    -pxrange 6 `
                    -potr `
                    -yorigin top `
                    -threads 0 `
                    -imageout $stagedPng `
                    -json $stagedJson
                $generatorExitCode = $LASTEXITCODE
            } finally {
                $ErrorActionPreference = $previousErrorAction
            }
            if ($generatorExitCode -ne 0 -or
                    -not (Test-Path -LiteralPath $stagedPng -PathType Leaf) -or
                    -not (Test-Path -LiteralPath $stagedJson -PathType Leaf)) {
                throw "MSDF generation failed for $fontFile (exit $generatorExitCode)"
            }

            $metadata = Get-Content -LiteralPath $stagedJson -Raw | ConvertFrom-Json
            $validGlyphs = if ($GlyphIdAtlas) {
                @($metadata.glyphs | Where-Object { $null -ne $_.index })
            } else {
                @($metadata.glyphs | Where-Object { $null -ne $_.unicode })
            }
            if ($validGlyphs.Count -eq 0) {
                throw "MSDF generation produced no resolvable glyphs for $fontFile"
            }

            Copy-Item -LiteralPath $stagedPng -Destination $png -Force
            Copy-Item -LiteralPath $stagedJson -Destination $json -Force
            Save-MsdfCacheEntry -Marker $marker -Fingerprint $fingerprint -Png $png -Json $json
            $generated++
        } finally {
            Remove-Item -LiteralPath $jobDir -Recurse -Force -ErrorAction SilentlyContinue
        }
    }
    Write-Host "Font MSDF: generated $generated, cache hits $reused." -ForegroundColor Green
} finally {
    $lock.Dispose()
}
