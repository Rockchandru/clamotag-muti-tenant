package com.tamsen.rfidreport.model;


import com.fasterxml.jackson.annotation.JsonBackReference;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "user_permissions",
        indexes = {
                @Index(name = "idx_user_perm_userid", columnList = "user_id"),
                @Index(name = "idx_user_perm_permissionid", columnList = "permission_id")
        }
)
@Data
@NoArgsConstructor
@AllArgsConstructor
//@Builder
public class UserPermission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;   // auto increment primary key

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    @JsonIgnore
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "permission_id", nullable = false)
    @JsonBackReference
    private Permission permission;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
   // @Builder.Default
    private Type type = Type.ALLOW;  // ALLOW or DENY

    @Column(nullable = false)
    //@Builder.Default
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
    public enum Type {
        ALLOW,
        DENY
    }
    // Best practice: equals only on ID
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof UserPermission)) return false;
        UserPermission that = (UserPermission) o;
        return id != null && id.equals(that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }

}
