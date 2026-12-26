# SecureBank — Banking & Transaction Management System

A console-based **Core Java + MySQL + Cybersecurity** student portfolio project. SecureBank simulates INR transactions; it is not connected to any real bank or payment network.

## Start immediately (Windows)

1. Install a Java 17+ JDK if needed. Check `java -version`.
2. Extract this project and open the **SecureBank** folder in VS Code (File > Open Folder).
3. Open **Terminal > New Terminal**. Run:

   ```powershell
   java -cp dist/securebank-web.jar securebank.Main --demo
   ```

   Or double-click `run-demo.bat`.

4. Answer **y** to create a demo administrator (optional). Choose a username, name and a password of at least 12 characters. No default credentials.
5. Select **1** and create a savings or current account. Log in through option **2**, deposit simulated funds, withdraw, and inspect history.
6. Create a second account to test transfer: copy its full account number. Log in as the sender, choose transfer, paste the recipient account number and confirm the amount.

**Demo mode uses in-memory collections.** Customer data, credentials, balances and transaction history disappear when the process exits; local audit/report files remain. This is intentional; MySQL mode persists all records.

### Console menus

| Main | Customer | Admin |
|---|---|---|
| Create bank account | Account details and balance | View masked accounts |
| Customer login | Deposit / withdraw / transfer | Recent audit events |
| Admin login | Sort transaction history | Unlock customer |
| Exit | Export CSV statement / logout | Export serialized summary / logout |

Savings accounts start at zero and must retain INR 500.00 after any withdrawal or outgoing transfer; deposits and incoming transfers are allowed before reaching INR 500. Current accounts have a zero minimum; neither account type supports overdrafts. New accounts open with zero funds.

## Install persistent MySQL mode (Windows)

Requirements: JDK **17+**, Apache Maven **3.9+**, MySQL Server **8.0.16+** (prefer 8.4 LTS) and MySQL Workbench or MySQL command line. The bundled demo JAR excludes Connector/J; Maven downloads the MySQL driver and creates a runnable dependency-inclusive JAR.

### 1. Create database and runtime user

Connect to MySQL as your database administrator (e.g. using Workbench). Run **database/schema.sql**. It creates four InnoDB tables, constraints, indexes, and foreign keys. In the final commented section, replace the example password with a unique strong password, uncomment the CREATE USER and GRANT statements, and execute those separately. Use the dedicated `securebank_app` account rather than database root. Do not commit the real password to Git.

### 2. Compile and test

From the project's root in PowerShell:

```powershell
java -version
mvn -version
mvn clean package
```

The build executes the dependency-free integration checks in memory and creates `target/securebank.jar`, which includes Connector/J. If Maven is missing, install it and add its bin directory to PATH.

### 3. Set database connection parameters

In the **same PowerShell terminal**, set the following values:

```powershell
$env:SB_DB_URL = 'jdbc:mysql://localhost:3306/securebank?sslMode=REQUIRED'
$env:SB_DB_USER = 'securebank_app'
$cred = Get-Credential -UserName 'securebank_app' -Message 'Enter the MySQL runtime password'
$env:SB_DB_PASSWORD = $cred.GetNetworkCredential().Password
```

The default URL requires encrypted transport. This is suitable for a local development server with TLS enabled, but doesn't verify server identity; for a remote test database use `sslMode=VERIFY_IDENTITY` with a trusted certificate/hostname and configure the truststore. Do not expose the MySQL port to the public internet. To connect a runtime account from another host, grant only the required privileges to that specific host instead of using broad wildcard access.

Set an optional `SB_DATA_DIR` environment variable to an OS-protected directory for reports and local audit mirrors. Environment variables remain available to the current process and its children; clear the password when finished:

```powershell
Remove-Item Env:SB_DB_PASSWORD
```

### 4. Create the administrator (one-time)

```powershell
java -cp target/securebank.jar securebank.Main --mysql --init-admin
```

Choose an administrator username and new password when prompted. This command cannot create a second administrator. Do not use the MySQL runtime username/password as your SecureBank credentials.

### 5. Run

```powershell
java -cp target/securebank.jar securebank.Main --mysql
```

Create two customer accounts, conduct a transaction, exit, then re-run the same command to verify that accounts and balances persist. Keep the database server running. The same menu works in both modes.

### Optional: test the real JDBC implementation

**Use an isolated, empty test database only.** Run schema.sql after changing its database name to `securebank_test`, create a test-specific MySQL runtime user and corresponding grants, then configure SB_DB_URL and credentials for that database. The test creates accounts and audit records; never point it at a real or populated database.

```powershell
mvn test-compile
mvn exec:java "-Dexec.mainClass=securebank.SelfTest" "-Dexec.classpathScope=test" "-Dexec.args=--mysql"
```

The original suite was compiled and run in this project's build environment against MemoryStore. A running MySQL server and Maven/Connector/J were not available there, so the JDBC execution and Maven dependency build must be verified locally. The JDBC source was compiled alongside the rest of the project.

### Rebuild demo without Maven

On Windows:
```powershell
powershell -ExecutionPolicy Bypass -File scripts/build-demo.ps1
```

On Linux/macOS:
```bash
bash scripts/build-demo.sh
```

These scripts compile Java sources, run the checks, and rebuild the standalone demo JAR. The included JAR was built using Java 21 targeting Java 17 bytecode; Java 21 was used for execution tests.

## Design

```
src/main/java/securebank/
  Main.java                    Console menus and input
  model/                       BankAccount, SavingsAccount, CurrentAccount,
                               BankingOperations, User, Transaction, Money, AuditEvent
  exception/                   BankingException, InvalidAmount, InsufficientBalance
  service/                     AuthService, BankService (business rules)
  security/                    PasswordHasher, Validators
  storage/                     Store, MemoryStore, JdbcStore, DatabaseConnection
  io/                          Reports, AuditLogger
src/test/java/securebank/       SelfTest.java
database/                      schema.sql
scripts/                       Windows and Linux demo build scripts
dist/                          Prebuilt standalone demo JAR
docs/                          Architecture notes and test instructions
```

Layering:

```
Console UI --> AuthService / BankService --> Store (interface)
                                           |           |
                                      MemoryStore    JdbcStore
                                      HashMap/List   JDBC + MySQL (InnoDB)
                                           |           |
                                           +-- AuditLogger (local mirror)

BankAccount (abstract, implements BankingOperations)
    +-- SavingsAccount (withdrawal minimum INR 500)
    +-- CurrentAccount (withdrawal minimum INR 0)
```

**Why BigDecimal?** Amounts are validated to two decimal places and stored as DECIMAL(14,2). This avoids binary floating-point errors. Input permits up to twelve integer digits. Balances cannot become negative or exceed the maximum representable amount.

**Why transactions?** A transfer locks the two account rows in deterministic order, validates and updates both balances, inserts the two ledger entries linked by a common reference, and adds an audit event before commit. An exception triggers rollback; a failed recipient credit does not leave money deducted. Demo storage uses a synchronized copy-on-write snapshot to model atomicity.

**Why password hashing?** Authentication uses PBKDF2-HMAC-SHA256 with 600,000 iterations, random 16-byte salts, a 256-bit derived key and constant-time key comparison. Passwords are not stored in plaintext. Five unsuccessful login attempts trigger a 15-minute lockout. The administrator can unlock customers; administrator lockout expires automatically. Lockout prevents new logins, not sessions already authenticated in another process.

## Data and security

- All JDBC queries use prepared statements for inputs. Database constraints, transaction rollback and row locks protect simulated balance consistency.
- The logged-in customer's ownership is checked by service methods; an administrator can inspect masked account numbers and view logs but cannot perform customer deposits, withdrawals or transfers.
- Every successful deposit, withdrawal, transfer, statement request and login-related event is written to the repository audit trail; rejected banking actions and failed login attempts are also recorded. The MySQL audit table is authoritative when MySQL is used; the local TSV audit file is best-effort mirror after commit.
- Customer statements are CSV files containing account number and transaction details. Treat them as private. The serialization feature exports only counts of savings and current accounts; it is **not** a restorable database backup. No untrusted serialized objects are read.
- Local audit files and exported statements are not encrypted at rest. Set restrictive file permissions, don't upload them to GitHub, and don't put actual personal or financial information in the application.
- Password input is hidden when Java has a true `System.console()`. VS Code's integrated terminal normally supports it; redirected input/debug consoles may echo passwords, with an explicit warning.
- All balances are simulated. This educational system is not production banking software. No regulatory compliance, MFA, secure remote API, fraud prevention service, external settlement, encrypted personal-data store, tamper-proof audit infrastructure, session persistence/revocation, or automated reconciliation is claimed.
- Deposits create simulated funds; no external payment verification is attempted. A database connection failure around commit can leave the outcome uncertain; verify account history before retrying. There is no idempotency-key retry protocol.

## GitHub publishing

Open the extracted folder, create a repository on your own GitHub account, and run:

```bash
git init
git add .
git commit -m "Build SecureBank console banking system"
git branch -M main
git remote add origin https://github.com/YOUR-USERNAME/securebank.git
git push -u origin main
```

Do not commit `data/`, passwords, MySQL dumps, or private statements. The generated demo JAR can be distributed separately as a release asset.

## Portfolio summary

**SecureBank — Console-Based Banking & Transaction Management System | Core Java, JDBC, MySQL**

- Developed a modular Java banking simulator supporting account creation, deposits, withdrawals, atomic transfers and transaction history using abstraction, inheritance, interfaces and collections.
- Implemented input validation, custom exceptions, salted PBKDF2 password hashing, role-based access, account lockout, audit logging and file-based reports; designed JDBC/MySQL persistence with prepared statements and transactional rollback.

Before using these bullets, run and verify the MySQL integration yourself and be ready to explain the code and limitations.
