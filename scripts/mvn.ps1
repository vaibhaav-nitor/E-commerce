# Runs Maven inside a JDK 21 container, so no local JDK or Maven is needed.
# The Docker socket is mounted for Testcontainers.
#   .\scripts\mvn.ps1 -B verify
# Quote any -D property, for example:  .\scripts\mvn.ps1 -B verify "-DskipTests"
$root = Split-Path -Parent $PSScriptRoot
docker run --rm `
  -v "${root}:/workspace" `
  -v ecommerce-m2:/root/.m2 `
  -v /var/run/docker.sock:/var/run/docker.sock `
  -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal `
  --add-host host.docker.internal:host-gateway `
  -w /workspace `
  maven:3.9.11-eclipse-temurin-21 mvn @args
exit $LASTEXITCODE
