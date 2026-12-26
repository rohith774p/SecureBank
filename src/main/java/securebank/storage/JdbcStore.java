package securebank.storage;

import java.sql.*;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import securebank.exception.BankingException;
import securebank.io.AuditLogger;
import securebank.model.*;
import securebank.model.Transaction;

/** Each callback shares one connection, with prepared statements and explicit commit/rollback. */
public final class JdbcStore implements Store {
    private final DatabaseConnection database;
    private final AuditLogger logger;
    public JdbcStore(DatabaseConnection database, AuditLogger logger) {
        this.database = database; this.logger = logger;
    }
    @Override public <T> T transact(Function<Tx,T> action) {
        List<AuditEvent> pending = new ArrayList<>();
        T result;
        try (Connection connection = database.open()) {
            connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            connection.setAutoCommit(false);
            try {
                result = action.apply(new JdbcTx(connection, pending));
                connection.commit();
            } catch (RuntimeException | SQLException ex) {
                try { connection.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex instanceof RuntimeException runtime) throw runtime;
                throw failure((SQLException) ex);
            }
        } catch (SQLException e) { throw failure(e); }
        pending.forEach(logger::append);
        return result;
    }
    private static DataAccessException failure(SQLException e) {
        return new DataAccessException("Database operation could not be confirmed (SQLState " + e.getSQLState()
                + "). Check your history before retrying a money movement.");
    }
    @FunctionalInterface private interface Mapper<T> { T map(ResultSet r) throws SQLException; }
    private static final class JdbcTx implements Tx {
        private final Connection c;
        private final List<AuditEvent> pending;
        JdbcTx(Connection c, List<AuditEvent> pending) { this.c = c; this.pending = pending; }
        private static void bind(PreparedStatement s, Object[] args) throws SQLException {
            for (int i = 0; i < args.length; i++) s.setObject(i + 1, args[i]);
        }
        private int update(String sql, Object... args) {
            try (PreparedStatement s = c.prepareStatement(sql)) {
                bind(s,args); return s.executeUpdate();
            } catch (SQLException e) {
                if ("23000".equals(e.getSQLState())) throw new BankingException("Data conflicts with an existing record or database rule.");
                throw failure(e);
            }
        }
        private <T> List<T> query(String sql, Mapper<T> mapper, Object... args) {
            try (PreparedStatement s = c.prepareStatement(sql)) {
                bind(s,args);
                try (ResultSet r = s.executeQuery()) {
                    List<T> rows = new ArrayList<>();
                    while (r.next()) rows.add(mapper.map(r));
                    return rows;
                }
            } catch (SQLException e) { throw failure(e); }
        }
        private static User user(ResultSet r) throws SQLException {
            long lock = r.getLong("locked_until_ms");
            Instant until = r.wasNull() ? null : Instant.ofEpochMilli(lock);
            return new User(r.getString("id"),r.getString("username"),r.getString("display_name"),
                    r.getString("password_hash"),Role.valueOf(r.getString("role")),
                    r.getInt("failed_attempts"),until);
        }
        private static BankAccount accountRow(ResultSet r) throws SQLException {
            return BankAccount.create(AccountType.valueOf(r.getString("account_type")),
                    r.getString("account_number"),r.getString("owner_id"),r.getBigDecimal("balance"));
        }
        public Optional<User> userByName(String name) {
            return query("SELECT * FROM users WHERE username=? FOR UPDATE", JdbcTx::user,name).stream().findFirst();
        }
        public Optional<User> userById(String id) {
            return query("SELECT * FROM users WHERE id=?", JdbcTx::user,id).stream().findFirst();
        }
        public boolean hasAdmin() {
            return !query("SELECT id FROM users WHERE role='ADMIN' LIMIT 1", r -> r.getString(1)).isEmpty();
        }
        public void insertUser(User user) {
            update("INSERT INTO users(id,username,display_name,password_hash,role,failed_attempts,locked_until_ms) VALUES(?,?,?,?,?,?,?)",
                    user.id(),user.username(),user.name(),user.passwordHash(),user.role().name(),user.failedAttempts(),
                    user.lockedUntil()==null ? null : user.lockedUntil().toEpochMilli());
        }
        public void updateUser(User user) {
            update("UPDATE users SET failed_attempts=?, locked_until_ms=? WHERE id=?",
                    user.failedAttempts(),user.lockedUntil()==null ? null : user.lockedUntil().toEpochMilli(),user.id());
        }
        public Optional<BankAccount> account(String number) {
            return query("SELECT * FROM accounts WHERE account_number=? FOR UPDATE", JdbcTx::accountRow,number).stream().findFirst();
        }
        public Optional<BankAccount> accountByOwner(String owner) {
            // This lookup does not lock. A transfer subsequently locks both account rows in stable order.
            return query("SELECT * FROM accounts WHERE owner_id=?", JdbcTx::accountRow, owner).stream().findFirst();
        }
        public List<BankAccount> accounts() { return query("SELECT * FROM accounts ORDER BY account_number", JdbcTx::accountRow); }
        public void insertAccount(BankAccount account) {
            update("INSERT INTO accounts(account_number,owner_id,account_type,balance) VALUES(?,?,?,?)",
                    account.getAccountNumber(),account.getOwnerId(),account.getType().name(),account.getBalance());
        }
        public void updateAccount(BankAccount account) {
            if (update("UPDATE accounts SET balance=? WHERE account_number=?",account.getBalance(),account.getAccountNumber()) != 1)
                throw new BankingException("Account no longer exists.");
        }
        public void insertTransaction(Transaction t) {
            update("INSERT INTO transactions(id,account_number,kind,amount,balance_after,reference_id,created_ms) VALUES(?,?,?,?,?,?,?)",
                    t.id(),t.accountNumber(),t.kind().name(),t.amount(),t.balanceAfter(),t.reference(),t.timestamp().toEpochMilli());
        }
        public List<Transaction> history(String number) {
            return query("SELECT * FROM transactions WHERE account_number=? ORDER BY ledger_seq",r -> new Transaction(
                    r.getString("id"),r.getString("account_number"),Transaction.Kind.valueOf(r.getString("kind")),
                    r.getBigDecimal("amount"),r.getBigDecimal("balance_after"),r.getString("reference_id"),
                    Instant.ofEpochMilli(r.getLong("created_ms"))),number);
        }
        public void audit(AuditEvent event) {
            update("INSERT INTO audit_events(id,created_ms,actor,action_name,result) VALUES(?,?,?,?,?)",
                    event.id(),event.timestamp().toEpochMilli(),event.actor(),event.action(),event.result());
            pending.add(event);
        }
        public List<AuditEvent> recentAudit(int limit) {
            return query("SELECT * FROM audit_events ORDER BY audit_seq DESC LIMIT ?",
                    r -> new AuditEvent(r.getString("id"),Instant.ofEpochMilli(r.getLong("created_ms")),
                            r.getString("actor"),r.getString("action_name"),r.getString("result")),limit);
        }
    }
}
