# PowerShell 7, Windows x64, SDK de .NET 8 y Rust estable con herramientas MSVC.
param([string]$Output = "$PSScriptRoot\bin\portable")
$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    function Invoke-OndiaTool {
        param([string]$Command, [string[]]$Arguments)
        & $Command @Arguments
        if ($LASTEXITCODE -ne 0) { throw "Falló $Command ($LASTEXITCODE)" }
    }
    New-Item -ItemType Directory -Force bin | Out-Null
    Invoke-OndiaTool 'rustc' @('--edition', '2021', '--test', 'Native/engine.rs', '-o', 'bin/engine-tests.exe')
    Invoke-OndiaTool '.\bin\engine-tests.exe' @()
    Invoke-OndiaTool 'rustc' @('--edition', '2021', '--target', 'x86_64-pc-windows-msvc', '--crate-type', 'cdylib', '-O', '-C', 'panic=abort', '-C', 'strip=symbols', 'Native/engine.rs', '-o', 'Native/ondia_engine.dll')
    Invoke-OndiaTool 'dotnet' @('restore', 'Ondia.csproj', '--locked-mode')
    Invoke-OndiaTool 'dotnet' @('publish', 'Ondia.csproj', '-c', 'Release', '--no-restore', '-o', $Output)
    Copy-Item '..\LICENSE' "$Output\LICENSE.txt"
    Copy-Item 'README.md' "$Output\README.md"
    Copy-Item 'Licenses' "$Output\Licenses" -Recurse -Force
    Get-FileHash "$Output\Ondia.exe"
} finally { Pop-Location }
