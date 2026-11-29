package com.batchbeam.api.oauth.dto;

public record SelectProjectRequest( String projectRef,
                                    String partialSessionToken) {
}
