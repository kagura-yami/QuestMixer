param([ValidateRange(5,120)][int]$Seconds=20)
$ErrorActionPreference='Stop'
# 只读辅助进程计数器。对比时保持相同的前台应用、音轨和开关状态。
$lines=adb.exe -d shell 'ps -A -ww -o PID,ARGS'
if($LASTEXITCODE){throw 'Connect one Quest via USB'}
$matchesFound=@($lines|Where-Object {$_ -match '^ *[0-9]+ +app_process [^/]*\/ local\.questmixer\.Bridge serve \d+ \d+ \d+$'})
if($matchesFound.Count -ne 1){throw 'Expected exactly one running QuestMixer service'}
$bridge=$matchesFound[0].Trim().Split(' ')[0]
$cmd="cd /proc/$bridge || exit 1; getconf CLK_TCK; for n in 1 2;do cut -d ' ' -f 1 /proc/uptime; cut -d ' ' -f 14-17,22 stat;grep -E '^(syscr|rchar):' io; if [ `$n = 1 ];then sleep $Seconds;fi;done"
$values=@(adb.exe -d shell $cmd)
if($LASTEXITCODE -or $values.Count -ne 9){throw 'Counters unavailable'}
$first=$values[2] -split ' '
$last=$values[6] -split ' '
if($first.Count -ne 5 -or $last.Count -ne 5 -or $first[4] -ne $last[4]){throw 'Service restarted during sample'}
$elapsed=[double]$values[5]-[double]$values[1]
$unit=100/([double]$values[0]*$elapsed)
[PSCustomObject]@{
    Seconds=[math]::Round($elapsed,2)
    ReadCalls=[long]($values[8] -split '\s+')[-1]-[long]($values[4] -split '\s+')[-1]
    ReadBytes=[long]($values[7] -split '\s+')[-1]-[long]($values[3] -split '\s+')[-1]
    BridgeCPUPercentOfOneCore=[math]::Round($unit*([long]$last[0]+[long]$last[1]-[long]$first[0]-[long]$first[1]),2)
    ChildCPUPercentOfOneCore=[math]::Round($unit*([long]$last[2]+[long]$last[3]-[long]$first[2]-[long]$first[3]),2)
}
