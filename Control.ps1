param(
    [ValidateSet('Start','Status','SystemKeys','MixerKeys','Uninstall')][string]$Mode='Start',
    [ValidateRange(0,100)][int]$Music=7
)
$ErrorActionPreference='Stop'
Set-Location -LiteralPath $PSScriptRoot
$adb=(Get-Command adb.exe -ErrorAction Stop).Source
function Invoke-QuestAdb([string[]]$Arguments) {
    $lines=& $adb -d @Arguments
    if($LASTEXITCODE -ne 0) { throw '请检查 Quest 的 USB 连接和调试授权。' }
    return ($lines -join [Environment]::NewLine).Trim()
}
function Get-QuestCommand([string]$Command) {
    Invoke-QuestAdb -Arguments @('shell',$Command)
}
function Get-PanelPath {
    $path=Get-QuestCommand "pm path --user $userId local.questmixer || true"
    if($path -match '^package:(/data/app/[a-zA-Z0-9._=/~+-]+/local\.questmixer-[a-zA-Z0-9._=+~-]+/base\.apk)$'){return $Matches[1]}
    if($path){throw '无法确认独立音量安装路径，未进行操作。'}
}
function Get-SessionId {
    $list=Get-QuestCommand 'ps -A -ww -o PID,ARGS'
    if($list -match "(?m)^ *([0-9]+) +app_process (?:-Xms2m\ -Xmx48m\ -XX:HeapGrowthLimit=32m\ -XX:HeapMaxFree=2m\ -XX:HeapMinFree=512k\ -XX:HeapTargetUtilization=0\.8 )?/ local\.questmixer\.Bridge serve $userId $uiId [0-9]+\s*$"){return $Matches[1]}
}
$device=Get-QuestCommand 'getprop ro.product.model'
if($device -ne 'Quest 3'){throw '请只连接要使用的 Quest 3。'}
$userId=Get-QuestCommand 'am get-current-user'
if($userId -notmatch '^\d+$'){throw '无法确认当前用户。'}
$apk=Get-PanelPath
if(-not $apk){
    if($Mode -ne 'Start'){Write-Host '未安装独立音量。';exit 0}
    Invoke-QuestAdb -Arguments @('install','--no-incremental','-t','--user',$userId,(Join-Path $PSScriptRoot 'QuestMixer.apk'))
    $apk=Get-PanelPath
}
if(-not $apk){throw '安装未完成。'}
$hash=(Get-FileHash -LiteralPath '.\QuestMixer.apk' -Algorithm SHA256).Hash
if((Get-QuestCommand "sha256sum '$apk'").Split(' ')[0] -ne $hash){throw '头显与本地的独立音量版本不一致，已停止。'}
$pkg=Get-QuestCommand "pm list packages -3 -U --user $userId local.questmixer"
if($pkg -notmatch '(?m)^package:local\.questmixer uid:(\d+)\s*$'){throw '未识别到独立音量面板。'}
$uiId=$Matches[1]
$folder="/storage/emulated/$userId/Android/data/local.questmixer/files"
$sid=Get-SessionId
if($Mode -in @('SystemKeys','MixerKeys')){
    if((Get-QuestCommand "if [ -d $folder ]; then echo ready; fi") -ne 'ready'){
        throw '请先从头显应用库启动独立音量。'
    }
    $target=if($Mode -eq 'SystemKeys'){'system'}else{'mixer'}
    Get-QuestCommand "echo $target > $folder/keys.v4"
    if((Get-QuestCommand "cat $folder/keys.v4") -ne $target){throw '按键设置未保存。'}
    if(-not $sid){Write-Host '已保存，启动独立音量后生效。';exit 0}
    $expected=if($target -eq 'system'){'system'}else{'exclusive'}
    for($attempt=0;$attempt -lt 12;$attempt++){
        Start-Sleep -Milliseconds 250
        if((Get-QuestCommand "cat $folder/guard.v3") -eq $expected){
            if($target -eq 'system'){Write-Host '已恢复系统音量键，保留分应用音量。'}
            else{Write-Host '双键呼出已开启。'}
            exit 0
        }
    }
    throw '未确认按键切换成功，请检查本机服务状态。'
}
if($Mode -eq 'Uninstall'){
    if($sid){
        $verify=Get-SessionId
        if($sid -ne $verify){throw '会话已变化，请重试。'}
        Get-QuestCommand "kill -TERM $sid"
    }
    Invoke-QuestAdb -Arguments @('uninstall','--user',$userId,'local.questmixer')
    Write-Host '已移除独立音量。现有音轨可能保持原来的调小效果，重新打开网易云后会使用原始音量。'
    exit 0
}
if($Mode -eq 'Start'){
    if(-not $sid){
        if((Get-QuestCommand "if [ -d $folder ]; then echo ready; fi") -ne 'ready'){
            Get-QuestCommand "am start --user $userId -n local.questmixer/.Mixer"
            Start-Sleep -Milliseconds 1400
        }
        Get-QuestCommand "export CLASSPATH='$apk'; nohup app_process -Xms2m -Xmx48m -XX:HeapGrowthLimit=32m -XX:HeapMaxFree=2m -XX:HeapMinFree=512k -XX:HeapTargetUtilization=0.8 / local.questmixer.Bridge serve $userId $uiId $Music </dev/null >/dev/null 2>&1 &"
        Start-Sleep -Milliseconds 1050
        $sid=Get-SessionId
        if(-not $sid){throw '音量控制未就绪，请检查面板后重试。'}
    }
    Get-QuestCommand "am start --user $userId -n local.questmixer/.Mixer"
    Start-Sleep -Milliseconds 650
}
if(-not $sid){Write-Host '尚未启动，请运行启动独立音量.cmd。';exit 0}
$state=Get-QuestCommand "cat $folder/response2"
if($state -notmatch '^\d+ OK'){throw '未收到音量面板的状态，请重新打开面板。'}
Write-Host '独立音量已启动，可在头显中操作。'
$shortcut=Get-QuestCommand "if [ -f $folder/shortcut.v3 ]; then cat $folder/shortcut.v3; fi"
if($shortcut -in @('ready','triggered')){
    Write-Host '按住机身音量加和减 0.5 秒呼出小窗。可在独立音量的设置页更改收起时间。'
    $guard=Get-QuestCommand "if [ -f $folder/guard.v3 ]; then cat $folder/guard.v3; fi"
    switch($guard){
        'exclusive' {Write-Host '独立音量正在处理机身音量键，单击松手调一格，单键长按可连调。'}
        default {Write-Warning '双键音量保护未启用。'}
    }
}elseif($shortcut -eq 'system'){
    Write-Host '音量键由系统处理，双键呼出已关闭。仍可从应用库打开独立音量。'
}else{
    Write-Warning '快捷键未就绪，请从头显应用库打开独立音量。'
}
if($state -match 'VirtualDesktop\.Android,(\d+),'){Write-Host ('VD 串流总音量当前设定为 '+$Matches[1]+'%')}
if($state -match 'com\.netease\.cloudmusic,(\d+),'){Write-Host ('网易云音乐当前设定为 '+$Matches[1]+'%')}
Write-Host '可拔掉 USB。已授权的 4.1 及以上版本支持开机自启。未自动就绪时，请连接 Wi-Fi 并打开「独立音量」。'
