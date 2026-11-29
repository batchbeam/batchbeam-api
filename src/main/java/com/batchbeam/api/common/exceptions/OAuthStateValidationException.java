package com.batchbeam.api.common.exceptions;

public class OAuthStateValidationException extends RuntimeException {
    public OAuthStateValidationException() {
        super("Invalid or expired OAuth state parameter");
    }
}
