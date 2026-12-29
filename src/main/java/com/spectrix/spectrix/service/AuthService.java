package com.spectrix.spectrix.service;

import com.spectrix.spectrix.config.VisionNProperties;
import com.spectrix.spectrix.dto.AuthDtos;
import com.spectrix.spectrix.model.Operator;
import com.spectrix.spectrix.repository.OperatorRepository;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Optional operator authentication service using JDK-native PBKDF2-HMAC-SHA256
 * password hashing and HS256 JWT bearer tokens (zero extra auth dependencies).
 */
@Service
public class AuthService {

    private static final int PBKDF2_ITERATIONS = 120_000;
    private static final int KEY_LENGTH_BITS = 256;
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final OperatorRepository operatorRepository;
    private final VisionNProperties properties;
    private final ObjectMapper objectMapper;
    private final SecureRandom random = new SecureRandom();

    public AuthService(
            OperatorRepository operatorRepository,
            VisionNProperties properties,
            ObjectMapper objectMapper) {
        this.operatorRepository = operatorRepository;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public AuthDtos.OperatorResponse register(AuthDtos.OperatorRegisterRequest request) {
        String email = request.email().toLowerCase(Locale.ROOT).trim();
        if (operatorRepository.existsByUsernameOrEmail(request.username(), email)) {
            throw new ApiExceptions.ConflictException(
                    "An operator with that username or email already exists.");
        }
        Operator operator = new Operator();
        operator.setUsername(request.username());
        operator.setFullName(request.fullName());
        operator.setEmail(email);
        operator.setPasswordHash(hashPassword(request.password()));
        return toResponse(operatorRepository.save(operator));
    }

    @Transactional(readOnly = true)
    public AuthDtos.TokenResponse login(AuthDtos.OperatorLoginRequest request) {
        Operator operator = operatorRepository
                .findByUsername(request.username())
                .orElseThrow(() -> new ApiExceptions.UnauthorizedException("Invalid username or password."));
        if (!operator.isActive() || !verifyPassword(request.password(), operator.getPasswordHash())) {
            throw new ApiExceptions.UnauthorizedException("Invalid username or password.");
        }
        int expiresMinutes = properties.getAuth().getJwtExpireMinutes();
        String token = createToken(operator, expiresMinutes);
        return new AuthDtos.TokenResponse(token, "bearer", expiresMinutes, toResponse(operator));
    }

    @Transactional(readOnly = true)
    public Operator resolveOptional(String authHeader) {
        if (authHeader == null || authHeader.isBlank()) {
            if (properties.getAuth().isRequired()) {
                throw new ApiExceptions.UnauthorizedException(
                        "Authentication required. Provide a valid Authorization: Bearer <token> header.");
            }
            return null;
        }
        return resolveRequired(authHeader);
    }

    @Transactional(readOnly = true)
    public Operator resolveRequired(String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            throw new ApiExceptions.UnauthorizedException("Missing Authorization Bearer token.");
        }
        String token = authHeader.substring("Bearer ".length()).trim();
        Map<String, Object> claims = verifyAndParseToken(token);
        Long operatorId = Long.parseLong(String.valueOf(claims.get("sub")));
        Operator operator = operatorRepository
                .findById(operatorId)
                .orElseThrow(() -> new ApiExceptions.UnauthorizedException("Operator account not found."));
        if (!operator.isActive()) {
            throw new ApiExceptions.UnauthorizedException("Operator account is inactive.");
        }
        return operator;
    }

    public AuthDtos.OperatorResponse toResponse(Operator operator) {
        return new AuthDtos.OperatorResponse(
                operator.getId(),
                operator.getUsername(),
                operator.getFullName(),
                operator.getEmail(),
                operator.getRole(),
                operator.isActive(),
                operator.getCreatedAt());
    }

    private String hashPassword(String password) {
        byte[] salt = new byte[16];
        random.nextBytes(salt);
        byte[] hash = pbkdf2(password, salt, PBKDF2_ITERATIONS);
        return PBKDF2_ITERATIONS
                + ":"
                + Base64.getEncoder().encodeToString(salt)
                + ":"
                + Base64.getEncoder().encodeToString(hash);
    }

    private boolean verifyPassword(String password, String stored) {
        try {
            String[] parts = stored.split(":");
            int iterations = Integer.parseInt(parts[0]);
            byte[] salt = Base64.getDecoder().decode(parts[1]);
            byte[] expected = Base64.getDecoder().decode(parts[2]);
            byte[] actual = pbkdf2(password, salt, iterations);
            return MessageDigest.isEqual(expected, actual);
        } catch (Exception e) {
            return false;
        }
    }

    private static byte[] pbkdf2(String password, byte[] salt, int iterations) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, KEY_LENGTH_BITS);
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return skf.generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Password hashing failed.", e);
        }
    }

    private String createToken(Operator operator, int expiresMinutes) {
        Base64.Encoder enc = Base64.getUrlEncoder().withoutPadding();
        long nowSec = Instant.now().getEpochSecond();
        long expSec = nowSec + (expiresMinutes * 60L);

        Map<String, Object> header = Map.of("alg", "HS256", "typ", "JWT");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sub", String.valueOf(operator.getId()));
        payload.put("username", operator.getUsername());
        payload.put("role", operator.getRole());
        payload.put("iat", nowSec);
        payload.put("exp", expSec);

        String headerB64 = enc.encodeToString(objectMapper.writeValueAsString(header).getBytes(StandardCharsets.UTF_8));
        String payloadB64 = enc.encodeToString(objectMapper.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8));
        String signingInput = headerB64 + "." + payloadB64;
        String signatureB64 = enc.encodeToString(hmacSha256(signingInput));
        return signingInput + "." + signatureB64;
    }

    private Map<String, Object> verifyAndParseToken(String token) {
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            throw new ApiExceptions.UnauthorizedException("Malformed bearer token.");
        }
        String signingInput = parts[0] + "." + parts[1];
        byte[] expectedSig = hmacSha256(signingInput);
        byte[] actualSig;
        try {
            actualSig = Base64.getUrlDecoder().decode(parts[2]);
        } catch (IllegalArgumentException e) {
            throw new ApiExceptions.UnauthorizedException("Invalid bearer token signature encoding.");
        }
        if (!MessageDigest.isEqual(expectedSig, actualSig)) {
            throw new ApiExceptions.UnauthorizedException("Invalid bearer token signature.");
        }

        String payloadJson = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        Map<String, Object> claims = objectMapper.readValue(payloadJson, MAP_TYPE);
        long exp = Long.parseLong(String.valueOf(claims.get("exp")));
        if (Instant.now().getEpochSecond() >= exp) {
            throw new ApiExceptions.UnauthorizedException("Bearer token has expired.");
        }
        return claims;
    }

    private byte[] hmacSha256(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            byte[] keyBytes = properties.getAuth().getJwtSecret().getBytes(StandardCharsets.UTF_8);
            mac.init(new SecretKeySpec(keyBytes, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("JWT HMAC signing failed.", e);
        }
    }
}
