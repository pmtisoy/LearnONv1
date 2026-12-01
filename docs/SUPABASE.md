# LearnOn Supabase database

## Connection and access model

LearnOn uses project `adqarmjohxhpzcmtfubn` in `ap-southeast-1`. Spring Boot
connects with PostgreSQL JDBC to the shared session pooler:

```text
host: aws-0-ap-southeast-1.pooler.supabase.com
port: 5432
database: postgres
username: learnon_app.adqarmjohxhpzcmtfubn
schema: learnon
```

`learnon_app` is a dedicated login with schema usage, table SELECT/INSERT/UPDATE/
DELETE, and sequence usage/select. It has no schema creation, superuser, or RLS
bypass privileges. All nine tables have RLS policies allowing this backend role.
Spring services continue to enforce learner/teacher, ownership, and enrollment
rules. The schema is private and denies schema/table/sequence access to `PUBLIC`,
`anon`, and `authenticated`; keep it out of the Data API's exposed schemas.

Supabase Auth is not involved. Password hashes in `learnon.users` remain BCrypt,
and browser requests use Spring sessions and CSRF. No database password or
Supabase service-role key belongs in frontend code.

## Local configuration and deployment

Spring imports `.env.properties` from its working directory if present. Copy
[the example](../.env.properties.example) for another checkout and supply the
backend login's password as `DB_PASSWORD`. A local file was configured during
the migration; its contents are deliberately excluded from Git and this guide.
For a deployment, set the password in its environment/secret manager instead.

The JDBC URL uses `sslmode=verify-full` and
`sslrootcert=./supabase/prod-ca-2021.crt`. The certificate must accompany a
deployed JAR at that relative path, or `DB_URL` must specify its absolute path.
The public CA was retrieved over HTTPS from:

https://supabase-downloads.s3.ap-southeast-1.amazonaws.com/prod/ssl/prod-ca-2021.crt

Its SHA-256 certificate fingerprint is
`807025AD50D4ED219D2C9C7D299C004F824EB00CF7F65AFEF607D07B72E6CAFA`,
and its validity ends on 2031-04-26. Review the certificate when Supabase rotates
its CA. Do not bypass certificate verification to solve connection failures.
See [Supabase TLS guidance](https://supabase.com/docs/guides/platform/ssl-enforcement)
and [pgJDBC SSL configuration](https://jdbc.postgresql.org/documentation/ssl/).

Hikari defaults to a maximum of five connections and one idle connection;
`DB_POOL_SIZE` can change the maximum. Session pooling supports the JDBC
prepared statements used here. If changing to transaction pooling, review its
driver requirements separately. Copy actual connection details from the
project's Connect dialog; pooler hosts cannot be inferred reliably from region.

## Migration history and provisioning

- `20261201181845_create_learnon_schema.sql` creates the private schema, nine
  tables, foreign keys, indexes, identity columns, backend role, and RLS policies.
- `20261201181850_configure_learnon_backend_login.sql` is a credential-free
  marker matching the hosted provisioning entry. The hosted operation assigned
  a SCRAM-SHA-256 verifier to `learnon_app`; the local marker intentionally does
  not embed a password or verifier. Provision the password separately in another
  environment, for example with the interactive psql command `\password learnon_app`
  from an authorized administrative connection.

The schema migration file was created with Supabase CLI 3.5.0 and its version
was aligned to the version assigned by the hosted MCP migration tool. Hosted
history and local filenames match. The credential marker does not rotate a
password when replayed locally.

For a new database, apply the schema migration with an administrative connection,
set the backend login password, and supply the connection settings to the app.
Hibernate runs with `ddl-auto=validate`: starting the application checks the
schema but never creates or updates it. For future changes, create migration
files with `npx --yes supabase@3.5.0 migration new <name>`, review their SQL,
apply through the authorized Supabase MCP/CLI connection, and align recorded
versions if using MCP. New tables require explicit backend grants and policies.
Do not add credentials to migrations.

The user requested an empty database. No MySQL data was copied. Numeric IDs,
entity relationships, and course/quiz behavior are preserved. PDF bytes now use
`bytea`, without JPA `@Lob` (which would use Postgres large-object OIDs).
Use a separate, explicitly planned import if legacy data is needed later.

## Verification and rollback

Run `mvn test` for backend tests on H2 in PostgreSQL mode.
`PostgresLearningContentTest` and `PostgresQuizSubmissionTest` are skipped unless its explicit local test URL is
provided. It accepts only `localhost`/`127.0.0.1` URLs for database `learnon_test`.

On Windows with PostgreSQL installed:

```powershell
./scripts/test-postgres.ps1 -PostgresBin 'C:/Program Files/PostgreSQL/18/bin'
```

The script starts a separate cluster on an available loopback port, creates
stand-in Supabase API roles, applies migrations, validates an empty-schema
rollback and reapply, and runs the backend suite. Tests connect as the
restricted backend role. Local trust authentication is confined to that
temporary loopback-only cluster. The cluster is stopped afterward; its files
and logs remain under ignored `target/` for diagnosis. An existing system
Postgres server is not altered.

The learning-content contract includes a 128 KiB PDF byte-for-byte round trip,
quiz answer visibility, a single attempt, deadline grading, and combined progress.
At migration time, all five tests passed on H2/Postgres 18; application startup
also validated the hosted Postgres 17 schema. Live HTTP checks exercised
registration, login/session, role switching, course creation, PDF upload/download,
course/module deletion, and logout. Temporary records were removed afterward.

[The rollback script](../supabase/rollback/create_learnon_schema.sql) removes
only this application's schema and role, and refuses to run if any application
table contains rows. It is for an unused initial setup, not a way to discard
production data. It was tested only on a disposable local cluster. If the
hosted database has real data, take a backup and design a forward fix or data
migration before changing schemas. The earlier MySQL configuration remains in
Git history; reverting code alone does not move Postgres data back to MySQL.

Supabase's post-migration checks reported no LearnOn-schema warnings. They did
report pre-existing `public.rls_auto_enable()` SECURITY DEFINER execution grants
to API roles, outside these changes. See the
[anonymous-role advisory](https://supabase.com/docs/guides/database/database-linter?lint=0028_anon_security_definer_function_executable)
and [authenticated-role advisory](https://supabase.com/docs/guides/database/database-linter?lint=0029_authenticated_security_definer_function_executable).
