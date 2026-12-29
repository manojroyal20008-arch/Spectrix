package com.spectrix.spectrix.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** DTOs for optional operator registration, login, and profile endpoints. */
public final class AuthDtos {

    private AuthDtos() {}

    public record OperatorRegisterRequest(
            @NotBlank @Size(min = 3, max = 64) @Pattern(regexp = "^[A-Za-z0-9_.-]+$")
                    String username,
            @JsonProperty("full_name") @NotBlank @Size(min = 2, max = 120) String fullName,
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 8, max = 128) String password) {}

    public record OperatorLoginRequest(
            @NotBlank @Size(max = 64) String username,
            @NotBlank @Size(max = 128) String password) {}

    public record OperatorResponse(
            Long id,
            String username,
            @JsonProperty("full_name") String fullName,
            String email,
            String role,
            @JsonProperty("is_active") boolean active,
            @JsonProperty("created_at") Instant createdAt) {}

    public record TokenResponse(
            @JsonProperty("access_token") String accessToken,
            @JsonProperty("token_type") String tokenType,
            @JsonProperty("expires_in_minutes") int expiresInMinutes,
            OperatorResponse operator) {}
}
