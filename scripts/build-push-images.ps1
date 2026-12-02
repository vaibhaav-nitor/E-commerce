# Builds the six application images for AKS (linux/amd64) and pushes them to your registry.
# Sign in to the registry first, for example:  az acr login --name <registry>
#
#   .\scripts\build-push-images.ps1 -Registry myregistry.azurecr.io -Tag 1.0.0
#   .\scripts\build-push-images.ps1 -Registry myregistry.azurecr.io -Tag 1.0.0 -NoPush
param(
    [Parameter(Mandatory = $true)][string]$Registry,
    [Parameter(Mandatory = $true)][string]$Tag,
    [string]$Repository = "ecommerce",
    [switch]$NoPush
)
# Not "Stop": Windows PowerShell 5.1 would then treat Docker's normal progress output on stderr as
# a fatal error when output is redirected. Every docker call checks its exit code instead.
$ErrorActionPreference = "Continue"
$root = Split-Path -Parent $PSScriptRoot

$images = @(
    @{ Name = "frontend"; Context = "frontend"; Dockerfile = "frontend/Dockerfile" },
    @{ Name = "api-gateway"; Context = "."; Dockerfile = "api-gateway/Dockerfile" },
    @{ Name = "user-service"; Context = "."; Dockerfile = "backend/user-service/Dockerfile" },
    @{ Name = "product-service"; Context = "."; Dockerfile = "backend/product-service/Dockerfile" },
    @{ Name = "order-service"; Context = "."; Dockerfile = "backend/order-service/Dockerfile" },
    @{ Name = "payment-service"; Context = "."; Dockerfile = "backend/payment-service/Dockerfile" }
)

Push-Location $root
try {
    foreach ($image in $images) {
        $reference = "$Registry/$Repository/$($image.Name):$Tag"
        Write-Host "==> Building $reference"
        docker build --platform linux/amd64 -f $image.Dockerfile -t $reference $image.Context
        if ($LASTEXITCODE -ne 0) { throw "Build failed for $($image.Name)" }
        if (-not $NoPush) {
            Write-Host "==> Pushing $reference"
            docker push $reference
            if ($LASTEXITCODE -ne 0) { throw "Push failed for $($image.Name). Are you signed in to $Registry?" }
        }
    }
}
finally {
    Pop-Location
}
