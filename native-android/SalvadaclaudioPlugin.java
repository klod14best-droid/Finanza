package it.claudio.salvadaclaudio;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.util.Base64;

import androidx.activity.result.ActivityResult;
import androidx.annotation.NonNull;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.fragment.app.FragmentActivity;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executor;

@CapacitorPlugin(name = "SalvadaclaudioNative")
public class SalvadaclaudioPlugin extends Plugin {

    private static final String SYNC_PREFS = "salvadaclaudio_sync_prefs";
    private static final String KEY_SYNC_URI = "sync_file_uri";
    private static final String KEY_SYNC_NAME = "sync_file_name";

    private static WeakReference<SalvadaclaudioPlugin> activeInstance = new WeakReference<>(null);
    private static volatile String pendingLaunchAction = null;

    public static void setPendingLaunchAction(String action) {
        pendingLaunchAction = action;
    }
    private String pendingCreateContent = null;

    @Override
    public void load() {
        super.load();
        activeInstance = new WeakReference<>(this);
    }

    public static void emitNewNotification() {
        SalvadaclaudioPlugin plugin = activeInstance.get();
        if (plugin != null) {
            plugin.notifyListeners("paymentNotification", new JSObject());
        }
    }

    // ==================== 1. BIOMETRIC AUTH ====================
    @PluginMethod
    public void checkBiometricAvailability(PluginCall call) {
        BiometricManager bm = BiometricManager.from(getContext());
        int authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG
                | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
        int code = bm.canAuthenticate(authenticators);
        JSObject ret = new JSObject();
        ret.put("available", code == BiometricManager.BIOMETRIC_SUCCESS);
        ret.put("code", code);
        call.resolve(ret);
    }

    @PluginMethod
    public void authenticateBiometric(PluginCall call) {
        String title = call.getString("title", "Sblocca Salvadaclaudio");
        String subtitle = call.getString("subtitle", "Usa impronta, volto o PIN del dispositivo");

        FragmentActivity activity = (FragmentActivity) getActivity();
        if (activity == null) {
            JSObject ret = new JSObject();
            ret.put("authenticated", false);
            ret.put("error", "Activity non disponibile");
            call.resolve(ret);
            return;
        }

        activity.runOnUiThread(() -> {
            try {
                Executor executor = ContextCompat.getMainExecutor(getContext());
                BiometricPrompt prompt = new BiometricPrompt(activity, executor,
                        new BiometricPrompt.AuthenticationCallback() {
                            @Override
                            public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                                JSObject ret = new JSObject();
                                ret.put("authenticated", true);
                                call.resolve(ret);
                            }

                            @Override
                            public void onAuthenticationError(int errorCode, @NonNull CharSequence errString) {
                                JSObject ret = new JSObject();
                                ret.put("authenticated", false);
                                ret.put("error", errString.toString());
                                call.resolve(ret);
                            }

                            @Override
                            public void onAuthenticationFailed() {
                                // User can retry until prompt dismisses
                            }
                        });

                BiometricPrompt.PromptInfo.Builder builder = new BiometricPrompt.PromptInfo.Builder()
                        .setTitle(title)
                        .setSubtitle(subtitle);

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    builder.setAllowedAuthenticators(
                            BiometricManager.Authenticators.BIOMETRIC_STRONG
                                    | BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    );
                } else {
                    builder.setDeviceCredentialAllowed(true);
                }

                prompt.authenticate(builder.build());
            } catch (Exception e) {
                JSObject ret = new JSObject();
                ret.put("authenticated", false);
                ret.put("error", e.getMessage());
                call.resolve(ret);
            }
        });
    }

    // ==================== 2. NOTIFICATION LISTENER ====================
    @PluginMethod
    public void isNotificationAccessEnabled(PluginCall call) {
        String enabled = Settings.Secure.getString(
                getContext().getContentResolver(),
                "enabled_notification_listeners"
        );
        boolean ok = enabled != null && enabled.contains(getContext().getPackageName());
        JSObject ret = new JSObject();
        ret.put("enabled", ok);
        call.resolve(ret);
    }

    @PluginMethod
    public void openNotificationAccessSettings(PluginCall call) {
        try {
            Intent intent = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(intent);
            call.resolve();
        } catch (Exception e) {
            call.reject("Impossibile aprire impostazioni notifiche: " + e.getMessage());
        }
    }

    @PluginMethod
    public void getPendingNotifications(PluginCall call) {
        try {
            SharedPreferences prefs = getContext().getSharedPreferences(
                    PaymentNotificationService.PREFS_NAME, Context.MODE_PRIVATE);
            String raw = prefs.getString(PaymentNotificationService.KEY_PENDING, "[]");
            JSArray items = new JSArray(raw);
            JSObject ret = new JSObject();
            ret.put("items", items);
            call.resolve(ret);
        } catch (Exception e) {
            JSObject ret = new JSObject();
            ret.put("items", new JSArray());
            call.resolve(ret);
        }
    }

    @PluginMethod
    public void removePendingNotification(PluginCall call) {
        String id = call.getString("id", "");
        try {
            SharedPreferences prefs = getContext().getSharedPreferences(
                    PaymentNotificationService.PREFS_NAME, Context.MODE_PRIVATE);
            JSONArray arr = new JSONArray(prefs.getString(PaymentNotificationService.KEY_PENDING, "[]"));
            JSONArray kept = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (!id.equals(o.optString("id"))) {
                    kept.put(o);
                }
            }
            prefs.edit().putString(PaymentNotificationService.KEY_PENDING, kept.toString()).apply();
        } catch (Exception ignored) {
        }
        call.resolve();
    }

    @PluginMethod
    public void clearPendingNotifications(PluginCall call) {
        SharedPreferences prefs = getContext().getSharedPreferences(
                PaymentNotificationService.PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(PaymentNotificationService.KEY_PENDING, "[]").apply();
        call.resolve();
    }

    // ==================== 3. NATIVE FILE SHARE / EXPORT ====================
    @PluginMethod
    public void shareExportFile(PluginCall call) {
        String filename = call.getString("filename", "salvadaclaudio_backup.json");
        String content = call.getString("content", "");
        String mimeType = call.getString("mimeType", "application/json");
        boolean isBase64 = Boolean.TRUE.equals(call.getBoolean("isBase64", false));
        try {
            File outFile = new File(getContext().getCacheDir(), filename);
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                if (isBase64) {
                    fos.write(Base64.decode(content, Base64.DEFAULT));
                } else {
                    fos.write(content.getBytes(StandardCharsets.UTF_8));
                }
            }
            Uri uri = FileProvider.getUriForFile(
                    getContext(),
                    getContext().getPackageName() + ".fileprovider",
                    outFile
            );
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType(mimeType);
            share.putExtra(Intent.EXTRA_STREAM, uri);
            share.putExtra(Intent.EXTRA_SUBJECT, filename);
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            Intent chooser = Intent.createChooser(share, "Salva o condividi " + filename);
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(chooser);

            JSObject ret = new JSObject();
            ret.put("shared", true);
            call.resolve(ret);
        } catch (Exception e) {
            call.reject("Errore esportazione file: " + e.getMessage());
        }
    }

    // ==================== 4. ANDROID SAF PERSISTENT SYNC FILE ====================
    private String resolveDisplayName(Uri uri) {
        String name = "salvadaclaudio_sync.json";
        try (Cursor c = getContext().getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String n = c.getString(idx);
                    if (n != null && !n.trim().isEmpty()) name = n;
                }
            }
        } catch (Exception ignored) {
        }
        return name;
    }

    private String readTextFromUri(Uri uri) throws Exception {
        try (InputStream is = getContext().getContentResolver().openInputStream(uri);
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            if (is == null) throw new Exception("Impossibile leggere il file selezionato");
            byte[] buf = new byte[8192];
            int len;
            while ((len = is.read(buf)) != -1) {
                baos.write(buf, 0, len);
            }
            return new String(baos.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private void writeTextToUri(Uri uri, String content) throws Exception {
        try (OutputStream os = getContext().getContentResolver().openOutputStream(uri, "wt")) {
            if (os == null) throw new Exception("Impossibile scrivere sul file selezionato");
            os.write(content.getBytes(StandardCharsets.UTF_8));
            os.flush();
        }
    }

    private void saveSyncUri(Uri uri, String name) {
        SharedPreferences prefs = getContext().getSharedPreferences(SYNC_PREFS, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_SYNC_URI, uri.toString()).putString(KEY_SYNC_NAME, name).apply();
    }

    @PluginMethod
    public void createSyncFile(PluginCall call) {
        String filename = call.getString("filename", "salvadaclaudio_sync.json");
        pendingCreateContent = call.getString("content", "{}");
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, filename);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(call, intent, "handleCreateSyncFile");
    }

    @ActivityCallback
    private void handleCreateSyncFile(PluginCall call, ActivityResult result) {
        if (call == null) return;
        if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null || result.getData().getData() == null) {
            pendingCreateContent = null;
            call.reject("Creazione file annullata");
            return;
        }
        Uri uri = result.getData().getData();
        try {
            int flags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
            try {
                getContext().getContentResolver().takePersistableUriPermission(uri, flags);
            } catch (Exception ignored) {
            }
            String content = pendingCreateContent != null ? pendingCreateContent : "{}";
            pendingCreateContent = null;
            writeTextToUri(uri, content);
            String name = resolveDisplayName(uri);
            saveSyncUri(uri, name);
            JSObject ret = new JSObject();
            ret.put("linked", true);
            ret.put("name", name);
            ret.put("uri", uri.toString());
            call.resolve(ret);
        } catch (Exception e) {
            pendingCreateContent = null;
            call.reject("Errore creazione file Sync: " + e.getMessage());
        }
    }

    @PluginMethod
    public void pickSyncFile(PluginCall call) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(call, intent, "handlePickSyncFile");
    }

    @ActivityCallback
    private void handlePickSyncFile(PluginCall call, ActivityResult result) {
        if (call == null) return;
        if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null || result.getData().getData() == null) {
            call.reject("Selezione file annullata");
            return;
        }
        Uri uri = result.getData().getData();
        try {
            int flags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
            try {
                getContext().getContentResolver().takePersistableUriPermission(uri, flags);
            } catch (Exception ignored) {
            }
            String content = readTextFromUri(uri);
            String name = resolveDisplayName(uri);
            saveSyncUri(uri, name);
            JSObject ret = new JSObject();
            ret.put("linked", true);
            ret.put("name", name);
            ret.put("content", content);
            call.resolve(ret);
        } catch (Exception e) {
            call.reject("Errore lettura file Sync: " + e.getMessage());
        }
    }

    @PluginMethod
    public void readSyncFile(PluginCall call) {
        SharedPreferences prefs = getContext().getSharedPreferences(SYNC_PREFS, Context.MODE_PRIVATE);
        String rawUri = prefs.getString(KEY_SYNC_URI, null);
        String name = prefs.getString(KEY_SYNC_NAME, "salvadaclaudio_sync.json");
        if (rawUri == null) {
            JSObject ret = new JSObject();
            ret.put("linked", false);
            call.resolve(ret);
            return;
        }
        try {
            String content = readTextFromUri(Uri.parse(rawUri));
            JSObject ret = new JSObject();
            ret.put("linked", true);
            ret.put("name", name);
            ret.put("content", content);
            call.resolve(ret);
        } catch (Exception e) {
            call.reject("File Sync non raggiungibile: " + e.getMessage());
        }
    }

    @PluginMethod
    public void writeSyncFile(PluginCall call) {
        SharedPreferences prefs = getContext().getSharedPreferences(SYNC_PREFS, Context.MODE_PRIVATE);
        String rawUri = prefs.getString(KEY_SYNC_URI, null);
        if (rawUri == null) {
            call.reject("Nessun file Sync collegato");
            return;
        }
        String content = call.getString("content", "{}");
        try {
            writeTextToUri(Uri.parse(rawUri), content);
            JSObject ret = new JSObject();
            ret.put("ok", true);
            call.resolve(ret);
        } catch (Exception e) {
            call.reject("Errore scrittura file Sync: " + e.getMessage());
        }
    }

    @PluginMethod
    public void unlinkSyncFile(PluginCall call) {
        SharedPreferences prefs = getContext().getSharedPreferences(SYNC_PREFS, Context.MODE_PRIVATE);
        prefs.edit().remove(KEY_SYNC_URI).remove(KEY_SYNC_NAME).apply();
        call.resolve();
    }

    // ==================== 5. HOME SCREEN WIDGET & LAUNCH ACTIONS ====================
    @PluginMethod
    public void updateWidgetData(PluginCall call) {
        try {
            SharedPreferences prefs = getContext().getSharedPreferences(
                    SalvadaclaudioWidgetProvider.PREFS_NAME, Context.MODE_PRIVATE);
            prefs.edit()
                    .putString(SalvadaclaudioWidgetProvider.KEY_NET_WORTH, call.getString("netWorth", "— €"))
                    .putString(SalvadaclaudioWidgetProvider.KEY_MONTH_EXP, call.getString("monthExpenses", "— €"))
                    .putString(SalvadaclaudioWidgetProvider.KEY_MONTH_LBL, call.getString("monthLabel", "Salvadaclaudio"))
                    .putBoolean(SalvadaclaudioWidgetProvider.KEY_PRIVACY, Boolean.TRUE.equals(call.getBoolean("privacyMode", false)))
                    .apply();
            SalvadaclaudioWidgetProvider.updateAllWidgets(getContext());
        } catch (Exception ignored) {
        }
        call.resolve();
    }

    @PluginMethod
    public void consumeLaunchAction(PluginCall call) {
        String action = pendingLaunchAction;
        pendingLaunchAction = null;
        JSObject ret = new JSObject();
        ret.put("action", action != null ? action : "");
        call.resolve(ret);
    }
}
