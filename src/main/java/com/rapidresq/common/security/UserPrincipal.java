package com.rapidresq.common.security;

import java.util.Collection;
import java.util.List;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;

/**
 * Adapter pattern: turns our {@link User} entity into the {@link UserDetails} that Spring Security understands.
 * It is stored in the HTTP session after sign-in. The password hash is only needed while signing in and is
 * erased afterwards, so it never stays in the session.
 */
public final class UserPrincipal implements UserDetails, CredentialsContainer {

    private final Long id;
    private final String email;
    private final String fullName;
    private final Role role;
    private final Long teamId;
    private final boolean active;
    private String passwordHash;

    public UserPrincipal(Long id, String email, String fullName, Role role, Long teamId) {
        this(id, email, fullName, role, teamId, true, null);
    }

    private UserPrincipal(Long id, String email, String fullName, Role role, Long teamId, boolean active,
                          String passwordHash) {
        this.id = id;
        this.email = email;
        this.fullName = fullName;
        this.role = role;
        this.teamId = teamId;
        this.active = active;
        this.passwordHash = passwordHash;
    }

    public static UserPrincipal from(User user) {
        return new UserPrincipal(user.getId(), user.getEmail(), user.getFullName(), user.getRole(),
                user.getTeamIdOrNull(), user.isActive(), user.getPasswordHash());
    }

    public Long id() {
        return id;
    }

    public String email() {
        return email;
    }

    public String fullName() {
        return fullName;
    }

    public Role role() {
        return role;
    }

    public Long teamId() {
        return teamId;
    }

    public boolean hasRole(Role candidate) {
        return role == candidate;
    }

    public boolean isStaff() {
        return role.isStaff();
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority(role.authority()));
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return email;
    }

    /** Deactivated accounts cannot sign in. */
    @Override
    public boolean isEnabled() {
        return active;
    }

    @Override
    public void eraseCredentials() {
        passwordHash = null;
    }
}
