param(
    [Parameter(Mandatory = $true)]
    [ValidateNotNullOrEmpty()]
    [string] $Username,

    [Parameter(Mandatory = $true)]
    [ValidateNotNull()]
    [securestring] $Password
)

$ErrorActionPreference = 'Stop'
$repositoryRoot = Split-Path -Parent $PSScriptRoot
Push-Location $repositoryRoot

try {
    Get-Content seed/seed-products.sql | docker exec -i ms_pg_sql psql -U postgres -d product
    if ($LASTEXITCODE -ne 0) {
        throw "Product SQL seeding failed with exit code $LASTEXITCODE."
    }

    & .\seed\seed-customers.ps1 -Username $Username -Password $Password
    if ($LASTEXITCODE -ne 0) {
        throw "Customer seeding failed with exit code $LASTEXITCODE."
    }

    $productCount = docker exec ms_pg_sql psql -U postgres -d product -tA -c 'SELECT count(*) FROM product;'
    if ($LASTEXITCODE -ne 0) {
        throw 'Could not query the product count.'
    }
    $productCount = [int] ($productCount | Select-Object -Last 1)

    $idsPath = Join-Path $PSScriptRoot 'customer-ids.txt'
    $customerCount = @(Get-Content $idsPath | Where-Object { -not [string]::IsNullOrWhiteSpace($_) }).Count

    Write-Output "Products in database: $productCount"
    Write-Output "Customers created: $customerCount"

    if ($productCount -ne 200) {
        throw "Expected 200 products, found $productCount."
    }
    if ($customerCount -ne 10) {
        throw "Expected 10 created customers, found $customerCount."
    }
}
finally {
    Pop-Location
}
