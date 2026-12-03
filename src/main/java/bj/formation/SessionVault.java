package bj.formation;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.KeyPairGeneratorSpec;
import android.util.Base64;

import org.json.JSONObject;

import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.util.Calendar;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import javax.security.auth.x500.X500Principal;

/** Encrypts Supabase session tokens with a key pair held by Android Keystore. */
final class SessionVault {

    private static final String PREFS = "formation_supabase_session_vault";
    private static final String ALIAS = "formation_supabase_session_keypair";
    private static final SecureRandom RANDOM = new SecureRandom();

    private SessionVault() {}

    static synchronized boolean save(Context context, SupabaseSession session) {
        if (session == null || !session.isComplete()) return false;
        try {
            JSONObject payload = new JSONObject();
            payload.put("user_id", session.userId);
            payload.put("email", session.email);
            payload.put("access_token", session.accessToken);
            payload.put("refresh_token", session.refreshToken);
            payload.put("expires_at", session.expiresAt);

            KeyGenerator keyGenerator = KeyGenerator.getInstance("AES");
            keyGenerator.init(128, RANDOM);
            SecretKey encryptionKey = keyGenerator.generateKey();

            Cipher aes = Cipher.getInstance("AES/GCM/NoPadding");
            aes.init(Cipher.ENCRYPT_MODE, encryptionKey, RANDOM);
            byte[] encryptedPayload = aes.doFinal(payload.toString().getBytes("UTF-8"));

            KeyPair pair = keyPair(context);
            Cipher rsa = Cipher.getInstance("RSA/ECB/PKCS1Padding");
            rsa.init(Cipher.ENCRYPT_MODE, pair.getPublic());
            byte[] wrappedKey = rsa.doFinal(encryptionKey.getEncoded());

            SharedPreferences.Editor editor = context.getApplicationContext()
                    .getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
            editor.putString("iv", encode(aes.getIV()));
            editor.putString("wrapped_key", encode(wrappedKey));
            editor.putString("payload", encode(encryptedPayload));
            return editor.commit();
        } catch (Exception ignored) {
            return false;
        }
    }

    static synchronized SupabaseSession load(Context context) {
        SharedPreferences preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String ivText = preferences.getString("iv", "");
        String wrappedText = preferences.getString("wrapped_key", "");
        String payloadText = preferences.getString("payload", "");
        if (ivText.isEmpty() || wrappedText.isEmpty() || payloadText.isEmpty()) return null;

        try {
            KeyPair pair = keyPair(context);
            Cipher rsa = Cipher.getInstance("RSA/ECB/PKCS1Padding");
            rsa.init(Cipher.DECRYPT_MODE, pair.getPrivate());
            byte[] keyBytes = rsa.doFinal(decode(wrappedText));
            SecretKeySpec encryptionKey = new SecretKeySpec(keyBytes, "AES");

            Cipher aes = Cipher.getInstance("AES/GCM/NoPadding");
            aes.init(Cipher.DECRYPT_MODE, encryptionKey,
                    new GCMParameterSpec(128, decode(ivText)));
            String json = new String(aes.doFinal(decode(payloadText)), "UTF-8");
            JSONObject data = new JSONObject(json);
            SupabaseSession session = new SupabaseSession(
                    data.optString("user_id", ""),
                    data.optString("email", ""),
                    data.optString("access_token", ""),
                    data.optString("refresh_token", ""),
                    data.optLong("expires_at", 0L));
            return session.isComplete() ? session : null;
        } catch (Exception ignored) {
            clear(context);
            return null;
        }
    }

    static synchronized void clear(Context context) {
        context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().clear().commit();
        try {
            KeyStore store = KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            if (store.containsAlias(ALIAS)) store.deleteEntry(ALIAS);
        } catch (Exception ignored) {
            // A missing Keystore entry must not prevent local logout.
        }
    }

    private static KeyPair keyPair(Context context) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(ALIAS)) {
            Certificate certificate = store.getCertificate(ALIAS);
            java.security.PrivateKey privateKey =
                    (java.security.PrivateKey) store.getKey(ALIAS, null);
            if (certificate != null && privateKey != null) {
                return new KeyPair(certificate.getPublicKey(), privateKey);
            }
            store.deleteEntry(ALIAS);
        }

        Calendar start = Calendar.getInstance();
        Calendar end = (Calendar) start.clone();
        end.add(Calendar.YEAR, 25);
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA", "AndroidKeyStore");
        KeyPairGeneratorSpec spec = new KeyPairGeneratorSpec.Builder(
                context.getApplicationContext())
                .setAlias(ALIAS)
                .setSubject(new X500Principal("CN=FormationMobileSession"))
                .setSerialNumber(BigInteger.ONE)
                .setStartDate(start.getTime())
                .setEndDate(end.getTime())
                .setKeySize(2048)
                .build();
        generator.initialize(spec);
        return generator.generateKeyPair();
    }

    private static String encode(byte[] value) {
        return Base64.encodeToString(value, Base64.NO_WRAP);
    }

    private static byte[] decode(String value) {
        return Base64.decode(value, Base64.NO_WRAP);
    }
}
