![SecureBank — Banking & Transaction Management System](docs/assets/securebank-banner.png)

# SecureBank

SecureBank is a banking simulator I started while practicing object-oriented programming in Java. The first version ran entirely in the terminal. I wanted to take it a step further and build a browser interface that uses the same Java logic, as well as explore how a banking application should handle authentication, transactions and database consistency.

It supports customer and admin accounts, simulated money transfers, transaction history and security audit logs. The web interface is written with plain HTML, CSS and JavaScript, while Java handles the actual banking operations.

![Java 17+](https://img.shields.io/badge/Java-17%2B-35577D?style=flat-square&logo=openjdk&logoColor=white)
![MySQL](https://img.shields.io/badge/MySQL-JDBC-35577D?style=flat-square&logo=mysql&logoColor=white)
![Frontend](https://img.shields.io/badge/HTML%20%7C%20CSS%20%7C%20JS-35577D?style=flat-square)
![Docker](https://img.shields.io/badge/Docker-Cloud%20demo-35577D?style=flat-square&logo=docker&logoColor=white)

**[Run locally](#run-it-yourself) · [How it works](#how-it-works) · [Security](#security) · [Deployment guide](docs/DEPLOYMENT.md)**

> This is an educational project using fictional accounts and simulated funds. The public demo is ready to deploy, but its live URL has not been published yet. 

 ## Live Demo

[Try SecureBank](https://securebank-demo.onrender.com)

This is an interactive banking simulation hosted on Render.
The demo uses temporary data and does not process real money.

## What you can do

| Customer | Administrator |
| --- | --- |
| Register a savings or current account | View customer accounts and masked account numbers |
| Deposit or withdraw simulated funds | Monitor transaction volume and recent activity |
| Transfer money to another account | Review authentication failures and audit events |
| Search and filter transaction history | Unlock temporarily locked customer accounts |
| Download an account statement (CSV) | Download a serialized account summary |

Savings accounts must retain at least ₹500 after a withdrawal or transfer. Current accounts have no minimum balance, but neither account type can go below zero.

## How it works

The web interface sends HTTP requests to Java. The balance and transaction records are managed on the server, rather than being updated independently in the browser.

```mermaid
flowchart LR
    Browser["Browser<br/>HTML · CSS · JavaScript"] --> HTTP["Java HTTP server"]
    HTTP --> Auth["AuthService"]
    HTTP --> Bank["BankService"]
    Auth --> Store["Store interface"]
    Bank --> Store
    Store --> Mem["MemoryStore<br/>Local or isolated demo"]
    Store --> JDBC["JdbcStore<br/>Local persistent mode"]
    JDBC --> DB[("MySQL")]
    HTTP --> Reports["CSV / Serialized summary"]
    Store --> Audit["Audit events"]
```

The original Java console interface still exists and shares the same core services. The repository has three ways to run the application:

| Mode | Storage | Intended use |
| --- | --- | --- |
| Local demo | In-memory Java collections | Try the app without installing MySQL |
| Local persistent | MySQL using JDBC | Test database-backed banking and persistence |
| Cloud demo | Separate, temporary workspace per visitor | Demonstrate the project online with fictional data |

One part of the project I paid particular attention to is fund transfers. A transfer is treated as one operation: the sender is debited, the recipient is credited, and two transaction records are written with the same reference. If either side fails, the entire operation is rolled back. Monetary calculations use `BigDecimal` instead of floating-point numbers.

## Security

Since I'm studying cybersecurity, I didn't want the project to stop at basic CRUD operations. These are some of the controls included in the Java implementation:

| Control | How it is implemented |
| --- | --- |
| Password storage | Salted PBKDF2-HMAC-SHA256 hashes |
| Authorization | Customer and admin roles; account ownership checked server-side |
| Account lockout | Five failed logins trigger a 15-minute lock |
| Input validation | Invalid amounts, unknown recipients and self-transfers are rejected |
| SQL injection prevention | JDBC prepared statements in MySQL mode |
| Data consistency | Transaction rollback, row locking in MySQL mode, and atomic in-memory snapshots |
| Audit trail | Login attempts, rejected operations and banking activities |
| Public demo isolation | Secure cookies, temporary per-visitor storage and bounded request rates |

The public demo intentionally does not use a shared MySQL database or real customer data. It is not production banking software.

## Run it yourself

### Prerequisites

- Java 17 or newer
- Git (if cloning the repository)
- MySQL and Maven only if you want to use persistent storage

From the project root, build the application and run its tests.

**Windows / PowerShell**

```powershell
powershell -ExecutionPolicy Bypass -File scripts/build-demo.ps1
java -jar dist/securebank-web.jar --demo
```

**Linux / macOS**

```bash
bash scripts/build-demo.sh
java -jar dist/securebank-web.jar --demo
```

If you downloaded the complete project ZIP, the compiled demo JAR is already included, so you can skip the build step.

Open **http://127.0.0.1:8080**.

### Demo accounts

| Username | Account |
| --- | --- |
| `arjun` | Savings |
| `meera` | Current |
| `admin` | Administrator |

Use the fictional password `SecureDemo#2026` for these three accounts. You can also register a new fictional customer.

Try depositing ₹100 in Arjun's account, transferring ₹250 to Meera, then signing in as Meera to verify the incoming transaction. The admin dashboard lets you review the corresponding activity.

For the original console version:

```bash
java -cp dist/securebank-web.jar securebank.Main --demo
```

For MySQL setup, environment variables and administrator initialization, see the [local web guide](docs/LOCAL_WEB_GUIDE.md).

## Testing

The Java services and HTTP routes were tested locally. The frontend templates were also checked for JavaScript runtime errors using DOM stubs.

| Test suite | Local result | Evidence |
| --- | ---: | --- |
| Banking and authentication | 40 passed | [Results](docs/TEST_RESULTS.txt) |
| Local HTTP API | 18 passed | [Results](docs/WEB_TEST_RESULTS.txt) |
| Cloud demo isolation and authorization | 20 passed | [Results](docs/CLOUD_TEST_RESULTS.txt) |
| Frontend view templates | 17 passed | [Results](docs/VIEW_TEST_RESULTS.txt) |

The cloud test uses a simulated HTTPS proxy locally, not an actual Render deployment. The GitHub Actions workflow runs the Java and HTTP checks and attempts a Docker build on pushes and pull requests.

Live MySQL integration, the remote container deployment, and a complete visual browser test still need verification.

## Project structure

```text
src/
├── main/
│   ├── java/securebank/
│   │   ├── model/        # Accounts, users, transactions
│   │   ├── service/      # Banking and authentication
│   │   ├── storage/      # JDBC and in-memory repositories
│   │   ├── security/     # Password hashing and validation
│   │   ├── io/           # Statements and audit logging
│   │   ├── exception/    # Custom exceptions
│   │   ├── web/          # HTTP server and cloud demo
│   │   └── Main.java     # Original console application
│   └── resources/web/    # HTML, CSS, JavaScript
└── test/                 # Java self-tests

database/schema.sql
Dockerfile
render.yaml
scripts/
docs/
```

## What this project helped me practice

- Designing abstract classes, interfaces and inheritance around a real use case.
- Separating presentation from business logic instead of putting everything in one file.
- Using Java collections, custom exceptions, file handling and JDBC.
- Thinking about account ownership, atomic transactions and auditability as part of application security.
- Preparing a Java application for deployment rather than only running it from an IDE.

## What's next

- [ ] Verify the MySQL implementation against a running database.
- [ ] Publish the live Docker demo and verify it in two browser profiles.
- [ ] Add screenshots from the running application.
- [ ] Explore further security features, deployment monitoring and better error handling.

The [deployment guide](docs/DEPLOYMENT.md) contains the GitHub and Render setup. The [architecture notes](docs/ARCHITECTURE.md) map the project to the Java and database concepts used in the source.

---

**Built as a learning project by Rohith.** Feedback and suggestions are welcome.
