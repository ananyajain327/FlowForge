package com.flowforge.security;

import com.flowforge.organization.OrganizationStatus;
import com.flowforge.user.User;
import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Getter
public class CustomUserDetails implements UserDetails {

    private final UUID id;
    private final UUID organizationId;
    private final String organizationName;
    private final UUID departmentId;
    private final String departmentName;
    private final String fullName;
    private final String email;
    private final String passwordHash;
    private final boolean active;
    private final boolean organizationActive;
    private final Instant createdAt;
    private final Set<String> roleNames;
    private final Collection<? extends GrantedAuthority> authorities;

    public CustomUserDetails(User user) {
        this.id = user.getId();
        this.organizationId = user.getOrganization().getId();
        this.organizationName = user.getOrganization().getName();
        this.departmentId = user.getDepartment() != null ? user.getDepartment().getId() : null;
        this.departmentName = user.getDepartment() != null ? user.getDepartment().getName() : null;
        this.fullName = user.getFullName();
        this.email = user.getEmail();
        this.passwordHash = user.getPasswordHash();
        this.active = user.isActive();
        this.organizationActive = user.getOrganization().getStatus() == OrganizationStatus.ACTIVE;
        this.createdAt = user.getCreatedAt();
        this.roleNames = user.getRoles().stream()
            .map(role -> role.getName().name())
            .collect(Collectors.toUnmodifiableSet());
        this.authorities = this.roleNames.stream()
            .map(roleName -> new SimpleGrantedAuthority("ROLE_" + roleName))
            .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return active && organizationActive;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return active && organizationActive;
    }
}
