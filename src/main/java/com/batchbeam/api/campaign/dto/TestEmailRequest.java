package com.batchbeam.api.campaign.dto;

import java.util.Map;

public record TestEmailRequest(Map<String, String> variables) {}
