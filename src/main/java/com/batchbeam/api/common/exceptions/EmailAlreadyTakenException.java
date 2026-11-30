package com.batchbeam.api.common.exceptions;

public class EmailAlreadyTakenException extends RuntimeException {
    public EmailAlreadyTakenException() {
        super("This Supabase account is already linked to another Batchbeam account");
    }

    public EmailAlreadyTakenException(String message) {
        super(message);
    }
}
