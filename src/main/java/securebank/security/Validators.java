package securebank.security;
import java.util.Locale;
import securebank.exception.BankingException;

public final class Validators {
    private Validators() {}
    public static String username(String input) {
        String value = input == null ? "" : input.trim().toLowerCase(Locale.ROOT);
        if (!value.matches("[a-z0-9][a-z0-9_.-]{2,39}"))
            throw new BankingException("Username must be 3–40 letters, digits, dots, hyphens or underscores.");
        return value;
    }
    public static String name(String input) {
        String value = input == null ? "" : input.trim();
        if (value.isBlank() || value.length() > 80 || value.codePoints().anyMatch(Character::isISOControl))
            throw new BankingException("Name must contain 1–80 characters and no control characters.");
        return value;
    }
    public static String accountNumber(String input) {
        String value = input == null ? "" : input.trim().toUpperCase(Locale.ROOT);
        if (!value.matches("SB[0-9A-F]{32}"))
            throw new BankingException("Enter a valid full account number.");
        return value;
    }
}
