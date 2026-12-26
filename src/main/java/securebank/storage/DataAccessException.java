package securebank.storage;
import securebank.exception.BankingException;

public final class DataAccessException extends BankingException {
    public DataAccessException(String message) { super(message); }
}
