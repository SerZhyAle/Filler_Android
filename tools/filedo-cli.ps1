<#
.SYNOPSIS
    Shared FileDO CLI wrapper with capability probing, friction diagnostics, stats telemetry, and native fallbacks.

.DESCRIPTION
    Dot-sourced helper library for Filler repository automation scripts (FILLER-0130 / FILLER-0176 / FILEDO-0312).
    Compatible with PowerShell 7 (pwsh) and Windows PowerShell 5.1 (powershell) under Set-StrictMode -Version Latest.
    Probes `filedo commands --json` once per process, passes `nohist` only on operations that advertise it,
    passes `--json`, surfaces CLI/JSON friction (and optional JSONL telemetry via FILEDO_CLI_FRICTION_LOG),
    logs per-call JSONL statistics outside the repository (canon:CANONR-0751 schema via FILEDO_CLI_STATS_LOG,
    defaulting to filedo-stats.jsonl under SZA_PORTFOLIO_ROOT or %USERPROFILE%\.sza\portfolio when that folder
    exists; 0/off/none/false disables), and falls back cleanly to native PowerShell/.NET when `filedo.exe` is
    absent (for example on CI runners), disabled via FILEDO_CLI_DISABLE=1, or lacks the requested operation or
    option (an older build).

    Verified by: tools/test-filedo-cli.ps1
#>

if (-not (Get-Variable -Name 'FileDoCliProbed' -Scope Script -ErrorAction SilentlyContinue)) {
    $script:FileDoCliProbed = $false
}
if (-not (Get-Variable -Name 'FileDoCliCache' -Scope Script -ErrorAction SilentlyContinue)) {
    $script:FileDoCliCache = $null
}
if (-not (Get-Variable -Name 'FileDoCliFallbackReason' -Scope Script -ErrorAction SilentlyContinue)) {
    $script:FileDoCliFallbackReason = ''
}

function Reset-FileDoCliCache {
    $script:FileDoCliCache = $null
    $script:FileDoCliProbed = $false
    $script:FileDoCliFallbackReason = ''
}

function Resolve-FileDoStatsLogPath {
    $override = $env:FILEDO_CLI_STATS_LOG
    if (-not [string]::IsNullOrWhiteSpace($override)) {
        $trimmed = $override.Trim()
        if ($trimmed -iin @('0', 'off', 'none', 'false')) { return '' }
        return $trimmed
    }
    $pqRoot = $env:SZA_PORTFOLIO_ROOT
    if ([string]::IsNullOrWhiteSpace($pqRoot)) {
        $profileDir = $env:USERPROFILE
        if ([string]::IsNullOrWhiteSpace($profileDir)) { $profileDir = [Environment]::GetFolderPath('UserProfile') }
        if ([string]::IsNullOrWhiteSpace($profileDir)) { return '' }
        $pqRoot = Join-Path (Join-Path $profileDir '.sza') 'portfolio'
    }
    if (-not [IO.Directory]::Exists($pqRoot)) { return '' }
    return (Join-Path $pqRoot 'filedo-stats.jsonl')
}

function Get-FileDoFallbackReason {
    param([string]$Default = 'op-missing')
    if ($env:FILEDO_CLI_DISABLE -eq '1') { return 'disabled' }
    if (-not [string]::IsNullOrEmpty($script:FileDoCliFallbackReason)) { return $script:FileDoCliFallbackReason }
    return $Default
}

function Get-FileDoStatsRepoName {
    return 'filler-mob'
}

function Write-FileDoStatRecord {
    param(
        [Parameter(Mandatory)][string]$Step,
        [Parameter(Mandatory)][ValidateSet('filedo', 'fallback')][string]$Way,
        [Parameter(Mandatory)][double]$Ms,
        [int]$ExitCode = 0,
        [string]$Reason = '',
        [string]$Operation = '',
        [string]$Repo = ''
    )

    try {
        $logPath = Resolve-FileDoStatsLogPath
        if ([string]::IsNullOrWhiteSpace($logPath)) { return }
        if (-not [string]::IsNullOrWhiteSpace($env:FILEDO_CLI_STATS_LOG)) {
            $dir = Split-Path -Parent $logPath
            if ($dir -and -not [IO.Directory]::Exists($dir)) {
                [void][IO.Directory]::CreateDirectory($dir)
            }
        }
        $repoName = if (-not [string]::IsNullOrWhiteSpace($Repo)) { $Repo } else { Get-FileDoStatsRepoName }
        $row = [ordered]@{
            timestampUtc = [DateTime]::UtcNow.ToString('o')
            step         = $Step
            operation    = $Operation
            way          = $Way
            ms           = [Math]::Round([Math]::Max(0.0, $Ms), 2)
            exitCode     = $ExitCode
            reason       = $Reason
            repo         = $repoName
            pid          = $PID
        }
        $line = ($row | ConvertTo-Json -Compress -Depth 3) + [Environment]::NewLine
        $utf8 = [Text.UTF8Encoding]::new($false)
        for ($attempt = 0; $attempt -lt 2; $attempt++) {
            try {
                [IO.File]::AppendAllText($logPath, $line, $utf8)
                break
            } catch [IO.IOException] {
                if ($attempt -eq 0) { Start-Sleep -Milliseconds 15 }
            }
        }
    } catch {
        # Never turn statistics telemetry into a caller failure.
    }
}

function Write-FileDoFrictionRecord {
    param(
        [Parameter(Mandatory)][string]$Operation,
        [Parameter(Mandatory)][string[]]$Arguments,
        [Parameter(Mandatory)][int]$ExitCode,
        [Parameter(Mandatory)][string]$Friction,
        [string]$FixHint = '',
        [string]$RawTail = ''
    )

    $logPath = $env:FILEDO_CLI_FRICTION_LOG
    if ([string]::IsNullOrWhiteSpace($logPath)) { return }

    try {
        $dir = Split-Path -Parent $logPath
        if ($dir -and -not [IO.Directory]::Exists($dir)) {
            [void][IO.Directory]::CreateDirectory($dir)
        }
        $tail = if ($RawTail.Length -gt 600) { $RawTail.Substring($RawTail.Length - 600) } else { $RawTail }
        $row = [ordered]@{
            timestampUtc = [DateTime]::UtcNow.ToString('o')
            operation    = $Operation
            arguments    = @($Arguments)
            exitCode     = $ExitCode
            friction     = $Friction
            fixHint      = $FixHint
            outputTail   = $tail
        }
        $line = ($row | ConvertTo-Json -Compress -Depth 4) + [Environment]::NewLine
        [IO.File]::AppendAllText($logPath, $line, [Text.UTF8Encoding]::new($false))
    } catch {
        # Never turn friction telemetry into a caller failure.
    }
}

function Get-FileDoFrictionFixHint {
    param(
        [string]$Operation,
        [int]$ExitCode,
        [string]$FrictionText,
        [string]$RawText
    )

    $combined = "$FrictionText $RawText"
    if ($combined -match 'nohist|Expected --name with one non-empty value') {
        return "Accept/ignore 'nohist' across all FileDO command families or gate by 'commands --json' options."
    }
    if ($combined -match 'non-JSON|JSON parse|empty output') {
        return "Ensure 'filedo $Operation --json' emits a single valid JSON object on stdout even on errors."
    }
    if ($combined -match 'ExitCode mismatch') {
        return "Align process exitCode with the JSON payload 'exitCode' field for 'filedo $Operation'."
    }
    if ($ExitCode -eq 10) {
        return "Verify CLI argument order/flags for 'filedo $Operation' against 'filedo commands --json'."
    }
    return "Inspect 'filedo $Operation' failure (exit $ExitCode) and log a FileDO fix ticket if unexpected."
}

function Invoke-FileDoExe {
    # FileDO writes UTF-8, while PowerShell decodes a native program with the console encoding: an OEM console
    # (cp866) would damage every non-ASCII path in the answer.
    param(
        [Parameter(Mandatory)][string]$Exe,
        [Parameter(Mandatory)][AllowEmptyString()][string[]]$Arguments,
        [string]$StdinText
    )
    $saved = $null
    try {
        $saved = [Console]::OutputEncoding
        [Console]::OutputEncoding = New-Object System.Text.UTF8Encoding($false)
    } catch {
        $saved = $null
    }
    try {
        if ($PSBoundParameters.ContainsKey('StdinText')) {
            $OutputEncoding = New-Object System.Text.UTF8Encoding($false)
            $StdinText | & $Exe @Arguments 2>&1
        } else {
            & $Exe @Arguments 2>&1
        }
    } finally {
        if ($null -ne $saved) {
            try { [Console]::OutputEncoding = $saved } catch { }
        }
    }
}

function Find-FileDoOnPath {
    # Direct PATH scan avoids Get-Command's multi-second module scan when filedo is absent (for example on CI).
    # On Windows only names with an extension count: an extensionless Git Bash shim in ~/bin opens the app picker.
    $names = if ($env:OS -eq 'Windows_NT') { 'filedo.exe', 'filedo.com', 'filedo.cmd', 'filedo.bat' } else { 'filedo' }
    foreach ($dir in ([string]$env:PATH).Split([IO.Path]::PathSeparator)) {
        $dir = $dir.Trim().Trim('"')
        if (-not $dir) { continue }
        foreach ($name in $names) {
            $candidate = "$($dir.TrimEnd('\', '/'))$([IO.Path]::DirectorySeparatorChar)$name"
            if ([IO.File]::Exists($candidate)) { return $candidate }
        }
    }
    return $null
}

function Resolve-FileDoCli {
    if ($env:FILEDO_CLI_DISABLE -eq '1') {
        $script:FileDoCliFallbackReason = 'disabled'
        return $null
    }
    if ($script:FileDoCliProbed) {
        return $script:FileDoCliCache
    }
    $script:FileDoCliProbed = $true
    $probeSw = [Diagnostics.Stopwatch]::StartNew()

    $candidates = New-Object System.Collections.Generic.List[string]
    if (-not [string]::IsNullOrWhiteSpace($env:FILEDO_CLI_EXE)) {
        [void]$candidates.Add($env:FILEDO_CLI_EXE)
    }
    $onPath = Find-FileDoOnPath
    if ($onPath) {
        [void]$candidates.Add($onPath)
    }
    if (-not [string]::IsNullOrWhiteSpace($env:SZA_DELIVERY_ROOT)) {
        [void]$candidates.Add((Join-Path $env:SZA_DELIVERY_ROOT 'filedo.exe'))
    }
    [void]$candidates.Add('C:\GD\tc\SZA\_APP\filedo.exe')

    $exe = $null
    foreach ($c in $candidates) {
        if ($c -and (Test-Path -LiteralPath $c -PathType Leaf)) {
            $exe = $c
            break
        }
    }
    if (-not $exe) {
        $probeSw.Stop()
        $script:FileDoCliCache = $null
        $script:FileDoCliFallbackReason = 'exe-missing'
        Write-FileDoStatRecord -Step 'probe' -Way 'fallback' -Ms $probeSw.Elapsed.TotalMilliseconds -ExitCode -1 -Reason 'exe-missing' -Operation 'commands'
        return $null
    }

    $ops = New-Object 'System.Collections.Generic.HashSet[string]' ([System.StringComparer]::OrdinalIgnoreCase)
    $noHistOps = New-Object 'System.Collections.Generic.HashSet[string]' ([System.StringComparer]::OrdinalIgnoreCase)
    $options = @{}
    try {
        $raw = Invoke-FileDoExe -Exe $exe -Arguments @('commands', '--json')
        $code = $LASTEXITCODE
        $text = ($raw | Out-String).Trim()
        if ($code -ne 0 -or -not $text) {
            $friction = "friction on 'commands --json': exit=$code"
            $hint = "Ensure 'filedo commands --json' returns exit 0 and valid JSON."
            Write-Warning "[filedo-cli] $friction | fix: $hint"
            Write-FileDoFrictionRecord -Operation 'commands' -Arguments @('commands', '--json') -ExitCode $code -Friction $friction -FixHint $hint -RawTail $text
            $probeSw.Stop()
            $script:FileDoCliCache = $null
            $script:FileDoCliFallbackReason = 'probe-failed'
            Write-FileDoStatRecord -Step 'probe' -Way 'fallback' -Ms $probeSw.Elapsed.TotalMilliseconds -ExitCode $code -Reason 'probe-failed' -Operation 'commands'
            return $null
        }
        $manifest = $text | ConvertFrom-Json
        if ($manifest.PSObject.Properties['families']) {
            foreach ($fam in @($manifest.families)) {
                foreach ($op in @($fam.operations)) {
                    if ($op.PSObject.Properties['name'] -and $op.name) {
                        $opName = [string]$op.name
                        [void]$ops.Add($opName)
                        if ($op.PSObject.Properties['options']) {
                            $options[$opName] = [string[]]@($op.options)
                            if (@($op.options) -contains 'nohist') {
                                [void]$noHistOps.Add($opName)
                            }
                        }
                    }
                }
            }
        }
        if ($manifest.PSObject.Properties['commands']) {
            foreach ($c in @($manifest.commands)) {
                if ($c.PSObject.Properties['name'] -and $c.name) {
                    [void]$ops.Add([string]$c.name)
                }
            }
        }
    } catch {
        $friction = "friction probing '$exe commands --json': $($_.Exception.Message)"
        $hint = "Ensure 'filedo commands --json' outputs valid UTF-8 JSON."
        Write-Warning "[filedo-cli] $friction | fix: $hint"
        Write-FileDoFrictionRecord -Operation 'commands' -Arguments @('commands', '--json') -ExitCode -1 -Friction $friction -FixHint $hint -RawTail $_.Exception.Message
        $probeSw.Stop()
        $script:FileDoCliCache = $null
        $script:FileDoCliFallbackReason = 'probe-error'
        Write-FileDoStatRecord -Step 'probe' -Way 'fallback' -Ms $probeSw.Elapsed.TotalMilliseconds -ExitCode -1 -Reason 'probe-error' -Operation 'commands'
        return $null
    }

    $probeSw.Stop()
    $script:FileDoCliFallbackReason = ''
    $script:FileDoCliCache = @{
        Exe       = $exe
        Ops       = $ops
        NoHistOps = $noHistOps
        Options   = $options
    }
    Write-FileDoStatRecord -Step 'probe' -Way 'filedo' -Ms $probeSw.Elapsed.TotalMilliseconds -ExitCode 0 -Operation 'commands'
    return $script:FileDoCliCache
}

function Test-FileDoCliOption {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Operation,
        [Parameter(Mandatory)][string]$Option
    )
    $cli = Resolve-FileDoCli
    if ($null -eq $cli -or -not $cli.ContainsKey('Options') -or -not $cli.Options.ContainsKey($Operation)) {
        return $false
    }
    return ($cli.Options[$Operation] -contains $Option)
}

function Test-FileDoCliOperation {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Name
    )
    $cli = Resolve-FileDoCli
    if ($null -eq $cli) { return $false }
    return $cli.Ops.Contains($Name)
}

function Invoke-FileDoJson {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Operation,
        [Parameter(Mandatory)][string[]]$Arguments,
        [int[]]$AllowExitCodes = @(0),
        [string]$Step = '',
        [switch]$NoStat,
        [string]$StdinText
    )
    $sw = if (-not $NoStat) { [Diagnostics.Stopwatch]::StartNew() } else { $null }
    $statStep = if (-not [string]::IsNullOrWhiteSpace($Step)) { $Step } else { $Operation }
    $cli = Resolve-FileDoCli
    if ($null -eq $cli -or -not $cli.Ops.Contains($Operation)) {
        if ($null -ne $sw) {
            $sw.Stop()
            Write-FileDoStatRecord -Step $statStep -Way 'fallback' -Ms $sw.Elapsed.TotalMilliseconds -ExitCode -1 -Reason (Get-FileDoFallbackReason 'op-missing') -Operation $Operation
        }
        return [pscustomobject]@{
            Available = $false
            Ok        = $false
            ExitCode  = -1
            Json      = $null
            Raw       = ''
            Friction  = $null
            FixHint   = $null
        }
    }

    $argv = New-Object System.Collections.Generic.List[string]
    foreach ($a in $Arguments) {
        if ($null -ne $a -and $a -ne '') { [void]$argv.Add([string]$a) }
    }
    if ($cli.NoHistOps.Contains($Operation) -and ($argv -notcontains 'nohist') -and ($argv -notcontains 'no_history')) {
        [void]$argv.Add('nohist')
    }
    if ($argv -notcontains '--json') {
        [void]$argv.Add('--json')
    }

    $stdin = @{}
    if ($PSBoundParameters.ContainsKey('StdinText')) { $stdin.StdinText = $StdinText }
    $rawLines = @(Invoke-FileDoExe -Exe $cli.Exe -Arguments $argv.ToArray() @stdin)
    $exitCode = $LASTEXITCODE
    $rawText = ($rawLines | ForEach-Object { [string]$_ }) -join "`n"
    $lastLine = @($rawLines | ForEach-Object { ([string]$_).Trim() } | Where-Object { $_ }) | Select-Object -Last 1

    $parsed = $null
    $parseErr = $null
    if ($lastLine -and $lastLine.StartsWith('{')) {
        try {
            $parsed = $lastLine | ConvertFrom-Json
        } catch {
            $parseErr = $_.Exception.Message
        }
    } elseif ($lastLine) {
        $parseErr = "non-JSON output: $lastLine"
    } else {
        $parseErr = 'empty output'
    }

    $friction = $null
    if ($parseErr) {
        $friction = "JSON parse friction on '$Operation' (exit $exitCode): $parseErr"
    } elseif ($parsed.PSObject.Properties['exitCode'] -and [int]$parsed.exitCode -ne $exitCode) {
        $friction = "ExitCode mismatch on '$Operation': process=$exitCode json=$($parsed.exitCode)"
    } elseif ($AllowExitCodes -notcontains $exitCode) {
        $msg = if ($parsed.PSObject.Properties['message'] -and $parsed.message) { [string]$parsed.message } else { $lastLine }
        $friction = "Command '$Operation' exited $($exitCode): $msg"
    }

    $fixHint = $null
    if ($friction) {
        $fixHint = Get-FileDoFrictionFixHint -Operation $Operation -ExitCode $exitCode -FrictionText $friction -RawText $rawText
        Write-Warning "[filedo-cli] $friction | fix: $fixHint"
        Write-FileDoFrictionRecord -Operation $Operation -Arguments $argv.ToArray() -ExitCode $exitCode -Friction $friction -FixHint $fixHint -RawTail $rawText
    }

    if ($null -ne $sw) {
        $sw.Stop()
        Write-FileDoStatRecord -Step $statStep -Way 'filedo' -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Operation $Operation
    }

    $ok = ($AllowExitCodes -contains $exitCode) -and ($null -ne $parsed)
    return [pscustomobject]@{
        Available = $true
        Ok        = $ok
        ExitCode  = $exitCode
        Json      = $parsed
        Raw       = $rawText
        Friction  = $friction
        FixHint   = $fixHint
    }
}

function ConvertTo-FileDoFullPath([string]$Path) {
    if ([IO.Path]::IsPathRooted($Path)) {
        return [IO.Path]::GetFullPath($Path)
    }
    return [IO.Path]::GetFullPath((Join-Path (Get-Location).Path $Path))
}

function New-FileDoDirectory {
    <#
    .SYNOPSIS
        Ensures every directory in -Path exists via `filedo mkdir <path>.. --permanent --no-undo --json`,
        falling back to [IO.Directory]::CreateDirectory when FileDO is unavailable or disabled.
    #>
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][AllowEmptyCollection()][string[]]$Path,
        [switch]$Permanent,
        [switch]$Undoable
    )
    if ($Path.Count -eq 0) { return }
    $seen = New-Object 'System.Collections.Generic.HashSet[string]' ([System.StringComparer]::OrdinalIgnoreCase)
    $missing = New-Object System.Collections.Generic.List[string]
    foreach ($p in $Path) {
        if ([string]::IsNullOrWhiteSpace($p)) { continue }
        $full = ConvertTo-FileDoFullPath $p
        if (-not [IO.Directory]::Exists($full) -and $seen.Add($full)) {
            [void]$missing.Add($full)
        }
    }
    if ($missing.Count -eq 0) { return }
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        if (Test-FileDoCliOperation 'mkdir') {
            $way = 'filedo'
            $extra = New-Object System.Collections.Generic.List[string]
            if ($Permanent -or -not $Undoable) {
                if (Test-FileDoCliOption -Operation 'mkdir' -Option '--permanent') {
                    [void]$extra.Add('--permanent')
                }
                if (Test-FileDoCliOption -Operation 'mkdir' -Option '--no-undo') {
                    [void]$extra.Add('--no-undo')
                }
            }
            # Keep each command line comfortably below Windows CreateProcess limits (~32 KB).
            $chunk = New-Object System.Collections.Generic.List[string]
            $chunkLen = 0
            $chunks = New-Object System.Collections.Generic.List[object]
            foreach ($dir in $missing) {
                $addLen = $dir.Length + 3
                if ($chunk.Count -gt 0 -and ($chunkLen + $addLen) -gt 24000) {
                    [void]$chunks.Add($chunk.ToArray())
                    $chunk = New-Object System.Collections.Generic.List[string]
                    $chunkLen = 0
                }
                [void]$chunk.Add($dir)
                $chunkLen += $addLen
            }
            if ($chunk.Count -gt 0) {
                [void]$chunks.Add($chunk.ToArray())
            }
            foreach ($dirs in $chunks) {
                $argsList = New-Object System.Collections.Generic.List[string]
                [void]$argsList.Add('mkdir')
                foreach ($dir in $dirs) { [void]$argsList.Add($dir) }
                foreach ($opt in $extra) { [void]$argsList.Add($opt) }
                $res = Invoke-FileDoJson -Operation 'mkdir' -Arguments $argsList.ToArray() -AllowExitCodes @(0) -NoStat
                $exitCode = $res.ExitCode
                if (-not $res.Ok) {
                    $label = if (@($dirs).Count -eq 1) { "'$($dirs[0])'" } else { "$(@($dirs).Count) folders" }
                    throw "filedo mkdir failed for $label (exit $($res.ExitCode)): $($res.Friction)"
                }
            }
            return
        }
        $reason = Get-FileDoFallbackReason 'op-missing'
        foreach ($full in $missing) {
            [void][IO.Directory]::CreateDirectory($full)
        }
        $exitCode = 0
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        if ($way -eq 'fallback' -and -not $reason) { $reason = 'error' }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'mkdir' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'mkdir'
    }
}

function Get-FileDoList {
    <#
    .SYNOPSIS
        Lists files, directories, or both under -Path matching -Filter (direct children or recursive)
        as [IO.FileInfo]/[IO.DirectoryInfo] via `filedo list`, falling back to Get-ChildItem when
        FileDO is unavailable or its `list` does not advertise --exclude-hidden (or --exclude-dir /
        --keep-dir when requested).
    .DESCRIPTION
        A build that advertises `list --exclude-hidden` (filedo:FILEDO-1132) also walks folders ending
        with a dot or space (filedo:FILEDO-1094) and keeps 100-ns modTime (filedo:FILEDO-1106), so no
        service is needed; an older build runs native with reason `old-build`. Hidden entries are
        skipped unless -IncludeHidden is set, as Get-ChildItem without -Force does. -ExcludeDir and
        -KeepDir map to `filedo list --exclude-dir` / `--keep-dir` (filedo:FILEDO-1491).
    #>
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [string]$Filter = '*',
        [ValidateSet('file', 'dir', 'all')][string]$Type = 'file',
        [switch]$Recurse,
        [switch]$IncludeHidden,
        [string[]]$ExcludeDir = @(),
        [string[]]$KeepDir = @()
    )
    $full = ConvertTo-FileDoFullPath $Path
    if (-not [IO.Directory]::Exists($full)) { return @() }
    $baseStep = switch ($Type) {
        'dir' { 'list-dirs' }
        'all' { 'list-items' }
        default { 'list-files' }
    }
    $statStep = if ($Recurse) { "$baseStep-recurse" } else { $baseStep }
    $cleanExclude = @($ExcludeDir | Where-Object { -not [string]::IsNullOrWhiteSpace($_) })
    $cleanKeep = @($KeepDir | Where-Object { -not [string]::IsNullOrWhiteSpace($_) })
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        if (-not (Test-FileDoCliOperation 'list')) {
            $reason = Get-FileDoFallbackReason 'op-missing'
        } elseif (-not (Test-FileDoCliOption -Operation 'list' -Option '--exclude-hidden')) {
            $reason = 'old-build'
        } elseif ($cleanExclude.Count -gt 0 -and -not (Test-FileDoCliOption -Operation 'list' -Option '--exclude-dir')) {
            $reason = 'old-build'
        } elseif ($cleanKeep.Count -gt 0 -and -not (Test-FileDoCliOption -Operation 'list' -Option '--keep-dir')) {
            $reason = 'old-build'
        } else {
            try {
                $argsList = New-Object System.Collections.Generic.List[string]
                [void]$argsList.Add('list')
                [void]$argsList.Add($full)
                if (-not $Recurse) {
                    [void]$argsList.Add('--depth')
                    [void]$argsList.Add('1')
                }
                if ($Filter -and $Filter -ne '*') {
                    [void]$argsList.Add('--name')
                    [void]$argsList.Add($Filter)
                }
                [void]$argsList.Add('--type')
                [void]$argsList.Add($Type)
                if (-not $IncludeHidden) { [void]$argsList.Add('--exclude-hidden') }
                foreach ($ex in $cleanExclude) {
                    [void]$argsList.Add('--exclude-dir')
                    [void]$argsList.Add($ex)
                }
                foreach ($kp in $cleanKeep) {
                    [void]$argsList.Add('--keep-dir')
                    [void]$argsList.Add($kp)
                }
                if (($cleanExclude.Count -gt 0 -or $cleanKeep.Count -gt 0) -and (Test-FileDoCliOption -Operation 'list' -Option '--full-walk')) {
                    [void]$argsList.Add('--full-walk')
                }
                $res = Invoke-FileDoJson -Operation 'list' -Arguments $argsList.ToArray() -AllowExitCodes @(0) -NoStat
                if ($res.Ok -and $res.Json -and $res.Json.PSObject.Properties['data'] -and $res.Json.data -and
                    -not $res.Json.data.truncated -and -not $res.Json.data.incomplete -and
                    $res.Json.PSObject.Properties['numbers'] -and [int]$res.Json.numbers.unreadableEntries -eq 0) {
                    $way = 'filedo'
                    $exitCode = 0
                    $rawEntries = if ($Type -eq 'file') {
                        if ($res.Json.data.PSObject.Properties['files']) { @($res.Json.data.files) } else { @() }
                    } else {
                        if ($res.Json.data.PSObject.Properties['entries']) { @($res.Json.data.entries) } else { @() }
                    }
                    $found = New-Object System.Collections.Generic.List[object]
                    # The listing is the existence proof: no stat per entry. The constructor normalizes the path.
                    $allTypes = $Type -eq 'all'
                    $dirsOnly = $Type -eq 'dir'
                    # Add() copies the note property; an Add-Member per entry costs more than the listing itself.
                    # Not Update-TypeData: Get-ChildItem then fails on its own PSIsContainer.
                    $isFile = [psnoteproperty]::new('PSIsContainer', $false)
                    $isFolder = [psnoteproperty]::new('PSIsContainer', $true)
                    foreach ($entry in $rawEntries) {
                        try {
                            $relPath = [string]$entry.path
                            if (-not $relPath) { continue }
                            $itemPath = [IO.Path]::Combine($full, $relPath)
                            if ($dirsOnly -or ($allTypes -and $entry.PSObject.Properties['isDir'] -and $entry.isDir)) {
                                $info = [IO.DirectoryInfo]::new($itemPath)
                                $info.PSObject.Properties.Add($isFolder)
                            } else {
                                $info = [IO.FileInfo]::new($itemPath)
                                $info.PSObject.Properties.Add($isFile)
                            }
                            $found.Add($info)
                        } catch { }
                    }
                    return $found.ToArray()
                }
                $reason = if ($res.Ok) { 'partial-result' } else { 'filedo-failed' }
            } catch {
                $reason = 'error'
                Write-Warning "[filedo-cli] list of '$Path' fell back to native: $($_.Exception.Message)"
            }
        }
        $way = 'fallback'
        $exitCode = 0
        if ($cleanExclude.Count -gt 0) {
            $matchDirPattern = {
                param([string]$DirName, [string]$RelPath, [string[]]$Patterns)
                foreach ($pat in $Patterns) {
                    $norm = $pat.Replace('\', '/').Trim('/')
                    if (-not $norm) { continue }
                    if ($norm.Contains('/')) {
                        $regexPat = '^' + ([regex]::Escape($norm) -replace '\\\*\\\*/', '(.*/)?' -replace '/\\\*\\\*', '(/.*)?' -replace '\\\*\\\*', '.*' -replace '\\\*', '[^/]*' -replace '\\\?', '[^/]') + '$'
                        if ($RelPath -match "(?i)$regexPat") { return $true }
                        if ($norm -match '^(.*?)/\*\*$' -and $Matches[1]) {
                            $baseRegex = '^' + ([regex]::Escape($Matches[1]) -replace '\\\*\\\*/', '(.*/)?' -replace '\\\*\\\*', '.*' -replace '\\\*', '[^/]*' -replace '\\\?', '[^/]') + '$'
                            if ($RelPath -match "(?i)$baseRegex") { return $true }
                        }
                    } else {
                        if ($DirName -like $norm) { return $true }
                    }
                }
                return $false
            }
            $nameMatch = [System.Management.Automation.WildcardPattern]::new($Filter, [System.Management.Automation.WildcardOptions]::IgnoreCase)
            $out = New-Object System.Collections.Generic.List[object]
            $stack = New-Object System.Collections.Generic.Stack[object]
            $stack.Push([pscustomobject]@{ Full = $full; Rel = ''; Kept = $false })
            while ($stack.Count -gt 0) {
                $cur = $stack.Pop()
                $entries = @(Get-ChildItem -LiteralPath $cur.Full -Force:$IncludeHidden -ErrorAction SilentlyContinue)
                foreach ($entry in $entries) {
                    $childRel = if ($cur.Rel) { "$($cur.Rel)/$($entry.Name)" } else { $entry.Name }
                    if ($entry.PSIsContainer) {
                        $kept = $cur.Kept -or (& $matchDirPattern $entry.Name $childRel $cleanKeep)
                        $excluded = (-not $kept) -and (& $matchDirPattern $entry.Name $childRel $cleanExclude)
                        if ($excluded) { continue }
                        if (($Type -eq 'dir' -or $Type -eq 'all') -and $nameMatch.IsMatch($entry.Name)) {
                            $out.Add($entry)
                        }
                        if ($Recurse) {
                            $stack.Push([pscustomobject]@{ Full = $entry.FullName; Rel = $childRel; Kept = $kept })
                        }
                    } else {
                        if (($Type -eq 'file' -or $Type -eq 'all') -and $nameMatch.IsMatch($entry.Name)) {
                            $out.Add($entry)
                        }
                    }
                }
            }
            return $out.ToArray()
        }
        if ($Type -eq 'file') {
            return @(Get-ChildItem -LiteralPath $full -Filter $Filter -File -Recurse:$Recurse -Force:$IncludeHidden -ErrorAction SilentlyContinue)
        }
        if ($Type -eq 'dir') {
            return @(Get-ChildItem -LiteralPath $full -Filter $Filter -Directory -Recurse:$Recurse -Force:$IncludeHidden -ErrorAction SilentlyContinue)
        }
        return @(Get-ChildItem -LiteralPath $full -Filter $Filter -Recurse:$Recurse -Force:$IncludeHidden -ErrorAction SilentlyContinue)
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step $statStep -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'list'
    }
}

function Get-FileDoDirectories {
    <#
    .SYNOPSIS
        Child directories under -Path matching -Filter (direct children by default, or recursive)
        as [IO.DirectoryInfo] via Get-FileDoList -Type dir.
    #>
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [string]$Filter = '*',
        [switch]$Recurse,
        [switch]$IncludeHidden
    )
    return @(Get-FileDoList -Path $Path -Filter $Filter -Type 'dir' -Recurse:$Recurse -IncludeHidden:$IncludeHidden)
}

function Get-FileDoSha256 {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [switch]$Upper
    )
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        $full = ConvertTo-FileDoFullPath $Path
        $res = Invoke-FileDoJson -Operation 'hash' -Arguments @('hash', $full) -NoStat
        if ($res.Available) {
            $way = 'filedo'
            $exitCode = $res.ExitCode
            $data = if ($res.Json -and $res.Json.PSObject.Properties['data']) { $res.Json.data } else { $null }
            $hashVal = if ($data -and $data.PSObject.Properties['hash']) { [string]$data.hash } else { '' }
            if (-not $res.Ok -or -not $hashVal) {
                throw "filedo hash failed for '$Path' (exit $($res.ExitCode)): $($res.Friction)"
            }
            if ($Upper) { return $hashVal.ToUpperInvariant() }
            return $hashVal.ToLowerInvariant()
        }
        $reason = Get-FileDoFallbackReason 'op-missing'
        $hex = (Get-FileHash -LiteralPath $full -Algorithm SHA256).Hash
        if ($Upper) { return $hex.ToUpperInvariant() }
        return $hex.ToLowerInvariant()
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        if ($way -eq 'fallback' -and -not $reason) { $reason = 'error' }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'hash' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'hash'
    }
}

function Get-FileDoDirSha256Map {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [switch]$Upper
    )
    $full = ConvertTo-FileDoFullPath $Path
    $map = @{}
    if (-not (Test-Path -LiteralPath $full -PathType Container)) {
        return $map
    }
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        $res = Invoke-FileDoJson -Operation 'hash' -Arguments @('hash', $full) -NoStat
        if ($res.Available) {
            $way = 'filedo'
            $exitCode = $res.ExitCode
            $data = if ($res.Json -and $res.Json.PSObject.Properties['data']) { $res.Json.data } else { $null }
            if (-not $res.Ok -or $null -eq $data) {
                throw "filedo hash failed for folder '$Path' (exit $($res.ExitCode)): $($res.Friction)"
            }
            $files = if ($data.PSObject.Properties['files']) { @($data.files) } else { @() }
            # FileDO's relative paths are already clean, so the full-path key is plain concatenation.
            $separator = [string][IO.Path]::DirectorySeparatorChar
            $prefix = $full.TrimEnd('\', '/') + $separator
            foreach ($entry in $files) {
                try {
                    $rawPath = [string]$entry.path
                    $rawHash = [string]$entry.hash
                } catch { continue }
                if (-not $rawPath -or -not $rawHash) { continue }
                $rel = $rawPath.Replace('\', '/')
                $hex = if ($Upper) { $rawHash.ToUpperInvariant() } else { $rawHash.ToLowerInvariant() }
                $map[$rel] = $hex
                $map[$prefix + $rel.Replace('/', $separator)] = $hex
            }
            return $map
        }

        $reason = Get-FileDoFallbackReason 'op-missing'
        $basePrefix = $full.TrimEnd('\', '/') + '\'
        # -Force matches `filedo hash <dir>`, which includes hidden files and folders.
        foreach ($f in (Get-ChildItem -LiteralPath $full -Recurse -File -Force)) {
            $rel = if ($f.FullName.StartsWith($basePrefix, [System.StringComparison]::OrdinalIgnoreCase)) {
                $f.FullName.Substring($basePrefix.Length).Replace('\', '/')
            } else {
                $f.Name
            }
            $hex = (Get-FileHash -LiteralPath $f.FullName -Algorithm SHA256).Hash
            $hex = if ($Upper) { $hex.ToUpperInvariant() } else { $hex.ToLowerInvariant() }
            $map[$rel] = $hex
            $map[$f.FullName] = $hex
        }
        return $map
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        if ($way -eq 'fallback' -and -not $reason) { $reason = 'error' }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'hash-dir' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'hash'
    }
}

function Get-FileDoSha256Batch {
    <#
    .SYNOPSIS
        Computes SHA-256 checksums for an explicit list of files in one call via
        `filedo hash --items-from <list> --json nohist`, returning a case-insensitive
        hashtable keyed by full path.
    #>
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][AllowEmptyCollection()][string[]]$Path,
        [switch]$Upper
    )
    $map = [hashtable]::new([System.StringComparer]::OrdinalIgnoreCase)
    if ($Path.Count -eq 0) { return $map }
    $full = @($Path | ForEach-Object { ConvertTo-FileDoFullPath $_ })
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    $listFile = $null
    try {
        if ((Test-FileDoCliOperation 'hash') -and (Test-FileDoCliOption -Operation 'hash' -Option '--items-from')) {
            $listFile = Join-Path ([IO.Path]::GetTempPath()) ('filedo-hash-items-' + [guid]::NewGuid().ToString('N') + '.txt')
            [IO.File]::WriteAllLines($listFile, [string[]]$full, [Text.UTF8Encoding]::new($false))
            $res = Invoke-FileDoJson -Operation 'hash' -Arguments @('hash', '--items-from', $listFile) -AllowExitCodes @(0) -NoStat
            $exitCode = $res.ExitCode
            $files = if ($res.Ok -and $res.Json -and $res.Json.PSObject.Properties['data'] -and $res.Json.data.PSObject.Properties['files']) { @($res.Json.data.files) } else { @() }
            $hasFullPath = $files.Count -eq 0 -or ($files[0].PSObject.Properties['fullPath'] -and $files[0].fullPath)
            if ($res.Ok -and $hasFullPath) {
                $way = 'filedo'
                foreach ($entry in $files) {
                    $rawFull = [string]$entry.fullPath
                    $rawHash = [string]$entry.hash
                    if (-not $rawFull -or -not $rawHash) { continue }
                    $hex = if ($Upper) { $rawHash.ToUpperInvariant() } else { $rawHash.ToLowerInvariant() }
                    $map[[IO.Path]::GetFullPath($rawFull)] = $hex
                }
                return $map
            }
            $reason = if ($res.Ok) { 'old-build' } else { 'filedo-failed' }
        } else {
            $reason = Get-FileDoFallbackReason 'op-missing'
        }
        foreach ($item in $full) {
            if (-not [IO.File]::Exists($item)) { continue }
            $hex = (Get-FileHash -LiteralPath $item -Algorithm SHA256).Hash
            $map[$item] = if ($Upper) { $hex.ToUpperInvariant() } else { $hex.ToLowerInvariant() }
        }
        $exitCode = 0
        return $map
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        if ($way -eq 'fallback' -and -not $reason) { $reason = 'error' }
        throw
    } finally {
        if ($listFile -and [IO.File]::Exists($listFile)) { [IO.File]::Delete($listFile) }
        $sw.Stop()
        Write-FileDoStatRecord -Step 'hash-batch' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'hash'
    }
}

function Copy-FileDoItem {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Source,
        [Parameter(Mandatory)][string]$Destination,
        [switch]$Replace,
        [switch]$Permanent,
        [string[]]$ExcludeDir = @(),
        [string[]]$ExcludeFile = @(),
        [switch]$Turbo
    )
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        $srcFull = ConvertTo-FileDoFullPath $Source
        $dstFull = ConvertTo-FileDoFullPath $Destination
        $srcIsDir = Test-Path -LiteralPath $srcFull -PathType Container

        $hasCopyOp = Test-FileDoCliOperation 'copy'
        $hasExDir = ($ExcludeDir.Count -eq 0 -or (Test-FileDoCliOption -Operation 'copy' -Option '--exclude-dir'))
        $hasExFile = ($ExcludeFile.Count -eq 0 -or (Test-FileDoCliOption -Operation 'copy' -Option '--exclude-file'))
        $canUseFileDo = $hasCopyOp -and $hasExDir -and $hasExFile

        if ($canUseFileDo) {
            $way = 'filedo'
            if ($srcIsDir) {
                if (-not (Test-Path -LiteralPath $dstFull -PathType Container)) {
                    [void][IO.Directory]::CreateDirectory($dstFull)
                }
            } else {
                $dstParent = if (Test-Path -LiteralPath $dstFull -PathType Container) { $dstFull } else { Split-Path -Parent $dstFull }
                if ($dstParent -and -not (Test-Path -LiteralPath $dstParent -PathType Container)) {
                    [void][IO.Directory]::CreateDirectory($dstParent)
                }
            }

            $argsList = New-Object System.Collections.Generic.List[string]
            [void]$argsList.Add('copy')
            [void]$argsList.Add($srcFull)
            [void]$argsList.Add($dstFull)
            if ($Replace) { [void]$argsList.Add('replace') }
            $hasKeepEmpty = $srcIsDir -and (Test-FileDoCliOption -Operation 'copy' -Option '--keep-empty-dirs')
            if ($hasKeepEmpty) { [void]$argsList.Add('--keep-empty-dirs') }
            foreach ($d in $ExcludeDir) {
                if (-not [string]::IsNullOrWhiteSpace($d)) {
                    [void]$argsList.Add('--exclude-dir')
                    [void]$argsList.Add($d)
                }
            }
            foreach ($f in $ExcludeFile) {
                if (-not [string]::IsNullOrWhiteSpace($f)) {
                    [void]$argsList.Add('--exclude-file')
                    [void]$argsList.Add($f)
                }
            }
            if ($Permanent) { [void]$argsList.Add('--permanent') }
            if ($Turbo -and (Test-FileDoCliOption -Operation 'copy' -Option '--turbo')) { [void]$argsList.Add('--turbo') }
            $allow = if ($Replace) { @(0) } else { @(0, 2) }
            $res = Invoke-FileDoJson -Operation 'copy' -Arguments $argsList.ToArray() -AllowExitCodes $allow -NoStat
            $exitCode = $res.ExitCode
            if (-not $res.Ok) {
                throw "filedo copy failed '$Source' -> '$Destination' (exit $($res.ExitCode)): $($res.Friction)"
            }
            # Fallback mirror only for older FileDO builds without --keep-empty-dirs.
            if ($srcIsDir -and -not $hasKeepEmpty) {
                $prefixLen = $srcFull.TrimEnd('\', '/').Length + 1
                foreach ($sub in [IO.Directory]::EnumerateDirectories($srcFull, '*', [IO.SearchOption]::AllDirectories)) {
                    $relSub = $sub.Substring($prefixLen)
                    $skip = $false
                    if ($ExcludeDir.Count -gt 0) {
                        foreach ($seg in ($relSub -split '[\\/]')) {
                            if ($ExcludeDir -contains $seg) { $skip = $true; break }
                        }
                    }
                    if ($skip) { continue }
                    $targetSub = Join-Path $dstFull $relSub
                    if (-not [IO.Directory]::Exists($targetSub)) {
                        [void][IO.Directory]::CreateDirectory($targetSub)
                    }
                }
            }
            return
        }

        $reason = if ($hasCopyOp -and (-not $hasExDir -or -not $hasExFile)) { 'option-missing' } else { Get-FileDoFallbackReason 'op-missing' }
        if ($srcIsDir) {
            if (-not (Test-Path -LiteralPath $dstFull -PathType Container)) {
                [void][IO.Directory]::CreateDirectory($dstFull)
            }
            if ($ExcludeDir.Count -eq 0 -and $ExcludeFile.Count -eq 0) {
                foreach ($child in @(Get-ChildItem -LiteralPath $srcFull -Force)) {
                    Copy-Item -LiteralPath $child.FullName -Destination $dstFull -Recurse -Force:$Replace
                }
            } else {
                $copyFiltered = $null
                $copyFiltered = {
                    param([string]$CurrentSrc, [string]$CurrentDst)
                    if (-not [IO.Directory]::Exists($CurrentDst)) {
                        [void][IO.Directory]::CreateDirectory($CurrentDst)
                    }
                    foreach ($entry in @(Get-ChildItem -LiteralPath $CurrentSrc -Force)) {
                        if ($entry.PSIsContainer) {
                            $excludedDir = $false
                            foreach ($ed in $ExcludeDir) {
                                if ($entry.Name -ieq $ed) { $excludedDir = $true; break }
                            }
                            if (-not $excludedDir) {
                                & $copyFiltered $entry.FullName (Join-Path $CurrentDst $entry.Name)
                            }
                        } else {
                            $excludedFile = $false
                            foreach ($ef in $ExcludeFile) {
                                if ($entry.Name -ilike $ef) { $excludedFile = $true; break }
                            }
                            if (-not $excludedFile) {
                                $targetFile = Join-Path $CurrentDst $entry.Name
                                if ($Replace -or -not (Test-Path -LiteralPath $targetFile)) {
                                    Copy-Item -LiteralPath $entry.FullName -Destination $targetFile -Force:$Replace
                                }
                            }
                        }
                    }
                }
                & $copyFiltered $srcFull $dstFull
            }
        } else {
            $fileName = [IO.Path]::GetFileName($srcFull)
            foreach ($ef in $ExcludeFile) {
                if ($fileName -ilike $ef) { return }
            }
            $dstParent = if (Test-Path -LiteralPath $dstFull -PathType Container) { $dstFull } else { Split-Path -Parent $dstFull }
            if ($dstParent -and -not (Test-Path -LiteralPath $dstParent -PathType Container)) {
                [void][IO.Directory]::CreateDirectory($dstParent)
            }
            Copy-Item -LiteralPath $srcFull -Destination $dstFull -Force:$Replace
        }
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        if ($way -eq 'fallback' -and -not $reason) { $reason = 'error' }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'copy' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'copy'
    }
}

function Move-FileDoItem {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Source,
        [Parameter(Mandatory)][string]$Destination,
        [switch]$Replace,
        [switch]$Permanent
    )
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        $srcFull = ConvertTo-FileDoFullPath $Source
        $dstFull = ConvertTo-FileDoFullPath $Destination
        $dstParent = if (Test-Path -LiteralPath $dstFull -PathType Container) { $dstFull } else { Split-Path -Parent $dstFull }
        if ($dstParent -and -not (Test-Path -LiteralPath $dstParent -PathType Container)) {
            [void][IO.Directory]::CreateDirectory($dstParent)
        }

        if (Test-FileDoCliOperation 'move') {
            $way = 'filedo'
            $argsList = New-Object System.Collections.Generic.List[string]
            [void]$argsList.Add('move')
            [void]$argsList.Add($srcFull)
            [void]$argsList.Add($dstFull)
            if ($Replace) { [void]$argsList.Add('--replace') }
            [void]$argsList.Add('--yes')
            if ($Permanent) {
                [void]$argsList.Add('--permanent')
                if (Test-FileDoCliOption -Operation 'move' -Option '--no-undo') {
                    [void]$argsList.Add('--no-undo')
                }
            }
            $res = Invoke-FileDoJson -Operation 'move' -Arguments $argsList.ToArray() -AllowExitCodes @(0) -NoStat
            $exitCode = $res.ExitCode
            if (-not $res.Ok) {
                throw "filedo move failed '$Source' -> '$Destination' (exit $($res.ExitCode)): $($res.Friction)"
            }
            return
        }

        $reason = Get-FileDoFallbackReason 'op-missing'
        Move-Item -LiteralPath $srcFull -Destination $dstFull -Force:$Replace
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        if ($way -eq 'fallback' -and -not $reason) { $reason = 'error' }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'move' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'move'
    }
}

function Remove-FileDoItem {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [switch]$Permanent,
        [switch]$IgnoreErrors
    )
    $full = ConvertTo-FileDoFullPath $Path
    if (-not (Test-Path -LiteralPath $full)) {
        return
    }
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        if (Test-FileDoCliOperation 'delete') {
            $way = 'filedo'
            $argsList = New-Object System.Collections.Generic.List[string]
            [void]$argsList.Add('delete')
            [void]$argsList.Add($full)
            [void]$argsList.Add('--yes')
            if ($Permanent) {
                [void]$argsList.Add('--permanent')
                if (Test-FileDoCliOption -Operation 'delete' -Option '--no-undo') {
                    [void]$argsList.Add('--no-undo')
                }
            }
            $res = Invoke-FileDoJson -Operation 'delete' -Arguments $argsList.ToArray() -AllowExitCodes @(0, 11) -NoStat
            $exitCode = $res.ExitCode
            if ($res.Ok -and -not (Test-Path -LiteralPath $full)) {
                return
            }
            if ($res.ExitCode -eq 11 -and -not (Test-Path -LiteralPath $full)) {
                return
            }
            if ($IgnoreErrors) {
                $way = 'fallback'
                $reason = 'filedo-failed'
                Remove-Item -LiteralPath $full -Recurse -Force -ErrorAction SilentlyContinue
                return
            }
            throw "filedo delete failed for '$Path' (exit $($res.ExitCode)): $($res.Friction)"
        }

        $reason = Get-FileDoFallbackReason 'op-missing'
        if ($IgnoreErrors) {
            Remove-Item -LiteralPath $full -Recurse -Force -ErrorAction SilentlyContinue
        } else {
            Remove-Item -LiteralPath $full -Recurse -Force
        }
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        if ($way -eq 'fallback' -and -not $reason) { $reason = 'error' }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'delete' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'delete'
    }
}

function Test-FileDoProcessRunning {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Name
    )
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        $exeName = if ($Name.EndsWith('.exe', [System.StringComparison]::OrdinalIgnoreCase)) { $Name } else { "$Name.exe" }
        if (Test-FileDoCliOperation 'query processes') {
            $res = Invoke-FileDoJson -Operation 'query processes' -Arguments @('query', 'processes', '--name', $exeName) -AllowExitCodes @(0) -NoStat
            if ($res.Available -and $res.Ok -and $res.Json -and $res.Json.PSObject.Properties['data'] -and $res.Json.data -and $res.Json.data.PSObject.Properties['processes']) {
                $way = 'filedo'
                $exitCode = $res.ExitCode
                return (@($res.Json.data.processes).Count -gt 0)
            }
            $exitCode = $res.ExitCode
            $reason = if (-not $res.Available) { Get-FileDoFallbackReason 'op-missing' } else { 'filedo-failed' }
        } else {
            $reason = Get-FileDoFallbackReason 'op-missing'
        }
        $short = [IO.Path]::GetFileNameWithoutExtension($Name)
        $nativeOk = [bool](Get-Process -Name $short -ErrorAction SilentlyContinue | Select-Object -First 1)
        $exitCode = 0
        return $nativeOk
    } catch {
        $exitCode = 1
        if (-not $reason) { $reason = 'error' }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'process-running' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'query processes'
    }
}

function Get-FileDoProcessPath {
    <#
    .SYNOPSIS
        Returns the executable path for -ProcessId (default: current PID) via
        `filedo query processes --pid <N> --details --json`, falling back to
        (Get-Process -Id <N>).Path. Returns $null when absent or inaccessible.
    #>
    [CmdletBinding()]
    param(
        [int]$ProcessId = $PID
    )
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        if (Test-FileDoCliOperation 'query processes') {
            $res = Invoke-FileDoJson -Operation 'query processes' -Arguments @('query', 'processes', '--pid', [string]$ProcessId, '--details') -AllowExitCodes @(0) -NoStat
            if ($res.Available -and $res.Ok -and $res.Json -and $res.Json.PSObject.Properties['data'] -and $res.Json.data -and $res.Json.data.PSObject.Properties['processes']) {
                $way = 'filedo'
                $exitCode = $res.ExitCode
                $procs = @($res.Json.data.processes)
                if ($procs.Count -eq 0 -or $null -eq $procs[0]) { return $null }
                $first = $procs[0]
                if ($first.PSObject.Properties['path'] -and $first.path) {
                    return [string]$first.path
                }
                return $null
            }
            $exitCode = $res.ExitCode
            $reason = if (-not $res.Available) { Get-FileDoFallbackReason 'op-missing' } else { 'filedo-failed' }
        } else {
            $reason = Get-FileDoFallbackReason 'op-missing'
        }
        $exitCode = 0
        $proc = Get-Process -Id $ProcessId -ErrorAction SilentlyContinue
        if ($null -eq $proc) { return $null }
        try {
            if ($proc.Path) { return [string]$proc.Path }
        } catch {
            return $null
        }
        return $null
    } catch {
        $exitCode = 1
        if (-not $reason) { $reason = 'error' }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'process-path' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'query processes'
    }
}

function New-FileDoZip {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Source,
        [Parameter(Mandatory)][string]$Destination,
        [switch]$IncludeRoot
    )
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        $srcFull = ConvertTo-FileDoFullPath $Source
        $dstFull = ConvertTo-FileDoFullPath $Destination
        $dstParent = Split-Path -Parent $dstFull
        if ($dstParent -and -not (Test-Path -LiteralPath $dstParent -PathType Container)) {
            [void][IO.Directory]::CreateDirectory($dstParent)
        }
        if (Test-Path -LiteralPath $dstFull) {
            Remove-FileDoItem -Path $dstFull -Permanent
        }

        if (Test-FileDoCliOperation 'backup') {
            if (-not $IncludeRoot -or (Test-FileDoCliOption -Operation 'backup' -Option '--include-root')) {
                $way = 'filedo'
                $argsList = @('backup', $srcFull, 'to', $dstFull, 'y')
                if ($IncludeRoot) { $argsList += '--include-root' }
                $res = Invoke-FileDoJson -Operation 'backup' -Arguments $argsList -NoStat
                $exitCode = $res.ExitCode
                if ($res.Ok -and (Test-Path -LiteralPath $dstFull -PathType Leaf)) {
                    return
                }
                throw "filedo backup failed '$Source' -> '$Destination' (exit $($res.ExitCode)): $($res.Friction)"
            }
            $reason = 'option-missing'
        } else {
            $reason = Get-FileDoFallbackReason 'op-missing'
        }

        Add-Type -AssemblyName System.IO.Compression.FileSystem
        [System.IO.Compression.ZipFile]::CreateFromDirectory(
            $srcFull,
            $dstFull,
            [System.IO.Compression.CompressionLevel]::Optimal,
            [bool]$IncludeRoot
        )
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        if ($way -eq 'fallback' -and -not $reason) { $reason = 'error' }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'zip' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'backup'
    }
}

function Get-FileDoZipEntry {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path
    )
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        $full = ConvertTo-FileDoFullPath $Path
        if (Test-FileDoCliOperation 'archive list') {
            $way = 'filedo'
            $res = Invoke-FileDoJson -Operation 'archive list' -Arguments @('archive', 'list', $full) -AllowExitCodes @(0, 11) -NoStat
            $exitCode = $res.ExitCode
            if (-not $res.Ok -or $res.ExitCode -ne 0) {
                $why = if ($res.Json -and $res.Json.PSObject.Properties['message']) { [string]$res.Json.message } else { [string]$res.Friction }
                throw "filedo archive list failed for '$Path' (exit $($res.ExitCode)): $why"
            }
            $entries = if ($res.Json.data -and $res.Json.data.PSObject.Properties['entries']) { @($res.Json.data.entries) } else { @() }
            foreach ($e in $entries) {
                if ($e) {
                    [pscustomobject]@{
                        Name   = [string]$e.path
                        Length = [long]$e.uncompressedSize
                    }
                }
            }
            return
        }

        $reason = Get-FileDoFallbackReason 'op-missing'
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $zip = [System.IO.Compression.ZipFile]::OpenRead($full)
        try {
            foreach ($e in $zip.Entries) {
                [pscustomobject]@{
                    Name   = $e.FullName
                    Length = [long]$e.Length
                }
            }
        } finally {
            $zip.Dispose()
        }
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        if ($way -eq 'fallback' -and -not $reason) { $reason = 'error' }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'archive-list' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'archive list'
    }
}

function Export-FileDoZipEntry {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [Parameter(Mandatory)][string]$Entry,
        [Parameter(Mandatory)][string]$Destination,
        [switch]$Replace,
        [switch]$IgnoreCase
    )
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        $full = ConvertTo-FileDoFullPath $Path
        $dstFull = ConvertTo-FileDoFullPath $Destination
        $matching = { param([string]$Name) if ($IgnoreCase) { $Name -ieq $Entry } else { $Name -ceq $Entry } }

        if ((Test-FileDoCliOperation 'archive list') -and (Test-FileDoCliOperation 'archive extract')) {
            $way = 'filedo'
            # `archive extract` matches case-sensitively and exits 11 on an absent entry (filedo:FILEDO-0391).
            # A missing archive also exits 11, so it goes to the list path, which throws.
            if (-not $IgnoreCase -and [IO.File]::Exists($full)) {
                $direct = @('archive', 'extract', $full, '--entry', $Entry, '--out', $dstFull)
                if ($Replace) { $direct += '--replace' }
                $res = Invoke-FileDoJson -Operation 'archive extract' -Arguments $direct -AllowExitCodes @(0, 10, 11) -NoStat
                $exitCode = $res.ExitCode
                if ($res.Ok -and $res.ExitCode -eq 0) { return $true }
                if ($res.Ok -and $res.ExitCode -eq 11) { $exitCode = 0; return $false }
                # An older build exits 10 on an absent entry: list first below.
                if (-not $res.Ok -or $res.ExitCode -ne 10) {
                    throw "filedo archive extract failed for '$Entry' in '$Path' (exit $($res.ExitCode)): $($res.Friction)"
                }
                $exitCode = 0
            }
            $listed = @(Get-FileDoZipEntry -Path $full)
            $stored = @($listed | Where-Object { & $matching $_.Name } | ForEach-Object { $_.Name }) | Select-Object -First 1
            if (-not $stored) {
                return $false
            }
            $dstParent = Split-Path -Parent $dstFull
            if ($dstParent -and -not (Test-Path -LiteralPath $dstParent -PathType Container)) {
                [void][IO.Directory]::CreateDirectory($dstParent)
            }
            $argsList = New-Object System.Collections.Generic.List[string]
            [void]$argsList.Add('archive')
            [void]$argsList.Add('extract')
            [void]$argsList.Add($full)
            [void]$argsList.Add('--entry')
            [void]$argsList.Add($stored)
            [void]$argsList.Add('--out')
            [void]$argsList.Add($dstFull)
            if ($Replace) { [void]$argsList.Add('--replace') }
            $res = Invoke-FileDoJson -Operation 'archive extract' -Arguments $argsList.ToArray() -AllowExitCodes @(0) -NoStat
            $exitCode = $res.ExitCode
            if (-not $res.Ok) {
                throw "filedo archive extract failed for '$Entry' in '$Path' (exit $($res.ExitCode)): $($res.Friction)"
            }
            return $true
        }

        $reason = Get-FileDoFallbackReason 'op-missing'
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $zip = [System.IO.Compression.ZipFile]::OpenRead($full)
        try {
            $found = @($zip.Entries | Where-Object { & $matching $_.FullName }) | Select-Object -First 1
            if (-not $found) {
                return $false
            }
            $dstParent = Split-Path -Parent $dstFull
            if ($dstParent -and -not (Test-Path -LiteralPath $dstParent -PathType Container)) {
                [void][IO.Directory]::CreateDirectory($dstParent)
            }
            [System.IO.Compression.ZipFileExtensions]::ExtractToFile($found, $dstFull, [bool]$Replace)
            return $true
        } finally {
            $zip.Dispose()
        }
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        if ($way -eq 'fallback' -and -not $reason) { $reason = 'error' }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'archive-extract' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'archive extract'
    }
}

function Wait-FileDoPid {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][int]$ProcessId,
        [string]$Timeout = '10s'
    )
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        # Accept exit 11 (process already exited before wait started) alongside 0.
        $res = Invoke-FileDoJson -Operation 'wait' -Arguments @('wait', '--pid', [string]$ProcessId, '--timeout', $Timeout) -AllowExitCodes @(0, 2, 11) -NoStat
        if ($res.Available) {
            $way = 'filedo'
            $exitCode = $res.ExitCode
            return ($res.ExitCode -eq 0 -or $res.ExitCode -eq 11)
        }
        $reason = Get-FileDoFallbackReason 'op-missing'
        try {
            $p = Get-Process -Id $ProcessId -ErrorAction SilentlyContinue
            if (-not $p) { return $true }
            $ms = 10000
            if ($Timeout -match '^(\d+)s$') { $ms = [int]$Matches[1] * 1000 }
            elseif ($Timeout -match '^(\d+)ms$') { $ms = [int]$Matches[1] }
            return $p.WaitForExit($ms)
        } catch {
            return $true
        }
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'wait-pid' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'wait'
    }
}

function Wait-FileDoPath {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [Parameter(Mandatory)][ValidateSet('exists', 'absent', 'stable', 'unlocked')][string]$Condition,
        [string]$Timeout = '10s'
    )
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        $full = ConvertTo-FileDoFullPath $Path
        $res = Invoke-FileDoJson -Operation 'wait' -Arguments @('wait', $full, "--$Condition", '--timeout', $Timeout) -AllowExitCodes @(0, 2) -NoStat
        if ($res.Available) {
            $way = 'filedo'
            $exitCode = $res.ExitCode
            return ($res.ExitCode -eq 0)
        }
        $reason = Get-FileDoFallbackReason 'op-missing'
        $ms = 10000
        if ($Timeout -match '^(\d+)s$') { $ms = [int]$Matches[1] * 1000 }
        elseif ($Timeout -match '^(\d+)ms$') { $ms = [int]$Matches[1] }
        $deadline = [datetime]::UtcNow.AddMilliseconds($ms)
        while ($true) {
            $exists = [IO.File]::Exists($full) -or [IO.Directory]::Exists($full)
            if ($Condition -eq 'exists' -and $exists) { return $true }
            if ($Condition -eq 'absent' -and -not $exists) { return $true }
            if ($Condition -eq 'unlocked') {
                if (-not [IO.File]::Exists($full)) { return $true }
                try {
                    $stream = [IO.File]::Open($full, [IO.FileMode]::Open, [IO.FileAccess]::ReadWrite, [IO.FileShare]::None)
                    $stream.Dispose()
                    return $true
                } catch [IO.IOException] {
                }
            }
            if ([datetime]::UtcNow -ge $deadline) { break }
            Start-Sleep -Milliseconds 50
        }
        return $false
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'wait-path' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'wait'
    }
}

function Get-FileDoTextInfo {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [switch]$OnlyMixed,
        [switch]$OnlyIssues
    )
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        $full = ConvertTo-FileDoFullPath $Path
        $argsList = New-Object System.Collections.Generic.List[string]
        [void]$argsList.Add('text-info')
        [void]$argsList.Add($full)
        if ($OnlyMixed) { [void]$argsList.Add('--only-mixed') }
        if ($OnlyIssues) { [void]$argsList.Add('--only-issues') }
        $res = Invoke-FileDoJson -Operation 'text-info' -Arguments $argsList.ToArray() -AllowExitCodes @(0) -NoStat
        if ($res.Available) {
            $way = 'filedo'
            $exitCode = $res.ExitCode
            if (-not $res.Ok) {
                throw "filedo text-info failed for '$Path' (exit $($res.ExitCode)): $($res.Friction)"
            }
            return $res.Json.data
        }

        $reason = Get-FileDoFallbackReason 'op-missing'
        $items = New-Object System.Collections.Generic.List[object]
        $targets = if (Test-Path -LiteralPath $full -PathType Container) {
            @(Get-ChildItem -LiteralPath $full -Recurse -File)
        } elseif (Test-Path -LiteralPath $full -PathType Leaf) {
            @(Get-Item -LiteralPath $full)
        } else {
            @()
        }
        foreach ($f in $targets) {
            $raw = [IO.File]::ReadAllText($f.FullName)
            $hasCrLf = $raw.Contains("`r`n")
            $hasBareLf = ($raw -replace "`r`n", '').Contains("`n")
            $mixed = ($hasCrLf -and $hasBareLf)
            $eol = if ($mixed) { 'mixed' } elseif ($hasCrLf) { 'crlf' } elseif ($hasBareLf) { 'lf' } else { 'none' }
            if ($OnlyMixed -and -not $mixed) { continue }
            [void]$items.Add([pscustomobject]@{
                path     = $f.FullName
                lineEnd  = $eol
                mixedEol = $mixed
            })
        }
        return [pscustomobject]@{ files = $items.ToArray() }
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        if ($way -eq 'fallback' -and -not $reason) { $reason = 'error' }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'text-info' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'text-info'
    }
}

function Invoke-FileDoReplaceText {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string[]]$Path,
        [Parameter(Mandatory)][string]$OldFile,
        [Parameter(Mandatory)][string]$NewFile,
        [string]$Expect = '',
        [switch]$DryRun
    )
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        $oldFull = ConvertTo-FileDoFullPath $OldFile
        $newFull = ConvertTo-FileDoFullPath $NewFile

        if (Test-FileDoCliOperation 'replace-text') {
            $way = 'filedo'
            $argsList = New-Object System.Collections.Generic.List[string]
            [void]$argsList.Add('replace-text')
            foreach ($p in $Path) {
                [void]$argsList.Add((ConvertTo-FileDoFullPath $p))
            }
            [void]$argsList.Add('--old-file')
            [void]$argsList.Add($oldFull)
            [void]$argsList.Add('--new-file')
            [void]$argsList.Add($newFull)
            if (-not [string]::IsNullOrWhiteSpace($Expect)) {
                [void]$argsList.Add('--expect')
                [void]$argsList.Add($Expect)
            }
            if ($DryRun) { [void]$argsList.Add('--dry-run') }
            $res = Invoke-FileDoJson -Operation 'replace-text' -Arguments $argsList.ToArray() -AllowExitCodes @(0) -NoStat
            $exitCode = $res.ExitCode
            if (-not $res.Ok) {
                throw "filedo replace-text failed (exit $($res.ExitCode)): $($res.Friction)"
            }
            return $res.Json.data
        }

        $reason = Get-FileDoFallbackReason 'op-missing'
        $oldText = [IO.File]::ReadAllText($oldFull)
        $newText = [IO.File]::ReadAllText($newFull)
        $total = 0
        foreach ($p in $Path) {
            $full = ConvertTo-FileDoFullPath $p
            $raw = [IO.File]::ReadAllText($full)
            $idx = 0
            $count = 0
            while (($idx = $raw.IndexOf($oldText, $idx, [System.StringComparison]::Ordinal)) -ge 0) {
                $count++
                $idx += $oldText.Length
            }
            if ($Expect -and $Expect -ne 'all') {
                $want = [int]$Expect
                if ($count -ne $want) {
                    throw "replace-text expected $want match(es) in '$p', found $count"
                }
            } elseif ($count -eq 0) {
                throw "replace-text found 0 matches in '$p'"
            }
            $total += $count
            if (-not $DryRun) {
                $updated = $raw.Replace($oldText, $newText)
                [IO.File]::WriteAllText($full, $updated, [Text.UTF8Encoding]::new($false))
            }
        }
        return [pscustomobject]@{ replacements = $total; dryRun = [bool]$DryRun }
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        if ($way -eq 'fallback' -and -not $reason) { $reason = 'error' }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'replace-text' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'replace-text'
    }
}

function Wait-FileDoDelay {
    <#
    .SYNOPSIS
        Waits -Seconds via `filedo wait --for`, falling back to Start-Sleep (filedo:FILEDO-1117).
    #>
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][ValidateRange(0, 86400)][double]$Seconds
    )
    $ms = [long][Math]::Round($Seconds * 1000)
    if ($ms -lt 1) { return }
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        if (Test-FileDoCliOption -Operation 'wait' -Option '--for') {
            $res = Invoke-FileDoJson -Operation 'wait' -Arguments @('wait', '--for', "${ms}ms") -AllowExitCodes @(0) -NoStat
            $exitCode = $res.ExitCode
            if ($res.Ok) { $way = 'filedo'; return }
            # A failed wait still has to take its time.
            $reason = 'filedo-failed'
        } else {
            $reason = Get-FileDoFallbackReason 'op-missing'
        }
        $left = $ms - $sw.ElapsedMilliseconds
        if ($left -gt 0) { Start-Sleep -Milliseconds $left }
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'wait-delay' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'wait'
    }
}

function Get-FileDoPathInfo {
    <#
    .SYNOPSIS
        Batched existence test: one object per -Path, in input order, with Path, Exists, Kind
        (file, folder, none), SizeBytes (files only) and ModTime (UTC), via `filedo exists`.
    #>
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][AllowEmptyCollection()][string[]]$Path
    )
    if ($Path.Count -eq 0) { return }
    $full = @($Path | ForEach-Object { ConvertTo-FileDoFullPath $_ })
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    $listFile = $null
    try {
        if ((Test-FileDoCliOperation 'exists') -and (Test-FileDoCliOption -Operation 'exists' -Option '--items-from')) {
            $argsList = @('exists', $full[0])
            if ($full.Count -gt 1) {
                $listFile = Join-Path ([IO.Path]::GetTempPath()) ('filedo-items-' + [guid]::NewGuid().ToString('N') + '.txt')
                [IO.File]::WriteAllLines($listFile, [string[]]$full, [Text.UTF8Encoding]::new($false))
                $argsList = @('exists', '--items-from', $listFile)
            }
            $res = Invoke-FileDoJson -Operation 'exists' -Arguments $argsList -AllowExitCodes @(0) -NoStat
            $exitCode = $res.ExitCode
            $rows = @(if ($res.Ok -and $res.Json.PSObject.Properties['data']) { $res.Json.data.paths })
            if ($rows.Count -eq $full.Count -and [int]$res.Json.numbers.unknownPaths -eq 0) {
                $way = 'filedo'
                for ($i = 0; $i -lt $rows.Count; $i++) {
                    $row = $rows[$i]
                    [pscustomobject]@{
                        Path      = $full[$i]
                        Exists    = [bool]$row.exists
                        Kind      = [string]$row.kind
                        SizeBytes = $(if ($row.PSObject.Properties['sizeBytes']) { [long]$row.sizeBytes } else { $null })
                        ModTime   = $(if ($row.PSObject.Properties['modTime']) { ([datetime]$row.modTime).ToUniversalTime() } else { $null })
                    }
                }
                return
            }
            $reason = 'filedo-failed'
            $exitCode = 0
        } else {
            $reason = Get-FileDoFallbackReason 'op-missing'
        }
        foreach ($item in $full) {
            $info = if ([IO.File]::Exists($item)) { [IO.FileInfo]::new($item) } elseif ([IO.Directory]::Exists($item)) { [IO.DirectoryInfo]::new($item) } else { $null }
            $isFile = $info -is [IO.FileInfo]
            [pscustomobject]@{
                Path      = $item
                Exists    = $null -ne $info
                Kind      = $(if ($null -eq $info) { 'none' } elseif ($isFile) { 'file' } else { 'folder' })
                SizeBytes = $(if ($isFile) { [long]$info.Length } else { $null })
                ModTime   = $(if ($null -ne $info) { $info.LastWriteTimeUtc } else { $null })
            }
        }
    } finally {
        if ($listFile) { [IO.File]::Delete($listFile) }
        $sw.Stop()
        Write-FileDoStatRecord -Step 'exists' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'exists'
    }
}

function Get-FileDoText {
    <#
    .SYNOPSIS
        Reads several text files in one call: one object per -Path, in input order, with Path and Text,
        line ends kept, via `filedo read-text --keep-eol`. Throws on a file that cannot be read.
    .DESCRIPTION
        A part FileDO refuses, truncates or decodes other than as UTF-8/UTF-16 is read natively, so the
        text equals [IO.File]::ReadAllText.
    #>
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][AllowEmptyCollection()][string[]]$Path
    )
    if ($Path.Count -eq 0) { return }
    $full = @($Path | ForEach-Object { ConvertTo-FileDoFullPath $_ })
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    $listFile = $null
    try {
        $parts = @()
        if ((Test-FileDoCliOperation 'read-text') -and (Test-FileDoCliOption -Operation 'read-text' -Option '--keep-eol')) {
            $argsList = @('read-text', $full[0])
            if ($full.Count -gt 1) {
                $listFile = Join-Path ([IO.Path]::GetTempPath()) ('filedo-items-' + [guid]::NewGuid().ToString('N') + '.txt')
                [IO.File]::WriteAllLines($listFile, [string[]]$full, [Text.UTF8Encoding]::new($false))
                $argsList = @('read-text', '--items-from', $listFile)
            }
            # 10 = a refused file (binary), 11 = a missing one; such parts are read natively below.
            $res = Invoke-FileDoJson -Operation 'read-text' -Arguments ($argsList + @('--keep-eol', '--max-bytes', '64MB')) -AllowExitCodes @(0, 10, 11) -NoStat
            $exitCode = $res.ExitCode
            if ($res.Ok -and $res.Json.PSObject.Properties['data']) {
                if ($res.Json.data.PSObject.Properties['parts']) { $parts = @($res.Json.data.parts) }
                elseif ($full.Count -eq 1 -and $res.Json.data.PSObject.Properties['text']) { $parts = @($res.Json.data) }
            }
            if ($parts.Count -eq $full.Count) { $way = 'filedo' } else { $parts = @(); $reason = 'filedo-failed' }
        } else {
            $reason = Get-FileDoFallbackReason 'op-missing'
        }
        for ($i = 0; $i -lt $full.Count; $i++) {
            $part = if ($parts.Count) { $parts[$i] } else { $null }
            if ($part -and $part.PSObject.Properties['text'] -and $part.text -is [string] -and -not $part.truncated -and
                $part.encoding.name -like 'utf-*') {
                $text = $part.text
            } else {
                try {
                    $text = [IO.File]::ReadAllText($full[$i])
                } catch [IO.IOException] {
                    $share = [IO.FileShare]::ReadWrite -bor [IO.FileShare]::Delete
                    $stream = [IO.File]::Open($full[$i], [IO.FileMode]::Open, [IO.FileAccess]::Read, $share)
                    try {
                        $reader = [IO.StreamReader]::new($stream, [Text.UTF8Encoding]::new($false), $true)
                        try { $text = $reader.ReadToEnd() } finally { $reader.Dispose() }
                    } finally { $stream.Dispose() }
                }
            }
            [pscustomobject]@{ Path = $full[$i]; Text = $text }
        }
        $exitCode = 0
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        throw
    } finally {
        if ($listFile) { [IO.File]::Delete($listFile) }
        $sw.Stop()
        Write-FileDoStatRecord -Step 'read-text' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'read-text'
    }
}

function Set-FileDoText {
    <#
    .SYNOPSIS
        Writes -Text to -Path as UTF-8 without BOM, replacing the file, or appending with -Append,
        via `filedo write-text`. Line ends go in as given.
    #>
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [Parameter(Mandatory)][AllowEmptyString()][string]$Text,
        [switch]$Append
    )
    $full = ConvertTo-FileDoFullPath $Path
    $utf8 = [Text.UTF8Encoding]::new($false)
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        if ((Test-FileDoCliOperation 'write-text') -and (Test-FileDoCliOption -Operation 'write-text' -Option '--stdin')) {
            $way = 'filedo'
            # Base64 over stdin: no command-line limit, and the bytes arrive exactly.
            $mode = if ($Append) { '--append' } else { '--replace' }
            $res = Invoke-FileDoJson -Operation 'write-text' -Arguments @('write-text', $full, '--stdin', '--base64', $mode) `
                -StdinText ([Convert]::ToBase64String($utf8.GetBytes($Text))) -AllowExitCodes @(0) -NoStat
            $exitCode = $res.ExitCode
            if (-not $res.Ok) { throw "filedo write-text failed for '$Path' (exit $($res.ExitCode)): $($res.Friction)" }
            return
        }
        $reason = Get-FileDoFallbackReason 'op-missing'
        if ($Append) { [IO.File]::AppendAllText($full, $Text, $utf8) } else { [IO.File]::WriteAllText($full, $Text, $utf8) }
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'write-text' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'write-text'
    }
}

function Set-FileDoTextBatch {
    <#
    .SYNOPSIS
        Writes multiple text files as UTF-8 without BOM in one call via
        `filedo write-text --writes-from - [--replace] --json nohist` (filedo:FILEDO-1488).
        On older FileDO builds without `--writes-from`, falls back to per-file Set-FileDoText
        so writes stay on FileDO; when FileDO is disabled or unavailable, falls back to native.
    #>
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][AllowEmptyCollection()][object[]]$Items,
        [switch]$Replace
    )
    if ($Items.Count -eq 0) { return }
    $utf8 = [Text.UTF8Encoding]::new($false)
    $normalized = New-Object System.Collections.Generic.List[object]
    foreach ($item in $Items) {
        if ($null -eq $item) { throw 'Set-FileDoTextBatch: item is null.' }
        $rawPath = $null
        $rawText = $null
        if ($item -is [System.Collections.IDictionary]) {
            if ($item.Contains('Path')) { $rawPath = $item['Path'] }
            if ($item.Contains('Text')) { $rawText = $item['Text'] }
        } else {
            $pProp = $item.PSObject.Properties['Path']
            $tProp = $item.PSObject.Properties['Text']
            if ($null -ne $pProp) { $rawPath = $pProp.Value }
            if ($null -ne $tProp) { $rawText = $tProp.Value }
        }
        if ([string]::IsNullOrWhiteSpace([string]$rawPath)) {
            throw 'Set-FileDoTextBatch: item Path is required.'
        }
        if ($null -eq $rawText) {
            throw "Set-FileDoTextBatch: item Text is null for '$rawPath'."
        }
        [void]$normalized.Add([pscustomobject]@{
            Path = (ConvertTo-FileDoFullPath ([string]$rawPath))
            Text = [string]$rawText
        })
    }

    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        $hasWriteOp = Test-FileDoCliOperation 'write-text'
        $hasBatchOpt = $hasWriteOp -and (Test-FileDoCliOption -Operation 'write-text' -Option '--writes-from')
        if ($hasBatchOpt) {
            $way = 'filedo'
            $lines = New-Object System.Collections.Generic.List[string]
            foreach ($entry in $normalized) {
                $pathJson = ConvertTo-Json -InputObject $entry.Path -Compress
                $b64 = [Convert]::ToBase64String($utf8.GetBytes($entry.Text))
                [void]$lines.Add('{"path":' + $pathJson + ',"base64":"' + $b64 + '"}')
            }
            $manifest = ($lines.ToArray() -join "`n") + "`n"
            $argsList = @('write-text', '--writes-from', '-')
            if ($Replace) { $argsList += '--replace' }
            $res = Invoke-FileDoJson -Operation 'write-text' -Arguments $argsList -StdinText $manifest -AllowExitCodes @(0) -NoStat
            $exitCode = $res.ExitCode
            if (-not $res.Ok) {
                throw "filedo write-text --writes-from failed for $($normalized.Count) files (exit $($res.ExitCode)): $($res.Friction)"
            }
            return
        }

        # Match FILEDO-1488 preflight before writing any file on the fallback paths.
        $seen = New-Object 'System.Collections.Generic.HashSet[string]' ([System.StringComparer]::OrdinalIgnoreCase)
        foreach ($entry in $normalized) {
            if (-not $seen.Add($entry.Path)) {
                throw "Set-FileDoTextBatch: duplicate target '$($entry.Path)'."
            }
            if (-not $Replace -and [IO.File]::Exists($entry.Path)) {
                throw "Set-FileDoTextBatch: target already exists without -Replace: '$($entry.Path)'."
            }
        }

        if ($hasWriteOp) {
            $reason = 'option-missing'
            foreach ($entry in $normalized) {
                Set-FileDoText -Path $entry.Path -Text $entry.Text
            }
            $exitCode = 0
            return
        }

        $reason = Get-FileDoFallbackReason 'op-missing'
        foreach ($entry in $normalized) {
            [IO.File]::WriteAllText($entry.Path, $entry.Text, $utf8)
        }
        $exitCode = 0
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        if ($way -eq 'fallback' -and -not $reason) { $reason = 'error' }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'write-text-batch' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'write-text'
    }
}

function Add-FileDoJsonLine {
    <#
    .SYNOPSIS
        Appends each -Record (one compact JSON object per string) as a line of the JSONL journal -Path,
        via `filedo data append`, which takes one record a call and locks the file.
    #>
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [Parameter(Mandatory)][string[]]$Record
    )
    $full = ConvertTo-FileDoFullPath $Path
    foreach ($line in $Record) {
        if ($line -match '[\r\n]') { throw "A JSONL record is one line: $line" }
    }
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        if ((Test-FileDoCliOperation 'data append') -and (Test-FileDoCliOption -Operation 'data append' -Option '--stdin')) {
            $way = 'filedo'
            if ($Record.Count -gt 1 -and (Test-FileDoCliOption -Operation 'data append' -Option '--lines')) {
                $argsList = @('data', 'append', $full, '--stdin', '--lines')
                if ([IO.Path]::GetExtension($full) -notin @('.jsonl', '.ndjson')) { $argsList += @('--format', 'jsonl') }
                $res = Invoke-FileDoJson -Operation 'data append' -Arguments $argsList -StdinText (($Record -join "`n") + "`n") -AllowExitCodes @(0) -NoStat
                $exitCode = $res.ExitCode
                if (-not $res.Ok) { throw "filedo data append --lines failed for '$Path' (exit $($res.ExitCode)): $($res.Friction)" }
                return
            }
            foreach ($line in $Record) {
                $argsList = @('data', 'append', $full, '--stdin')
                if ([IO.Path]::GetExtension($full) -notin @('.jsonl', '.ndjson')) { $argsList += @('--format', 'jsonl') }
                $res = Invoke-FileDoJson -Operation 'data append' -Arguments $argsList -StdinText $line -AllowExitCodes @(0) -NoStat
                $exitCode = $res.ExitCode
                if (-not $res.Ok) { throw "filedo data append failed for '$Path' (exit $($res.ExitCode)): $($res.Friction)" }
            }
            return
        }
        $reason = Get-FileDoFallbackReason 'op-missing'
        $old = if ([IO.File]::Exists($full)) { [IO.File]::ReadAllText($full) } else { '' }
        $eol = if ($old.Contains("`r`n")) { "`r`n" } else { "`n" }
        $lead = if ($old -and -not $old.EndsWith("`n")) { $eol } else { '' }
        [IO.File]::AppendAllText($full, $lead + ($Record -join $eol) + $eol, [Text.UTF8Encoding]::new($false))
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'append-jsonl' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'data append'
    }
}

function Test-FileDoPath {
    <#
    .SYNOPSIS
        Test-Path -LiteralPath through Get-FileDoPathInfo: -Type Any (default), Leaf or Container.
    #>
    [CmdletBinding()]
    [OutputType([bool])]
    param(
        [Parameter(Mandatory)][string]$Path,
        [ValidateSet('Any', 'Leaf', 'Container')][string]$Type = 'Any'
    )
    $info = Get-FileDoPathInfo -Path $Path
    switch ($Type) {
        'Leaf' { return $info.Kind -eq 'file' }
        'Container' { return $info.Kind -eq 'folder' }
        default { return [bool]$info.Exists }
    }
}

function Get-FileDoLines {
    <#
    .SYNOPSIS
        The lines of one text file, as Get-Content gives them, through Get-FileDoText.
    #>
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path
    )
    $text = (Get-FileDoText -Path $Path).Text
    if ($text.Length -eq 0) { return }
    $lines = $text -split '\r\n|\n|\r'
    if ($text.EndsWith("`n") -or $text.EndsWith("`r")) { $lines = $lines | Select-Object -SkipLast 1 }
    $lines
}

function Set-FileDoLines {
    <#
    .SYNOPSIS
        Writes -Value as Set-Content -Encoding utf8 does (one line each, a final line end), through Set-FileDoText;
        -Append adds them to the file.
    #>
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [Parameter(Mandatory)][AllowNull()][AllowEmptyString()][AllowEmptyCollection()][object[]]$Value,
        [switch]$Append
    )
    $text = ''
    if (@($Value).Count) { $text = (@($Value | ForEach-Object { "$_" }) -join [Environment]::NewLine) + [Environment]::NewLine }
    Set-FileDoText -Path $Path -Text $text -Append:$Append
}

function Resolve-FileDoPath {
    <#
    .SYNOPSIS
        Resolves -Path to its canonical on-disk path via `filedo exists --resolve --json nohist`,
        throwing if it does not exist. Falls back to Resolve-Path -LiteralPath.
    #>
    [CmdletBinding()]
    [OutputType([string])]
    param(
        [Parameter(Mandatory)][string]$Path
    )
    $full = ConvertTo-FileDoFullPath $Path
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        if ((Test-FileDoCliOperation 'exists') -and (Test-FileDoCliOption -Operation 'exists' -Option '--resolve')) {
            $res = Invoke-FileDoJson -Operation 'exists' -Arguments @('exists', $full, '--resolve') -AllowExitCodes @(0) -NoStat
            $exitCode = $res.ExitCode
            if ($res.Ok -and $res.Json -and $res.Json.PSObject.Properties['data'] -and [int]$res.Json.numbers.unknownPaths -eq 0) {
                $way = 'filedo'
                $rows = @($res.Json.data.paths)
                if ($rows.Count -eq 1) {
                    $row = $rows[0]
                    if (-not [bool]$row.exists) { throw "Cannot find path '$Path' because it does not exist." }
                    if ($row.PSObject.Properties['finalPath'] -and $row.finalPath) { return [string]$row.finalPath }
                    if ($row.PSObject.Properties['path'] -and $row.path) { return [string]$row.path }
                    return $full
                }
            }
            $reason = 'filedo-failed'
            $exitCode = 0
        } else {
            $reason = Get-FileDoFallbackReason 'op-missing'
        }
        return (Resolve-Path -LiteralPath $Path -ErrorAction Stop).Path
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'resolve-path' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'exists'
    }
}

function Get-FileDoBytes {
    <#
    .SYNOPSIS
        Reads raw bytes (or a byte window with -Offset / -Length) from -Path via
        `filedo read-text --base64 --json nohist`, falling back to [IO.File]::ReadAllBytes / OpenRead.
    #>
    [CmdletBinding()]
    [OutputType([byte[]])]
    param(
        [Parameter(Mandatory)][string]$Path,
        [long]$Offset = -1,
        [long]$Length = -1
    )
    $full = ConvertTo-FileDoFullPath $Path
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        if ((Test-FileDoCliOperation 'read-text') -and (Test-FileDoCliOption -Operation 'read-text' -Option '--base64')) {
            $argsList = New-Object System.Collections.Generic.List[string]
            [void]$argsList.Add('read-text')
            [void]$argsList.Add($full)
            if ($Offset -ge 0) {
                [void]$argsList.Add('--offset')
                [void]$argsList.Add([string]$Offset)
            }
            if ($Length -ge 0) {
                [void]$argsList.Add('--length')
                [void]$argsList.Add([string]$Length)
            }
            [void]$argsList.Add('--base64')
            $res = Invoke-FileDoJson -Operation 'read-text' -Arguments $argsList.ToArray() -AllowExitCodes @(0) -NoStat
            $exitCode = $res.ExitCode
            if ($res.Ok -and $res.Json -and $res.Json.PSObject.Properties['data'] -and $res.Json.data.PSObject.Properties['base64']) {
                $way = 'filedo'
                $b64 = [string]$res.Json.data.base64
                if (-not $b64) { return [byte[]]@() }
                return [Convert]::FromBase64String($b64)
            }
            if ($res.Ok -and $res.Json -and $res.Json.PSObject.Properties['data'] -and [long]$res.Json.data.sizeBytes -eq 0) {
                $way = 'filedo'
                return [byte[]]@()
            }
            $reason = 'filedo-failed'
            $exitCode = 0
        } else {
            $reason = Get-FileDoFallbackReason 'op-missing'
        }
        if ($Offset -lt 0 -and $Length -lt 0) {
            return [IO.File]::ReadAllBytes($full)
        }
        $stream = [IO.File]::Open($full, [IO.FileMode]::Open, [IO.FileAccess]::Read, ([IO.FileShare]::ReadWrite -bor [IO.FileShare]::Delete))
        try {
            $start = if ($Offset -ge 0) { $Offset } else { 0 }
            if ($start -ge $stream.Length) { return [byte[]]@() }
            [void]$stream.Seek($start, [IO.SeekOrigin]::Begin)
            $remaining = $stream.Length - $start
            $want = if ($Length -ge 0 -and $Length -lt $remaining) { [int]$Length } else { [int]$remaining }
            $buf = [byte[]]::new($want)
            $readTotal = 0
            while ($readTotal -lt $want) {
                $n = $stream.Read($buf, $readTotal, $want - $readTotal)
                if ($n -le 0) { break }
                $readTotal += $n
            }
            if ($readTotal -eq $want) { return $buf }
            $trimmed = [byte[]]::new($readTotal)
            [Array]::Copy($buf, 0, $trimmed, 0, $readTotal)
            return $trimmed
        } finally {
            $stream.Dispose()
        }
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'read-bytes' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'read-text'
    }
}

function Set-FileDoBytes {
    <#
    .SYNOPSIS
        Writes raw -Bytes to -Path atomically via `filedo write-text --stdin --base64 --replace --json nohist`,
        falling back to [IO.File]::WriteAllBytes.
    #>
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [Parameter(Mandatory)][AllowEmptyCollection()][byte[]]$Bytes
    )
    $full = ConvertTo-FileDoFullPath $Path
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        if ((Test-FileDoCliOperation 'write-text') -and (Test-FileDoCliOption -Operation 'write-text' -Option '--base64') -and
            (Test-FileDoCliOption -Operation 'write-text' -Option '--stdin')) {
            $way = 'filedo'
            $b64 = [Convert]::ToBase64String($Bytes)
            $res = Invoke-FileDoJson -Operation 'write-text' -Arguments @('write-text', $full, '--stdin', '--base64', '--replace') `
                -StdinText $b64 -AllowExitCodes @(0) -NoStat
            $exitCode = $res.ExitCode
            if (-not $res.Ok) { throw "filedo write-text --base64 failed for '$Path' (exit $($res.ExitCode)): $($res.Friction)" }
            return
        }
        $reason = Get-FileDoFallbackReason 'op-missing'
        [IO.File]::WriteAllBytes($full, $Bytes)
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'write-bytes' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'write-text'
    }
}

function ConvertTo-FileDoQuotedArg([string]$Value) {
    if ($Value -eq '') { return '""' }
    if ($Value -notmatch '[\s"]') { return $Value }
    $escaped = $Value -replace '(\\*)"', '$1$1\"'
    $escaped = $escaped -replace '(\\+)$', '$1$1'
    return '"' + $escaped + '"'
}

function Invoke-FileDoRun {
    <#
    .SYNOPSIS
        Runs a child executable with optional stdout/stderr logs, timeout, working directory, and
        keep-descendants via `filedo run ... --json [nohist] -- <program> [args..]`.
    .DESCRIPTION
        Places --json and nohist before `--` and uses $PSNativeCommandArgumentPassing = 'Standard' so
        empty-string arguments pass verbatim. Treats filedo exit 0 and 1 as normal JSON verdicts (child
        exit code or timeout). Falls back to Start-Process when FileDO is absent, disabled, or older.
    #>
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$FilePath,
        [string[]]$ArgumentList = @(),
        [string]$WorkingDirectory = '',
        [int]$TimeoutSeconds = 0,
        [string]$Timeout = '',
        [string]$LogPath = '',
        [string]$ErrorLogPath = '',
        [switch]$KeepDescendants
    )
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        $cli = Resolve-FileDoCli
        $canUseFileDo = ($null -ne $cli) -and $cli.Ops.Contains('run')
        if ($canUseFileDo -and $ErrorLogPath -and -not (Test-FileDoCliOption -Operation 'run' -Option '--err-log')) {
            $canUseFileDo = $false
            $reason = 'old-build'
        }
        if ($canUseFileDo -and $KeepDescendants -and -not (Test-FileDoCliOption -Operation 'run' -Option '--keep-descendants')) {
            $canUseFileDo = $false
            $reason = 'old-build'
        }
        $timeoutSpec = if ($Timeout) { $Timeout } elseif ($TimeoutSeconds -gt 0) { "${TimeoutSeconds}s" } else { '' }
        if ($canUseFileDo) {
            $argv = New-Object System.Collections.Generic.List[string]
            [void]$argv.Add('run')
            if ($WorkingDirectory) {
                [void]$argv.Add('--cwd')
                [void]$argv.Add((ConvertTo-FileDoFullPath $WorkingDirectory))
            }
            if ($timeoutSpec) {
                [void]$argv.Add('--timeout')
                [void]$argv.Add($timeoutSpec)
            }
            if ($LogPath) {
                [void]$argv.Add('--log')
                [void]$argv.Add((ConvertTo-FileDoFullPath $LogPath))
            }
            if ($ErrorLogPath) {
                [void]$argv.Add('--err-log')
                [void]$argv.Add((ConvertTo-FileDoFullPath $ErrorLogPath))
            }
            if ($KeepDescendants) { [void]$argv.Add('--keep-descendants') }
            if ($cli.NoHistOps.Contains('run')) { [void]$argv.Add('nohist') }
            [void]$argv.Add('--json')
            [void]$argv.Add('--')
            [void]$argv.Add($FilePath)
            foreach ($a in $ArgumentList) {
                if ($null -eq $a) { [void]$argv.Add('') } else { [void]$argv.Add([string]$a) }
            }
            $savedPassing = Get-Variable -Name 'PSNativeCommandArgumentPassing' -Scope Local -ValueOnly -ErrorAction SilentlyContinue
            $PSNativeCommandArgumentPassing = 'Standard'
            try {
                $rawLines = @(Invoke-FileDoExe -Exe $cli.Exe -Arguments $argv.ToArray())
                $procExit = $LASTEXITCODE
            } finally {
                if ($null -ne $savedPassing) { $PSNativeCommandArgumentPassing = $savedPassing }
            }
            $lastLine = @($rawLines | ForEach-Object { ([string]$_).Trim() } | Where-Object { $_ }) | Select-Object -Last 1
            $parsed = $null
            if ($lastLine -and $lastLine.StartsWith('{')) {
                try { $parsed = $lastLine | ConvertFrom-Json } catch { $parsed = $null }
            }
            if ($null -ne $parsed -and ($procExit -in @(0, 1)) -and $parsed.PSObject.Properties['data'] -and $parsed.data) {
                $way = 'filedo'
                $exitCode = [int]$parsed.data.exitCode
                $status = [string]$parsed.data.status
                return [pscustomobject]@{
                    ExitCode = $exitCode
                    TimedOut = ($status -eq 'timed-out')
                    Status   = $status
                    Way      = 'filedo'
                    Json     = $parsed
                }
            }
            $rawText = ($rawLines | ForEach-Object { [string]$_ }) -join "`n"
            $friction = "filedo run did not return a valid run result (exit $procExit): $lastLine"
            Write-Warning "[filedo-cli] $friction"
            Write-FileDoFrictionRecord -Operation 'run' -Arguments $argv.ToArray() -ExitCode $procExit -Friction $friction -RawTail $rawText
            $reason = 'filedo-failed'
        } elseif (-not $reason) {
            $reason = Get-FileDoFallbackReason 'op-missing'
        }

        $spArgs = @{
            FilePath    = $FilePath
            NoNewWindow = $true
            PassThru    = $true
        }
        if ($ArgumentList.Count -gt 0) {
            $spArgs.ArgumentList = (@($ArgumentList | ForEach-Object { ConvertTo-FileDoQuotedArg $(if ($null -eq $_) { '' } else { [string]$_ }) }) -join ' ')
        }
        if ($WorkingDirectory) { $spArgs.WorkingDirectory = (ConvertTo-FileDoFullPath $WorkingDirectory) }
        if ($LogPath) { $spArgs.RedirectStandardOutput = (ConvertTo-FileDoFullPath $LogPath) }
        if ($ErrorLogPath) { $spArgs.RedirectStandardError = (ConvertTo-FileDoFullPath $ErrorLogPath) }
        $process = Start-Process @spArgs
        $null = $process.Handle
        $timeoutMs = -1
        if ($TimeoutSeconds -gt 0) { $timeoutMs = $TimeoutSeconds * 1000 }
        elseif ($Timeout -match '^(\d+)ms$') { $timeoutMs = [int]$Matches[1] }
        elseif ($Timeout -match '^(\d+)s$') { $timeoutMs = [int]$Matches[1] * 1000 }
        elseif ($Timeout -match '^(\d+)m$') { $timeoutMs = [int]$Matches[1] * 60000 }
        $timedOut = $false
        if ($timeoutMs -gt 0) {
            if (-not $process.WaitForExit($timeoutMs)) {
                $timedOut = $true
                try { $process.Kill($true) } catch { try { $process.Kill() } catch { } }
                try { $null = $process.WaitForExit(2000) } catch { }
            } else {
                $process.WaitForExit()
            }
        } else {
            while (-not $process.WaitForExit(200)) { }
            $process.WaitForExit()
        }
        $exitCode = if ($timedOut) { 1 } else { [int]$process.ExitCode }
        return [pscustomobject]@{
            ExitCode = $exitCode
            TimedOut = $timedOut
            Status   = $(if ($timedOut) { 'timed-out' } elseif ($exitCode -eq 0) { 'passed' } else { 'failed' })
            Way      = 'fallback'
            Json     = $null
        }
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'run' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'run'
    }
}

function Enter-FileDoLock {
    <#
    .SYNOPSIS
        Acquires an exclusive coordination lock via `filedo lock acquire --owner-pid $PID --json nohist`,
        falling back to an exclusive [IO.FileStream] lock when FileDO is unavailable or disabled.
    #>
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [string]$Reason = '',
        [int]$WaitSeconds = 0
    )
    $full = ConvertTo-FileDoFullPath $Path
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $statReason = ''
    try {
        if (Test-FileDoCliOperation 'lock acquire') {
            $argsList = New-Object System.Collections.Generic.List[string]
            [void]$argsList.Add('lock')
            [void]$argsList.Add('acquire')
            [void]$argsList.Add($full)
            if ($Reason) {
                [void]$argsList.Add('--reason')
                [void]$argsList.Add($Reason)
            }
            if ($WaitSeconds -gt 0) {
                [void]$argsList.Add('--wait')
                [void]$argsList.Add("${WaitSeconds}s")
            }
            [void]$argsList.Add('--owner-pid')
            [void]$argsList.Add([string]$PID)
            $res = Invoke-FileDoJson -Operation 'lock acquire' -Arguments $argsList.ToArray() -AllowExitCodes @(0, 2, 12) -NoStat
            $exitCode = $res.ExitCode
            if ($res.Available -and $res.ExitCode -eq 0 -and $res.Json -and $res.Json.PSObject.Properties['data'] -and $res.Json.data.token) {
                $way = 'filedo'
                return [pscustomobject]@{
                    Path   = $full
                    Token  = [string]$res.Json.data.token
                    Stream = $null
                    Way    = 'filedo'
                }
            }
            if ($res.Available -and $res.ExitCode -in @(2, 12)) {
                $msg = if ($res.Json -and $res.Json.PSObject.Properties['message'] -and $res.Json.message) { [string]$res.Json.message } else { "lock busy (exit $($res.ExitCode))" }
                # A 0-byte leftover file from a legacy FileStream lock is rejected by `filedo lock acquire` (exit 12).
                # Remove it only if an exclusive open proves nobody holds it and it is still empty, then retry once.
                if ($res.ExitCode -in @(2, 12) -and $msg -match 'not a FileDO lock file') {
                    $clearedLegacy = $false
                    try {
                        $probe = [IO.File]::Open($full, [IO.FileMode]::Open, [IO.FileAccess]::ReadWrite, [IO.FileShare]::None)
                        try {
                            if ($probe.Length -eq 0) { $clearedLegacy = $true }
                        } finally {
                            $probe.Dispose()
                        }
                        if ($clearedLegacy) {
                            [IO.File]::Delete($full)
                            $res = Invoke-FileDoJson -Operation 'lock acquire' -Arguments $argsList.ToArray() -AllowExitCodes @(0, 2, 12) -NoStat
                            $exitCode = $res.ExitCode
                            if ($res.Available -and $res.ExitCode -eq 0 -and $res.Json -and $res.Json.PSObject.Properties['data'] -and $res.Json.data.token) {
                                $way = 'filedo'
                                return [pscustomobject]@{
                                    Path   = $full
                                    Token  = [string]$res.Json.data.token
                                    Stream = $null
                                    Way    = 'filedo'
                                }
                            }
                            if ($res.Json -and $res.Json.PSObject.Properties['message'] -and $res.Json.message) {
                                $msg = [string]$res.Json.message
                            }
                        }
                    } catch [IO.IOException] {
                        # Held by a legacy FileStream process: fall through and report busy.
                    }
                }
                $way = 'filedo'
                throw "no free lock '$Path' in ${WaitSeconds} s: $msg"
            }
            $statReason = 'filedo-failed'
            $exitCode = 0
        } else {
            $statReason = Get-FileDoFallbackReason 'op-missing'
        }
        $deadline = [datetime]::UtcNow.AddSeconds([Math]::Max(0, $WaitSeconds))
        while ($true) {
            try {
                $stream = [IO.File]::Open($full, [IO.FileMode]::OpenOrCreate, [IO.FileAccess]::ReadWrite, [IO.FileShare]::None)
                return [pscustomobject]@{
                    Path   = $full
                    Token  = ''
                    Stream = $stream
                    Way    = 'fallback'
                }
            } catch [IO.IOException] {
                if ([datetime]::UtcNow -ge $deadline) { throw "no free lock '$Path' in ${WaitSeconds} s" }
                Start-Sleep -Milliseconds 100
            }
        }
    } catch {
        if ($exitCode -eq 0) { $exitCode = 1 }
        throw
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'lock-acquire' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $statReason -Operation 'lock acquire'
    }
}

function Exit-FileDoLock {
    <#
    .SYNOPSIS
        Releases a lock object returned by Enter-FileDoLock.
    #>
    [CmdletBinding()]
    param(
        [AllowNull()][object]$Lock
    )
    if ($null -eq $Lock) { return }
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = [string]$Lock.Way
    $exitCode = 0
    $reason = ''
    try {
        if ($Lock.Way -eq 'filedo') {
            if (Test-FileDoCliOperation 'lock release') {
                $argsList = @('lock', 'release', [string]$Lock.Path)
                if ($Lock.Token) { $argsList += @('--token', [string]$Lock.Token) }
                $res = Invoke-FileDoJson -Operation 'lock release' -Arguments $argsList -AllowExitCodes @(0, 2, 11, 12) -NoStat
                $exitCode = $res.ExitCode
            } else {
                $way = 'fallback'
                $reason = Get-FileDoFallbackReason 'op-missing'
            }
        } else {
            $reason = Get-FileDoFallbackReason 'disabled'
            if ($null -ne $Lock.Stream) {
                $Lock.Stream.Dispose()
                $Lock.Stream = $null
            }
            try {
                if ([IO.File]::Exists([string]$Lock.Path) -and ([IO.FileInfo]::new([string]$Lock.Path)).Length -eq 0) {
                    [IO.File]::Delete([string]$Lock.Path)
                }
            } catch { }
        }
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'lock-release' -Way $(if ($way -eq 'filedo') { 'filedo' } else { 'fallback' }) -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'lock release'
    }
}

function Invoke-FileDoFetchCheck {
    <#
    .SYNOPSIS
        Checks an HTTP/HTTPS URL via `filedo fetch check --json nohist`, falling back to Invoke-WebRequest.
    #>
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Url,
        [ValidateSet('HEAD', 'GET')][string]$Method = 'HEAD',
        [int]$TimeoutSec = 10,
        [int]$MaxRedirects = 10
    )
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    try {
        if (Test-FileDoCliOperation 'fetch check') {
            $argsList = @('fetch', 'check', $Url, '--method', $Method, '--timeout', "${TimeoutSec}s", '--max-redirects', [string]$MaxRedirects)
            $res = Invoke-FileDoJson -Operation 'fetch check' -Arguments $argsList -AllowExitCodes @(0, 1, 15) -NoStat
            if ($res.Available -and $res.Json) {
                $way = 'filedo'
                $exitCode = $res.ExitCode
                $statusCode = $null
                $finalUrl = $null
                if ($res.Json.PSObject.Properties['data'] -and $res.Json.data) {
                    if ($res.Json.data.PSObject.Properties['statusCode'] -and $res.Json.data.statusCode) { $statusCode = [int]$res.Json.data.statusCode }
                    if ($res.Json.data.PSObject.Properties['finalUrl'] -and $res.Json.data.finalUrl) { $finalUrl = [string]$res.Json.data.finalUrl }
                } elseif ($res.Json.PSObject.Properties['numbers'] -and $res.Json.numbers -and $res.Json.numbers.PSObject.Properties['statusCode']) {
                    $sc = [int]$res.Json.numbers.statusCode
                    if ($sc -gt 0) { $statusCode = $sc }
                }
                return [pscustomobject]@{
                    Ok         = ($res.ExitCode -eq 0)
                    StatusCode = $statusCode
                    FinalUrl   = $finalUrl
                }
            }
            $reason = 'filedo-failed'
        } else {
            $reason = Get-FileDoFallbackReason 'op-missing'
        }
        try {
            $resp = Invoke-WebRequest -Uri $Url -Method $Method -MaximumRedirection $MaxRedirects -TimeoutSec $TimeoutSec -ErrorAction Stop
            $finalUri = if ($resp.BaseResponse -and $resp.BaseResponse.RequestMessage -and $resp.BaseResponse.RequestMessage.RequestUri) {
                [string]$resp.BaseResponse.RequestMessage.RequestUri
            } else { $Url }
            return [pscustomobject]@{
                Ok         = ([int]$resp.StatusCode -ge 200 -and [int]$resp.StatusCode -lt 400)
                StatusCode = [int]$resp.StatusCode
                FinalUrl   = $finalUri
            }
        } catch {
            $sc = $null
            if ($_.Exception.PSObject.Properties['Response'] -and $_.Exception.Response -and $_.Exception.Response.PSObject.Properties['StatusCode']) {
                try { $sc = [int]$_.Exception.Response.StatusCode } catch { $sc = $null }
            }
            return [pscustomobject]@{
                Ok         = $false
                StatusCode = $sc
                FinalUrl   = $null
            }
        }
    } finally {
        $sw.Stop()
        Write-FileDoStatRecord -Step 'fetch-check' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'fetch check'
    }
}

function Invoke-FileDoFetchGet {
    <#
    .SYNOPSIS
        Downloads an HTTP/HTTPS response body via `filedo fetch get --json nohist` into a temp file,
        reads it with Get-FileDoText, and deletes the temp file. Falls back to curl.exe.
    #>
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Url,
        [int]$TimeoutSec = 10,
        [int]$MaxRedirects = 10
    )
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $way = 'fallback'
    $exitCode = 0
    $reason = ''
    $tmp = $null
    try {
        if (Test-FileDoCliOperation 'fetch get') {
            $tmp = Join-Path ([IO.Path]::GetTempPath()) ('filedo-fetch-' + [guid]::NewGuid().ToString('N') + '.tmp')
            $argsList = @('fetch', 'get', $Url, $tmp, '--replace', '--timeout', "${TimeoutSec}s", '--max-redirects', [string]$MaxRedirects)
            $res = Invoke-FileDoJson -Operation 'fetch get' -Arguments $argsList -AllowExitCodes @(0, 15) -NoStat
            if ($res.Available -and $res.Json) {
                $way = 'filedo'
                $exitCode = $res.ExitCode
                if ($res.ExitCode -eq 0 -and (Test-FileDoPath -Path $tmp -Type Leaf)) {
                    $body = (Get-FileDoText -Path $tmp).Text
                    return [pscustomobject]@{ StatusCode = 200; Body = $body }
                }
                $sc = $null
                if ($res.Json.PSObject.Properties['message'] -and [string]$res.Json.message -match 'HTTP\s+(\d{3})') {
                    $sc = [int]$Matches[1]
                }
                return [pscustomobject]@{ StatusCode = $sc; Body = $null }
            }
            $reason = 'filedo-failed'
        } else {
            $reason = Get-FileDoFallbackReason 'op-missing'
        }
        $marker = '__SZA_HTTP_STATUS__:'
        try {
            $raw = & curl.exe -sS --max-time $TimeoutSec --max-redirs $MaxRedirects -L -w "`n$marker%{http_code}" $Url 2>$null
            if ($LASTEXITCODE -ne 0) { return [pscustomobject]@{ StatusCode = $null; Body = $null } }
            $text = ($raw -join "`n")
            $idx = $text.LastIndexOf($marker)
            if ($idx -lt 0) { return [pscustomobject]@{ StatusCode = $null; Body = $null } }
            $codeStr = $text.Substring($idx + $marker.Length).Trim()
            if ($codeStr -notmatch '^\d{3}$' -or $codeStr -eq '000') { return [pscustomobject]@{ StatusCode = $null; Body = $null } }
            $body = $text.Substring(0, $idx).TrimEnd("`r", "`n")
            return [pscustomobject]@{ StatusCode = [int]$codeStr; Body = $body }
        } catch {
            return [pscustomobject]@{ StatusCode = $null; Body = $null }
        }
    } finally {
        if ($tmp) { Remove-FileDoItem -Path $tmp -Permanent -IgnoreErrors }
        $sw.Stop()
        Write-FileDoStatRecord -Step 'fetch-get' -Way $way -Ms $sw.Elapsed.TotalMilliseconds -ExitCode $exitCode -Reason $reason -Operation 'fetch get'
    }
}
