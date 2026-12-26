package securebank.storage;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import securebank.model.*;

/** Repository abstraction: a callback is committed as a single unit or rolled back. */
public interface Store {
    <T> T transact(Function<Tx, T> action);
    interface Tx {
        Optional<User> userByName(String username);
        Optional<User> userById(String id);
        boolean hasAdmin();
        void insertUser(User user);
        void updateUser(User user);
        Optional<BankAccount> account(String accountNumber);
        Optional<BankAccount> accountByOwner(String ownerId);
        List<BankAccount> accounts();
        void insertAccount(BankAccount account);
        void updateAccount(BankAccount account);
        void insertTransaction(Transaction transaction);
        List<Transaction> history(String accountNumber);
        void audit(AuditEvent event);
        List<AuditEvent> recentAudit(int limit);
    }
}
