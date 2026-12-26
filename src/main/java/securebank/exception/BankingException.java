package securebank.exception;

/** A safe, user-facing business rule violation. */
public class BankingException extends RuntimeException {
    public BankingException(String message) { super(message); }
}
