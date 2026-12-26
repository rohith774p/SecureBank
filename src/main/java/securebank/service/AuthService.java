package securebank.service;

import java.time.*;
import java.util.Arrays;
import java.util.UUID;
import securebank.exception.BankingException;
import securebank.model.*;
import securebank.security.*;
import securebank.storage.Store;

public final class AuthService {
    public static final int MAX_FAILURES = 5;
    public static final Duration LOCK_DURATION = Duration.ofMinutes(15);
    private final Store store;
    private final Clock clock;
    private final String dummyHash;

    public AuthService(Store store) { this(store, Clock.systemUTC()); }
    public AuthService(Store store, Clock clock) {
        this.store = store; this.clock = clock;
        char[] dummy = UUID.randomUUID().toString().toCharArray();
        try { dummyHash = PasswordHasher.hash(dummy); }
        finally { Arrays.fill(dummy, '\0'); }
    }
    private AuthService(Store store, Clock clock, String dummyHash) {
        this.store = store; this.clock = clock; this.dummyHash = dummyHash;
    }
    /** A fictional seed may share the dummy hash, never sessions or mutable user state. */
    public AuthService forkPublicDemo(Store isolatedStore) {
        return new AuthService(isolatedStore, Clock.systemUTC(), dummyHash);
    }
    /** Only AuthService can issue a session. No password retained. */
    public static final class Session {
        private final String userId, username;
        private final Role role;
        private volatile boolean active = true;
        private Session(User user) { userId = user.id(); username = user.username(); role = user.role(); }
        public String userId() { return userId; }
        public String username() { return username; }
        public Role role() { return role; }
        public boolean active() { return active; }
    }
    public void initAdmin(String username, String name, char[] password) {
        try {
            String normalized = Validators.username(username);
            String display = Validators.name(name);
            String hash = PasswordHasher.hash(password);
            store.transact(tx -> {
                if (tx.hasAdmin()) throw new BankingException("An administrator already exists.");
                tx.insertUser(new User(UUID.randomUUID().toString(),normalized,display,hash,Role.ADMIN,0,null));
                tx.audit(AuditEvent.of(normalized,"ADMIN_BOOTSTRAP","SUCCESS"));
                return null;
            });
        } finally { if (password != null) Arrays.fill(password,'\0'); }
    }
    public Session login(String username, char[] password, Role expectedRole) {
        try {
            String raw;
            try { raw = Validators.username(username); }
            catch (BankingException e) { raw = "(invalid)"; }
            final String normalized = raw;
            Session session = store.transact(tx -> {
                User user = tx.userByName(normalized).orElse(null);
                Instant now = clock.instant();
                boolean correct = PasswordHasher.verify(password, user == null ? dummyHash : user.passwordHash());
                if (user == null) {
                    tx.audit(AuditEvent.of(normalized,"LOGIN","REJECTED")); return null;
                }
                if (user.lockedUntil() != null && now.isBefore(user.lockedUntil())) {
                    tx.audit(AuditEvent.of(normalized,"LOGIN","LOCKED")); return null;
                }
                if (!correct || expectedRole != user.role()) {
                    int count = user.lockedUntil() != null ? 1 : user.failedAttempts() + 1;
                    Instant lockUntil = count >= MAX_FAILURES ? now.plus(LOCK_DURATION) : null;
                    tx.updateUser(user.failed(count, lockUntil));
                    tx.audit(AuditEvent.of(normalized,"LOGIN",lockUntil == null ? "REJECTED" : "LOCKED"));
                    return null;
                }
                tx.updateUser(user.unlocked());
                tx.audit(AuditEvent.of(normalized,"LOGIN","SUCCESS"));
                return new Session(user);
            });
            if (session == null) throw new BankingException("Login failed. Check your credentials or wait if the account is temporarily locked.");
            return session;
        } finally { if (password != null) Arrays.fill(password,'\0'); }
    }
    public void logout(Session session) {
        if (session == null || !session.active) return;
        session.active = false;
        store.transact(tx -> {
            tx.audit(AuditEvent.of(session.username(),"LOGOUT","SUCCESS")); return null;
        });
    }
    public void unlockCustomer(Session session, String username) {
        if (session == null || !session.active() || session.role() != Role.ADMIN) {
            store.transact(tx -> { tx.audit(AuditEvent.of(session == null ? "anonymous" : session.username(),
                    "UNLOCK_CUSTOMER","REJECTED")); return null; });
            throw new BankingException("Administrator access required.");
        }
        String normalized = Validators.username(username);
        store.transact(tx -> {
            User target = tx.userByName(normalized).orElseThrow(() -> new BankingException("Customer not found."));
            if (target.role() != Role.CUSTOMER) throw new BankingException("Customer not found.");
            tx.updateUser(target.unlocked());
            tx.audit(AuditEvent.of(session.username(),"UNLOCK_CUSTOMER","SUCCESS"));
            return null;
        });
    }
}
