package com.batchbeam.api.me.dto;

import com.batchbeam.common.account.plan.PlanFeature;

import java.util.List;

public record MeResponse(
        String email,
        String plan,
        String connectionName,
        String projectName,
        List<PlanFeature> features,
        boolean feedbackEnabled,
        String analyticsId
) {}
