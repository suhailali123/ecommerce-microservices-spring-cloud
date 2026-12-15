param(
    [Parameter(Mandatory = $true)]
    [ValidateNotNullOrEmpty()]
    [string] $Username,

    [Parameter(Mandatory = $true)]
    [ValidateNotNull()]
    [securestring] $Password
)

$ErrorActionPreference = 'Stop'

function Get-HttpFailureDetails {
    param(
        [System.Management.Automation.ErrorRecord] $ErrorRecord,
        [string] $Operation
    )

    $response = $ErrorRecord.Exception.Response
    if ($null -eq $response) {
        return "$Operation failed: $($ErrorRecord.Exception.Message)"
    }

    $status = [int] $response.StatusCode
    $reader = New-Object System.IO.StreamReader($response.GetResponseStream())
    $body = $reader.ReadToEnd()
    $reader.Dispose()

    $hint = switch ($status) {
        400 { ' Check the request and validation details below.' }
        401 { ' Check the credentials and confirm Direct Access Grants is enabled for ecommerce-client.' }
        403 { ' The account may not have the USER or ADMIN realm role required by the gateway.' }
        default { '' }
    }

    return "$Operation failed (HTTP $status).$hint`n$body"
}

$credential = New-Object System.Management.Automation.PSCredential('seed', $Password)
$plainPassword = $credential.GetNetworkCredential().Password
$tokenUri = 'http://localhost:9098/realms/ecommerce/protocol/openid-connect/token'

try {
    $tokenResponse = Invoke-RestMethod `
        -Method Post `
        -Uri $tokenUri `
        -ContentType 'application/x-www-form-urlencoded' `
        -Body @{
            grant_type = 'password'
            client_id = 'ecommerce-client'
            username = $Username
            password = $plainPassword
        }
}
catch {
    throw (Get-HttpFailureDetails -ErrorRecord $_ -Operation 'Keycloak token request')
}
finally {
    $plainPassword = $null
}

if ([string]::IsNullOrWhiteSpace($tokenResponse.access_token)) {
    throw 'Keycloak returned no access token.'
}

$customersUri = 'http://localhost:8222/api/v1/customers'
$headers = @{ Authorization = "Bearer $($tokenResponse.access_token)" }
$emailSuffix = [guid]::NewGuid().ToString('N')
$customers = @(
    @{ firstname = 'Ava'; lastname = 'Bennett'; street = 'Oak Street'; houseNumber = '14'; zipCode = '02108' },
    @{ firstname = 'Liam'; lastname = 'Carter'; street = 'Maple Avenue'; houseNumber = '208'; zipCode = '60614' },
    @{ firstname = 'Maya'; lastname = 'Patel'; street = 'Cedar Lane'; houseNumber = '37'; zipCode = '94110' },
    @{ firstname = 'Ethan'; lastname = 'Brooks'; street = 'Pine Road'; houseNumber = '52'; zipCode = '30309' },
    @{ firstname = 'Nora'; lastname = 'Foster'; street = 'Willow Drive'; houseNumber = '6'; zipCode = '80203' },
    @{ firstname = 'Lucas'; lastname = 'Reed'; street = 'Hillcrest Way'; houseNumber = '91'; zipCode = '15213' },
    @{ firstname = 'Zoe'; lastname = 'Morgan'; street = 'Lakeview Court'; houseNumber = '23'; zipCode = '37203' },
    @{ firstname = 'Noah'; lastname = 'Kim'; street = 'Sunset Boulevard'; houseNumber = '315'; zipCode = '90026' },
    @{ firstname = 'Iris'; lastname = 'Wright'; street = 'Garden Street'; houseNumber = '48'; zipCode = '10011' },
    @{ firstname = 'Owen'; lastname = 'Diaz'; street = 'River Road'; houseNumber = '72'; zipCode = '78704' }
)

$idsPath = Join-Path $PSScriptRoot 'customer-ids.txt'
Set-Content -Path $idsPath -Value @() -Encoding ascii

for ($index = 0; $index -lt $customers.Count; $index++) {
    $customer = $customers[$index]
    $body = @{
        firstname = $customer.firstname
        lastname = $customer.lastname
        email = ('{0}.{1}.{2:D2}@example.test' -f $customer.firstname.ToLowerInvariant(), $emailSuffix, ($index + 1))
        address = @{
            street = $customer.street
            houseNumber = $customer.houseNumber
            zipCode = $customer.zipCode
        }
    } | ConvertTo-Json -Depth 4

    try {
        $created = Invoke-RestMethod `
            -Method Post `
            -Uri $customersUri `
            -Headers $headers `
            -ContentType 'application/json' `
            -Body $body
    }
    catch {
        throw (Get-HttpFailureDetails -ErrorRecord $_ -Operation "Creating customer $($index + 1) of $($customers.Count)")
    }

    $customerId = ([string] $created).Trim('"')
    if ([string]::IsNullOrWhiteSpace($customerId)) {
        throw "Customer $($index + 1) was accepted but the API returned no ID."
    }

    Add-Content -Path $idsPath -Value $customerId -Encoding ascii
    Write-Output "Created customer ID: $customerId"
}
