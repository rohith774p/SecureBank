# SecureBank: technical walkthrough

## Class diagram

```mermaid
classDiagram
  BankingOperations <|.. BankAccount
  BankAccount <|-- SavingsAccount
  BankAccount <|-- CurrentAccount
  BankService --> BankAccount
  BankService --> Transaction
  AuthService --> User
  AuthService --> PasswordHasher
  Store <|.. MemoryStore
  Store <|.. JdbcStore
  BankService --> Store
  AuthService --> Store
  JdbcStore --> DatabaseConnection
  MemoryStore --> AuditLogger
  JdbcStore --> AuditLogger
  Main --> BankService
  Main --> AuthService
  Main --> Reports
  class BankAccount {
    <<abstract>>
    -String accountNumber
    -String ownerId
    -BigDecimal balance
    +deposit(BigDecimal)
    +withdraw(BigDecimal)*
    +getBalance() BigDecimal
  }
  class BankingOperations {
    <<interface>>
    +deposit(BigDecimal)
    +withdraw(BigDecimal)
    +getBalance() BigDecimal
  }
```

## Database relationships

```mermaid
erDiagram
  USERS ||--o| ACCOUNTS : owns
  ACCOUNTS ||--o{ TRANSACTIONS : has
  USERS {
    char id PK
    varchar username UK
    varchar password_hash
    enum role
    int failed_attempts
    bigint locked_until_ms
  }
  ACCOUNTS {
    char account_number PK
    char owner_id FK
    enum account_type
    decimal balance
  }
  TRANSACTIONS {
    bigint ledger_seq PK
    char id UK
    char account_number FK
    enum kind
    decimal amount
    decimal balance_after
    char reference_id
  }
  AUDIT_EVENTS {
    bigint audit_seq PK
    char id UK
    bigint created_ms
    varchar actor
    varchar action_name
    varchar result
  }
```

An administrator has no customer account. One customer owns one account. A transfer creates two ledger entries, linked by the reference ID. Audit actor is a username rather than a foreign key to also accommodate unknown login attempts.

## Atomic transfer sequence

```mermaid
flowchart TD
  A[Customer session and input] --> B[Validate owner, amount and recipient]
  B --> C[Begin MySQL transaction and lock both rows in sorted order]
  C --> D[Validate source withdrawal policy and debit]
  D --> E[Validate recipient capacity and credit]
  E --> F[Insert paired transaction rows and audit event]
  F --> G[Commit]
  D -- rejection --> H[Rollback]
  E -- rejection --> H
  F -- failure --> H
  G --> I[Show reference and updated balance]
  H --> J[Show error and record rejected or uncertain outcome]
```

## Exam and interview connections

| Concept | Implementation |
|---|---|
| Encapsulation | BankAccount balance is private; validated methods change it |
| Abstraction | BankAccount and Store hide irrelevant details |
| Inheritance | SavingsAccount and CurrentAccount extend BankAccount |
| Polymorphism / overriding | Withdrawal behavior uses the actual account subtype |
| Interface | BankingOperations and repository contract Store |
| Collections | HashMap snapshots, ArrayList for ledger and audit, immutable returned lists |
| Custom exceptions | InvalidAmountException, InsufficientBalanceException, BankingException |
| Comparator | Amount-sorted history, account list |
| Static methods | Account number generation, Money parsing, password utilities |
| Dates | Instant and UTC timestamps |
| File I/O | Audit TSV, CSV statements |
| Serialization | Serializable aggregate-only summary snapshot |
| JDBC | DriverManager, PreparedStatement, ResultSet, connection transaction |
| DBMS | Primary/foreign keys, unique constraints, DECIMAL, row locks, transactions |
| Cybersecurity | PBKDF2, salts, password input, access control, validation and least privilege |

## Recommended demo for your faculty/interviewer

1. Create admin, savings and current accounts in demo mode.
2. Deposit INR 2,500.25 into savings.
3. Withdraw INR 100.25.
4. Attempt withdrawal of INR 2,000; it must fail as savings would fall below INR 500.
5. Transfer INR 900 to current. Confirm balances of INR 1,500 and INR 900.
6. Show both transfer entries with matching reference but different unique IDs.
7. Try a negative amount and an invalid recipient; show unchanged balances.
8. Export the CSV statement. Log in as admin, show masked accounts and audit events.
9. Repeat in MySQL mode, restart, verify persistence.
10. Explain the overflow rollback test and database constraints.

## Known boundaries and future enhancements

This application is purposely a local educational console application. It does not implement a real bank ledger with settlement accounts, external deposits, double-entry accounting for all flows, MFA, transaction limits, production password recovery, database migrations, audit retention, robust cross-process rate limiting, or an online interface. The MySQL flow requires local verification. Add those only after mastering the current source.
