# Local seed data

## Prerequisites

- Start the infrastructure with `docker compose up -d`.
- Start the config server, discovery server, customer service, and gateway; the gateway must be reachable at `http://localhost:8222`.
- Use a Keycloak account in the `ecommerce` realm with the `USER` or `ADMIN` role. The realm import enables Direct Access Grants for `ecommerce-client`, which the script needs to request a token.
- Run these scripts from Windows PowerShell with Docker available on `PATH`.

If Keycloak already imported the realm before this setting was enabled, enable **Direct Access Grants** for `ecommerce-client` in the Keycloak admin console or re-import the updated realm.

## Run

From the repository root, enter the Keycloak username and password when prompted:

```powershell
$password = Read-Host 'Keycloak password' -AsSecureString
.\seed\run-seed.ps1 -Username 'your-username' -Password $password
```

To seed customers without running the product SQL, pass the same parameters to `seed-customers.ps1`. The customer script prints each created ID and writes the IDs to `seed/customer-ids.txt`; that generated file is ignored by Git.

The product SQL replaces only the four known V2 starter products and their unused categories on a fresh migrated database. It stops rather than overwriting any other existing product data. Subsequent runs detect the completed 200-product seed catalog and skip it.

## Reset

To clear product data and restart the product sequences before reseeding:

```powershell
docker exec ms_pg_sql psql -U postgres -d product -c "TRUNCATE TABLE product, category CASCADE; ALTER SEQUENCE product_seq RESTART WITH 1; ALTER SEQUENCE category_seq RESTART WITH 1;"
```

To clear the seeded customer collection, use the MongoDB shell with the credentials configured for your local MongoDB container:

```powershell
docker exec -it ms_mongo_db mongosh -u <configured-user> -p <configured-password> --authenticationDatabase admin customer
```

Then run `db.customer.deleteMany({})` in the shell. Remove `seed/customer-ids.txt` if you also want to clear the local record of created IDs.
