package securebank.model;
import java.math.BigDecimal;

public interface BankingOperations {
    void deposit(BigDecimal amount);
    void withdraw(BigDecimal amount);
    BigDecimal getBalance();
}
