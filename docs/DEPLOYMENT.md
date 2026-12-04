# Vercel frontend and Render Java backend

The frontend remains on Vercel and the database remains in Supabase.
The root Dockerfile builds only the Java 17 API and runs it as an unprivileged user.
No database credentials are included in the image. Maven tests are skipped during
image packaging; run `mvn test` separately before deploying changes.

## Create the Render service

Connect this GitHub repository using New > Web Service:

| Setting | Value |
| --- | --- |
| Branch | main |
| Runtime | Docker |
| Root directory | Leave blank |
| Dockerfile path | ./Dockerfile |
| Instance type | Free, if offered |
| Docker command | Leave blank |
| Health check path | /api/auth/csrf |

Configure these variables privately in Render before deploying:

| Variable | Value |
| --- | --- |
| DB_PASSWORD | Existing learnon_app role password from local .env.properties |
| SERVER_FORWARD_HEADERS_STRATEGY | framework |
| SERVER_SERVLET_SESSION_COOKIE_SECURE | true |
| SPRING_DATASOURCE_HIKARI_INITIALIZATION_FAIL_TIMEOUT | 60000 |

DB_PASSWORD is a Postgres role password, not a Supabase API key.
Do not commit it. The existing application defaults supply the session-pooler URL
and username. The image copies the public CA to /app/supabase/prod-ca-2021.crt,
preserving TLS host and certificate verification. SERVER_PORT defaults to 10000
in the image; an explicit Render environment variable can override it.

Deploy, then open https://YOUR-SERVICE.onrender.com/api/auth/csrf.
A successful response is JSON containing a CSRF token and header name.
A 401 from /api/auth/me before login is expected.

## Connect Vercel after the backend is live

The backend is live at https://learnonv1.onrender.com. The checked-in
frontend/vercel.json routes /api requests there. Keep Vercel's root directory
set to frontend and redeploy after pushing this configuration.

Render startup initially failed during the TLS handshake. The first attempt
spent several seconds initializing Java TLS; with the 60-second Hikari startup
retry window, a later connection succeeded. Certificate verification remains
enabled and no TLS version override or handshake debug logging is required.
The public /api/auth/csrf endpoint returned HTTP 200 with a CSRF token after
deployment. Full login through Vercel still needs verification after the rewrite
is deployed.

For a different backend service, update frontend/vercel.json
(Vercel's root directory is frontend):

```json
{
  "rewrites": [
    {
      "source": "/api/:path*",
      "destination": "https://YOUR-SERVICE.onrender.com/api/:path*"
    }
  ]
}
```

Replace the example hostname with the actual Render hostname before committing.
If a vercel.json already exists, merge this rewrite with its existing settings.
Redeploy Vercel after pushing. Keep frontend API calls relative to /api so requests
and host-only session cookies use the Vercel origin. Keep Spring session
authentication and CSRF enabled.

## Verification

1. Check Render logs for successful Spring Boot startup and database connectivity.
2. Check /api/auth/csrf through the Vercel URL returns JSON, not index.html.
3. Register a test account, sign in, refresh and confirm the session persists.
4. Switch to teacher mode, create a course and confirm a page refresh retains it.
5. Sign out and confirm authenticated endpoints return 401.

The backend is not deployed merely by pushing these files. Creating the Render
service, supplying its secret and adding the real Vercel rewrite are still required.
