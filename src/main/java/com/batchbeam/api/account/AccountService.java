package com.batchbeam.api.account;

import com.batchbeam.api.campaign.CampaignInProgressValidator;
import com.batchbeam.api.billing.BillingService;
import com.batchbeam.api.common.SecurityUtil;
import com.batchbeam.api.common.exceptions.AccountNotFoundException;
import com.batchbeam.api.common.exceptions.EmailAlreadyTakenException;
import com.batchbeam.common.account.Account;
import com.batchbeam.common.account.AccountRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AccountService {
    private final AccountRepository accountRepository;
    private final BillingService billingService;
    private final CampaignInProgressValidator campaignInProgressValidator;

    @Transactional
    public void deleteAccount(UUID accountId) {
        campaignInProgressValidator.validateNoneInProgress(accountId);
        Account account = accountRepository.findById(accountId)
                .orElseThrow(AccountNotFoundException::new);

        billingService.cancelSubscriptionsForCustomer(account.getStripeCustomerId());
        accountRepository.delete(account);
    }

    /** Moves the account to the Supabase org owner's email, unless another account already uses it. */
    @Transactional
    public void updateOwnerEmail(UUID accountId, String email) {
        accountRepository.findByEmail(email).ifPresent(existing -> {
            if (!existing.getId().equals(accountId)) {
                throw new EmailAlreadyTakenException();
            }
        });
        accountRepository.updateEmail(accountId, email);
    }
}
