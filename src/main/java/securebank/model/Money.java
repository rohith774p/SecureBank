package securebank.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import securebank.exception.InvalidAmountException;

public final class Money {
    public static final BigDecimal ZERO = new BigDecimal("0.00");
    public static final BigDecimal MAX = new BigDecimal("999999999999.99");
    private Money() {}

    public static BigDecimal parse(String input) {
        if (input == null || !input.matches("[0-9]{1,12}(\\.[0-9]{1,2})?"))
            throw new InvalidAmountException("Enter a positive INR amount with at most two decimal places.");
        return positive(new BigDecimal(input));
    }
    public static BigDecimal positive(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0)
            throw new InvalidAmountException("Amount must be greater than zero.");
        return balance(amount);
    }
    public static BigDecimal balance(BigDecimal value) {
        if (value == null || value.signum() < 0 || value.compareTo(MAX) > 0)
            throw new InvalidAmountException("Amount or resulting balance exceeds the supported range.");
        try { return value.setScale(2, RoundingMode.UNNECESSARY); }
        catch (ArithmeticException e) { throw new InvalidAmountException("Use at most two decimal places."); }
    }
    public static String format(BigDecimal amount) { return "INR " + amount.toPlainString(); }
}
