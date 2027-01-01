param(
 [string]$JavaHome=$env:JAVA_HOME,
 [string]$BuildTools="$env:ANDROID_HOME\build-tools\36.0.0",
 [string]$AndroidJar="$env:ANDROID_HOME\platforms\android-36\android.jar",
 [string]$Out="$PSScriptRoot\build"
)
$ErrorActionPreference='Stop'
$Bin=Join-Path $JavaHome 'bin'
function CheckResult([string]$task){ if($LASTEXITCODE -ne 0){throw "$task failed ($LASTEXITCODE)"} }
if(!(Test-Path -LiteralPath "$Bin\javac.exe")){throw 'Please specify -JavaHome with JDK 21.'}
if(!(Test-Path -LiteralPath $AndroidJar)){throw 'Provide android.jar with -AndroidJar.'}
$Out=[IO.Path]::GetFullPath($Out)
$stage=Join-Path $Out ('compile-'+[guid]::NewGuid().ToString('N').Substring(0,9))
New-Item -Type Directory -Path "$stage\gen","$stage\classes","$stage\dex","$stage\tests" -Force | Out-Null
$src="$PSScriptRoot\src\app\shijing\wall"
& "$Bin\javac.exe" --release 8 -encoding UTF-8 -d "$stage\tests" "$src\Shuffle.java" "$PSScriptRoot\tests\ShuffleTest.java"
CheckResult 'compile tests'
& "$Bin\java.exe" -cp "$stage\tests" app.shijing.wall.ShuffleTest
CheckResult 'shuffle tests'
& "$BuildTools\aapt2.exe" compile --dir "$PSScriptRoot\res" -o "$stage\resources.zip"
CheckResult 'resources'
& "$BuildTools\aapt2.exe" link -I $AndroidJar --manifest "$PSScriptRoot\AndroidManifest.xml" --java "$stage\gen" -A "$PSScriptRoot\assets" -o "$stage\base.apk" "$stage\resources.zip"
CheckResult 'link'
$files=(Get-ChildItem "$PSScriptRoot\src","$stage\gen" -Recurse -Filter *.java).FullName
& "$Bin\javac.exe" -encoding UTF-8 -source 8 -target 8 -Xlint:-options -g:none -bootclasspath "$AndroidJar;$BuildTools\core-lambda-stubs.jar" -d "$stage\classes" $files
CheckResult 'javac'
& "$Bin\jar.exe" cf "$stage\classes.jar" -C "$stage\classes" .
CheckResult 'jar'
& "$Bin\java.exe" -Xmx512m -cp "$BuildTools\lib\d8.jar" com.android.tools.r8.D8 --min-api 28 --release --lib $AndroidJar --output "$stage\dex" "$stage\classes.jar"
CheckResult 'dex'
& "$Bin\jar.exe" uf "$stage\base.apk" -C "$stage\dex" classes.dex
CheckResult 'dex packaging'
& "$BuildTools\zipalign.exe" -f 4 "$stage\base.apk" "$stage\aligned.apk"
CheckResult 'align'
$keyfile="$Out\shijing.p12"
$passfile="$Out\sign.local"
if(!(Test-Path -LiteralPath $keyfile)){
    if(!(Test-Path -LiteralPath $passfile)){
        [Convert]::ToBase64String([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32)) | Set-Content -LiteralPath $passfile -Encoding ascii
    }
    & "$Bin\keytool.exe" -genkeypair -keystore $keyfile -alias shijing -storepass:file $passfile -keyalg RSA -keysize 3072 -validity 11000 -dname 'CN=Shijing Personal, O=Shijing'
    CheckResult 'create local signing key'
}
& "$Bin\java.exe" -jar "$BuildTools\lib\apksigner.jar" sign --ks $keyfile --ks-pass "file:$passfile" --ks-key-alias shijing --v4-signing-enabled false --out "$Out\Shijing.apk" "$stage\aligned.apk"
CheckResult 'sign'
& "$Bin\java.exe" -jar "$BuildTools\lib\apksigner.jar" verify --verbose "$Out\Shijing.apk"
CheckResult 'verify'
Write-Output "$Out\Shijing.apk"

