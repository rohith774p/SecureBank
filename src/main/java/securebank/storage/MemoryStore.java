package securebank.storage;

import java.util.*;
import java.util.function.Function;
import securebank.exception.BankingException;
import securebank.io.AuditLogger;
import securebank.model.*;

/** Demo storage: snapshots demonstrate rollback; contents disappear on exit. */
public final class MemoryStore implements Store {
    private Map<String, User> users = new HashMap<>();
    private Map<String, BankAccount> accounts = new HashMap<>();
    private List<Transaction> transactions = new ArrayList<>();
    private List<AuditEvent> audits = new ArrayList<>();
    private final AuditLogger logger;
    private int maxUsers = Integer.MAX_VALUE, maxTransactions = Integer.MAX_VALUE, maxAudits = Integer.MAX_VALUE;
    public MemoryStore(AuditLogger logger) { this.logger = logger; }

    /** Fork only a pre-seeded fictional baseline. No mutable account data is shared. */
    public synchronized MemoryStore forkPublicDemo() {
        MemoryStore copy = new MemoryStore(AuditLogger.memoryOnly());
        copy.users = new HashMap<>(users);
        accounts.forEach((id, account) -> copy.accounts.put(id, account.copy()));
        copy.transactions = new ArrayList<>(transactions);
        copy.audits = new ArrayList<>(audits);
        copy.maxUsers = 12;
        copy.maxTransactions = 500;
        copy.maxAudits = 250;
        return copy;
    }

    @Override public synchronized <T> T transact(Function<Tx,T> action) {
        Map<String, User> u = new HashMap<>(users);
        Map<String, BankAccount> a = new HashMap<>();
        accounts.forEach((id, account) -> a.put(id, account.copy()));
        List<Transaction> t = new ArrayList<>(transactions);
        List<AuditEvent> e = new ArrayList<>(audits);
        int oldAuditSize = e.size();
        T result = action.apply(new Tx() {
            public Optional<User> userByName(String name) { return u.values().stream().filter(x -> x.username().equals(name)).findFirst(); }
            public Optional<User> userById(String id) { return Optional.ofNullable(u.get(id)); }
            public boolean hasAdmin() { return u.values().stream().anyMatch(x -> x.role() == Role.ADMIN); }
            public void insertUser(User user) {
                if (u.size() >= maxUsers) throw new BankingException("Demo account limit reached. Reset your demo workspace.");
                if (userByName(user.username()).isPresent() || u.containsKey(user.id())) throw new BankingException("Username is unavailable.");
                u.put(user.id(), user);
            }
            public void updateUser(User user) { u.put(user.id(), user); }
            public Optional<BankAccount> account(String number) { return Optional.ofNullable(a.get(number)).map(BankAccount::copy); }
            public Optional<BankAccount> accountByOwner(String id) {
                return a.values().stream().filter(x -> x.getOwnerId().equals(id)).findFirst().map(BankAccount::copy);
            }
            public List<BankAccount> accounts() { return a.values().stream().map(BankAccount::copy).toList(); }
            public void insertAccount(BankAccount account) {
                if (a.containsKey(account.getAccountNumber()) || accountByOwner(account.getOwnerId()).isPresent())
                    throw new BankingException("Account already exists.");
                updateAccount(account);
            }
            public void updateAccount(BankAccount account) { a.put(account.getAccountNumber(), account.copy()); }
            public void insertTransaction(Transaction transaction) {
                if (t.size() >= maxTransactions) throw new BankingException("Demo transaction limit reached. Reset your demo workspace.");
                t.add(transaction);
            }
            public List<Transaction> history(String number) {
                return t.stream().filter(x -> x.accountNumber().equals(number)).toList();
            }
            public void audit(AuditEvent event) { e.add(event); }
            public List<AuditEvent> recentAudit(int limit) {
                return e.stream().sorted(Comparator.comparing(AuditEvent::timestamp).reversed()).limit(limit).toList();
            }
        });
        users = u; accounts = a; transactions = t;
        e.subList(oldAuditSize, e.size()).forEach(logger::append);
        audits = e.size() > maxAudits ? new ArrayList<>(e.subList(e.size()-maxAudits,e.size())) : e;
        return result;
    }
}
