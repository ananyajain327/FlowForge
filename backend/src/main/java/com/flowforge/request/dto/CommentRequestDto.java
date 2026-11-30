package com.flowforge.request.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CommentRequestDto(
    @NotBlank(message = "Comment body is required")
    @Size(max = 2000, message = "Comment must not exceed 2000 characters")
    String body
) {
    public CommentRequestDto {
        body = body == null ? null : body.trim();
    }
}
