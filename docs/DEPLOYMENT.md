# SecureBank 3.0 — Cloud Demo Edition

A responsive Java banking simulator for a student portfolio: **HTML, CSS and Vanilla JavaScript + Core Java + JDBC/MySQL + cybersecurity**. The Navy Mirage UI is unchanged, and the application retains its original local web and console modes.

**Simulated funds only. Do not enter actual bank, financial or personal information.** This is an educational demo, not production banking software.

## Try the application locally

Java 17+ is required. On Windows, extract the project, open the folder in VS Code, and run:

```powershell
java -jar dist/securebank-web.jar --demo
```

Open http://127.0.0.1:8080. Demo credentials: `arjun` (Savings), `meera` (Current), `admin` (Administrator). All use the fictional password `SecureDemo#2026`.

Launch the console instead with `java -cp dist/securebank-web.jar securebank.Main --demo`.

## Deploy a live portfolio demo with GitHub + Render

**Do not simply expose the local mode to the public internet.** The Dockerfile starts the intentionally isolated `--cloud` mode, which is designed for a temporary portfolio demonstration.

### 1. Publish the source code

Create a new **empty public** GitHub repository, e.g. `securebank`, at https://github.com/new. Do not initialize it with a README, license or .gitignore if you use the commands below. Sign in through GitHub normally; never paste tokens into source or chat.

Open the extracted `SecureBank_GitHub` folder (the folder containing the project README and Dockerfile) in VS Code. From the terminal:

```powershell
git init
git add .
git commit -m "Build SecureBank cloud-ready banking simulator"
git branch -M main
git remote add origin https://github.com/YOUR_USERNAME/securebank.git
git push -u origin main
```

Replace YOUR_USERNAME with your real GitHub username. If you already have a Git repository, review the existing remote first with `git remote -v` rather than replacing it blindly. If Git asks for your commit identity, configure your name/email and retry. The .gitignore excludes generated binaries, local data, passwords, logs and statements.

### 2. Deploy the cloud version

1. Sign in at https://dashboard.render.com/ using GitHub, and authorize the intended repository.
2. Choose **New → Web Service**, then select the GitHub repository.
3. Name it `securebank-demo` or another available name.
4. Select branch `main`, runtime **Docker**, and instance type **Free** (check current availability and any billing prompts).
5. Root Directory: leave blank if this README and Dockerfile are at the root of the GitHub repository. Dockerfile path: `./Dockerfile`. No build or start command override is required.
6. Set the health check path to `/healthz`. No database or passwords are required for this public demo.
7. Create/deploy the service. Wait for the successful build and health checks, then open the **actual Render-provided HTTPS URL**.

Alternatively, use **New → Blueprint**, connect the same repository, and let the included `render.yaml` configure one free Docker web service. Review the plan before approving. Do not create both a Web Service and Blueprint for the same deployment.

Official references: [Web Services](https://render.com/docs/web-services), [Docker](https://render.com/docs/docker), [Blueprint spec](https://render.com/docs/blueprint-spec), [Free plan](https://render.com/docs/free), [environment variables](https://render.com/docs/environment-variables).

Render sets `PORT` and `RENDER_EXTERNAL_URL` automatically. The Java cloud server binds to 0.0.0.0 on PORT and uses the latter value as the canonical HTTPS origin. The app never connects to MySQL in public mode. If using another HTTPS-terminating provider, supply `SB_PUBLIC_ORIGIN` explicitly (e.g. https://your-actual-host.example). Never use raw public HTTP. Do not configure custom domains until their exact HTTPS origin has been configured and tested. Health check verifies the running instance without allocating a workspace.

### 3. Verify the live URL

Use two separate browser profiles (or a normal and incognito browser) to open your actual live link:

- Sign in as Arjun in both windows using the demo login shortcut.
- Deposit ₹100 in the first browser. The second browser's balance must remain unchanged.
- Try another-account transfer, transaction history and CSV download.
- Sign in as admin and inspect audit/locked accounts within your workspace only.
- Click Reset my demo workspace on the login screen to restore original data.
- Confirm that your URL begins with HTTPS.

A new visitor receives a separate temporary in-memory workspace. Cold starts on free hosting can take around a minute; free instances can restart and reset all temporary workspaces. A live link is not confirmed until the actual Render deployment succeeds and the browser test above passes.

### 4. Add it to your portfolio

Provide the **actual GitHub repository URL** and **actual Render HTTPS URL**.

Project title: **SecureBank — Secure Web-Based Banking & Transaction Management System**

Suggested description:
"Built a modular Java banking simulator with HTML/CSS/JavaScript, atomic transactions, PBKDF2 authentication, role-based access control, audit logging and JDBC/MySQL persistence for local mode. Packaged a visitor-isolated cloud demo using Docker."

Do not claim actual cloud hosting or tested live MySQL persistence until you verify them.

## How it works

- `src/main/java/securebank/model`: OOP account abstraction, Savings/Current inheritance, BigDecimal.
- `service`: authentication, account lockout, validation, deposit/withdraw/atomic transfers, transaction history.
- `storage`: MemoryStore and JdbcStore. Public demo uses a bounded, independently cloned MemoryStore per browser workspace.
- `web`: Java HttpServer with same-origin Fetch API routes. WebMain handles local and cloud HTTP actions; CloudDemoServer handles isolated workspaces, secure cookies and rate/cap limits.
- `src/main/resources/web`: responsive Navy Mirage frontend.
- `database/schema.sql`: MySQL schema for the original persistent local mode.
- `Dockerfile`: two-stage Java 17 build and non-root runtime.
- `render.yaml`: free web service blueprint.
- `.github/workflows/verify.yml`: Java, HTTP, frontend-template and Docker build checks.

## Security choices for public mode

- Workspaces use 256-bit random cookie tokens. Each visitor or browser profile gets independent credentials, balances, transactions and audit state. A session copied without its associated workspace does not authenticate elsewhere.
- Secure, HttpOnly, SameSite=Strict, host-only cookies; matching canonical host/origin and custom request header; no cross-origin API access. HTTPS is terminated by the hosting provider.
- All cloud data stays in memory. A workspace idles out after 30 minutes, expires after two hours maximum, or disappears after reset/restart. No visitor reports or audit logs are written to disk; CSV and serialized summary are generated in memory.
- Maximum 48 simultaneous workspaces, 12 new workspaces/minute, 100 requests/minute per workspace, 15 authentication/registration requests/minute, at most 12 user records, 500 ledger entries and 250 retained audit events in each workspace. These are educational safeguards, not comprehensive denial-of-service protection.
- The same Java authentication/authorization and BigDecimal transfer rules execute server-side. Publicly visible demo credentials are intentionally fictional.
- No real-world transactions, production banking compliance, MFA, password recovery, payment settlement, encrypted personal-data store, production threat model/review or persistent public database. Do not use actual personal or financial information or expose the local MySQL modes.

## MySQL (local persistent version)

The original local JDBC/MySQL and console workflows remain available. Read [Local Web Guide](LOCAL_WEB_GUIDE.md) for database schema, Maven, environment configuration, administrator bootstrap, and the original test instructions. The cloud Docker mode intentionally has no MySQL dependency or persistent database; it must not be described as a MySQL-hosted demo. The Java JDBC code compiles but live MySQL integration requires local verification.

## Test and rebuild

On Windows: `powershell -ExecutionPolicy Bypass -File scripts/build-demo.ps1`.

On Linux/macOS: `bash scripts/build-demo.sh`.

Optional additional tests:

```bash
python3 scripts/test-web.py
python3 scripts/test-cloud.py
node scripts/test-views.js
```

Cloud tests use a local simulated HTTPS-terminating proxy (canonical Host and Origin request headers) and confirm secure cookie attributes, visitor isolation, successful operations, reset, authorization and rate limits. They are not tests of a live Render service, TLS termination or real browser visuals. Docker and live MySQL need separate validation; see the GitHub workflow and test results under docs.
