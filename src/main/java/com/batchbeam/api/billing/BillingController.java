package com.batchbeam.api.billing;

import com.batchbeam.api.billing.dto.SubscriptionResponse;
import com.batchbeam.api.config.OriginValidator;
import com.batchbeam.common.account.Account;
import com.batchbeam.common.account.AccountRepository;
import com.stripe.exception.StripeException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.UUID;

@Tag(name = "billing")
@RestController
@RequestMapping("/api/v1/billing")
@RequiredArgsConstructor
public class BillingController {

    private final BillingService billingService;
    private final AccountRepository accountRepository;
    private final OriginValidator originValidator;
    private static final String ACCOUNT_NOT_FOUND = "Account not found";

    @PostMapping("/checkout")
    public ResponseEntity<Map<String, String>> createCheckoutSession(
            @AuthenticationPrincipal UUID accountId,
            @RequestParam(defaultValue = "false") boolean yearly,
            @RequestParam String redirectOrigin) throws StripeException {

        originValidator.validate(redirectOrigin);
        String url = billingService.createCheckoutSession(accountId, yearly, redirectOrigin);
        return ResponseEntity.ok(Map.of("url", url));
    }

    @GetMapping("/subscription")
    public ResponseEntity<SubscriptionResponse> getSubscription(
            @AuthenticationPrincipal UUID accountId) {

        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, ACCOUNT_NOT_FOUND));

        try {
            return ResponseEntity.ok(billingService.getSubscription(account));
        } catch (StripeException _) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Failed to fetch subscription from Stripe");
        }
    }

    @PostMapping("/portal")
    public ResponseEntity<Map<String, String>> createPortalSession(
            @AuthenticationPrincipal UUID accountId,
            @RequestParam String redirectOrigin) throws StripeException {

        originValidator.validate(redirectOrigin);
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, ACCOUNT_NOT_FOUND));

        if (account.getStripeCustomerId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No Stripe customer found — upgrade first");
        }

        String url = billingService.createPortalSession(account.getStripeCustomerId(), redirectOrigin);
        return ResponseEntity.ok(Map.of("url", url));
    }
}
