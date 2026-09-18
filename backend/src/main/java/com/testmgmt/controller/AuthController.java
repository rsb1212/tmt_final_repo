package com.testmgmt.controller;

import java.io.IOException;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.testmgmt.dto.request.AuthDTOs.ChangePasswordRequest;
import com.testmgmt.dto.request.AuthDTOs.LoginRequest;
import com.testmgmt.dto.request.AuthDTOs.RegisterRequest;
import com.testmgmt.dto.response.ResponseDTOs.ApiResponse;
import com.testmgmt.dto.response.ResponseDTOs.AuthResponse;
import com.testmgmt.service.AuthService;
import com.testmgmt.service.KeycloakAuthService;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Auth endpoints — public")
public class AuthController {

    private final AuthService authService;
    private final KeycloakAuthService keycloakAuthService;

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<AuthResponse>> login(
            @Valid @RequestBody LoginRequest request) {

        return ResponseEntity.ok(
                ApiResponse.success(authService.login(request)));
    }

    @PostMapping("/keycloak-login")
    public ResponseEntity<ApiResponse<AuthResponse>> keycloakLogin(
            @RequestBody Map<String, String> body) {
                log.info("KEYCLOAK LOGIN API CALLED");
        String token = body.get("token");

        return ResponseEntity.ok(
                ApiResponse.success(
                        keycloakAuthService.keycloakLogin(token)));
    }

    /**
     * IDEM / Keycloak Authorization Code callback
     */

   @GetMapping("/idem/callback")
public void idemCallback(
        @RequestParam("code") String code,
        HttpServletResponse response) throws IOException {

    log.info("========== IDEM CALLBACK ==========");
    log.info("Code received: {}", code);

    try {

        log.info("Authorization code received successfully");

        response.sendRedirect(
                "http://10.3.41.102/?sso=success");

    } catch (Exception ex) {

        log.error("IDEM callback failed", ex);

        response.sendRedirect(
                "http://10.3.41.102/?sso=error&reason=login_failed");
    }
}

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<AuthResponse>> register(
            @Valid @RequestBody RegisterRequest request) {

        return ResponseEntity.ok(
                ApiResponse.success(
                        "User registered successfully",
                        authService.register(request)));
    }

    @PostMapping("/change-password")
    public ResponseEntity<ApiResponse<Void>> changePassword(
            @AuthenticationPrincipal UserDetails userDetails,
            @Valid @RequestBody ChangePasswordRequest request) {

        authService.changePassword(
                userDetails.getUsername(),
                request);

        return ResponseEntity.ok(
                ApiResponse.ok("Password changed successfully"));
    }
}