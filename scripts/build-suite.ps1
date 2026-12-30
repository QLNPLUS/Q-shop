param(
    [Parameter(Mandatory)][ValidateSet('fabric','neoforge')][string]$Loader,
    [Parameter(Mandatory)][ValidateSet('1.21.4','1.21.5','1.21.8','1.21.10','1.21.11','26.4.1')][string]$Game,
    [string]$JadeJar,
    [string]$JeiRepo,
    [switch]$Offline
)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot/../..").Path
$Loader = $Loader.ToLowerInvariant()
$target = "$Loader-$Game"
$jdk = if ($Game -eq '26.4.1') { 25 } else { 21 }
if (!(Test-Path "$env:JAVA_HOME/release") -or
    !(Select-String -Path "$env:JAVA_HOME/release" -Pattern "^JAVA_VERSION=.$jdk\b" -Quiet)) {
    throw "Set JAVA_HOME to JDK $jdk for $target"
}
$options = @('check','build','--console=plain','--max-workers=4','--daemon')
if ($Offline) { $options += '--offline' }
if ($JeiRepo) { $options += "-PqshopJeiLocalRepo=$((Resolve-Path $JeiRepo).Path)" }
if ($JadeJar) { $JadeJar = (Resolve-Path $JadeJar).Path }
foreach ($repo in 'QShop','QShop-Requester','QShop-SellBox') {
    Push-Location "$root/$repo/platforms/$target"
    try {
        $params = $options.Clone()
        if ($repo -eq 'QShop-Requester') {
            $params += @("-PqshopJar=$core","-PqshopJarSha256=$sha")
            if ($JadeJar) { $params += "-PrequesterJadeJar=$JadeJar" }
        } elseif ($repo -eq 'QShop-SellBox') {
            $params += @("-Pqshop_jar=$core","-Pqshop_sha256=$sha","-Pqshop_version=$version")
            if ($JadeJar) { $params += "-Pjade_jar=$JadeJar" }
        }
        & ./gradlew.bat @params
        if ($LASTEXITCODE) { throw "$repo $target build failed" }
        if ($repo -eq 'QShop') {
            $version = (Get-Content gradle.properties | ConvertFrom-StringData).mod_version
            $core = (Resolve-Path "build/libs/qshop-$target-$version.jar").Path
            $sha = (Get-FileHash $core -Algorithm SHA256).Hash
        }
    } finally {
        Pop-Location
    }
}
& python "$PSScriptRoot/verify_suite.py" "$root/verified" --game $Game --loader $Loader
if ($LASTEXITCODE) { throw "$target packaging failed" }
