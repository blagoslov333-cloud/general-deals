# Local 1-command publisher for General Deals GitHub Pages data bundle ($0)
# Uses local Bulgarian IP as reliable backup/refresh alongside the daily GitHub Actions cron.
$ErrorActionPreference = "Stop"
$RepoRoot = Split-Path -Parent $PSScriptRoot
$PagesRepo = Join-Path $RepoRoot "gh-pages-repo"
$DocsDir = Join-Path $PagesRepo "docs"

Set-Location $RepoRoot
$env:PYTHONPATH = Join-Path $RepoRoot "src"
python -m blagoslov333.pipeline
if ($LASTEXITCODE -ne 0) { throw "Pipeline failed with exit $LASTEXITCODE" }

Copy-Item (Join-Path $RepoRoot "data\mobile\manifest.json") (Join-Path $DocsDir "manifest.json") -Force
Copy-Item (Join-Path $RepoRoot "data\mobile\varna_mobile.sqlite.gz") (Join-Path $DocsDir "varna_mobile.sqlite.gz") -Force
Copy-Item (Join-Path $RepoRoot "data\mobile\varna_bundle.json.gz") (Join-Path $DocsDir "varna_bundle.json.gz") -Force

Set-Location $PagesRepo
$status = git status --porcelain docs/
if (-not $status) {
    Write-Output "No catalog changes to publish."
    exit 0
}
git add docs/manifest.json docs/varna_mobile.sqlite.gz docs/varna_bundle.json.gz docs/index.html
$ts = Get-Date -Format "yyyy-MM-dd HH:mm"
git commit -m "chore(data): publish General Deals bundle ($ts)"
git push origin main
Write-Output "Published to https://blagoslov333-cloud.github.io/general-deals-data/manifest.json"
