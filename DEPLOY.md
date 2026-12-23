# Deploying We-Invoice

The API (this repository) runs on **Render** from the `Dockerfile`. The web UI
(`We_Invoice_Web`) runs on **Vercel**. Deploy the API first, because the web UI needs its URL.

The production values (secrets, JWT keys) are made once and kept outside both repositories.
Never commit them.

## 1. API on Render

1. In Render, choose **New > Blueprint** and pick this repository. `render.yaml` creates:
   - the `we-invoice-api` web service (Docker, Singapore)
   - the `we-invoice-db` PostgreSQL database, already connected through `DB_HOST` / `DB_PORT` /
     `DB_NAME` / `DB_USERNAME` / `DB_PASSWORD`
2. When asked, fill in:
   - `APP_BASE_URL`
   - `CORS_ALLOWED_ORIGINS`
   - `BOOTSTRAP_ADMIN_PASSWORD`
   - `LOGIN_PROXY_SECRET`

   The values are in your `render.env`.
3. Upload the JWT keys. In the service, open **Environment > Secret Files** and add two files:
   - `private.pem`
   - `public.pem`

   Render mounts them in `/etc/secrets/`, where `JWT_PRIVATE_KEY` and `JWT_PUBLIC_KEY` point.
   The API refuses to start without them.
4. Deploy. The first start creates the tables and the `admin` account with
   `BOOTSTRAP_ADMIN_PASSWORD`. Sign in, then change that password in **My Profile**.

Things to know about the free plans:
- **Free web service:**
  - It sleeps after about 15 minutes without traffic. The first request after that takes about a minute.
  - Uploaded profile pictures are lost on every deploy or restart. To keep them, use a paid
    plan and uncomment the `disk` block in `render.yaml`.
  - Webhook retries don't run while it sleeps.
- **Free database:** it expires after 30 days. Pick a paid database plan for real data.

## 2. Web UI on Vercel

1. In Vercel, choose **Add New > Project** and import `We_Invoice_Web`. Vercel detects
   Next.js, so it needs no Dockerfile and no build settings.
2. Under **Environment Variables (Production)**, add the values from your `vercel.env`:
   - `NEXT_PUBLIC_BASE_URL`
   - `NEXT_PUBLIC_WE_INVOICE_API_URL`
   - `NEXTAUTH_URL`
   - `NEXTAUTH_SECRET`
   - `WE_INVOICE_PROXY_SECRET`

   It must equal the API's `LOGIN_PROXY_SECRET`.
3. Deploy. `NEXT_PUBLIC_*` values are built into the site, so redeploy after changing them.

## 3. Connect the two

The URLs must match exactly: `https`, with no trailing slash.

| Where  | Variable                         | Value                    |
|--------|----------------------------------|--------------------------|
| Render | `APP_BASE_URL`                   | the Render URL of the API |
| Render | `CORS_ALLOWED_ORIGINS`           | the Vercel URL of the site |
| Vercel | `NEXT_PUBLIC_WE_INVOICE_API_URL` | the Render URL of the API |
| Vercel | `NEXT_PUBLIC_BASE_URL`, `NEXTAUTH_URL` | the Vercel URL of the site |

If a URL differs from the one you entered at first (Render or Vercel picked another name, or
you add your own domain), fix it on both sides:
- After changing a value on Render, restart the service.
- After changing a value on Vercel, redeploy.

## Sign-in rate limit behind Render and Vercel

The API counts failed sign-ins per browser IP.
- **Render's proxy:** Tomcat reads the client address from it, because `application-prod.yml`
  uses `forward-headers-strategy: native`.
- **Sign-ins through Vercel:** the Next.js server sends the browser's IP in
  `X-WeInvoice-Client-IP`, together with `WE_INVOICE_PROXY_SECRET`.
- **Without the secret:** every web sign-in would count as Vercel's address. 50 failures from
  anyone would then block everyone for 15 minutes.

## Running the image elsewhere

```
docker build -t we-invoice-api .
docker run -p 9001:9001 --env-file .env.prod -v /path/to/keys:/keys:ro we-invoice-api
```
For this command, set `JWT_PRIVATE_KEY=file:/keys/private.pem` and
`JWT_PUBLIC_KEY=file:/keys/public.pem` in `.env.prod`. `.env.prod.example` lists every variable.
