package bj.formation;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Client minimal de l'API Supabase Auth, sans SDK ni secret côté application. */
final class SupabaseAuthClient {

    interface Callback<T> {
        void onSuccess(T value);
        void onError(String message);
    }

    private interface Parser<T> {
        T parse(JSONObject response) throws Exception;
    }

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 20_000;

    private SupabaseAuthClient() {}

    /** Crée le compte e-mail + mot de passe et retourne la session (la confirmation e-mail doit être désactivée côté Supabase). */
    static void signUp(String email, String password, Callback<SupabaseSession> callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("email", email == null ? "" : email.trim());
            body.put("password", password == null ? "" : password);
        } catch (Exception e) {
            postError(callback, "Impossible de préparer l'inscription.");
            return;
        }
        execute("/signup", body, response -> {
            if (response.optString("access_token", "").isEmpty()) {
                throw new AuthException(200, "Compte créé, mais le serveur exige encore la confirmation par e-mail. Contactez l'administrateur.");
            }
            return parseSession(response, email, null);
        }, callback);
    }

    /** Connecte un compte existant avec son e-mail et son mot de passe. */
    static void signIn(String email, String password, Callback<SupabaseSession> callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("email", email == null ? "" : email.trim());
            body.put("password", password == null ? "" : password);
        } catch (Exception e) {
            postError(callback, "Impossible de préparer la connexion.");
            return;
        }
        execute("/token?grant_type=password", body, response -> parseSession(response, email, null), callback);
    }

    /** Renouvelle un jeton d'accès expiré sans demander un nouvel OTP. */
    static SupabaseSession refreshSession(SupabaseSession previous) throws Exception {
        if (previous == null || previous.refreshToken.isEmpty()) {
            throw new IOException("Aucune session Supabase à renouveler.");
        }
        JSONObject body = new JSONObject();
        body.put("refresh_token", previous.refreshToken);
        JSONObject response = post("/token?grant_type=refresh_token", body);
        return parseSession(response, previous.email, previous);
    }

    private static SupabaseSession parseSession(JSONObject response, String expectedEmail,
                                                SupabaseSession previous) throws Exception {
        JSONObject user = response.optJSONObject("user");
        String email = user == null ? "" : user.optString("email", "");
        String userId = user == null ? "" : user.optString("id", "");
        if (email.trim().isEmpty() && previous != null) email = previous.email;
        if (userId.trim().isEmpty() && previous != null) userId = previous.userId;
        if (email.trim().isEmpty()) email = expectedEmail == null ? "" : expectedEmail.trim();
        if (!normalize(email).equals(normalize(expectedEmail))) {
            throw new IOException("L'adresse confirmée ne correspond pas à la demande.");
        }

        String accessToken = response.optString("access_token", "");
        String refreshToken = response.optString("refresh_token", "");
        if (accessToken.isEmpty() && previous != null) accessToken = previous.accessToken;
        if (refreshToken.isEmpty() && previous != null) refreshToken = previous.refreshToken;
        if (userId.trim().isEmpty() || accessToken.isEmpty() || refreshToken.isEmpty()) {
            throw new IOException("Supabase n'a pas renvoyé une session complète.");
        }

        long expiresAt = response.optLong("expires_at", 0L);
        if (expiresAt > 0L && expiresAt < 10_000_000_000L) expiresAt *= 1000L;
        if (expiresAt <= 0L) {
            long expiresIn = Math.max(60L, response.optLong("expires_in", 3600L));
            expiresAt = System.currentTimeMillis() + expiresIn * 1000L;
        }
        return new SupabaseSession(userId, email, accessToken, refreshToken, expiresAt);
    }

    private static <T> void execute(String path, JSONObject body, Parser<T> parser, Callback<T> callback) {
        EXECUTOR.execute(() -> {
            try {
                JSONObject response = post(path, body);
                T value = parser.parse(response);
                MAIN.post(() -> callback.onSuccess(value));
            } catch (Exception e) {
                String message = e instanceof AuthException || e instanceof ConfigurationException
                        ? e.getMessage()
                        : "Connexion à Supabase impossible. Vérifiez le réseau et la configuration.";
                postError(callback, message);
            }
        });
    }

    private static JSONObject post(String path, JSONObject body) throws Exception {
        String baseUrl = BuildConfig.SUPABASE_URL == null ? "" : BuildConfig.SUPABASE_URL.trim();
        String publishableKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY == null
                ? "" : BuildConfig.SUPABASE_PUBLISHABLE_KEY.trim();
        while (baseUrl.endsWith("/")) baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        if (!baseUrl.startsWith("https://") || publishableKey.isEmpty()) {
            throw new ConfigurationException(
                    "Supabase n'est pas configuré.");
        }

        HttpURLConnection connection = null;
        try {
            URL url = new URL(baseUrl + "/auth/v1" + path);
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setUseCaches(false);
            connection.setDoOutput(true);
            connection.setRequestProperty("apikey", publishableKey);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setRequestProperty("Accept", "application/json");

            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(payload.length);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(payload);
            }

            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            String responseText = readText(stream);
            JSONObject response = responseText.isEmpty() ? new JSONObject() : new JSONObject(responseText);
            if (status < 200 || status >= 300) {
                throw new AuthException(status, friendlyError(status, serverMessage(response)));
            }
            return response;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String readText(InputStream stream) throws IOException {
        if (stream == null) return "";
        StringBuilder text = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) text.append(line);
        }
        return text.toString();
    }

    private static String serverMessage(JSONObject response) {
        String[] fields = {"msg", "message", "error_description", "error"};
        for (String field : fields) {
            String value = response.optString(field, "").trim();
            if (!value.isEmpty() && !"null".equalsIgnoreCase(value)) return value;
        }
        return "";
    }

    private static String friendlyError(int status, String serverMessage) {
        String lower = serverMessage.toLowerCase(Locale.ROOT);
        if (status == 429 || lower.contains("rate limit") || lower.contains("too many requests")) {
            return "Trop de tentatives. Patientez une minute avant de réessayer.";
        }
        if (lower.contains("already registered") || lower.contains("already been registered")) {
            return "Cette adresse possède déjà un compte. Connectez-vous.";
        }
        if (lower.contains("at least") && lower.contains("character")) {
            return "Le mot de passe doit contenir au moins 6 caractères.";
        }
        if (lower.contains("email not confirmed")) {
            return "Adresse e-mail non confirmée côté serveur. Contactez l'administrateur.";
        }
        if (lower.contains("invalid login credentials") || lower.contains("user not found")) {
            return "E-mail ou mot de passe incorrect.";
        }
        if (lower.contains("signup") && lower.contains("disabled")) {
            return "Les inscriptions sont désactivées sur le serveur.";
        }
        return "Le serveur a refusé la demande (HTTP " + status + "). Vérifiez vos informations.";
    }

    private static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private static <T> void postError(Callback<T> callback, String message) {
        MAIN.post(() -> callback.onError(message));
    }

    private static final class AuthException extends IOException {
        AuthException(int status, String message) {
            super(message);
        }
    }

    private static final class ConfigurationException extends IOException {
        ConfigurationException(String message) {
            super(message);
        }
    }
}
