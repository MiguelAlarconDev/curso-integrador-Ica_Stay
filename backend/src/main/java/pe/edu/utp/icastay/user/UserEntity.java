package pe.edu.utp.icastay.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "users")
public class UserEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(nullable = false, unique = true, length = 254)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(nullable = false, length = 20)
    private String role;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    protected UserEntity() {
    }

    private UserEntity(String name, String email, String passwordHash, String role, String status) {
        this.name = name;
        this.email = email;
        this.passwordHash = passwordHash;
        this.role = role;
        this.status = status;
    }

    public static UserEntity registeredGuest(String name, String email, String passwordHash) {
        return new UserEntity(name, email, passwordHash, "USER", "ACTIVE");
    }

    public static UserEntity hotelAdministrator(String name, String email, String passwordHash) {
        return new UserEntity(name, email, passwordHash, "HOTEL_ADMIN", "ACTIVE");
    }

    @Column(name = "token_version", nullable = false)
    private long tokenVersion;

    public long getTokenVersion() { return tokenVersion; }

    /** Superadmin profile edit: only name and email; role and status keep their own rules. */
    public void updateProfile(String name, String email) {
        this.name = name;
        this.email = email;
    }

    /** Replaces the stored hash and revokes every token issued before the change. */
    public void replacePasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
        this.tokenVersion++;
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public String getRole() { return role; }
    public String getStatus() { return status; }
}
