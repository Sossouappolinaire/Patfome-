package bj.formation;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Syncs per-user learning progress with Supabase PostgREST. */
final class ProgressSync {

    private static final String DATA_PREFS = "formation";
    private static final String META_PREFS = "formation_progress_sync";
    private static final String TABLE = "learner_progress";
    private static final long DEBOUNCE_MS = 900L;
    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 20_000;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Object LOCK = new Object();
    private static Context pendingContext;
    private static final Runnable PENDING_SYNC = () -> {
        Context context;
        synchronized (LOCK) {
            context = pendingContext;
            pendingContext = null;
        }
        if (context != null) EXECUTOR.execute(() -> syncNow(context));
    };

    private ProgressSync() {}

    static void schedule(Context context) {
        synchronized (LOCK) {
            pendingContext = context.getApplicationContext();
        }
        MAIN.removeCallbacks(PENDING_SYNC);
        MAIN.postDelayed(PENDING_SYNC, DEBOUNCE_MS);
    }

    static void markChanged(Context context, String key) {
        if (!isProgressKey(key)) return;
        meta(context).edit()
                .putLong(timestampKey(key), System.currentTimeMillis())
                .apply();
        schedule(context);
    }

    /** A reset tombstone prevents older offline devices from restoring cleared progress. */
    static void markReset(Context context) {
        meta(context).edit().putLong("reset_at", System.currentTimeMillis()).apply();
        schedule(context);
    }

    private static void syncNow(Context context) {
        try {
            SupabaseSession session = AuthStore.currentSession(context);
            if (session == null) return;
            if (session.needsRefresh()) session = refresh(context, session);

            try {
                syncOnce(context, session);
            } catch (HttpStatusException e) {
                if (e.status != 401) throw e;
                session = refresh(context, session);
                syncOnce(context, session);
            }
            meta(context).edit()
                    .putLong("last_success_at", System.currentTimeMillis())
                    .remove("last_error")
                    .apply();
        } catch (HttpStatusException e) {
            recordError(context, "HTTP_" + e.status);
        } catch (Exception e) {
            recordError(context, "NETWORK_AUTH_OR_CONFIGURATION");
        }
    }

    private static SupabaseSession refresh(Context context, SupabaseSession previous) throws Exception {
        SupabaseSession refreshed = SupabaseAuthClient.refreshSession(previous);
        if (!AuthStore.updateSession(context, refreshed)) {
            throw new IOException("Unable to persist refreshed session.");
        }
        return refreshed;
    }

    private static void syncOnce(Context context, SupabaseSession session) throws Exception {
        JSONObject remote = fetchRemote(context, session);
        JSONObject local = snapshotLocal(context);
        JSONObject merged = merge(local, remote, meta(context).getLong("reset_at", 0L));
        JSONObject serverMerged = mergeRemote(context, session, merged);
        applyLocal(context, serverMerged);
    }

    private static JSONObject fetchRemote(Context context, SupabaseSession session) throws Exception {
        String url = baseUrl(context) + "/rest/v1/" + TABLE
                + "?select=progress&user_id=eq." + session.userId;
        String response = request(context, session, url, "GET", null, null);
        JSONArray rows = new JSONArray(response);
        if (rows.length() == 0) return new JSONObject();
        JSONObject row = rows.optJSONObject(0);
        JSONObject progress = row == null ? null : row.optJSONObject("progress");
        return progress == null ? new JSONObject() : progress;
    }

    private static JSONObject mergeRemote(Context context, SupabaseSession session,
                                           JSONObject progress) throws Exception {
        JSONObject body = new JSONObject();
        body.put("p_progress", progress);
        String url = baseUrl(context) + "/rest/v1/rpc/merge_learner_progress";
        String response = request(context, session, url, "POST", body.toString(), null);
        if (response.trim().isEmpty()) {
            throw new IOException("Supabase returned no merged progress.");
        }
        return new JSONObject(response);
    }

    private static JSONObject snapshotLocal(Context context) throws JSONException {
        SharedPreferences data = context.getSharedPreferences(DATA_PREFS, Context.MODE_PRIVATE);
        SharedPreferences metadata = meta(context);
        JSONObject snapshot = new JSONObject();
        for (Map.Entry<String, ?> item : data.getAll().entrySet()) {
            String key = item.getKey();
            if (!isProgressKey(key) || item.getValue() == null) continue;
            JSONObject entry = new JSONObject();
            entry.put("value", item.getValue());
            entry.put("updated_at", metadata.getLong(timestampKey(key), 0L));
            snapshot.put(key, entry);
        }
        return snapshot;
    }

    private static JSONObject merge(JSONObject local, JSONObject remote,
                                    long localResetAt) throws JSONException {
        long resetAt = Math.max(localResetAt, remote.optLong("__reset_at", 0L));
        JSONObject result = new JSONObject();
        result.put("__reset_at", resetAt);

        Set<String> keys = new TreeSet<>();
        addKeys(keys, local);
        addKeys(keys, remote);
        for (String key : keys) {
            if ("__reset_at".equals(key) || !isProgressKey(key)) continue;
            JSONObject localEntry = entry(local.opt(key));
            JSONObject remoteEntry = entry(remote.opt(key));
            if (localEntry != null && localEntry.optLong("updated_at", 0L) < resetAt) {
                localEntry = null;
            }
            if (remoteEntry != null && remoteEntry.optLong("updated_at", 0L) < resetAt) {
                remoteEntry = null;
            }
            JSONObject selected = choose(key, localEntry, remoteEntry);
            if (selected != null) result.put(key, selected);
        }
        return result;
    }

    private static JSONObject choose(String key, JSONObject local,
                                     JSONObject remote) throws JSONException {
        if (local == null) return remote;
        if (remote == null) return local;

        Object localValue = local.opt("value");
        Object remoteValue = remote.opt("value");
        long localAt = local.optLong("updated_at", 0L);
        long remoteAt = remote.optLong("updated_at", 0L);

        if (key.startsWith("note_")
                && localValue instanceof Number && remoteValue instanceof Number) {
            double localScore = ((Number) localValue).doubleValue();
            double remoteScore = ((Number) remoteValue).doubleValue();
            if (localScore > remoteScore) return local;
            if (remoteScore > localScore) return remote;
        }
        if ("dernier_jour".equals(key)
                && localValue instanceof Number && remoteValue instanceof Number) {
            long localDay = ((Number) localValue).longValue();
            long remoteDay = ((Number) remoteValue).longValue();
            if (localDay > remoteDay) return local;
            if (remoteDay > localDay) return remote;
        }
        return localAt > remoteAt ? local : remote;
    }

    private static JSONObject entry(Object value) throws JSONException {
        if (value instanceof JSONObject) return new JSONObject(value.toString());
        if (value == null || value == JSONObject.NULL) return null;
        JSONObject legacy = new JSONObject();
        legacy.put("value", value);
        legacy.put("updated_at", 0L);
        return legacy;
    }

    private static void applyLocal(Context context, JSONObject merged) throws JSONException {
        SharedPreferences data = context.getSharedPreferences(DATA_PREFS, Context.MODE_PRIVATE);
        SharedPreferences metadata = meta(context);
        SharedPreferences.Editor dataEdit = data.edit();
        SharedPreferences.Editor metaEdit = metadata.edit();

        Set<String> keep = new HashSet<>();
        Iterator<String> keys = merged.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (!isProgressKey(key)) continue;
            JSONObject item = merged.optJSONObject(key);
            if (item == null) continue;
            Object value = item.opt("value");
            if (value == null || value == JSONObject.NULL) continue;

            keep.add(key);
            if (key.startsWith("sec_") || key.startsWith("mot_")) {
                dataEdit.putBoolean(key, value instanceof Boolean && (Boolean) value);
            } else if ("dernier_jour".equals(key)) {
                dataEdit.putLong(key, value instanceof Number ? ((Number) value).longValue() : 0L);
            } else if (key.startsWith("note_") || "serie".equals(key)) {
                dataEdit.putInt(key, value instanceof Number ? ((Number) value).intValue() : 0);
            }
            metaEdit.putLong(timestampKey(key), item.optLong("updated_at", 0L));
        }

        for (Map.Entry<String, ?> existing : data.getAll().entrySet()) {
            if (isProgressKey(existing.getKey()) && !keep.contains(existing.getKey())) {
                dataEdit.remove(existing.getKey());
                metaEdit.remove(timestampKey(existing.getKey()));
            }
        }
        metaEdit.putLong("reset_at", merged.optLong("__reset_at", 0L));
        dataEdit.apply();
        metaEdit.apply();
    }

    private static void addKeys(Set<String> keys, JSONObject object) {
        Iterator<String> iterator = object.keys();
        while (iterator.hasNext()) keys.add(iterator.next());
    }

    private static boolean isProgressKey(String key) {
        return key != null && (key.startsWith("note_")
                || key.startsWith("sec_")
                || key.startsWith("mot_")
                || "serie".equals(key)
                || "dernier_jour".equals(key));
    }

    private static String timestampKey(String key) {
        return "changed:" + key;
    }

    private static SharedPreferences meta(Context context) {
        return context.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE);
    }

    private static String baseUrl(Context context) throws IOException {
        String value = BuildConfig.SUPABASE_URL == null ? "" : BuildConfig.SUPABASE_URL.trim();
        while (value.endsWith("/")) value = value.substring(0, value.length() - 1);
        if (!value.startsWith("https://") || BuildConfig.SUPABASE_PUBLISHABLE_KEY == null
                || BuildConfig.SUPABASE_PUBLISHABLE_KEY.trim().isEmpty()) {
            throw new IOException("Supabase is not configured.");
        }
        return value;
    }

    private static String request(Context context, SupabaseSession session, String url,
                                  String method, String body, String prefer) throws Exception {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setRequestMethod(method);
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setUseCaches(false);
            connection.setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY.trim());
            connection.setRequestProperty("Authorization", "Bearer " + session.accessToken);
            connection.setRequestProperty("Accept", "application/json");
            if (prefer != null) connection.setRequestProperty("Prefer", prefer);
            if (body != null) {
                byte[] payload = body.getBytes(StandardCharsets.UTF_8);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                connection.setFixedLengthStreamingMode(payload.length);
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(payload);
                }
            }
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            String response = readText(stream);
            if (status < 200 || status >= 300) throw new HttpStatusException(status);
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

    private static void recordError(Context context, String code) {
        meta(context).edit().putString("last_error", code).apply();
    }

    private static final class HttpStatusException extends IOException {
        final int status;

        HttpStatusException(int status) {
            this.status = status;
        }
    }
}
