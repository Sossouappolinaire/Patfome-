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

    /** Envoie un code numérique par e-mail. create_user permet aussi de migrer un compte local ancien. */
    static void sendEmailOtp(String email, boolean createUser, Callback<Void> callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("email", email == null ? "" : email.trim());
            body.put("create_user", createUser);
        } catch (Exception e) {
            postError(callback, "Impossible de préparer la demande d'envoi.");
            return;
        }
        execute("/otp", body, response -> null, callback);
    }

    /** Vérifie le code OTP et retourne uniquement l'adresse confirmée à l'écran appelant. */
    static void verifyEmailOtp(String email, String token, Callback<String> callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("type", "email");
            body.put("email", email == null ? "" : email.trim());
            body.put("token", token == null ? "" : token.trim());
        } catch (Exception e) {
            postError(callback, "Impossible de préparer la vérification.");
            return;
        }
        execute("/verify", body, response -> {
            JSONObject user = response.optJSONObject("user");
            String verifiedEmail = user == null ? "" : user.optString("email", "");
            if (verifiedEmail.trim().isEmpty()) verifiedEmail = email == null ? "" : email.trim();
            if (!normalize(verifiedEmail).equals(normalize(email))) {
                throw new IOException("L'adresse confirmée ne correspond pas à la demande.");
            }
            return verifiedEmail;
        }, callback);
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
                    "Supabase n'est pas configuré. Renseignez SUPABASE_URL et SUPABASE_PUBLISHABLE_KEY dans local.properties.");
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
            return "Trop de demandes de code. Patientez une minute avant de réessayer.";
        }
        if (lower.contains("already registered") || lower.contains("already been registered")) {
            return "Cette adresse possède déjà un compte. Connectez-vous avec votre PIN.";
        }
        if (lower.contains("otp_expired") || lower.contains("expired")
                || lower.contains("invalid token") || lower.contains("invalid otp")) {
            return "Le code est incorrect ou expiré. Demandez un nouveau code.";
        }
        if (lower.contains("user not found") || lower.contains("invalid login credentials")) {
            return "Aucun compte ne correspond à cette adresse. Inscrivez-vous d'abord.";
        }
        return "Supabase a refusé la demande (HTTP " + status
                + "). Vérifiez l'adresse et la configuration du projet.";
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
