package com.broadcastmail.api.account.plan;

import com.broadcastmail.api.campaign.filter.dto.FilterRequest;
import com.broadcastmail.api.common.exceptions.PlanFeatureException;
import com.broadcastmail.common.account.Account;
import com.broadcastmail.common.account.plan.Plan;
import com.broadcastmail.common.account.plan.PlanFeature;
import com.broadcastmail.common.account.plan.PlanLimitExceededException;
import com.broadcastmail.common.campaign.filter.FilterOperator;
import com.broadcastmail.common.campaign.filter.FilterSource;
import com.broadcastmail.common.usage.RecipientUsageRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PlanFacadeTest {

    @Mock
    private RecipientUsageRepository recipientUsageRepository;

    @InjectMocks
    private PlanFacade planFacade;

    private Account freeAccount() {
        return Account.builder()
                .id(UUID.randomUUID())
                .plan(Plan.FREE)
                .stripeSubscriptionStatus(null)
                .build();
    }

    private Account proAccount() {
        return Account.builder()
                .id(UUID.randomUUID())
                .plan(Plan.STARTER)
                .stripeSubscriptionStatus("active")
                .build();
    }

    @Test
    void shouldThrowWhenFeatureNotAvailableOnFreePlan() {
        Account account = freeAccount();

        assertThatThrownBy(() -> planFacade.enforceFeature(account, PlanFeature.SCHEDULING))
                .isInstanceOf(PlanFeatureException.class);
    }

    @Test
    void shouldNotThrowWhenFeatureAvailableOnProPlan() {
        Account account = proAccount();

        assertThatNoException().isThrownBy(() ->
                planFacade.enforceFeature(account, PlanFeature.SCHEDULING));
    }

    @Test
    void shouldThrowWhenProPlanButSubscriptionInactive() {
        Account account = proAccount();
        account.setStripeSubscriptionStatus("canceled");

        assertThatThrownBy(() -> planFacade.enforceFeature(account, PlanFeature.SCHEDULING))
                .isInstanceOf(PlanFeatureException.class);
    }

    @Test
    void shouldThrowOnFilterGroupsWhenStarterSubscriptionLapsed() {
        // Given
        Account account = proAccount();
        account.setStripeSubscriptionStatus("canceled");
        List<FilterRequest> filters = List.of(
                new FilterRequest("plan", FilterOperator.EQ, "free", FilterSource.PROFILE_TABLE, null, 0, "AND", null));

        // When / Then
        assertThatThrownBy(() -> planFacade.enforceFilterShape(account, filters))
                .isInstanceOf(PlanFeatureException.class);
    }

    @Test
    void shouldThrowWhenRecipientLimitExceeded() {
        Account account = freeAccount();
        when(recipientUsageRepository.countSince(eq(account.getId()), any()))
                .thenReturn(490L);

        assertThatThrownBy(() -> planFacade.enforceRecipientLimit(account, 20))
                .isInstanceOf(PlanLimitExceededException.class);
    }

    @Test
    void shouldNotThrowWhenRecipientLimitNotExceeded() {
        Account account = freeAccount();
        when(recipientUsageRepository.countSince(eq(account.getId()), any()))
                .thenReturn(100L);

        assertThatNoException().isThrownBy(() ->
                planFacade.enforceRecipientLimit(account, 20));
    }

    @Test
    void shouldNotEnforceRecipientLimitForActivePro() {
        Account account = proAccount();
        when(recipientUsageRepository.countSince(eq(account.getId()), any()))
                .thenReturn(0L);

        assertThatNoException().isThrownBy(() ->
                planFacade.enforceRecipientLimit(account, 1));

        verify(recipientUsageRepository).countSince(eq(account.getId()), any());
    }
}
