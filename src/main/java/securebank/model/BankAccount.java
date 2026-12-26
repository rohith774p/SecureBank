package securebank.model;

import java.math.BigDecimal;
import java.util.UUID;
import securebank.exception.InsufficientBalanceException;

/** Balances can change only via validated banking methods. */
public abstract class BankAccount implements BankingOperations {
    private final String accountNumber;
    private final String ownerId;
    private BigDecimal balance;

    protected BankAccount(String accountNumber, String ownerId, BigDecimal balance) {
        this.accountNumber = accountNumber;
        this.ownerId = ownerId;
        this.balance = Money.balance(balance);
    }
    public static String newNumber() {
        return "SB" + UUID.randomUUID().toString().replace("-", "").toUpperCase(java.util.Locale.ROOT);
    }
    public static BankAccount create(AccountType type, String number, String ownerId, BigDecimal balance) {
        return switch(type) {
            case SAVINGS -> new SavingsAccount(number, ownerId, balance);
            case CURRENT -> new CurrentAccount(number, ownerId, balance);
        };
    }
    public final String getAccountNumber() { return accountNumber; }
    public final String getOwnerId() { return ownerId; }
    @Override public final BigDecimal getBalance() { return balance; }
    @Override public final void deposit(BigDecimal amount) {
        balance = Money.balance(balance.add(Money.positive(amount)));
    }
    protected final void debit(BigDecimal amount, BigDecimal minimum) {
        BigDecimal remaining = balance.subtract(Money.positive(amount));
        if (remaining.compareTo(minimum) < 0)
            throw new InsufficientBalanceException("Withdrawal would violate the minimum balance of " + Money.format(minimum) + ".");
        balance = Money.balance(remaining);
    }
    public abstract AccountType getType();
    @Override public abstract void withdraw(BigDecimal amount);
    public final BankAccount copy() { return create(getType(), accountNumber, ownerId, balance); }
    public final String maskedNumber() {
        return "SB..." + accountNumber.substring(accountNumber.length() - 6);
    }
}
