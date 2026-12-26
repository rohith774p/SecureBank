package securebank.model;
import java.time.Instant;
import java.util.UUID;

public record AuditEvent(String id, Instant timestamp, String actor, String action, String result) {
    public static AuditEvent of(String actor, String action, String result) {
        return new AuditEvent(UUID.randomUUID().toString(), Instant.now(), actor, action, result);
    }
}
