# SKK-JISYO.L を RokidPad 用の辞書（app/src/main/assets/skk.txt）に変換する
# 使い方: powershell -ExecutionPolicy Bypass -File tools\convert-skk.ps1
$root = Split-Path $PSScriptRoot -Parent
$work = Join-Path $root 'tools\dict'
New-Item -ItemType Directory -Force $work | Out-Null
$src = Join-Path $work 'SKK-JISYO.L'
if (-not (Test-Path $src)) {
    $ProgressPreference = 'SilentlyContinue'
    Invoke-WebRequest -UseBasicParsing https://raw.githubusercontent.com/skk-dev/dict/master/SKK-JISYO.L -OutFile $src
}
$dstDir = Join-Path $root 'app\src\main\assets'
New-Item -ItemType Directory -Force $dstDir | Out-Null
$dst = Join-Path $dstDir 'skk.txt'
$enc = [Text.Encoding]::GetEncoding(51932)   # EUC-JP
$lines = [IO.File]::ReadAllLines($src, $enc)
$out = New-Object System.Collections.Generic.List[string]
foreach ($l in $lines) {
    if ($l.StartsWith(';')) { continue }
    $i = $l.IndexOf(' /')
    if ($i -lt 1) { continue }
    $key = $l.Substring(0, $i)
    $cands = $l.Substring($i + 2).TrimEnd('/').Split('/') |
        ForEach-Object { ($_ -split ';', 2)[0] } |
        Where-Object { $_ -ne '' -and -not $_.StartsWith('(') -and -not $_.Contains('[') }
    if (-not $cands) { continue }
    $out.Add($key + "`t" + (($cands | Select-Object -Unique) -join "`t"))
}
[IO.File]::WriteAllLines($dst, $out, (New-Object Text.UTF8Encoding $false))
"entries: $($out.Count)  ->  $dst"
