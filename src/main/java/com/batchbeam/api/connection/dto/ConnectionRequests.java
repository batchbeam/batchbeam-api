package com.batchbeam.api.connection.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;


public class ConnectionRequests {
    public record UpdateProjectRequest(@NotBlank String projectRef) {}
    public record UpdateTableRequest(
            @NotBlank String userTableSchema,
            @NotBlank String userTableName,
            @NotBlank String userIdColumn) {}
    public record UpdateColumnsRequest(@NotNull List<String> columnNames) {}
    public record UpdateEmailTableRequest(
            String emailTableSchema,
            String emailTableName,
            String emailColumn) {}
}