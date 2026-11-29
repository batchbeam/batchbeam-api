package com.batchbeam.api.audience;

import com.batchbeam.api.account.plan.PlanFacade;
import com.batchbeam.api.audience.dto.AudienceListResponse;
import com.batchbeam.api.campaign.filter.dto.FilterRequest;
import com.batchbeam.common.account.Account;
import com.batchbeam.common.account.AccountRepository;
import com.batchbeam.api.common.exceptions.AccountNotFoundException;
import jakarta.validation.constraints.Max;
import lombok.RequiredArgsConstructor;
import org.hibernate.query.SortDirection;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/audience")
@RequiredArgsConstructor
public class AudienceController {

    private final AudienceService audienceService;
    private final AccountRepository accountRepository;

    @PostMapping("/list")
    public ResponseEntity<AudienceListResponse> listAudience(
            @AuthenticationPrincipal UUID accountId,
            @RequestParam(required = false) Optional<String> cursor,
            @RequestParam(defaultValue = "50") @Max(100) int limit,
            @RequestParam(defaultValue = "created_at") String sortKey,
            @RequestParam(defaultValue = "DESCENDING") SortDirection sortDirection,
            @RequestParam(defaultValue = "AND") String filterRootLogic,
            @RequestBody List<FilterRequest> filters) {

        Account account = accountRepository.findById(accountId)
                .orElseThrow(AccountNotFoundException::new);

        return ResponseEntity.ok(audienceService.list(account, cursor, limit, filters, filterRootLogic, sortKey, sortDirection));
    }
}
