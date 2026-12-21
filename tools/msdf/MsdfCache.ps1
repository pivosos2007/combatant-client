<#
This file is part of the Combatant Client distribution.
Copyright (c) 2026 pivosos2007.
Licensed under the GNU General Public License v3.0.
#>

function Get-MsdfFileHash {
    param([Parameter(Mandatory = $true)][string]$Path)
    if (-not [System.IO.File]::Exists($Path)) {
        throw "MSDF cache input not found: $Path"
    }
    return (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToLowerInvariant()
}

function Get-MsdfFingerprint {
    param([Parameter(Mandatory = $true)][string[]]$Parts)
    $bytes = [System.Text.Encoding]::UTF8.GetBytes(($Parts -join "`0"))
    $sha = [System.Security.Cryptography.SHA256]::Create()
    try {
        return ([System.BitConverter]::ToString($sha.ComputeHash($bytes))).Replace('-', '').ToLowerInvariant()
    } finally {
        $sha.Dispose()
    }
}

function Get-MsdfClassFingerprint {
    param([Parameter(Mandatory = $true)][string]$ClassesRoot)
    if (-not (Test-Path -LiteralPath $ClassesRoot -PathType Container)) {
        throw "MSDF preprocessor class directory not found: $ClassesRoot"
    }
    $root = [System.IO.Path]::GetFullPath($ClassesRoot).TrimEnd('\', '/') + [System.IO.Path]::DirectorySeparatorChar
    $parts = New-Object 'System.Collections.Generic.List[string]'
    $classes = @(Get-ChildItem -LiteralPath $ClassesRoot -Filter '*.class' -Recurse -File | Sort-Object FullName)
    if ($classes.Count -eq 0) {
        throw "MSDF preprocessor classes are empty: $ClassesRoot"
    }
    foreach ($class in $classes) {
        $relative = $class.FullName.Substring($root.Length).Replace('\', '/')
        $parts.Add($relative)
        $parts.Add((Get-MsdfFileHash $class.FullName))
    }
    return (Get-MsdfFingerprint -Parts ($parts.ToArray()))
}

function Test-MsdfCacheEntry {
    param(
        [Parameter(Mandatory = $true)][string]$Marker,
        [Parameter(Mandatory = $true)][string]$Fingerprint,
        [Parameter(Mandatory = $true)][string]$Png,
        [Parameter(Mandatory = $true)][string]$Json
    )
    if (-not [System.IO.File]::Exists($Marker) -or
            -not [System.IO.File]::Exists($Png) -or
            -not [System.IO.File]::Exists($Json)) { return $false }
    try {
        $record = [System.IO.File]::ReadAllLines($Marker)
        if ($record.Length -ne 4 -or $record[0] -ne 'msdf-cache-v1' -or
                $record[1] -ne $Fingerprint) { return $false }
        if ((Get-Item -LiteralPath $Png).Length -eq 0 -or
                (Get-Item -LiteralPath $Json).Length -eq 0) { return $false }
        return (((Get-MsdfFileHash $Png) -eq $record[2]) -and
                ((Get-MsdfFileHash $Json) -eq $record[3]))
    } catch {
        return $false
    }
}

function Save-MsdfCacheEntry {
    param(
        [Parameter(Mandatory = $true)][string]$Marker,
        [Parameter(Mandatory = $true)][string]$Fingerprint,
        [Parameter(Mandatory = $true)][string]$Png,
        [Parameter(Mandatory = $true)][string]$Json
    )
    $parent = [System.IO.Path]::GetDirectoryName($Marker)
    [System.IO.Directory]::CreateDirectory($parent) | Out-Null
    $record = @('msdf-cache-v1', $Fingerprint, (Get-MsdfFileHash $Png), (Get-MsdfFileHash $Json))
    $suffix = [System.Guid]::NewGuid().ToString('N')
    $tmp = "$Marker.$suffix.tmp"
    $backup = "$Marker.$suffix.bak"
    try {
        [System.IO.File]::WriteAllLines($tmp, [string[]]$record, [System.Text.Encoding]::ASCII)
        if ([System.IO.File]::Exists($Marker)) {
            # Windows PowerShell converts a null backup path to an empty string, which
            # File.Replace rejects; provide a temporary backup and remove it after the swap.
            [System.IO.File]::Replace($tmp, $Marker, $backup)
            if ([System.IO.File]::Exists($backup)) { [System.IO.File]::Delete($backup) }
        } else {
            [System.IO.File]::Move($tmp, $Marker)
        }
    } finally {
        if (Test-Path -LiteralPath $tmp) { Remove-Item -LiteralPath $tmp -Force }
        if (Test-Path -LiteralPath $backup) { Remove-Item -LiteralPath $backup -Force }
    }
}

function Enter-MsdfCacheLock {
    param([Parameter(Mandatory = $true)][string]$CacheRoot)
    [System.IO.Directory]::CreateDirectory($CacheRoot) | Out-Null
    $path = Join-Path $CacheRoot 'msdf.lock'
    for ($i = 0; $i -lt 3000; $i++) {
        try {
            return [System.IO.File]::Open($path, [System.IO.FileMode]::OpenOrCreate,
                    [System.IO.FileAccess]::ReadWrite, [System.IO.FileShare]::None)
        } catch [System.IO.IOException] {
            if ($i -eq 2999) { throw "Timed out waiting for MSDF cache lock: $path" }
            Start-Sleep -Milliseconds 100
        }
    }
}
