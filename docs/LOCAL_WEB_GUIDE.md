# SecureBank 2.0 — Navy Mirage

A complete educational banking simulator with a responsive **HTML, CSS and Vanilla JavaScript graphical interface**, backed by **Core Java, OOP, JDBC, and MySQL**. The original console interface is retained. No JavaFX, React, Spring Boot, Node.js or external frontend libraries are required.

**All funds are simulated. This is not a real bank or a production financial system.**

## Run the web application (Windows)

1. Install Java 17 or later (a JDK is recommended). Check `java -version`.
2. Extract the ZIP and open the `SecureBank_GitHub` folder in VS Code.
3. In the VS Code terminal, run:

```powershell
java -jar dist/securebank-web.jar --demo
```

Alternatively, double-click `run-web.bat`. Keep the terminal running, then open **http://127.0.0.1:8080** in Chrome/Edge/Firefox.

If port 8080 is occupied, use `java -jar dist/securebank-web.jar --demo --port=8081` and open the printed URL.

### Fictional demo accounts

Click a demo account on the login page to fill the form, then click Sign in. All three accounts use **SecureDemo#2026**.

| Username | Role / type | Starting balance |
|---|---|---:|
| arjun | Customer / Savings | ₹43,500.50 |
| meera | Customer / Current | ₹14,500.00 |
| admin | Administrator | Not applicable |

The accounts are initialized through the actual Java registration and banking services. These credentials exist **only in demo mode**. No real bank data is used. New users can register and start with zero balance. Demo data remains while the server runs (even on browser refresh) and resets when the server restarts. Audit and exported report files remain locally under the data folder.

## What you can do

**Customers:** register, sign in, view balance and account details, copy account number, deposit and withdraw, transfer between accounts, see receipts, search/filter/sort transaction history, download CSV statements, and review project security controls.

**Administrators:** view masked accounts with customer name and lock state, review recent security events, monitor transaction counts and volume, unlock locked customers, and download a serialized aggregate summary. Admins cannot perform any customer money movement.

**Banking policies:** savings accounts must retain ₹500 after withdrawal or transfer. Current accounts have no minimum, but cannot be overdrawn. BigDecimal and validated 2-decimal inputs protect arithmetic. The service checks ownership and records both transfer entries with one common reference. Transfers are atomic in both repositories.

## Design reference

The UI uses the requested Navy Mirage color palette:

| Token | Hex |
|---|---|
| Primary deep navy | #141E30 |
| Mirage blue | #35577D |
| Main workspace background | #0C1422 |
| Cards | #162236 |
| Blue highlight | #A0C8EE |
| Text | #EEF3FA |
| Muted text | #A4B5CA |

The responsive dashboard, login page, forms, audit tables and receipts use these colors. Green and muted red communicate incoming funds, errors and status. CSS is centralized in `src/main/resources/web/style.css`.

## Architecture

```
Browser — HTML, CSS, JavaScript / Fetch API
        |
HTTP form-encoded requests + JSON responses
        |
Java HttpServer (WebMain) — routes, sessions, input boundaries
        |
AuthService and BankService — existing business rules
        |
Store interface
   ├── MemoryStore (HashMap, ArrayList, copy-on-write transactions)
   └── JdbcStore (MySQL, JDBC, PreparedStatement, commit / rollback)
        |
AuditLogger + Reports (local text logs, CSV, serialization)
```

The frontend never creates or adjusts balances independently. It requests operations from the existing backend and reloads the authoritative balance/history after each successful transaction.

- **Model:** abstract BankAccount, SavingsAccount, CurrentAccount, BankingOperations interface, User, Transaction, AuditEvent, Money.
- **Service:** BankService, AuthService; existing OOP rules preserved and new authorized dashboard snapshot methods added.
- **Web:** `src/main/java/securebank/web/WebMain.java` uses the JDK HTTP server, `Json.java` encodes safe responses.
- **Frontend:** `src/main/resources/web/index.html`, `style.css`, `app.js`.
- **Original console:** `src/main/java/securebank/Main.java`.
- **Data:** existing SQL schema, repository contract and JDBC implementation are reused.

### HTTP API

| Method | Path | Access |
|---|---|---|
| GET | /api/config | Public; demo metadata only in demo mode |
| GET | /api/session | Public; session status |
| POST | /api/register | Public customer registration |
| POST | /api/login | Public authentication |
| POST | /api/logout | Session |
| GET | /api/customer | Customer |
| POST | /api/deposit | Customer |
| POST | /api/withdraw | Customer |
| POST | /api/transfer | Customer |
| GET | /api/statement | Customer CSV download |
| GET | /api/admin | Administrator dashboard |
| POST | /api/admin/unlock | Administrator |
| GET | /api/admin/summary | Administrator summary download |

POST requests use FormData converted to URLSearchParams; server returns JSON. CSV and summary endpoints return file downloads. Monetary values are encoded as strings to preserve decimal exactness on transport.

## Persistent MySQL mode

Requires MySQL Server 8.0.16+ and Maven, as in the original console project. Use a dedicated local development database and never a real bank database.

1. Run `database/schema.sql` using MySQL Workbench or an administrator account. Execute the commented runtime-user and GRANT examples separately after replacing the placeholder password; don't use root in the Java app.
2. Install a JDK 17+ and Maven. In the project directory run:

```powershell
mvn clean package
```

3. In the same PowerShell terminal configure:

```powershell
$env:SB_DB_URL = 'jdbc:mysql://localhost:3306/securebank?sslMode=REQUIRED'
$env:SB_DB_USER = 'securebank_app'
$cred = Get-Credential -UserName 'securebank_app' -Message 'MySQL password'
$env:SB_DB_PASSWORD = $cred.GetNetworkCredential().Password
```

4. If this database does not already have an administrator, initialize one once via the retained console interface:

```powershell
java -cp target/securebank.jar securebank.Main --mysql --init-admin
```

5. Run the persistent web application:

```powershell
java -jar target/securebank.jar --mysql
```

Open http://127.0.0.1:8080. Register your own test accounts, create transactions, restart and confirm records persist. There are no demo credentials in MySQL mode. If using an existing SecureBank database, existing credentials and accounts remain unchanged.

Clear the environment password afterward: `Remove-Item Env:SB_DB_PASSWORD`. The URL requires encrypted local transport but does not verify identity; use a trusted certificate and `sslMode=VERIFY_IDENTITY` for remote testing. Do not expose the DB or the application publicly.

## Original console interface

```powershell
java -cp dist/securebank-web.jar securebank.Main --demo
```

For MySQL use `java -cp target/securebank.jar securebank.Main --mysql`. The console demo and web demo each have independent in-memory storage. Both share the same code and can use the same MySQL schema in persistent mode.

## Testing

- `docs/TEST_RESULTS.txt`: original 40 automated banking and security checks.
- `docs/WEB_TEST_RESULTS.txt`: HTTP integration checks against an actual running demo JAR.
- `scripts/test-web.py`: optional Python 3 integration test; starts a temporary demo server, executes request/response tests and stops it. Run `python scripts/test-web.py`.
- `node scripts/test-views.js`: checks all 17 view templates using DOM stubs; does not replace browser testing. Results are in `docs/VIEW_TEST_RESULTS.txt`.
- `node --check src/main/resources/web/app.js`: syntax check (only if Node.js is available; not required for running the application).
- `scripts/build-demo.ps1` or `scripts/build-demo.sh`: rebuild JDK-only demo JAR and run Java checks. In PowerShell: `powershell -ExecutionPolicy Bypass -File scripts/build-demo.ps1`.

The Java source, JAR, and actual HTTP routes were tested in memory mode. Live JDBC/MySQL and Maven builds require local verification; there was no MySQL server or Maven in the build environment. The browser rendering and interactive click path could not be visually verified because the browser executable was absent. The web JavaScript passed syntax checks; use the manual UI checklist below.

### Manual UI checklist

1. Log in as Arjun and inspect the balance card and data-driven chart.
2. Deposit ₹100.25, withdraw ₹100.25 and try an excessive withdrawal.
3. Transfer ₹250.50 to Meera using her demo recipient shortcut, then log in as Meera to confirm receipt.
4. Search and filter transaction history; open a receipt; download a CSV statement.
5. Try five incorrect logins on Meera. Sign in as admin, inspect audit events, unlock Meera and verify access.
6. Register a new customer and check the zero opening balance.
7. Resize the browser to a mobile width and check navigation and tables.
8. Repeat using MySQL mode; restart to confirm persistence.

## Security boundaries

- Server binds only to 127.0.0.1. It validates Host and cross-origin POSTs, requires an application request header, and sets Content Security Policy and no-store/no-sniff headers.
- Session identifiers are random 256-bit server-side tokens in HttpOnly, SameSite=Strict cookies, with a 30-minute inactivity timeout. The cookie does not have Secure because this is a local HTTP-only app. Never expose this server as-is to the internet.
- PBKDF2-HMAC-SHA256 password hashes with salts; 5 failed logins lock accounts for 15 minutes. Lockout stops new logins, not already-authenticated sessions.
- Actual Java logic performs input validation, account ownership checks, role authorization and transfers. MySQL uses prepared statements, InnoDB row locks and commit/rollback.
- Audit rows are authoritative in MySQL; local file logging is best effort after commit. The dashboard shows the most recent 50 audit events; login counts shown refer to that window.
- The CSV and local audit files are not encrypted; preserve OS file permissions and keep `data/` out of Git. The serialized summary contains only aggregate account counts, not credentials.
- Educational limitations: no real funds, external settlement, regulatory compliance, MFA, production account recovery, HTTPS deployment, global session revocation or tamper-proof audit storage. Public hosting would need additional engineering, threat modeling and review.

## GitHub portfolio

Use the included .gitignore; do not upload private test data, real credentials, reports or SQL dumps. The prebuilt demo JAR may be published as a release asset.

Suggested project title: **SecureBank – Web-Based Banking & Transaction Management System | Core Java, JDBC, MySQL, HTML, CSS, JavaScript**

See `docs/ARCHITECTURE.md` for diagrams and academic concepts. Understand and run the project yourself before claiming any features in your resume, especially live MySQL persistence.
