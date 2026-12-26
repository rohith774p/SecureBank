package securebank.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record Transaction(String id, String accountNumber, Kind kind, BigDecimal amount,
                          BigDecimal balanceAfter, String reference, Instant timestamp) {
    public enum Kind { DEPOSIT, WITHDRAWAL, TRANSFER_OUT, TRANSFER_IN }
    public static Transaction create(BankAccount account, Kind kind, BigDecimal amount, String reference) {
        return new Transaction(UUID.randomUUID().toString(), account.getAccountNumber(), kind,
                amount, account.getBalance(), reference, Instant.now());
    }
}
