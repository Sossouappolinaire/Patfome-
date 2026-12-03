package bj.formation;

import android.content.Context;
import android.content.SharedPreferences;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Accès payant : l'état « payé » vient du serveur (fonction formation-pay), l'appareil n'en garde qu'une copie. */
final class Paiement {

    interface Callback {
        void onSuccess(JSONObject data);
        void onError(String message);
    }

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final String PREFS = "formation_acces";

    private Paiement() {}

    /** Copie locale : permet d'ouvrir les cours sans réseau une fois le paiement confirmé par le serveur. */
    static boolean estPaye(Context context) {
        SupabaseSession session = AuthStore.currentSession(context);
        if (session == null) return false;
        return prefs(context).getBoolean("paye_" + session.userId, false);
    }

    static void memoriser(Context context, boolean paye) {
        SupabaseSession session = AuthStore.currentSession(context);
        if (session == null) return;
        prefs(context).edit().putBoolean("paye_" + session.userId, paye).apply();
    }

    /** Copie locale du rôle administrateur (le serveur revérifie à chaque appel de l'espace admin). */
    static boolean estAdmin(Context context) {
        SupabaseSession session = AuthStore.currentSession(context);
        if (session == null) return false;
        return prefs(context).getBoolean("admin_" + session.userId, false);
    }

    static void memoriserAdmin(Context context, boolean admin) {
        SupabaseSession session = AuthStore.currentSession(context);
        if (session == null) return;
        prefs(context).edit().putBoolean("admin_" + session.userId, admin).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static void appeler(Context context, JSONObject body, Callback callback) {
        final Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            try {
                SupabaseSession session = AuthStore.currentSession(app);
                if (session == null) throw new IOException("Session expirée : reconnectez-vous.");
                if (session.needsRefresh()) {
                    session = SupabaseAuthClient.refreshSession(session);
                    AuthStore.updateSession(app, session);
                }
                JSONObject reponse = post(session, body);
                if (!reponse.optBoolean("ok", false)) {
                    throw new IOException(reponse.optString("error", "Erreur de paiement."));
                }
                JSONObject data = reponse.optJSONObject("data");
                if (data == null) data = new JSONObject();
                final JSONObject result = data;
                MAIN.post(() -> callback.onSuccess(result));
            } catch (Exception e) {
                String msg = e instanceof IOException && e.getMessage() != null && !e.getMessage().isEmpty()
                        && !(e instanceof java.net.UnknownHostException)
                        && !(e instanceof java.net.SocketTimeoutException)
                        ? e.getMessage()
                        : "Connexion impossible. Vérifiez votre réseau et réessayez.";
                MAIN.post(() -> callback.onError(msg));
            }
        });
    }

    private static JSONObject post(SupabaseSession session, JSONObject body) throws Exception {
        String base = BuildConfig.SUPABASE_URL == null ? "" : BuildConfig.SUPABASE_URL.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        String key = BuildConfig.SUPABASE_PUBLISHABLE_KEY == null ? "" : BuildConfig.SUPABASE_PUBLISHABLE_KEY.trim();
        if (!base.startsWith("https://") || key.isEmpty()) throw new IOException("Supabase n'est pas configuré.");
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(base + "/functions/v1/formation-pay").openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(15_000);
            c.setReadTimeout(70_000); // le premier appel peut réveiller le relais de paiement
            c.setDoOutput(true);
            c.setUseCaches(false);
            c.setRequestProperty("apikey", key);
            c.setRequestProperty("Authorization", "Bearer " + session.accessToken);
            c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(payload.length);
            try (OutputStream out = c.getOutputStream()) { out.write(payload); }
            int status = c.getResponseCode();
            InputStream in = status >= 200 && status < 300 ? c.getInputStream() : c.getErrorStream();
            StringBuilder sb = new StringBuilder();
            if (in != null) {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                }
            }
            if (sb.length() == 0) throw new IOException("Réponse vide du serveur (HTTP " + status + ").");
            try {
                return new JSONObject(sb.toString());
            } catch (Exception e) {
                throw new IOException("Réponse inattendue du serveur (HTTP " + status + ").");
            }
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
