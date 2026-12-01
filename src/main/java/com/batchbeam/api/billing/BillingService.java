package com.batchbeam.api.billing;

import com.batchbeam.api.billing.dto.SubscriptionResponse;
import com.batchbeam.api.config.StripeProperties;
import com.batchbeam.common.account.Account;
import com.stripe.Stripe;
import com.stripe.exception.StripeException;
import com.stripe.model.Subscription;
import com.stripe.model.SubscriptionCollection;
import com.stripe.model.checkout.Session;
import com.stripe.param.SubscriptionListParams;
import com.stripe.param.checkout.SessionCreateParams;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class BillingService {
    private final StripeProperties stripeProperties;

    public String createCheckoutSession(UUID accountId, boolean yearly, String redirectOrigin) throws StripeException {
        String priceId = yearly ? stripeProperties.yearlyPriceId() : stripeProperties.monthlyPriceId();

        SessionCreateParams.Builder builder =
                SessionCreateParams.builder()
                        .setMode(SessionCreateParams.Mode.SUBSCRIPTION)
                        .setSuccessUrl(redirectOrigin + "/billing/success")
                        .setCancelUrl(redirectOrigin + "/billing/cancel")
                        .putMetadata("accountId", accountId.toString())
                        .putMetadata("plan", "starter")
                        .addLineItem(SessionCreateParams.LineItem.builder()
                                .setPrice(priceId)
                                .setQuantity(1L)
                                .build());

        if (stripeProperties.managedPaymentsEnabled()) {
            builder.setManagedPayments(SessionCreateParams.ManagedPayments.builder()
                    .setEnabled(true)
                    .build());
        }

        return Session.create(builder.build()).getUrl();
    }

    public String createPortalSession(String stripeCustomerId, String redirectOrigin) throws StripeException {
        com.stripe.param.billingportal.SessionCreateParams params =
                com.stripe.param.billingportal.SessionCreateParams.builder()
                        .setCustomer(stripeCustomerId)
                        .setReturnUrl(redirectOrigin + "/billing?from=portal")
                        .build();

        return com.stripe.model.billingportal.Session.create(params).getUrl();
    }

    public void cancelSubscriptionsForCustomer(String stripeCustomerId) {
        if (stripeCustomerId == null) return;
        try {
            SubscriptionCollection subscriptions = Subscription.list(
                    SubscriptionListParams.builder()
                            .setCustomer(stripeCustomerId)
                            .setStatus(SubscriptionListParams.Status.ACTIVE)
                            .build());
            for (Subscription sub : subscriptions.getData()) {
                sub.cancel();
            }
        } catch (Exception e) {
            log.warn("Failed to cancel Stripe subscriptions for customer {}: {}", stripeCustomerId, e.getMessage());
        }
    }

    public SubscriptionResponse getSubscription(Account account) throws StripeException {
        if (account.getStripeCustomerId() == null) {
            return new SubscriptionResponse(null, false);
        }
        SubscriptionListParams params = SubscriptionListParams.builder()
                .setCustomer(account.getStripeCustomerId())
                .setLimit(1L)
                .build();
        List<Subscription> subs = Subscription.list(params).getData();
        if (subs.isEmpty()) {
            return new SubscriptionResponse(null, false);
        }
        Subscription sub = subs.getFirst();
        OffsetDateTime periodEnd = sub.getCancelAt() != null
                ? OffsetDateTime.ofInstant(Instant.ofEpochSecond(sub.getCancelAt()), ZoneOffset.UTC)
                : null;
        return new SubscriptionResponse(periodEnd, Boolean.TRUE.equals(sub.getCancelAtPeriodEnd()));
    }
}
