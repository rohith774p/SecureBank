package securebank.model;
import java.math.BigDecimal;

public final class SavingsAccount extends BankAccount {
    public static final BigDecimal MINIMUM = new BigDecimal("500.00");
    public SavingsAccount(String number, String ownerId, BigDecimal balance) { super(number, ownerId, balance); }
    @Override public AccountType getType() { return AccountType.SAVINGS; }
    @Override public void withdraw(BigDecimal amount) { debit(amount, MINIMUM); }
}
