package com.batchbeam.api.onboarding.dto;

import com.batchbeam.api.onboarding.OnboardingStep;

public record OnboardingStatusResponse(
        OnboardingStep step,
        RecapData recapData
        ) {
    public OnboardingStatusResponse(OnboardingStep step) {
        this(step, RecapData.empty());
    }
}

