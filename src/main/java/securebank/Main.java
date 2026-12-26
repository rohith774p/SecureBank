package securebank;

import java.io.Console;
import java.nio.file.Path;
import java.util.*;
import securebank.exception.BankingException;
import securebank.io.*;
import securebank.model.*;
import securebank.service.*;
import securebank.service.AuthService.Session;
import securebank.storage.*;

public final class Main {
    private final Scanner input = new Scanner(System.in);
    private final Console console = System.console();
    private final BankService bank;
    private final AuthService auth;
    private final Reports reports;
    private final boolean demo;

    private Main(Store store, Path data, boolean demo) {
        this.bank = new BankService(store);
        this.auth = new AuthService(store);
        this.reports = new Reports(data.resolve("reports"));
        this.demo = demo;
    }
    public static void main(String[] args) {
        List<String> options = Arrays.asList(args);
        if (options.contains("--help")) {
            System.out.println("Usage: java -jar securebank.jar [--demo | --mysql] [--init-admin (MySQL only)]");
            return;
        }
        if (options.stream().anyMatch(s -> !Set.of("--demo","--mysql","--init-admin").contains(s))
                || options.contains("--demo") && options.contains("--mysql")
                || options.contains("--init-admin") && !options.contains("--mysql")) {
            System.err.println("Invalid options. Run with --help."); return;
        }
        boolean mysql = options.contains("--mysql");
        String mode = mysql ? "mysql" : "demo";
        Path data = Path.of(System.getenv().getOrDefault("SB_DATA_DIR","data"),mode);
        AuditLogger logger = new AuditLogger(data.resolve("audit.log"));
        try {
            Store store;
            if (mysql) {
                DatabaseConnection connection = DatabaseConnection.fromEnvironment();
                connection.check();
                store = new JdbcStore(connection,logger);
            } else store = new MemoryStore(logger);
            Main app = new Main(store,data,!mysql);
            if (options.contains("--init-admin")) {
                app.setupAdmin();
                return;
            }
            if (!mysql) {
                System.out.println("DEMO MODE: simulated money; accounts disappear on exit. Audit/report files remain.");
                System.out.println("Set up an administrator for this session? [y/N]");
                if (app.read("> ").equalsIgnoreCase("y")) app.setupAdmin();
            }
            app.run();
        } catch (NoSuchElementException e) { System.out.println("\nInput closed. Goodbye."); }
        catch (BankingException e) { System.err.println("SecureBank: " + e.getMessage()); }
    }

    private String read(String prompt) {
        System.out.print(prompt); System.out.flush();
        return console != null ? Optional.ofNullable(console.readLine()).orElseThrow(NoSuchElementException::new)
                : input.nextLine();
    }
    private char[] password(String prompt) {
        if (console != null) {
            char[] p = console.readPassword("%s",prompt);
            if (p == null) throw new NoSuchElementException();
            return p;
        }
        System.out.println("(Notice: password input is visible in this terminal; use a real terminal for hidden input.)");
        return read(prompt).toCharArray();
    }
    private char[] newPassword() {
        char[] p = password("New password (12–128 characters): ");
        char[] confirm = null;
        try {
            confirm = password("Confirm password: ");
            if (!Arrays.equals(p,confirm)) throw new BankingException("Passwords do not match.");
            char[] result = p;
            p = null;
            return result;
        } finally {
            if (p != null) Arrays.fill(p,'\0');
            if (confirm != null) Arrays.fill(confirm,'\0');
        }
    }
    private void setupAdmin() {
        String username = read("Administrator username: ");
        String name = read("Administrator name: ");
        auth.initAdmin(username,name,newPassword());
        System.out.println("Administrator created. Use Admin Login.");
    }
    private void run() {
        while (true) {
            System.out.println("\n==============================================");
            System.out.println(" SECUREBANK | Banking & Transaction Management");
            System.out.println(" " + (demo ? "DEMO / VOLATILE" : "MYSQL / PERSISTENT") + " | Simulated INR funds");
            System.out.println("==============================================");
            System.out.println("1. Create Bank Account\n2. Customer Login\n3. Admin Login\n4. Exit");
            try {
                switch (read("Choice: ").trim()) {
                    case "1" -> register();
                    case "2" -> login(Role.CUSTOMER);
                    case "3" -> login(Role.ADMIN);
                    case "4" -> { System.out.println("Thank you for using SecureBank."); return; }
                    default -> System.out.println("Select 1–4.");
                }
            } catch (BankingException e) { System.out.println("Error: " + e.getMessage()); }
        }
    }
    private void register() {
        String username = read("Username: ");
        String name = read("Full name: ");
        System.out.println("1. Savings (INR 500 minimum retained for withdrawals/transfers)\n2. Current (no overdraft, zero minimum)");
        AccountType type = switch (read("Account type: ").trim()) {
            case "1" -> AccountType.SAVINGS;
            case "2" -> AccountType.CURRENT;
            default -> throw new BankingException("Invalid account type.");
        };
        BankService.AccountView a = bank.register(username,name,newPassword(),type);
        System.out.println("Account created! Copy your account number to receive transfers.");
        showAccount(a);
    }
    private void login(Role role) {
        String username = read("Username: ");
        Session session = auth.login(username,password("Password: "),role);
        System.out.println("Login successful. Welcome, " + session.username() + ".");
        try {
            if (role == Role.ADMIN) adminMenu(session); else customerMenu(session);
        } finally { auth.logout(session); }
    }
    private void customerMenu(Session s) {
        while (true) {
            System.out.println("\n--- CUSTOMER DASHBOARD ---");
            System.out.println("1. Account Details / Balance\n2. Deposit\n3. Withdraw\n4. Transfer Funds\n5. Transaction History\n6. Export CSV Statement\n7. Logout");
            try {
                switch (read("Choice: ").trim()) {
                    case "1" -> showAccount(bank.balance(s));
                    case "2" -> receipt(bank.deposit(s, read("Deposit amount (INR): ").trim()));
                    case "3" -> receipt(bank.withdraw(s, read("Withdrawal amount (INR): ").trim()));
                    case "4" -> {
                        String recipient = read("Recipient full account number: ");
                        String amount = read("Transfer amount (INR): ").trim();
                        if (read("Confirm transfer? [y/N]: ").equalsIgnoreCase("y"))
                            receipt(bank.transfer(s,recipient,amount));
                        else System.out.println("Transfer cancelled.");
                    }
                    case "5" -> {
                        System.out.println("1. Oldest first\n2. Newest first\n3. Highest amount first");
                        BankService.Sort sort = switch (read("Sort: ").trim()) {
                            case "1" -> BankService.Sort.CHRONOLOGICAL;
                            case "2" -> BankService.Sort.NEWEST;
                            case "3" -> BankService.Sort.AMOUNT;
                            default -> throw new BankingException("Invalid sort option.");
                        };
                        showHistory(bank.history(s,sort));
                    }
                    case "6" -> System.out.println("Statement saved: " + reports.exportStatement(bank.statement(s)));
                    case "7" -> { return; }
                    default -> System.out.println("Select 1–7.");
                }
            } catch (BankingException e) { System.out.println("Error: " + e.getMessage()); }
        }
    }
    private void adminMenu(Session s) {
        while (true) {
            System.out.println("\n--- ADMIN DASHBOARD ---");
            System.out.println("1. View Accounts (masked)\n2. View Recent Audit Events\n3. Unlock Customer\n4. Export Serialized Summary\n5. Logout");
            try {
                switch (read("Choice: ").trim()) {
                    case "1" -> {
                        List<BankService.AccountView> accounts = bank.allAccounts(s);
                        System.out.println("Total accounts: " + accounts.size());
                        for (BankService.AccountView a : accounts) showAccount(a);
                    }
                    case "2" -> {
                        for (AuditEvent e : bank.auditEvents(s))
                            System.out.printf("%s | %-20s | %-24s | %s%n",e.timestamp(),e.actor(),e.action(),e.result());
                    }
                    case "3" -> {
                        auth.unlockCustomer(s,read("Customer username: "));
                        System.out.println("Customer unlocked.");
                    }
                    case "4" -> System.out.println("Summary saved: " + reports.exportSummary(bank.backupSummary(s)));
                    case "5" -> { return; }
                    default -> System.out.println("Select 1–5.");
                }
            } catch (BankingException e) { System.out.println("Error: " + e.getMessage()); }
        }
    }
    private void showAccount(BankService.AccountView a) {
        System.out.println(a.number() + " | " + a.type() + " | " + Money.format(a.balance()));
    }
    private void receipt(BankService.Receipt receipt) {
        System.out.println("Transaction successful. Reference: " + receipt.reference());
        System.out.println("Available balance: " + Money.format(receipt.newBalance()));
    }
    private void showHistory(List<Transaction> rows) {
        if (rows.isEmpty()) { System.out.println("No transactions yet."); return; }
        for (Transaction t : rows) {
            System.out.printf("%s | %-13s | %s | Balance %s%n  ID: %s | Ref: %s%n",
                    t.timestamp(),t.kind(),Money.format(t.amount()),Money.format(t.balanceAfter()),t.id(),t.reference());
        }
    }
}
