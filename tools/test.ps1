param([switch]$Device,[switch]$Popup)
$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
function Invoke-Checked([string]$Program,[string[]]$Arguments){
    & $Program @Arguments
    if($LASTEXITCODE -ne 0){throw "$Program failed ($LASTEXITCODE)"}
}
function Test-QuickPanelPresent {
    # Horizon OS 可能在停止 Activity 后仍保留可交互的系统边框。
    $window=Invoke-Checked 'adb.exe' @('-d','shell','dumpsys -t 3 volumetric_window')
    $inputDump=Invoke-Checked 'adb.exe' @('-d','shell','dumpsys -t 3 input')
    if(!($window -match 'VolumetricWindow \{') -or !($inputDump -match 'Input Dispatcher State|Input Reader State')){
        throw 'Window/input status unavailable'
    }
    return [bool](($window -match '^\s*taskId=\d+: local\.questmixer/local\.questmixer\.QuickMixer ') -or
                  ($inputDump -match 'local\.questmixer/(?:local\.questmixer)?\.QuickMixer'))
}
Push-Location -LiteralPath $root
try{
    $out=Join-Path $root 'build\checks'
    New-Item -ItemType Directory -Force -Path $out | Out-Null
    $testClasses=Join-Path $out 'local\questmixer'
    if(Test-Path -LiteralPath $testClasses){
        Get-ChildItem -LiteralPath $testClasses -File -Filter '*.class' | Remove-Item
    }
    $unit=@('PopupTiming','MixSchedule') | ForEach-Object {"src\$_.java"}
    $suites=@('PopupTimingTest','MixScheduleTest')
    $unit+=@($suites | ForEach-Object {"tests\$_.java"})
    Invoke-Checked 'javac.exe' (@('--release','11','-encoding','UTF-8','-d',$out)+$unit)
    foreach($suite in $suites){Invoke-Checked 'java.exe' @('-cp',$out,"local.questmixer.$suite")}
    if(!$Device -and !$Popup){return}

    $bt=Join-Path $env:ANDROID_HOME 'build-tools\35.0.0'
    $jar=Join-Path $env:ANDROID_HOME 'platforms\android-35\android.jar'
    $compiled=Join-Path $root 'build\current'
    if(!(Test-Path "$compiled\local\questmixer\Bridge.class") -or
       !(Test-Path -LiteralPath "$compiled\apk.sha256") -or
       (Get-Content -LiteralPath "$compiled\apk.sha256" -Raw).Trim() -ne (Get-FileHash -LiteralPath .\QuestMixer.apk).Hash){
        throw 'Run build.ps1 first'
    }
    $kits=@('MixerHomeTest','PopupViewTest')
    if($Popup){$kits+=@('PopupShortcutTest')}
    $testFiles=@($kits|ForEach-Object {"tests\$_.java"})
    Invoke-Checked 'javac.exe' (@('--release','11','-encoding','UTF-8','-classpath',"$jar;$compiled",'-d',$out)+$testFiles)
    $inputs=@(foreach($kit in $kits){
        Get-ChildItem "$out\local\questmixer\$kit*.class" | ForEach-Object FullName
    })
    Invoke-Checked "$bt\d8.bat" (@('--lib',$jar,'--classpath',$compiled,'--min-api','30','--output',"$out\checks.jar")+$inputs)
    $tmp='/data/local/tmp/local.questmixer'
    $rem="$tmp.test-suite.jar"
    $app="$tmp.test-app.apk"
    $menu="$tmp.menucheck"
    $pipe="$tmp.pipecheck"
    if($Popup){
        if(Test-QuickPanelPresent){throw 'Close the mixer shortcut window before testing'}
        $installed=Invoke-Checked 'adb.exe' @('-d','shell','pm path local.questmixer')
        if($installed -notmatch '^package:(/data/app/[a-zA-Z0-9._=/~+-]+/local\.questmixer-[a-zA-Z0-9._=+~-]+/base\.apk)$'){throw 'Install QuestMixer.apk first'}
        $digest=Invoke-Checked 'adb.exe' @('-d','shell',"sha256sum $($Matches[1])")
        if($digest.Split(' ')[0] -ne (Get-FileHash -LiteralPath .\QuestMixer.apk).Hash){throw 'Device APK mismatch'}
    }
    Invoke-Checked 'adb.exe' @('-d','shell',"test ! -e $rem && test ! -e $app && test ! -e $menu && test ! -e $pipe")
    try {
        Invoke-Checked 'adb.exe' @('-d','push',"$out\checks.jar",$rem)
        Invoke-Checked 'adb.exe' @('-d','push','QuestMixer.apk',$app)
        Invoke-Checked 'adb.exe' @('-d','shell',"chmod 444 $rem $app")
        foreach($kit in $kits){
            $cmd="CLASSPATH='$rem$([char]58)$app' timeout 18 app_process / local.questmixer.$kit"
            Invoke-Checked 'adb.exe' @('-d','shell',$cmd)
            if($kit -eq 'PopupShortcutTest'){
                if(!(Test-QuickPanelPresent)){throw 'No shortcut window observed'}
                $deadline=[DateTime]::UtcNow.AddSeconds(13)
                do {
                    Start-Sleep -Milliseconds 750
                    $open=Test-QuickPanelPresent
                }while($open -and [DateTime]::UtcNow -lt $deadline)
                if($open){throw 'QuickMixer task or input region still present. Keep the pointer away during the check.'}
                Write-Host 'PASS QuickMixer window and input region removed'
            }
            if($kit -eq 'MixerHomeTest'){
                $preview=Join-Path $root 'build\preview'
                New-Item -ItemType Directory -Force -Path $preview |Out-Null
                foreach($image in 'apps','quick','single','three','compact','settings'){
                    Invoke-Checked 'adb.exe' @('-d','pull',"$menu/$image.png",$preview)
                }
            }
        }
    }finally{
        Invoke-Checked 'adb.exe' @('-d','shell',"rm -f $rem $app; if [ -d $menu ];then cd $menu && rm -f keys.v4 request2 response2 request2.part response2.part settings.png apps.png compact.png quick.png single.png three.png && cd /data/local/tmp && rmdir $menu; fi")
        if($Popup){
            Invoke-Checked 'adb.exe' @('-d','shell',"if [ -d $pipe ]; then cd $pipe && rm -f shortcut.v3 && cd /data/local/tmp && rmdir $pipe; fi")
        }
    }
}finally{
    try{
        if(Test-Path -LiteralPath "$out\checks.jar"){Remove-Item -LiteralPath "$out\checks.jar"}
        if($testClasses -and (Test-Path -LiteralPath $testClasses)){
            Get-ChildItem -LiteralPath $testClasses -File -Filter '*.class' | Remove-Item
        }
    }finally{Pop-Location}
}
