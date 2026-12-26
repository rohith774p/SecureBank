package securebank.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import securebank.exception.BankingException;
import securebank.model.*;
import securebank.security.*;
import securebank.storage.*;
import securebank.service.AuthService.Session;

/** Banking use cases. The console never changes balances or talks directly to SQL. */
public final class BankService {
    private final Store store;
    public BankService(Store store) { this.store = store; }
    public record AccountView(String number, AccountType type, BigDecimal balance) {}
    public record Receipt(String reference, BigDecimal newBalance) {}
    public record Statement(AccountView account, List<Transaction> transactions) {}
    public record BackupSummary(long savingsCount, long currentCount) {}
    public enum Sort { CHRONOLOGICAL, NEWEST, AMOUNT }

    public AccountView register(String username, String name, char[] password, AccountType type) {
        try {
            String normalized = Validators.username(username);
            String display = Validators.name(name);
            if (type == null) throw new BankingException("Select an account type.");
            String hash = PasswordHasher.hash(password);
            return store.transact(tx -> {
                if (tx.userByName(normalized).isPresent()) throw new BankingException("Username is unavailable.");
                User customer = new User(UUID.randomUUID().toString(), normalized,display,hash,Role.CUSTOMER,0,null);
                BankAccount account = BankAccount.create(type,BankAccount.newNumber(),customer.id(),Money.ZERO);
                tx.insertUser(customer);
                tx.insertAccount(account);
                tx.audit(AuditEvent.of(normalized,"REGISTER","SUCCESS"));
                return view(account,false);
            });
        } finally { if (password != null) Arrays.fill(password,'\0'); }
    }

    private static AccountView view(BankAccount account, boolean masked) {
        return new AccountView(masked ? account.maskedNumber() : account.getAccountNumber(),
                account.getType(),account.getBalance());
    }
    private <T> T perform(Session session, Role role, String action, Function<Store.Tx,T> operation) {
        String actor = session == null ? "anonymous" : session.username();
        try {
            return store.transact(tx -> {
                if (session == null || !session.active() || session.role() != role)
                    throw new BankingException("Access denied.");
                User user = tx.userById(session.userId()).orElseThrow(() -> new BankingException("Access denied."));
                if (user.role() != role) throw new BankingException("Access denied.");
                T result = operation.apply(tx);
                tx.audit(AuditEvent.of(actor,action,"SUCCESS"));
                return result;
            });
        } catch (BankingException e) {
            // Do not claim rejection when the outcome of a database commit is uncertain.
            try { store.transact(tx -> {
                tx.audit(AuditEvent.of(actor,action,e instanceof DataAccessException ? "UNCERTAIN" : "REJECTED"));
                return null;
            }); } catch (BankingException logFailure) {
                System.err.println("Warning: could not record the audit event.");
            }
            throw e;
        }
    }
    private static BankAccount own(Store.Tx tx, Session session) {
        return tx.accountByOwner(session.userId()).orElseThrow(() -> new BankingException("Account not found."));
    }
    private static BankAccount lockedOwn(Store.Tx tx, Session session) {
        BankAccount account = tx.account(own(tx,session).getAccountNumber())
                .orElseThrow(() -> new BankingException("Account not found."));
        if (!account.getOwnerId().equals(session.userId())) throw new BankingException("Access denied.");
        return account;
    }
    public AccountView balance(Session session) {
        return perform(session,Role.CUSTOMER,"BALANCE_ENQUIRY",tx -> view(own(tx,session),false));
    }
    public Receipt deposit(Session session, String input) {
        return perform(session,Role.CUSTOMER,"DEPOSIT",tx -> {
            BigDecimal amount = Money.parse(input);
            BankAccount account = lockedOwn(tx,session);
            account.deposit(amount);
            String reference = UUID.randomUUID().toString();
            tx.updateAccount(account);
            tx.insertTransaction(Transaction.create(account,Transaction.Kind.DEPOSIT,amount,reference));
            return new Receipt(reference,account.getBalance());
        });
    }
    public Receipt withdraw(Session session, String input) {
        return perform(session,Role.CUSTOMER,"WITHDRAWAL",tx -> {
            BigDecimal amount = Money.parse(input);
            BankAccount account = lockedOwn(tx,session);
            account.withdraw(amount);
            String reference = UUID.randomUUID().toString();
            tx.updateAccount(account);
            tx.insertTransaction(Transaction.create(account,Transaction.Kind.WITHDRAWAL,amount,reference));
            return new Receipt(reference,account.getBalance());
        });
    }
    public Receipt transfer(Session session, String recipient, String input) {
        return perform(session,Role.CUSTOMER,"TRANSFER",tx -> {
            BigDecimal amount = Money.parse(input);
            String target = Validators.accountNumber(recipient);
            String source = own(tx,session).getAccountNumber();
            if (source.equals(target)) throw new BankingException("Cannot transfer to the same account.");
            // Deterministic lock ordering avoids opposite-direction transfers locking in reverse order.
            String first = source.compareTo(target) < 0 ? source : target;
            String second = source.equals(first) ? target : source;
            BankAccount a = tx.account(first).orElseThrow(() -> new BankingException("Recipient account not found."));
            BankAccount b = tx.account(second).orElseThrow(() -> new BankingException("Recipient account not found."));
            BankAccount from = a.getAccountNumber().equals(source) ? a : b;
            BankAccount to = from == a ? b : a;
            if (!from.getOwnerId().equals(session.userId())) throw new BankingException("Access denied.");
            String reference = UUID.randomUUID().toString();
            from.withdraw(amount);
            // Both balance updates and both ledger rows are in the same transaction.
            tx.updateAccount(from);
            to.deposit(amount);
            tx.updateAccount(to);
            tx.insertTransaction(Transaction.create(from,Transaction.Kind.TRANSFER_OUT,amount,reference));
            tx.insertTransaction(Transaction.create(to,Transaction.Kind.TRANSFER_IN,amount,reference));
            return new Receipt(reference,from.getBalance());
        });
    }
    public List<Transaction> history(Session session, Sort sort) {
        return perform(session,Role.CUSTOMER,"TRANSACTION_HISTORY",tx -> {
            List<Transaction> rows = new ArrayList<>(tx.history(own(tx,session).getAccountNumber()));
            switch (sort) {
                case NEWEST -> Collections.reverse(rows);
                case AMOUNT -> rows.sort(Comparator.comparing(Transaction::amount).reversed());
                case CHRONOLOGICAL -> { }
            }
            return List.copyOf(rows);
        });
    }
    public Statement statement(Session session) {
        return perform(session,Role.CUSTOMER,"STATEMENT_REQUEST",tx -> {
            // Keep the closing balance and statement rows consistent with a simultaneous transfer.
            BankAccount account = lockedOwn(tx,session);
            return new Statement(view(account,false),List.copyOf(tx.history(account.getAccountNumber())));
        });
    }
    /** Dashboard reads a consistent account and transaction snapshot. */
    public Statement dashboard(Session session) {
        return perform(session,Role.CUSTOMER,"DASHBOARD_VIEW",tx -> {
            BankAccount account = lockedOwn(tx,session);
            List<Transaction> rows = new ArrayList<>(tx.history(account.getAccountNumber()));
            Collections.reverse(rows);
            return new Statement(view(account,false),List.copyOf(rows));
        });
    }

    public record AdminCustomer(String username, String name, AccountView account,
                                int failedAttempts, Instant lockedUntil, boolean locked) {}
    public record AdminDashboard(List<AdminCustomer> customers, long transactionCount,
                                 BigDecimal volume, List<AuditEvent> audit) {}
    public AdminDashboard adminDashboard(Session session) {
        return perform(session,Role.ADMIN,"ADMIN_DASHBOARD",tx -> {
            List<AdminCustomer> customers = new ArrayList<>();
            long count = 0;
            BigDecimal volume = Money.ZERO;
            Instant now = Instant.now();
            for (BankAccount account : tx.accounts()) {
                User user = tx.userById(account.getOwnerId()).orElseThrow();
                customers.add(new AdminCustomer(user.username(),user.name(),view(account,true),
                        user.failedAttempts(),user.lockedUntil(),
                        user.lockedUntil()!=null && now.isBefore(user.lockedUntil())));
                for (Transaction t : tx.history(account.getAccountNumber())) {
                    if (t.kind() != Transaction.Kind.TRANSFER_IN) {
                        count++;
                        volume = volume.add(t.amount());
                    }
                }
            }
            customers.sort(Comparator.comparing(AdminCustomer::username));
            return new AdminDashboard(List.copyOf(customers),count,volume,List.copyOf(tx.recentAudit(50)));
        });
    }
    public List<AccountView> allAccounts(Session session) {
        return perform(session,Role.ADMIN,"ADMIN_LIST_ACCOUNTS",tx ->
                tx.accounts().stream().sorted(Comparator.comparing(BankAccount::getAccountNumber))
                        .map(a -> view(a,true)).toList());
    }
    public List<AuditEvent> auditEvents(Session session) {
        return perform(session,Role.ADMIN,"ADMIN_VIEW_AUDIT",tx -> List.copyOf(tx.recentAudit(50)));
    }
    public BackupSummary backupSummary(Session session) {
        return perform(session,Role.ADMIN,"ADMIN_BACKUP_SUMMARY",tx -> {
            List<BankAccount> accounts = tx.accounts();
            long savings = accounts.stream().filter(a -> a.getType()==AccountType.SAVINGS).count();
            return new BackupSummary(savings, accounts.size()-savings);
        });
    }
}
