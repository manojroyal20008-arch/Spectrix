package com.spectrix.spectrix.controller;

import com.spectrix.spectrix.dto.ApiResponse;
import com.spectrix.spectrix.dto.AuthDtos;
import com.spectrix.spectrix.model.Operator;
import com.spectrix.spectrix.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Optional operator registration, login, and profile endpoints. */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<AuthDtos.OperatorResponse>> register(
            @Valid @RequestBody AuthDtos.OperatorRegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Operator registered successfully.", authService.register(request)));
    }

    @PostMapping("/login")
    public ApiResponse<AuthDtos.TokenResponse> login(
            @Valid @RequestBody AuthDtos.OperatorLoginRequest request) {
        return ApiResponse.ok("Login successful.", authService.login(request));
    }

    @GetMapping("/me")
    public ApiResponse<AuthDtos.OperatorResponse> me(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader) {
        Operator operator = authService.resolveRequired(authHeader);
        return ApiResponse.ok("Operator profile retrieved successfully.", authService.toResponse(operator));
    }
}
