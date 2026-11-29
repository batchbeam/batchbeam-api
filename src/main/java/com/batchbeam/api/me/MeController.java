package com.batchbeam.api.me;

import com.batchbeam.api.account.AccountService;
import com.batchbeam.api.account.metrics.AccountMetricsService;
import com.batchbeam.api.account.metrics.dto.AccountMetricsResponse;
import com.batchbeam.api.common.exceptions.AccountNotFoundException;
import com.batchbeam.api.config.FeedbackProperties;
import com.batchbeam.api.connection.ConnectionNameService;
import com.batchbeam.api.me.dto.MeResponse;
import com.batchbeam.common.account.Account;
import com.batchbeam.common.account.AccountRepository;
import com.batchbeam.common.account.plan.PlanFeature;
import com.batchbeam.common.connection.Connection;
import com.batchbeam.common.connection.ConnectionRepository;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Tag(name = "me")
@RestController
@RequestMapping("/api/v1/me")
@RequiredArgsConstructor
public class MeController {
    private final ConnectionRepository connectionRepository;
    private final AccountRepository accountRepository;
    private final ConnectionNameService connectionNameService;
    private final AccountMetricsService accountMetricsService;
    private final AccountService accountService;
    private final FeedbackProperties feedbackProperties;

    @Value("${app.e2e-account-ids:}")
    private Set<UUID> e2eAccountIds;

    @GetMapping
    public ResponseEntity<MeResponse> getMe(@AuthenticationPrincipal UUID accountId) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(AccountNotFoundException::new);

        Connection connection = connectionRepository.findByAccountId(accountId)
                .orElse(null);

        List<PlanFeature> features = Arrays.stream(PlanFeature.values())
                .filter(f -> account.effectivePlan().strategy().has(f))
                .toList();

        return ResponseEntity.ok(new MeResponse(
                account.getEmail(),
                account.getPlan().name(),
                connection != null ? connection.getProjectRef() : null,
                connection != null ? connectionNameService.projectNameOf(accountId, connection) : null,
                features,
                feedbackProperties.enabled(),
                e2eAccountIds.contains(accountId) ? null : accountId.toString()
        ));
    }

    @GetMapping("/metrics")
    public ResponseEntity<AccountMetricsResponse> getMetrics(@AuthenticationPrincipal UUID accountId) {
        return ResponseEntity.ok(accountMetricsService.getMetrics(accountId));
    }

    @DeleteMapping
    public ResponseEntity<Void> deleteMe(@AuthenticationPrincipal UUID accountId) {
        accountService.deleteAccount(accountId);
        return ResponseEntity.noContent().build();
    }
}
