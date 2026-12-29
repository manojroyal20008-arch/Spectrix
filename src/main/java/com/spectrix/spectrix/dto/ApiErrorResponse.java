package com.spectrix.spectrix.dto;

/** Standardized error envelope returned for all 4xx/5xx API responses. */
public record ApiErrorResponse(boolean success, ErrorDetail error) {

    public record ErrorDetail(String code, String message, Object details) {}

    public static ApiErrorResponse of(String code, String message, Object details) {
        return new ApiErrorResponse(false, new ErrorDetail(code, message, details));
    }
}
