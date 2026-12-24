<#
This file is part of the Combatant Client distribution.
Copyright (c) 2026 pivosos2007.
Licensed under the GNU General Public License v3.0.
#>

param(
    [string]$InputRoot = "src/modules/client/src/main/resources/assets/combatant/svg",
    [string]$OutRoot = "build/generated/resources/svgMsdf/assets/combatant/svg/msdf",
    [int]$Dimension = 64,
    [int]$PxRange = 4,
    [string]$Type = "mtsdf",
    [string]$PreprocessorClasspath = "build/classes/java/svgMsdfTool",
    [string]$JavaExe = "java",
    [string]$PreprocessorClassesRoot = "build/classes/java/svgMsdfTool",
    [string]$CacheRoot = ".gradle/combatant/msdf",
    [switch]$Strict
)

$ErrorActionPreference = "Stop"

$repoRoot = (Resolve-Path "${PSScriptRoot}\..\..").Path

function Resolve-RepoPath {
    param([string]$Path)

    if ([System.IO.Path]::IsPathRooted($Path)) {
        return [System.IO.Path]::GetFullPath($Path)
    }
    return [System.IO.Path]::GetFullPath((Join-Path $repoRoot $Path))
}

$inputRootPath = Resolve-RepoPath $InputRoot
$outRootPath = Resolve-RepoPath $OutRoot
$toolDir = Join-Path $repoRoot "tools/msdf"
$msdfgenPath = Join-Path $toolDir "msdfgen.exe"
$workRoot = Join-Path $repoRoot "build/tmp/svg-msdf"
. (Join-Path $PSScriptRoot "MsdfCache.ps1")
$cacheRootPath = Resolve-RepoPath $CacheRoot
$manifestRoot = Join-Path $cacheRootPath "svg"

function Get-Msdfgen {
    if (Test-Path $msdfgenPath) { return $msdfgenPath }

    $api = "https://api.github.com/repos/Chlumsky/msdfgen/releases/latest"
    $release = Invoke-RestMethod -Uri $api -Headers @{ "User-Agent" = "CombatantSvgMsdfGen" }
    $asset = $release.assets |
            Where-Object { $_.name -match "win64" -and $_.name -match "\.zip$" -and $_.name -notmatch "openmp" } |
            Select-Object -First 1
    if (-not $asset) {
        $asset = $release.assets |
                Where-Object { $_.name -match "win" -and $_.name -match "\.zip$" -and $_.name -notmatch "openmp" } |
                Select-Object -First 1
    }
    if (-not $asset) { throw "No Windows msdfgen zip found in latest release." }

    New-Item -ItemType Directory -Force -Path $toolDir | Out-Null
    $archivePath = Join-Path $toolDir $asset.name
    Invoke-WebRequest -Uri $asset.browser_download_url -OutFile $archivePath -Headers @{ "User-Agent" = "CombatantSvgMsdfGen" }

    $extractDir = Join-Path $toolDir ([System.IO.Path]::GetFileNameWithoutExtension($asset.name))
    Expand-Archive -Path $archivePath -DestinationPath $extractDir -Force
    $found = Get-ChildItem -Path $extractDir -Filter "msdfgen.exe" -Recurse | Select-Object -First 1
    if (-not $found) { throw "msdfgen.exe not found after extraction." }

    Copy-Item $found.FullName -Destination $msdfgenPath -Force
    return $msdfgenPath
}

function Read-ViewBox {
    param([string]$Path)

    [xml]$xml = Get-Content -LiteralPath $Path -Raw
    $root = $xml.DocumentElement
    $viewBox = $root.GetAttribute("viewBox")
    if ($viewBox) {
        $parts = [regex]::Split($viewBox.Trim(), "[,\s]+") | Where-Object { $_ -ne "" }
        if ($parts.Count -eq 4) {
            return @{
                X = [double]::Parse($parts[0], [Globalization.CultureInfo]::InvariantCulture)
                Y = [double]::Parse($parts[1], [Globalization.CultureInfo]::InvariantCulture)
                W = [double]::Parse($parts[2], [Globalization.CultureInfo]::InvariantCulture)
                H = [double]::Parse($parts[3], [Globalization.CultureInfo]::InvariantCulture)
            }
        }
    }

    $w = $root.GetAttribute("width") -replace "[^0-9.+-]", ""
    $h = $root.GetAttribute("height") -replace "[^0-9.+-]", ""
    $width = if ($w) { [double]::Parse($w, [Globalization.CultureInfo]::InvariantCulture) } else { 24.0 }
    $height = if ($h) { [double]::Parse($h, [Globalization.CultureInfo]::InvariantCulture) } else { 24.0 }
    return @{ X = 0.0; Y = 0.0; W = $width; H = $height }
}

function Write-Metadata {
    param(
        [string]$Path,
        [string]$SourceRelative,
        [string]$TextureRelative,
        [hashtable]$ViewBox
    )

    $metadata = [ordered]@{
        type = $Type
        width = $Dimension
        height = $Dimension
        pxRange = $PxRange
        yOrigin = "top"
        source = "combatant:svg/$SourceRelative"
        texture = "combatant:svg/msdf/$TextureRelative"
        viewBox = @($ViewBox.X, $ViewBox.Y, $ViewBox.W, $ViewBox.H)
    }
    $json = $metadata | ConvertTo-Json -Depth 4
    [System.IO.File]::WriteAllText($Path, $json + [Environment]::NewLine, [System.Text.UTF8Encoding]::new($false))
}

if (-not (Test-Path $inputRootPath)) {
    Write-Host "SVG input root not found: $inputRootPath" -ForegroundColor Yellow
    exit 0
}

try {
    $msdfgen = Get-Msdfgen
} catch {
    if ($Strict) { throw }
    Write-Host "msdfgen unavailable; skipping SVG MSDF generation: $($_.Exception.Message)" -ForegroundColor Yellow
    exit 0
}

New-Item -ItemType Directory -Force -Path $outRootPath | Out-Null
New-Item -ItemType Directory -Force -Path $workRoot | Out-Null

$lock = Enter-MsdfCacheLock -CacheRoot $cacheRootPath
try {
    $generatorHash = Get-MsdfFileHash $msdfgen
    $scriptHash = Get-MsdfFileHash $PSCommandPath
    $helperHash = Get-MsdfFileHash (Join-Path $PSScriptRoot "MsdfCache.ps1")
    $preprocessorHash = Get-MsdfClassFingerprint (Resolve-RepoPath $PreprocessorClassesRoot)

    $svgs = @(Get-ChildItem -LiteralPath $inputRootPath -Filter "*.svg" -Recurse -File)
    $inputRootFull = [System.IO.Path]::GetFullPath($inputRootPath).TrimEnd('\', '/') + [System.IO.Path]::DirectorySeparatorChar
    $outputRootFull = [System.IO.Path]::GetFullPath($outRootPath).TrimEnd('\', '/') + [System.IO.Path]::DirectorySeparatorChar
    $manifestRootFull = [System.IO.Path]::GetFullPath($manifestRoot).TrimEnd('\', '/') + [System.IO.Path]::DirectorySeparatorChar
    $expected = [System.Collections.Generic.HashSet[string]]::new([System.StringComparer]::OrdinalIgnoreCase)
    $generated = 0
    $reused = 0
    $skipped = 0

    foreach ($svg in $svgs) {
        $relative = $svg.FullName.Substring($inputRootFull.Length).Replace('\', '/')
        if ($relative.StartsWith("msdf/", [System.StringComparison]::OrdinalIgnoreCase)) { continue }
        $relativeNoExt = $relative.Substring(0, $relative.Length - 4)
        $expected.Add($relativeNoExt) | Out-Null
        $outPng = Join-Path $outRootPath ($relativeNoExt + ".png")
        $outJson = Join-Path $outRootPath ($relativeNoExt + ".json")
        $marker = Join-Path $manifestRoot ($relativeNoExt + ".sha256")
        $fingerprint = Get-MsdfFingerprint -Parts @(
            'svg-msdf-v2', $relative, (Get-MsdfFileHash $svg.FullName),
            $scriptHash, $helperHash, $generatorHash, $preprocessorHash,
            [string]$Dimension, [string]$PxRange, $Type
        )

        if (Test-MsdfCacheEntry -Marker $marker -Fingerprint $fingerprint -Png $outPng -Json $outJson) {
            $reused++
            continue
        }

        $jobDir = Join-Path $workRoot ([System.Guid]::NewGuid().ToString('N'))
        New-Item -ItemType Directory -Force -Path $jobDir | Out-Null
        $outlineSvg = Join-Path $jobDir "outline.svg"
        $stagedPng = Join-Path $jobDir "atlas.png"
        $stagedJson = Join-Path $jobDir "atlas.json"
        try {
            $viewBox = Read-ViewBox $svg.FullName
            if ($viewBox.W -le 0 -or $viewBox.H -le 0) { throw "invalid viewBox" }

            $preprocessOutput = & $JavaExe -cp $PreprocessorClasspath combatant.client.render.engine.svg.SvgMsdfPreprocessor $svg.FullName $outlineSvg 2>&1
            if ($LASTEXITCODE -ne 0) { throw "svg preprocessor failed: $preprocessOutput" }
            if (-not (Test-Path -LiteralPath $outlineSvg)) { throw "outline svg was not produced" }

            $scale = [Math]::Min($Dimension / $viewBox.W, $Dimension / $viewBox.H)
            $translateX = -$viewBox.X
            $translateY = -$viewBox.Y

            $msdfgenOutput = & $msdfgen $Type -svg $outlineSvg -o $stagedPng -dimensions $Dimension $Dimension -pxrange $PxRange -scale $scale -translate $translateX $translateY 2>&1
            if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $stagedPng)) { throw "msdfgen failed: $msdfgenOutput" }

            Write-Metadata $stagedJson $relative ($relativeNoExt + ".png") $viewBox
            New-Item -ItemType Directory -Force -Path ([System.IO.Path]::GetDirectoryName($outPng)) | Out-Null
            Copy-Item -LiteralPath $stagedPng -Destination $outPng -Force
            Copy-Item -LiteralPath $stagedJson -Destination $outJson -Force
            Save-MsdfCacheEntry -Marker $marker -Fingerprint $fingerprint -Png $outPng -Json $outJson
            $generated++
        } catch {
            $skipped++
            foreach ($path in @($marker, $outPng, $outJson)) {
                if (Test-Path -LiteralPath $path) { Remove-Item -LiteralPath $path -Force }
            }
            $message = "Skipped ${relative}: $($_.Exception.Message)"
            if ($Strict) { throw $message }
            Write-Host $message -ForegroundColor Yellow
        } finally {
            Remove-Item -LiteralPath $jobDir -Recurse -Force -ErrorAction SilentlyContinue
        }
    }

    # Removed SVGs must not leave resources or cache records in the next JAR.
    foreach ($png in @(Get-ChildItem -LiteralPath $outRootPath -Filter "*.png" -Recurse -File)) {
        $relative = $png.FullName.Substring($outputRootFull.Length).Replace('\', '/')
        $name = $relative.Substring(0, $relative.Length - 4)
        if (-not $expected.Contains($name)) {
            Remove-Item -LiteralPath $png.FullName -Force
            $json = Join-Path $outRootPath ($name + ".json")
            if (Test-Path -LiteralPath $json) { Remove-Item -LiteralPath $json -Force }
        }
    }
    foreach ($jsonFile in @(Get-ChildItem -LiteralPath $outRootPath -Filter "*.json" -Recurse -File)) {
        $relative = $jsonFile.FullName.Substring($outputRootFull.Length).Replace('\', '/')
        $name = $relative.Substring(0, $relative.Length - 5)
        if (-not $expected.Contains($name)) { Remove-Item -LiteralPath $jsonFile.FullName -Force }
    }
    if (Test-Path -LiteralPath $manifestRoot) {
        foreach ($markerFile in @(Get-ChildItem -LiteralPath $manifestRoot -Filter "*.sha256" -Recurse -File)) {
            $relative = $markerFile.FullName.Substring($manifestRootFull.Length).Replace('\', '/')
            $name = $relative.Substring(0, $relative.Length - 7)
            if (-not $expected.Contains($name)) { Remove-Item -LiteralPath $markerFile.FullName -Force }
        }
    }
    Write-Host "SVG MSDF: generated $generated, cache hits $reused, skipped $skipped." -ForegroundColor Green
} finally {
    $lock.Dispose()
}
