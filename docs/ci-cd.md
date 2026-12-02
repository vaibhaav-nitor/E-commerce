# CI/CD

GitHub Actions workflows in `.github/workflows`. They use GitHub-hosted runners and free tools.
**No image is pushed to any registry, and nothing is deployed.** Deployment to AKS is manual (or
through your own deployment tool): see [aks-deployment.md](aks-deployment.md).

| Workflow | Runs | Does |
|---|---|---|
| `pr-validation.yml` | pull requests | Detects what changed and calls the workflows below; validates Compose and the Helm chart; `PR gate` summarises |
| `backend-tests.yml` | called; push to `main` | Per Maven module: unit and Testcontainers tests, JaCoCo coverage; uploads reports |
| `frontend-tests.yml` | called; push to `main` | ESLint, TypeScript, Vitest, build, `npm audit`, browser-test type check |
| `docker-build.yml` | called; push to `main` | Builds images and checks they do not run as root |
| `docker-compose-smoke-test.yml` | called; push to `main` | Starts the stack, runs smoke, negative and browser tests, uploads logs and reports |

## Change detection

`scripts/ci/changed-components.sh` maps changed paths to components. For example, a change in
`backend/platform-common` rebuilds all four services but not the gateway, and a documentation-only
change builds nothing. Try it:

```bash
git diff --name-only origin/main...HEAD | bash scripts/ci/changed-components.sh
echo ALL | bash scripts/ci/changed-components.sh
```

## Setting up the repository

1. Push the project to GitHub with `main` as the default branch.
2. In branch protection, require the single status check **PR gate**. Other jobs may be skipped
   when their component did not change.

No repository secrets are needed.

## Not included

By request, there is no vulnerability scanner (Trivy), secret scanner, SonarQube analysis or
SpotBugs step for now.

## Status

The workflow files pass `actionlint`, and the change-detection script was checked with sample
inputs. **They have not run on GitHub yet.**
