# Creates the Secret the Helm chart expects, with newly generated random passwords.
# It acts ONLY on the context you name, and refuses to overwrite an existing Secret, because the
# database keeps the passwords it was first created with.
#
#   .\scripts\create-k8s-secret.ps1 -Context my-aks -Namespace shop
param(
    [Parameter(Mandatory = $true)][string]$Context,
    [Parameter(Mandatory = $true)][string]$Namespace,
    [string]$SecretName = "ecommerce-secrets"
)
$ErrorActionPreference = "Stop"

function New-RandomSecret {
    $bytes = New-Object byte[] 18
    $generator = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $generator.GetBytes($bytes) } finally { $generator.Dispose() }
    # The prefix guarantees a letter and a digit, which the sign-up rules require.
    return "Pw1" + (($bytes | ForEach-Object { $_.ToString("x2") }) -join "")
}

$existing = kubectl --context $Context -n $Namespace get secret $SecretName --ignore-not-found -o name
if ($LASTEXITCODE -ne 0) { throw "Cannot reach namespace '$Namespace' in context '$Context'" }
if ($existing) { throw "Secret '$SecretName' already exists in '$Namespace'. It was left unchanged." }

$keys = "postgres-admin-password", "user-db-password", "product-db-password", "order-db-password",
    "payment-db-password", "redis-password", "payment-webhook-secret", "seed-admin-password",
    "seed-user-password"
$data = [ordered]@{}
foreach ($key in $keys) { $data[$key] = New-RandomSecret }

$manifest = @{
    apiVersion = "v1"; kind = "Secret"; type = "Opaque"
    metadata   = @{ name = $SecretName; namespace = $Namespace }
    stringData = $data
}
# Piped to kubectl so the values never appear on a command line or in a file.
$manifest | ConvertTo-Json -Depth 4 | kubectl --context $Context create -f -
if ($LASTEXITCODE -ne 0) { throw "Could not create the Secret" }

Write-Host ""
Write-Host "Read the sample admin password when you need it:"
Write-Host "  kubectl --context $Context -n $Namespace get secret $SecretName -o jsonpath='{.data.seed-admin-password}' |"
Write-Host "    ForEach-Object { [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String(`$_)) }"
