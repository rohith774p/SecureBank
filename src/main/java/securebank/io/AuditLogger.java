package securebank.io;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import securebank.model.AuditEvent;

/** Best-effort local mirror. The committed database audit row is authoritative. */
public final class AuditLogger {
    private final Path path;
    public AuditLogger(Path path) { this.path = path; }
    public static AuditLogger memoryOnly() { return new AuditLogger(null); }
    public synchronized void append(AuditEvent event) {
        if (path == null) return;
        try {
            Files.createDirectories(path.toAbsolutePath().getParent());
            String line = String.join("\t", event.timestamp().toString(), event.id(),
                    clean(event.actor()), clean(event.action()), clean(event.result())) + System.lineSeparator();
            Files.writeString(path, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            System.err.println("Warning: local audit mirror is unavailable; check the configured data directory.");
        }
    }
    private String clean(String value) { return value.replaceAll("[\\p{Cntrl}]", "_"); }
}
