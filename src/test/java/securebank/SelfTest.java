package securebank;

import java.math.BigDecimal;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import securebank.exception.BankingException;
import securebank.io.*;
import securebank.model.*;
import securebank.security.PasswordHasher;
import securebank.service.*;
import securebank.service.AuthService.Session;
import securebank.storage.*;

/**
 * Dependency-free integration suite. Default: memory store.
 * --mysql: run ONLY against a fresh disposable database (creates test accounts).
 */
public final class SelfTest {
    private static int passed;
    private static final String SECRET = "Test-only-password-42!";
    private static char[] secret() { return SECRET.toCharArray(); }
    private static void check(String label, boolean condition) {
        if (!condition) throw new AssertionError(label);
        passed++;
        System.out.println("PASS: " + label);
    }
    private static void reject(String label, Runnable action) {
        try { action.run(); throw new AssertionError("Expected rejection: " + label); }
        catch (BankingException expected) { check(label, true); }
    }
    private static boolean money(BigDecimal actual, String expected) {
        return actual.compareTo(new BigDecimal(expected)) == 0;
    }
    public static void main(String[] args) throws Exception {
        boolean mysql = Arrays.asList(args).contains("--mysql");
        Path dir = Files.createTempDirectory("securebank-selftest-");
        AuditLogger logger = new AuditLogger(dir.resolve("audit.log"));
        Store store;
        if (mysql) {
            DatabaseConnection db = DatabaseConnection.fromEnvironment();
            db.check(); store = new JdbcStore(db,logger);
            if (store.transact(tx -> tx.hasAdmin() || !tx.accounts().isEmpty()))
                throw new IllegalStateException("Use a fresh disposable MySQL test database.");
        } else store = new MemoryStore(logger);
        try {
            run(store,dir);
            System.out.println("\nALL " + passed + " CHECKS PASSED (" + (mysql ? "MySQL" : "memory") + ")");
        } finally {
            try (var files = Files.walk(dir)) {
                for (Path f : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(f);
            }
        }
    }
    private static void run(Store store, Path dir) throws Exception {
        String h1 = PasswordHasher.hash(secret()), h2 = PasswordHasher.hash(secret());
        check("random salts and password verification", !h1.equals(h2) && PasswordHasher.verify(secret(),h1)
                && !PasswordHasher.verify("incorrect-value".toCharArray(),h1) && !h1.contains(SECRET));
        BankService bank = new BankService(store);
        AuthService auth = new AuthService(store);
        auth.initAdmin("testadmin","Test Admin",secret());
        reject("second administrator bootstrap denied",() -> auth.initAdmin("otheradmin","Other",secret()));
        var alice = bank.register("alice","Alice",secret(),AccountType.SAVINGS);
        var bob = bank.register("bob","Bob",secret(),AccountType.CURRENT);
        var ceiling = bank.register("ceiling","Ceiling",secret(),AccountType.CURRENT);
        check("unique account numbers",!alice.number().equals(bob.number()));
        reject("duplicate normalized username",() -> bank.register("ALICE","Duplicate",secret(),AccountType.CURRENT));
        reject("customer credentials not accepted by admin login",() -> auth.login("alice",secret(),Role.ADMIN));
        reject("SQL-like username rejected",() -> auth.login("' OR 1=1 --",secret(),Role.CUSTOMER));
        Session a = auth.login("ALICE",secret(),Role.CUSTOMER);
        Session b = auth.login("bob",secret(),Role.CUSTOMER);
        Session c = auth.login("ceiling",secret(),Role.CUSTOMER);
        Session admin = auth.login("testadmin",secret(),Role.ADMIN);
        check("opening balance zero",money(bank.balance(a).balance(),"0.00"));
        check("deposit",money(bank.deposit(a,"2500.25").newBalance(),"2500.25"));
        check("withdraw",money(bank.withdraw(a,"100.25").newBalance(),"2400.00"));
        reject("negative amount",() -> bank.deposit(a,"-30"));
        reject("zero amount",() -> bank.deposit(a,"0"));
        reject("sub-paise amount",() -> bank.deposit(a,"1.123"));
        reject("scientific amount input",() -> bank.deposit(a,"1e3"));
        reject("savings minimum balance",() -> bank.withdraw(a,"2000"));
        reject("current insufficient balance",() -> bank.withdraw(b,"1"));
        var tr = bank.transfer(a,bob.number(),"900.00");
        check("debit and credit atomic transfer",money(tr.newBalance(),"1500") && money(bank.balance(b).balance(),"900"));
        var outgoing = bank.history(a,BankService.Sort.NEWEST).get(0);
        var incoming = bank.history(b,BankService.Sort.NEWEST).get(0);
        check("paired ledger rows share transfer reference, unique IDs",
                outgoing.reference().equals(incoming.reference()) && !outgoing.id().equals(incoming.id())
                && outgoing.kind()==Transaction.Kind.TRANSFER_OUT && incoming.kind()==Transaction.Kind.TRANSFER_IN);
        reject("self-transfer",() -> bank.transfer(a,alice.number(),"1"));
        reject("unknown recipient",() -> bank.transfer(a,"SB"+"0".repeat(32),"1"));
        check("failed moves leave balances unchanged",money(bank.balance(a).balance(),"1500") && money(bank.balance(b).balance(),"900"));
        bank.deposit(c,Money.MAX.toPlainString());
        int historySize = bank.history(a,BankService.Sort.NEWEST).size();
        reject("recipient overflow rolls back debit after update",() -> bank.transfer(a,ceiling.number(),"1"));
        check("rollback preserves both balances and source ledger",money(bank.balance(a).balance(),"1500") &&
                money(bank.balance(c).balance(),Money.MAX.toPlainString()) &&
                bank.history(a,BankService.Sort.NEWEST).size()==historySize);
        check("transaction comparator sort",bank.history(a,BankService.Sort.AMOUNT).get(0).amount().compareTo(new BigDecimal("2500.25"))==0);
        reject("customer cannot use admin operations",() -> bank.allAccounts(a));
        reject("administrator cannot deposit",() -> bank.deposit(admin,"10"));
        check("admin account masking",bank.allAccounts(admin).stream().allMatch(x -> x.number().startsWith("SB...")));
        for (int i=0;i<AuthService.MAX_FAILURES;i++) reject("failed login "+(i+1),() -> auth.login("bob","wrong".toCharArray(),Role.CUSTOMER));
        reject("locked customer cannot log in with valid password",() -> auth.login("bob",secret(),Role.CUSTOMER));
        auth.unlockCustomer(admin,"bob");
        Session b2 = auth.login("bob",secret(),Role.CUSTOMER);
        check("admin unlock",b2.active());
        auth.logout(b2);
        reject("logged-out session blocked",() -> bank.balance(b2));

        // Two simultaneous opposing transfers; row lock order prevents lost updates/deadlock.
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = pool.submit(() -> { for (int i=0;i<8;i++) bank.transfer(a,bob.number(),"1"); });
            Future<?> second = pool.submit(() -> { for (int i=0;i<8;i++) bank.transfer(b,alice.number(),"1"); });
            first.get(30,TimeUnit.SECONDS); second.get(30,TimeUnit.SECONDS);
        } finally { pool.shutdownNow(); }
        check("concurrent opposing transfers preserve balances",money(bank.balance(a).balance(),"1500") && money(bank.balance(b).balance(),"900"));
        check("current can withdraw to zero",money(bank.withdraw(b,"900").newBalance(),"0"));
        var statement = bank.statement(a);
        Reports reports = new Reports(dir.resolve("reports"));
        Path csv = reports.exportStatement(statement);
        check("CSV statement has header and all customer ledger rows",Files.readAllLines(csv).size()==statement.transactions().size()+1);
        Path ser = reports.exportSummary(bank.backupSummary(admin));
        check("serialized aggregate file",Files.size(ser)>0);
        String log = Files.readString(dir.resolve("audit.log"));
        check("audit logs rejection, lock and successes without plaintext password",log.contains("REJECTED") && log.contains("LOCKED")
                && log.contains("SUCCESS") && !log.contains(SECRET));
        check("database/repository audit readable by admin",!bank.auditEvents(admin).isEmpty());
        auth.logout(a); auth.logout(b); auth.logout(c); auth.logout(admin);
    }
}
