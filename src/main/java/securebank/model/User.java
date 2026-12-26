package securebank.model;

import java.time.Instant;

/** Immutable credential and account-lock state; never display passwordHash. */
public record User(String id, String username, String name, String passwordHash,
                   Role role, int failedAttempts, Instant lockedUntil) {
    public User failed(int attempts, Instant until) {
        return new User(id, username, name, passwordHash, role, attempts, until);
    }
    public User unlocked() { return failed(0, null); }
}
