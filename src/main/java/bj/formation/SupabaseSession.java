package bj.formation;

/** Authenticated Supabase session returned by email OTP verification. */
final class SupabaseSession {

    final String userId;
    final String email;
    final String accessToken;
    final String refreshToken;
    final long expiresAt;

    SupabaseSession(String userId, String email, String accessToken,
                    String refreshToken, long expiresAt) {
        this.userId = userId == null ? "" : userId.trim();
        this.email = email == null ? "" : email.trim();
        this.accessToken = accessToken == null ? "" : accessToken;
        this.refreshToken = refreshToken == null ? "" : refreshToken;
        this.expiresAt = expiresAt;
    }

    boolean isComplete() {
        return !userId.isEmpty() && !email.isEmpty()
                && !accessToken.isEmpty() && !refreshToken.isEmpty();
    }

    boolean needsRefresh() {
        return expiresAt <= System.currentTimeMillis() + 60_000L;
    }
}
