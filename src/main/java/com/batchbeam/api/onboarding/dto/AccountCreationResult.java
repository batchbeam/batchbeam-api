package com.batchbeam.api.onboarding.dto;

import java.util.UUID;

public record AccountCreationResult(String sessionToken, UUID accountId) {}