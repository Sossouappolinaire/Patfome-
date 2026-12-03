package bj.formation;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Les deux projets reçoivent les mêmes inscriptions : à l'inscription (ou à la première connexion) dans Patfome,
 * le même compte (même e-mail, même mot de passe) est aussi créé dans le projet Ps-main (Kouamépay).
 * L'URL et la clé « anon » de Ps-main sont publiques (celles de Config.java de Ps-main).
 * Meilleur effort : une erreur ici n'empêche jamais l'élève d'utiliser Patfome.
 */
final class PsMirror {

    private static final String URL_PS = "https://nswbnehddpjankmcymsg.supabase.co";
    private static final String ANON_PS =
            "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Im5zd2JuZWhkZHBqYW5rbWN5bXNnIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTQ5NDc3NDYsImV4cCI6MjExMDUyMzc0Nn0.ixDse9h_4RqRVz2sYWVxTe1RN-15umsqPytTWixz_9o";
    private static final String PREFS = "ps_miroir";

    private PsMirror() {}

    static void inscrire(Context context, String email, String motDePasse, String nom, String prenom) {
        // Patfome utilise désormais la même base que Ps-main : le compte existe déjà, rien à recopier.
        if (true) return;
        final Context app = context.getApplicationContext();
        final String adresse = email == null ? "" : email.trim().toLowerCase();
        if (adresse.isEmpty() || motDePasse == null || motDePasse.isEmpty()) return;
        final SharedPreferences prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (prefs.getBoolean("ok_" + adresse, false)) return;
        new Thread(() -> {
            HttpURLConnection c = null;
            try {
                JSONObject data = new JSONObject().put("first_name", prenom == null ? "" : prenom).put("last_name", nom == null ? "" : nom);
                JSONObject body = new JSONObject().put("email", adresse).put("password", motDePasse).put("data", data);
                c = (HttpURLConnection) new URL(URL_PS + "/auth/v1/signup").openConnection();
                c.setRequestMethod("POST");
                c.setConnectTimeout(15_000);
                c.setReadTimeout(20_000);
                c.setDoOutput(true);
                c.setRequestProperty("apikey", ANON_PS);
                c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
                c.setFixedLengthStreamingMode(payload.length);
                try (OutputStream out = c.getOutputStream()) { out.write(payload); }
                int status = c.getResponseCode();
                // 200 = compte créé ; 4xx « déjà inscrit » = déjà présent : dans les deux cas on ne réessaie plus.
                if (status == 200 || status == 400 || status == 422) prefs.edit().putBoolean("ok_" + adresse, true).apply();
            } catch (Exception ignored) {
                // réessayé à la prochaine connexion
            } finally {
                if (c != null) c.disconnect();
            }
        }).start();
    }
}
