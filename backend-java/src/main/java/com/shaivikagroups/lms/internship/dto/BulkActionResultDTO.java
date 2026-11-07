package com.shaivikagroups.lms.internship.dto;

import java.util.List;

public record BulkActionResultDTO(
        String action,
        int processedCount,
        List<String> processedIds,
        List<String> failedIds,
        String message
) {}

