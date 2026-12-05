[CmdletBinding()]
param(
    [int]$PageId,
    [string]$ActiveId,
    [switch]$ListPages,
    [switch]$Watch,
    [switch]$EveryResponse,
    [switch]$Stop,
    [ValidateRange(1, 3600)][int]$TimeoutSeconds = 30,
    [string]$OutputPath,
    [string]$CliPath
)

$arguments = @((Join-Path $PSScriptRoot 'chaoxing-teacher-qr.cjs'))
if ($PSBoundParameters.ContainsKey('PageId')) { $arguments += @('--page-id', "$PageId") }
if ($ActiveId) { $arguments += @('--active-id', $ActiveId) }
if ($ListPages) { $arguments += '--list-pages' }
if ($Watch) { $arguments += '--watch' }
if ($EveryResponse) { $arguments += '--every-response' }
if ($Stop) { $arguments += '--stop' }
$arguments += @('--timeout-seconds', "$TimeoutSeconds")
if ($OutputPath) { $arguments += @('--output', $OutputPath) }
if ($CliPath) { $arguments += @('--cli-path', $CliPath) }

& node @arguments
if ($LASTEXITCODE -ne 0) { throw "二维码读取工具退出，错误码 $LASTEXITCODE；请查看上方说明。" }
