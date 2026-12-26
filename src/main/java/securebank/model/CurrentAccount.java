package securebank.model;
import java.math.BigDecimal;

public final class CurrentAccount extends BankAccount {
    public CurrentAccount(String number, String ownerId, BigDecimal balance) { super(number, ownerId, balance); }
    @Override public AccountType getType() { return AccountType.CURRENT; }
    @Override public void withdraw(BigDecimal amount) { debit(amount, Money.ZERO); }
}
