package securebank.io;

import java.io.*;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.UUID;
import securebank.model.Transaction;
import securebank.service.BankService;
import securebank.exception.BankingException;

public final class Reports {
    private final Path directory;
    public Reports(Path directory) { this.directory = directory; }
    public static byte[] statementBytes(BankService.Statement statement) {
        StringBuilder csv = new StringBuilder("transaction_id,account_number,kind,amount_inr,balance_after_inr,reference_id,timestamp_utc\n");
        for (Transaction t : statement.transactions()) {
            csv.append(String.join(",",t.id(),t.accountNumber(),t.kind().name(),t.amount().toPlainString(),
                    t.balanceAfter().toPlainString(),t.reference(),t.timestamp().toString())).append('\n');
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }
    public Path exportStatement(BankService.Statement statement) {
        Path file = directory.resolve("statement-" + UUID.randomUUID() + ".csv");
        try {
            Files.createDirectories(directory);
            Files.write(file,statementBytes(statement),StandardOpenOption.CREATE_NEW);
            return file.toAbsolutePath();
        } catch (IOException e) { throw new BankingException("Could not export statement. Check file permissions."); }
    }
    /** A serialization demonstration only: no credentials, account IDs, balances, or raw customer data. */
    private record SummarySnapshot(Instant createdAt, long savings, long current) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }
    public static byte[] summaryBytes(BankService.BackupSummary summary) {
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
             ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(new SummarySnapshot(Instant.now(),summary.savingsCount(),summary.currentCount()));
            out.flush();
            return bytes.toByteArray();
        } catch (IOException e) { throw new BankingException("Could not generate summary."); }
    }
    public Path exportSummary(BankService.BackupSummary summary) {
        Path file = directory.resolve("summary-" + UUID.randomUUID() + ".ser");
        try {
            Files.createDirectories(directory);
            Files.write(file,summaryBytes(summary),StandardOpenOption.CREATE_NEW);
            return file.toAbsolutePath();
        } catch (IOException e) { throw new BankingException("Could not export summary. Check file permissions."); }
    }
}
