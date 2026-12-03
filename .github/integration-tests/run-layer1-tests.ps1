# Runs the Layer 1 integration tests against PostgreSQL.
# If TEST_DB_URL is not set, a throwaway PostgreSQL container (rapidresq-test-db, port 5434) is started with Docker.
$ErrorActionPreference = "Stop"
$projectRoot = Resolve-Path (Join-Path $PSScriptRoot "..\..")
Push-Location $projectRoot
try {
    if (-not $env:TEST_DB_URL) {
        $existing = docker ps -a --filter "name=^rapidresq-test-db$" --format "{{.Names}}"
        if (-not $existing) {
            docker run -d --name rapidresq-test-db -p 5434:5432 `
                -e POSTGRES_DB=rapidresq_test -e POSTGRES_USER=rapidresq -e POSTGRES_PASSWORD=rapidresq `
                postgres:16-alpine | Out-Null
        }
        else {
            docker start rapidresq-test-db | Out-Null
        }
        do {
            Start-Sleep -Seconds 1
            docker exec rapidresq-test-db pg_isready -U rapidresq -d rapidresq_test | Out-Null
        } while ($LASTEXITCODE -ne 0)
        $env:TEST_DB_URL = "jdbc:postgresql://localhost:5434/rapidresq_test"
    }

    & .\mvnw.cmd verify "-Dgroups=Layer1"
    $testExit = $LASTEXITCODE
    if ($testExit -eq 0) {
        Write-Host "Layer 1 integration tests PASSED"
    }
    else {
        Write-Host "Layer 1 integration tests FAILED"
    }
    exit $testExit
}
finally {
    Pop-Location
}
