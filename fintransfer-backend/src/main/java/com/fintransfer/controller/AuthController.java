package com.fintransfer.controller;

import com.fintransfer.dto.request.LoginRequest;
import com.fintransfer.dto.response.LoginResponse;
import com.fintransfer.dto.response.MeResponse;
import com.fintransfer.enums.UserRole;
import com.fintransfer.exception.ApiErrorResponse;
import com.fintransfer.security.CurrentUser;
import com.fintransfer.service.AuthService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "Auth", description = "Login and current user")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    @Operation(summary = "Log in",
            description = "Returns a bearer token. Send it as 'Authorization: Bearer <token>' on every other request.")
    @ApiResponse(responseCode = "200", description = "Logged in")
    @ApiResponse(responseCode = "401", description = "Invalid email or password",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @GetMapping("/me")
    @Operation(summary = "Who am I", description = "Role and customer id of the logged-in user.")
    public MeResponse me() {
        var jwt = CurrentUser.jwt().orElseThrow();
        return new MeResponse(jwt.getClaimAsString("email"), UserRole.valueOf(jwt.getClaimAsString("role")),
                CurrentUser.customerId().orElse(null));
    }
}
