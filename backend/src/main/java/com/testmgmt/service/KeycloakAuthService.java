package com.testmgmt.service;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.testmgmt.dto.response.ResponseDTOs.AuthResponse;
import com.testmgmt.dto.response.ResponseDTOs.TenantResponse;
import com.testmgmt.entity.Tenant;
import com.testmgmt.entity.User;
import com.testmgmt.enums.UserRole;
import com.testmgmt.exception.BadRequestException;
import com.testmgmt.repository.TenantRepository;
import com.testmgmt.repository.UserRepository;
import com.testmgmt.security.JwtUtil;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Handles the Keycloak / IDEM (RHSSO) token-exchange login flow.
 *
 * <p>The React client authenticates against IDEM using {@code keycloak-js} and then
 * posts the resulting access token to {@code POST /api/v1/auth/keycloak-login}. This
 * service validates that token against the realm's JWK set, provisions (or looks up)
 * the corresponding local {@link User}, maps the realm roles to a {@link UserRole},
 * and returns the application's own {@link AuthResponse} (local HS256 JWT). This keeps
 * the rest of the role-based security chain unchanged.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KeycloakAuthService {

    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final UserDetailsService userDetailsService;

    @Value("${app.keycloak.jwk-set-uri:}")
    private String jwkSetUri;

    @Value("${app.keycloak.issuer-uri:}")
    private String issuerUri;

    /** Lazily-initialised decoder that fetches and caches the realm's public keys. */
    private volatile JwtDecoder jwtDecoder;

    // // ──────────────────────────────────────────────────────────────────────────


@Transactional
public AuthResponse keycloakLogin(String keycloakToken) {

    log.info("========== IDEM LOGIN START ==========");

    if (keycloakToken == null || keycloakToken.isBlank()) {
        log.error("Keycloak token is missing");
        throw new BadRequestException("Keycloak token is required");
    }

    String raw = keycloakToken.startsWith("Bearer ")
            ? keycloakToken.substring(7)
            : keycloakToken;

    log.info("Received Keycloak token. Length={}", raw.length());

    Jwt jwt = decode(raw);

    log.info("Token decoded successfully");
    log.info("Issuer: {}", jwt.getIssuer());
    log.info("Subject: {}", jwt.getSubject());
    log.info("Email: {}", jwt.getClaimAsString("email"));
    log.info("Username: {}", jwt.getClaimAsString("preferred_username"));
    log.info("Name: {}", jwt.getClaimAsString("name"));

    String email = firstNonBlank(
            jwt.getClaimAsString("email"),
            jwt.getClaimAsString("preferred_username"));

    if (email == null) {
        log.error("No email or preferred_username claim found");
        throw new BadRequestException(
                "Keycloak token does not contain an email or username claim");
    }

    String fullName = firstNonBlank(
            jwt.getClaimAsString("name"),
            email);

    UserRole role = extractRole(jwt);

    log.info("Resolved user: email={}, fullName={}, role={}",
            email, fullName, role);

    User user = userRepository.findByEmail(email)
            .map(existing -> {
                log.info("Existing user found: {}", existing.getEmail());
                return syncUser(existing, fullName, role);
            })
            .orElseGet(() -> {
                log.info("Provisioning new IDEM user: {}", email);
                return provisionUser(email, fullName, role);
            });

    UserDetails userDetails =
            userDetailsService.loadUserByUsername(user.getEmail());

    String tenantId =
            user.getTenantId() != null
                    ? user.getTenantId().toString()
                    : null;

    log.info("Tenant ID: {}", tenantId);

    String token = jwtUtil.generateToken(userDetails, tenantId);

    log.info("Application JWT generated successfully");
    log.info("========== IDEM LOGIN SUCCESS ==========");

    return AuthResponse.builder()
            .token(token)
            .tokenType("Bearer")
            .user(AuthService.toUserResponse(user))
            .tenant(loadTenant(user.getTenantId()))
            .build();
}
    // ──────────────────────────────────────────────────────────────────────────
    // Token decoding
    // ──────────────────────────────────────────────────────────────────────────

    private Jwt decode(String raw) {
        try {
            return decoder().decode(raw);
        } catch (Exception ex) {
            log.warn("Keycloak token validation failed: {}", ex.getMessage());
            throw new BadRequestException("Invalid or expired IDEM/Keycloak token");
        }
    }

    private JwtDecoder decoder() {
        JwtDecoder local = jwtDecoder;
        if (local == null) {
            synchronized (this) {
                local = jwtDecoder;
                if (local == null) {
                    if (jwkSetUri == null || jwkSetUri.isBlank()) {
                        throw new BadRequestException(
                                "Keycloak is not configured. Set app.keycloak.jwk-set-uri (KEYCLOAK_JWK_SET_URI).");
                    }
                    local = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();
                    jwtDecoder = local;
                }
            }
        }
        return local;
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Role mapping (Keycloak realm_access.roles → UserRole)
    // ──────────────────────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private UserRole extractRole(Jwt jwt) {
        Object realmAccess = jwt.getClaim("realm_access");
        if (realmAccess instanceof Map<?, ?> map) {
            Object rolesObj = map.get("roles");
            if (rolesObj instanceof List<?> roles) {
                for (Object r : (List<Object>) roles) {
                    UserRole mapped = mapRole(String.valueOf(r));
                    if (mapped != null) {
                        return mapped;
                    }
                }
            }
        }
        // Sensible default for authenticated SSO users with no matching realm role.
        return UserRole.TESTER;
    }

    private UserRole mapRole(String role) {
        if (role == null) return null;
        String normalized = role.trim().toUpperCase().replace("ROLE_", "");
        return switch (normalized) {
            case "ADMIN"           -> UserRole.ADMIN;
            case "MANAGER", "LEAD" -> UserRole.MANAGER;
            case "SME"             -> UserRole.SME;
            case "TESTER", "USER"  -> UserRole.TESTER;
            case "VIEWER"          -> UserRole.VIEWER;
            default                 -> null;
        };
    }

    // ──────────────────────────────────────────────────────────────────────────
    // User provisioning
    // ──────────────────────────────────────────────────────────────────────────

    private User provisionUser(String email, String fullName, UserRole role) {
        User user = User.builder()
                .username(uniqueUsername(email))
                .email(email)
                // SSO users never authenticate with this hash; store a random one.
                .passwordHash(passwordEncoder.encode(UUID.randomUUID().toString()))
                .fullName(fullName)
                .role(role)
                .active(true)
                .build();
        log.info("Provisioning new IDEM user '{}' with role {}", email, role);
        return userRepository.save(user);
    }

    private User syncUser(User existing, String fullName, UserRole role) {
        boolean dirty = false;
        if (Boolean.FALSE.equals(existing.getActive())) {
            existing.setActive(true);
            dirty = true;
        }
        if (fullName != null && !fullName.equals(existing.getFullName())) {
            existing.setFullName(fullName);
            dirty = true;
        }
        return dirty ? userRepository.save(existing) : existing;
    }

    private String uniqueUsername(String email) {
        String base = email.contains("@") ? email.substring(0, email.indexOf('@')) : email;
        if (base.length() > 45) {
            base = base.substring(0, 45);
        }
        String candidate = base;
        int suffix = 1;
        while (userRepository.existsByUsername(candidate)) {
            candidate = base + suffix++;
        }
        return candidate;
    }

    private TenantResponse loadTenant(UUID tenantId) {
        if (tenantId == null) {
            return null;
        }
        Tenant tenant = tenantRepository.findById(tenantId).orElse(null);
        if (tenant == null) {
            return null;
        }
        return TenantResponse.builder()
                .id(tenant.getId())
                .code(tenant.getCode())
                .name(tenant.getName())
                .description(tenant.getDescription())
                .active(tenant.getActive())
                .build();
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }
}
