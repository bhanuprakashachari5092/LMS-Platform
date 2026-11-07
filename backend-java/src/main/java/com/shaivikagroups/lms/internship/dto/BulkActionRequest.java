package com.shaivikagroups.lms.internship.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public record BulkActionRequest(
        @NotBlank String action,
        @NotEmpty List<String> ids
) {}

