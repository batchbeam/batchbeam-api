package com.batchbeam.api.oauth;

import com.batchbeam.api.common.exceptions.InvalidOnboardingSessionException;
import com.batchbeam.api.onboarding.OnboardingSession;
import com.batchbeam.api.onboarding.PartialOnboardingSession;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.Set;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import java.util.concurrent.TimeUnit;

@Component
public class OAuthSessionStore {

    private final Cache<String, OnboardingSession> sessions =
            Caffeine.newBuilder().expireAfterWrite(30, TimeUnit.MINUTES).maximumSize(10_000).build();

    private final Cache<String, PartialOnboardingSession> partialSessions =
            Caffeine.newBuilder().expireAfterWrite(30, TimeUnit.MINUTES).maximumSize(10_000).build();

    public String create(OnboardingSession session) {
        String token = UUID.randomUUID().toString().replace("-", "");
        sessions.put(token, session);
        return token;
    }

    public OnboardingSession get(String token) {
        if (token == null || token.isBlank()) {
            throw new InvalidOnboardingSessionException();
        }
        OnboardingSession session = sessions.getIfPresent(token);
        if (session == null || Instant.now().isAfter(session.getExpiresAt())) {
            throw new InvalidOnboardingSessionException();
        }
        return session;
    }

    public void updateSession(String token, OnboardingSession updated) {
        sessions.put(token, updated);
    }

    public Set<String> readerRolesOn(String projectRef) {
        return sessions.asMap().values().stream()
                .filter(s -> s.hasReader() && projectRef.equals(s.getProjectRef()))
                .map(OnboardingSession::getDbRole)
                .collect(Collectors.toSet());
    }

    public void invalidate(String token) {
        sessions.invalidate(token);
    }

    public String createPartial(PartialOnboardingSession session) {
        String token = UUID.randomUUID().toString().replace("-", "");
        partialSessions.put(token, session);
        return token;
    }

    public PartialOnboardingSession getPartial(String token) {
        if (token == null || token.isBlank()) {
            throw new InvalidOnboardingSessionException();
        }
        PartialOnboardingSession session = partialSessions.getIfPresent(token);
        if (session == null || Instant.now().isAfter(session.expiresAt())) {
            throw new InvalidOnboardingSessionException();
        }
        return session;
    }

    public void invalidatePartial(String token) {
        partialSessions.invalidate(token);
    }
}