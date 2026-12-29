$ErrorActionPreference='Stop'
Set-Location -LiteralPath $PSScriptRoot
$bt=Join-Path $env:ANDROID_HOME 'build-tools\35.0.0'
$jar=Join-Path $env:ANDROID_HOME 'platforms\android-35\android.jar'
function Invoke-BuildStep([string]$exe, [string[]]$arguments){
    & $exe @arguments
    if($LASTEXITCODE -ne 0){ throw "$exe failed with status $LASTEXITCODE" }
}
if((Get-FileHash -LiteralPath .\lib\adblib-1.3.jar).Hash -ne '09CC65B6C457E54F796EBD262AA663A94D84EC13B983CF6F8DD84B29A2416C2E'){throw '请核对 adblib 1.3'}
$deps=@{
    'libadb-android-3.1.1.jar'='6700483121B899978CCF3DCD20D18CDB137C41DF321A5D202D8F17E616A3AF18'
    'sun-security-android-1.1.jar'='21AD0257EB1A3E69D1DCE7243B8D660A119922BF5C327A4A75A820FF112972C9'
}
$libs=@('lib\adblib-1.3.jar')
foreach($name in ($deps.Keys | Sort-Object)){
    if((Get-FileHash -LiteralPath "lib\$name").Hash -ne $deps[$name]){throw "Verify $name"}
    $libs+="lib\$name"
}
$build=Join-Path $PSScriptRoot "build"
New-Item -ItemType Directory -Force -Path "$build\current" | Out-Null
$sources=@(Get-ChildItem -LiteralPath .\src -File -Filter '*.java' | Sort-Object Name | ForEach-Object FullName)
if(!$sources.Count){throw 'src is empty'}
$classDir="$build\current\local\questmixer"
if(Test-Path -LiteralPath $classDir){
    Get-ChildItem -LiteralPath $classDir -File -Filter '*.class' | Remove-Item
}
Invoke-BuildStep 'javac.exe' (@('--release','11','-encoding','UTF-8','-classpath',"$jar;$($libs -join ';')",'-d',"$build\current")+$sources)
$classes=Get-ChildItem "$build\current\local\questmixer\*.class" | ForEach-Object FullName
Invoke-BuildStep "$bt\d8.bat" (@('--lib',$jar,'--min-api','30','--output',$build)+$classes+$libs)
Invoke-BuildStep "$bt\aapt2.exe" @('compile','--dir','src\res','-o',"$build\res.zip")
Invoke-BuildStep "$bt\aapt2.exe" @('link','-o',"$build\app.apk",'-I',$jar,'--manifest','src\AndroidManifest.xml',"$build\res.zip")
$notices=@(Get-ChildItem -LiteralPath lib -Filter 'LICENSE*.txt'|ForEach-Object {'-C';'lib';$_.Name})
Invoke-BuildStep 'jar.exe' (@('uf',"$build\app.apk",'-C',$build,'classes.dex')+$notices)
Invoke-BuildStep "$bt\zipalign.exe" @('-f','4',"$build\app.apk","$build\aligned.apk")
Invoke-BuildStep "$bt\apksigner.bat" @('sign','--ks',"$HOME\.android\debug.keystore",'--ks-key-alias','androiddebugkey','--ks-pass','pass:android','--v4-signing-enabled','false','--out',"$build\signed.apk","$build\aligned.apk")
Invoke-BuildStep "$bt\apksigner.bat" @('verify',"$build\signed.apk")
$digest=(Get-FileHash -LiteralPath "$build\signed.apk" -Algorithm SHA256).Hash
Move-Item -LiteralPath "$build\signed.apk" -Destination .\QuestMixer.apk -Force
Set-Content -LiteralPath "$build\current\apk.sha256" -Value $digest -Encoding Ascii
# 签名验证通过后只保留正式包、离屏测试需要的编译结果和校验值。
Remove-Item -LiteralPath "$build\aligned.apk","$build\app.apk","$build\classes.dex","$build\res.zip"

