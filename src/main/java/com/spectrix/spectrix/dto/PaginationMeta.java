package com.spectrix.spectrix.dto;

/** Pagination metadata for list endpoints. */
public record PaginationMeta(long total, int limit, int offset) {}
