package bj.formation;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.Properties;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Stockage privé du profil local et de l'état de session de l'application. */
final class AuthStore {

    private static final String PREFS = "formation_mobile_auth";
    private static final SecureRandom RANDOM = new SecureRandom();

    private AuthStore() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean hasAccount(Context context) {
        SharedPreferences p = prefs(context);
        if (p.contains("pending_code")) p.edit().remove("pending_code").apply();
        boolean exists = p.getBoolean("account_verified", false);
        syncPrivateFolder(context);
        return exists;
    }

    static boolean isConnected(Context context) {
        SharedPreferences p = prefs(context);
        return hasAccount(context)
                && hasVerifiedEmail(context)
                && p.getBoolean("session", false)
                && currentSession(context) != null;
    }

    static boolean hasVerifiedEmail(Context context) {
        return prefs(context).getBoolean("supabase_email_verified", false);
    }

    static boolean credentialsValid(Context context, String email, String password) {
        SharedPreferences p = prefs(context);
        if (!hasAccount(context) || !normalize(email).equals(p.getString("email", ""))) return false;
        String salt = p.getString("password_salt", "");
        String expected = p.getString("password_hash", "");
        return !salt.isEmpty() && !expected.isEmpty()
                && constantTimeEquals(expected, hash(salt, password));
    }

    static boolean register(Context context, String nom, String prenom, String email,
                            String password, String photoUri) {
        SharedPreferences p = prefs(context);
        if (hasAccount(context)) return false;

        byte[] saltBytes = new byte[16];
        RANDOM.nextBytes(saltBytes);
        String salt = toHex(saltBytes);
        p.edit()
                .putString("draft_nom", nom.trim())
                .putString("draft_prenom", prenom.trim())
                .putString("draft_email", normalize(email))
                .putString("draft_photo", photoUri == null ? "" : photoUri)
                .putString("draft_course", "Formation Android")
                .putString("draft_password_salt", salt)
                .putString("draft_password_hash", hash(salt, password))
                .apply();
        syncPrivateFolder(context);
        return true;
    }

    /** Enregistre le parcours en attente; le code n'est ni généré ni stocké sur l'appareil. */
    static void beginVerification(Context context, String email, String flow) {
        prefs(context).edit()
                .putString("pending_email", normalize(email))
                .putString("pending_flow", flow)
                .remove("pending_code")
                .apply();
        syncPrivateFolder(context);
    }

    static String pendingEmail(Context context) {
        return prefs(context).getString("pending_email", "");
    }

    static String pendingFlow(Context context) {
        return prefs(context).getString("pending_flow", "");
    }

    static void clearPendingVerification(Context context) {
        prefs(context).edit().remove("pending_email").remove("pending_flow")
                .remove("pending_code").apply();
    }

    /** Appelé uniquement après que Supabase a accepté le code OTP. */
    static boolean completeVerification(Context context, SupabaseSession session) {
        SharedPreferences p = prefs(context);
        String email = p.getString("pending_email", "");
        String flow = p.getString("pending_flow", "");
        if (session == null || !session.isComplete()) return false;
        String confirmedEmail = normalize(session.email);
        if (email.isEmpty() || !email.equals(confirmedEmail)) return false;

        SharedPreferences.Editor edit = p.edit();
        if ("register".equals(flow)) {
            if (!email.equals(p.getString("draft_email", ""))) return false;
            edit.putString("nom", p.getString("draft_nom", ""))
                    .putString("prenom", p.getString("draft_prenom", ""))
                    .putString("email", p.getString("draft_email", ""))
                    .putString("photo", p.getString("draft_photo", ""))
                    .putString("course", p.getString("draft_course", "Formation Android"))
                    .putString("password_salt", p.getString("draft_password_salt", ""))
                    .putString("password_hash", p.getString("draft_password_hash", ""))
                    .putBoolean("account_verified", true)
                    .remove("draft_nom")
                    .remove("draft_prenom")
                    .remove("draft_email")
                    .remove("draft_photo")
                    .remove("draft_course")
                    .remove("draft_password_salt")
                    .remove("draft_password_hash");
        } else if (!"login".equals(flow) || !email.equals(p.getString("email", "")) || !hasAccount(context)) {
            return false;
        }
        if (!SessionVault.save(context, session)) return false;
        edit.putBoolean("supabase_email_verified", true)
                .putBoolean("session", true)
                .remove("pending_email")
                .remove("pending_flow")
                .apply();
        syncPrivateFolder(context);
        return true;
    }

    static String email(Context context) {
        return prefs(context).getString("email", "");
    }

    static String nom(Context context) {
        return prefs(context).getString("nom", "");
    }

    static String prenom(Context context) {
        return prefs(context).getString("prenom", "");
    }

    static String photo(Context context) {
        return prefs(context).getString("photo", "");
    }

    static String course(Context context) {
        return prefs(context).getString("course", "Formation Android");
    }

    /** Met à jour le profil local (ex. restauré depuis la base sur un nouvel appareil). */
    static void updateProfile(Context context, String nom, String prenom, String photoUri, String course) {
        prefs(context).edit()
                .putString("nom", nom == null ? "" : nom.trim())
                .putString("prenom", prenom == null ? "" : prenom.trim())
                .putString("photo", photoUri == null ? "" : photoUri)
                .putString("course", course == null || course.isEmpty() ? "Formation Android" : course)
                .apply();
        syncPrivateFolder(context);
    }

    static void logout(Context context) {
        SessionVault.clear(context);
        prefs(context).edit().putBoolean("session", false).apply();
        syncPrivateFolder(context);
    }

    static SupabaseSession currentSession(Context context) {
        return SessionVault.load(context);
    }

    static boolean updateSession(Context context, SupabaseSession session) {
        return SessionVault.save(context, session);
    }

    static boolean markConnected(Context context) {
        if (hasAccount(context) && hasVerifiedEmail(context) && currentSession(context) != null) {
            prefs(context).edit().putBoolean("session", true).apply();
            syncPrivateFolder(context);
            return true;
        }
        return false;
    }

    private static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    /** Copie les données d'authentification vers le dossier interne privé de l'application. */
    private static void syncPrivateFolder(Context context) {
        try {
            File folder = new File(context.getFilesDir(), "Formation IA");
            if (!folder.exists() && !folder.mkdirs()) return;

            SharedPreferences p = prefs(context);
            Properties data = new Properties();
            data.setProperty("nom", p.getString("nom", ""));
            data.setProperty("prenom", p.getString("prenom", ""));
            data.setProperty("email", p.getString("email", ""));
            data.setProperty("photo", p.getString("photo", ""));
            data.setProperty("course", p.getString("course", "Formation Android"));
            data.setProperty("email_verified", Boolean.toString(
                    p.getBoolean("supabase_email_verified", false)));
            File file = new File(folder, "compte.properties");
            try (FileOutputStream output = new FileOutputStream(file)) {
                data.store(output, "Données locales privées — Formation IA");
            }
        } catch (Exception ignored) {
            // Les données restent également protégées dans le stockage privé Android.
        }
    }

    private static String hash(String salt, String password) {
        try {
            PBEKeySpec spec = new PBEKeySpec(
                    (password == null ? "" : password).toCharArray(),
                    salt.getBytes(StandardCharsets.UTF_8), 120_000, 256);
            byte[] result = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
                    .generateSecret(spec).getEncoded();
            spec.clearPassword();
            return toHex(result);
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) out.append(String.format(Locale.US, "%02x", value & 0xff));
        return out.toString();
    }

    private static boolean constantTimeEquals(String left, String right) {
        return MessageDigest.isEqual(
                (left == null ? "" : left).getBytes(StandardCharsets.UTF_8),
                (right == null ? "" : right).getBytes(StandardCharsets.UTF_8));
    }
}
