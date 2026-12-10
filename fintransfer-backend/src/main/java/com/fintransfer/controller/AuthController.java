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

import com.fintransfer.dto.request.ForgotPasswordRequest;
import com.fintransfer.dto.request.ResetPasswordRequest;
import com.fintransfer.dto.response.MessageResponse;
import com.fintransfer.service.PasswordResetService;

import com.fintransfer.dto.request.CheckResetTokenRequest;
import com.fintransfer.dto.response.ResetTokenCheckResponse;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "Auth", description = "Login and current user")
public class AuthController {

    private final AuthService authService;
    private final PasswordResetService passwordResetService;

    public AuthController(AuthService authService, PasswordResetService passwordResetService) {
        this.authService = authService;
        this.passwordResetService = passwordResetService;
    }

    @PostMapping("/login")

    @Operation(summary = "Log in", description = "Returns a bearer token. Send it as 'Authorization: Bearer <token>' on every other request.")
    @ApiResponse(responseCode = "200", description = "Logged in")
    @ApiResponse(responseCode = "401", description = "Invalid email or password", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @PostMapping("/forgot-password")
    @Operation(summary = "Request a password reset link",
            description = "Always answers 200 with the same message, whether or not the email is registered, so it "
                    + "cannot be used to find out who has an account. In development the link is printed to the "
                    + "backend console.")
    public MessageResponse forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        passwordResetService.requestReset(request.email());
        return new MessageResponse("If an account exists for this email, a password reset link has been sent.");
    }

        @PostMapping("/reset-password/check")
    @Operation(summary = "Check a reset link",
            description = "Tells the reset page whether the link is still usable and whether it must ask for the "
                    + "last 4 digits of the phone number.")
    @ApiResponse(responseCode = "400", description = "Invalid or expired link",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public ResetTokenCheckResponse checkResetToken(@Valid @RequestBody CheckResetTokenRequest request) {
        return new ResetTokenCheckResponse(passwordResetService.requiresPhoneCheck(request.token()));
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Set a new password with a reset link token",
            description = "The token works once and expires after a short time. Customers with a phone number on "
                    + "file must also give its last 4 digits; 3 wrong answers burn the link.")
    @ApiResponse(responseCode = "200", description = "Password changed")
    @ApiResponse(responseCode = "400",
            description = "Invalid or expired link, wrong phone digits (PHONE_CHECK_FAILED) or a too short password",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public MessageResponse resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        passwordResetService.reset(request.token(), request.newPassword(), request.phoneLast4());
        return new MessageResponse("Password changed. You can log in with the new password.");
    }
    @GetMapping("/me")
    @Operation(summary = "Who am I", description = "Role and customer id of the logged-in user.")
    public MeResponse me() {
        var jwt = CurrentUser.jwt().orElseThrow();
        return new MeResponse(jwt.getClaimAsString("email"), UserRole.valueOf(jwt.getClaimAsString("role")),
                CurrentUser.customerId().orElse(null));
    }
}
