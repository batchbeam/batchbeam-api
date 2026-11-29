package com.batchbeam.api.emailprovider.dto;

public record EmailProviderInfoResponse(
        String fromAddress,
        String fromName,
        String keyTail
) {}
