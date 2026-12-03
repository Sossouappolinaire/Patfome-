package bj.formation;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Enregistre le profil de l'élève dans la base (table public.formation_profils + bucket privé formation-photos)
 * et le restaure sur un nouvel appareil. Meilleur effort : une erreur réseau n'empêche jamais d'utiliser l'app,
 * la synchronisation est simplement retentée à la prochaine ouverture ou connexion.
 */
final class ProfilSync {

    private static final String TABLE = "formation_profils";
    private static final String BUCKET = "formation-photos";
    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 20_000;
    private static final int PHOTO_MAX_PX = 512;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

    private ProfilSync() {}

    /** Restaure le profil depuis la base si l'appareil n'a que des valeurs par défaut, sinon l'envoie. */
    static void sync(Context context) {
        final Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            try {
                SupabaseSession session = AuthStore.currentSession(app);
                if (session == null) return;
                if (session.needsRefresh()) {
                    session = SupabaseAuthClient.refreshSession(session);
                    AuthStore.updateSession(app, session);
                }
                try {
                    syncOnce(app, session);
                } catch (HttpStatusException e) {
                    if (e.status != 401) throw e;
                    session = SupabaseAuthClient.refreshSession(session);
                    AuthStore.updateSession(app, session);
                    syncOnce(app, session);
                }
            } catch (Exception ignored) {
                // réessayé au prochain démarrage / à la prochaine connexion
            }
        });
    }

    private static void syncOnce(Context context, SupabaseSession session) throws Exception {
        JSONObject remote = fetchRemote(session);
        String email = AuthStore.email(context);
        String nom = AuthStore.nom(context);
        String prenom = AuthStore.prenom(context);
        String photo = AuthStore.photo(context);
        String course = AuthStore.course(context);
        String pays = remote == null ? "" : texte(remote, "pays", "");

        // Appareil « vierge » : valeurs de remplacement créées à la restauration (voir AuthActivity.restaurer).
        String prefixe = email.contains("@") ? email.substring(0, email.indexOf('@')) : email;
        boolean localParDefaut = nom.isEmpty() || (nom.equals(prefixe) && "Utilisateur".equals(prenom));

        if (remote != null && localParDefaut) {
            String rNom = texte(remote, "nom", "");
            String rPrenom = texte(remote, "prenom", "");
            String rCourse = texte(remote, "course", course);
            String rPhotoPath = texte(remote, "photo_path", "");
            String localPhoto = photo;
            if (!rPhotoPath.isEmpty() && photo.isEmpty()) {
                File f = telechargerPhoto(context, session, rPhotoPath);
                if (f != null) localPhoto = Uri.fromFile(f).toString();
            }
            AuthStore.updateProfile(context, rNom.isEmpty() ? nom : rNom,
                    rPrenom.isEmpty() ? prenom : rPrenom, localPhoto, rCourse);
            nom = AuthStore.nom(context);
            prenom = AuthStore.prenom(context);
            photo = AuthStore.photo(context);
            course = AuthStore.course(context);
        }

        String photoPath = remote == null ? "" : texte(remote, "photo_path", "");
        if (!photo.isEmpty() && photoPath.isEmpty()) {
            String envoye = envoyerPhoto(session, photo);
            if (envoye != null) photoPath = envoye;
        }

        JSONObject row = new JSONObject();
        row.put("user_id", session.userId);
        row.put("nom", nom);
        row.put("prenom", prenom);
        row.put("email", email);
        row.put("course", course);
        if (!pays.isEmpty()) row.put("pays", pays);
        if (!photoPath.isEmpty()) row.put("photo_path", photoPath);
        java.text.SimpleDateFormat iso = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US);
        iso.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        row.put("last_login_at", iso.format(new java.util.Date()));
        request(session, baseUrl() + "/rest/v1/" + TABLE + "?on_conflict=user_id", "POST",
                new JSONArray().put(row).toString(), "application/json",
                "resolution=merge-duplicates,return=minimal");
    }

    /** Texte d'un champ JSON ; une valeur null de la base donne la valeur par défaut (et non la chaîne « null »). */
    private static String texte(JSONObject o, String cle, String defaut) {
        return o == null || o.isNull(cle) ? defaut : o.optString(cle, defaut);
    }

    private static JSONObject fetchRemote(SupabaseSession session) throws Exception {
        String url = baseUrl() + "/rest/v1/" + TABLE
                + "?select=nom,prenom,course,pays,photo_path&user_id=eq." + session.userId;
        byte[] response = request(session, url, "GET", null, null, null);
        JSONArray rows = new JSONArray(new String(response, StandardCharsets.UTF_8));
        return rows.length() == 0 ? null : rows.optJSONObject(0);
    }

    /** Réduit la photo (512 px max, JPEG) puis l'envoie dans <user_id>/photo.jpg ; renvoie le chemin ou null. */
    private static String envoyerPhoto(SupabaseSession session, String photoUri) {
        try {
            String chemin = Uri.parse(photoUri).getPath();
            if (chemin == null) return null;
            File fichier = new File(chemin);
            if (!fichier.exists()) return null;

            BitmapFactory.Options bornes = new BitmapFactory.Options();
            bornes.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(fichier.getAbsolutePath(), bornes);
            int echelle = 1;
            while (bornes.outWidth / (echelle * 2) >= PHOTO_MAX_PX
                    && bornes.outHeight / (echelle * 2) >= PHOTO_MAX_PX) echelle *= 2;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = echelle;
            Bitmap bitmap = BitmapFactory.decodeFile(fichier.getAbsolutePath(), options);
            if (bitmap == null) return null;
            ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, jpeg);
            bitmap.recycle();

            String objet = session.userId + "/photo.jpg";
            String url = baseUrl() + "/storage/v1/object/" + BUCKET + "/" + objet;
            HttpURLConnection c = ouvrir(session, url, "POST");
            try {
                c.setRequestProperty("Content-Type", "image/jpeg");
                c.setRequestProperty("x-upsert", "true");
                byte[] octets = jpeg.toByteArray();
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(octets.length);
                try (OutputStream out = c.getOutputStream()) { out.write(octets); }
                int status = c.getResponseCode();
                return status >= 200 && status < 300 ? objet : null;
            } finally {
                c.disconnect();
            }
        } catch (Exception ignored) {
            return null;
        }
    }

    private static File telechargerPhoto(Context context, SupabaseSession session, String photoPath) {
        HttpURLConnection c = null;
        try {
            File dossier = new File(context.getFilesDir(), "Formation IA");
            if (!dossier.exists() && !dossier.mkdirs()) return null;
            File cible = new File(dossier, "photo_profil.jpg");
            c = ouvrir(session, baseUrl() + "/storage/v1/object/authenticated/" + BUCKET + "/" + photoPath, "GET");
            if (c.getResponseCode() != 200) return null;
            try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(cible)) {
                byte[] buffer = new byte[8192];
                int n;
                while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            }
            return cible;
        } catch (Exception ignored) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static HttpURLConnection ouvrir(SupabaseSession session, String url, String method) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(CONNECT_TIMEOUT_MS);
        c.setReadTimeout(READ_TIMEOUT_MS);
        c.setUseCaches(false);
        c.setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY.trim());
        c.setRequestProperty("Authorization", "Bearer " + session.accessToken);
        return c;
    }

    private static byte[] request(SupabaseSession session, String url, String method, String body,
                                  String contentType, String prefer) throws Exception {
        HttpURLConnection c = ouvrir(session, url, method);
        try {
            c.setRequestProperty("Accept", "application/json");
            if (prefer != null) c.setRequestProperty("Prefer", prefer);
            if (body != null) {
                byte[] payload = body.getBytes(StandardCharsets.UTF_8);
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", contentType + "; charset=UTF-8");
                c.setFixedLengthStreamingMode(payload.length);
                try (OutputStream out = c.getOutputStream()) { out.write(payload); }
            }
            int status = c.getResponseCode();
            InputStream stream = status >= 200 && status < 300 ? c.getInputStream() : c.getErrorStream();
            ByteArrayOutputStream tampon = new ByteArrayOutputStream();
            if (stream != null) {
                try (InputStream in = stream) {
                    byte[] buffer = new byte[4096];
                    int n;
                    while ((n = in.read(buffer)) != -1) tampon.write(buffer, 0, n);
                }
            }
            if (status < 200 || status >= 300) throw new HttpStatusException(status);
            return tampon.toByteArray();
        } finally {
            c.disconnect();
        }
    }

    private static String baseUrl() throws IOException {
        String value = BuildConfig.SUPABASE_URL == null ? "" : BuildConfig.SUPABASE_URL.trim();
        while (value.endsWith("/")) value = value.substring(0, value.length() - 1);
        if (!value.startsWith("https://") || BuildConfig.SUPABASE_PUBLISHABLE_KEY == null
                || BuildConfig.SUPABASE_PUBLISHABLE_KEY.trim().isEmpty()) {
            throw new IOException("Supabase n'est pas configuré.");
        }
        return value;
    }

    private static final class HttpStatusException extends IOException {
        final int status;

        HttpStatusException(int status) {
            this.status = status;
        }
    }
}
