param(
    [Parameter(Mandatory=$true)][string]$Bridge,
    [Parameter(Mandatory=$true)][string]$Script,
    [Parameter(Mandatory=$true)][string]$Out
)
$b = [System.IO.File]::ReadAllText($Bridge)
$s = [System.IO.File]::ReadAllText($Script)
$combined = $b + "`nvar Java = bridge;`n" + $s
[System.IO.File]::WriteAllText($Out, $combined, (New-Object System.Text.UTF8Encoding($false)))
