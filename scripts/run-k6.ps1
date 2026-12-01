# Runs a k6 script in a container on the Compose network.
#   .\scripts\run-k6.ps1 product-listing
#   .\scripts\run-k6.ps1 checkout -Vus 10 -Duration 1m
param(
    [Parameter(Mandatory = $true)][string]$Script,
    [int]$Vus = 5,
    [string]$Duration = "30s",
    [string]$Network = "ecommerce_default"
)
$root = Split-Path -Parent $PSScriptRoot
docker run --rm --network $Network -v "${root}/tests/performance:/scripts:ro" grafana/k6:1.2.3 run `
  -e BASE_URL=http://api-gateway:8080 -e VUS=$Vus -e DURATION=$Duration "/scripts/$Script.js"
exit $LASTEXITCODE
