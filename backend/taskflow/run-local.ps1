$envFile = Join-Path (Get-Location) "..\..\.env"

if (-not (Test-Path $envFile)) {
    throw "Root .env file not found"
}

Get-Content $envFile | ForEach-Object {
    if ($_ -match '^\s*([^#][^=]*)=(.*)$') {
        $key = $matches[1].Trim()
        $value = $matches[2].Trim()

        [Environment]::SetEnvironmentVariable($key, $value, "Process")
    }
}

$env:JAVA_TOOL_OPTIONS="-Duser.timezone=Asia/Kolkata"

.\mvnw.cmd spring-boot:run