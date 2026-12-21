package it.claudio.salvadaclaudio;

import android.app.Notification;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class PaymentNotificationService extends NotificationListenerService {

    public static final String PREFS_NAME = "salvadaclaudio_notif_queue";
    public static final String KEY_PENDING = "pending_json";

    private static final Set<String> WATCHED_PACKAGES = new HashSet<>(Arrays.asList(
            "com.google.android.apps.walletnfcrel",
            "com.samsung.android.spay",
            "de.traderepublic.app",
            "it.ingdirect.app",
            "com.ing.mobile",
            "com.revolut.revolut",
            "com.bbva.nxt_italy",
            "com.bbva.bbvacontigo",
            "it.bper.smart",
            "it.bper.bpersmart",
            "it.bper.app",
            "it.gruppobper.smart",
            "com.paypal.android.p2pmobile"
    ));

    // Matches Italian/EU currency amounts: "12,50 €", "€ 12,50", "EUR 12.50", "1.234,56€"
    private static final Pattern AMT_BEFORE_CCY = Pattern.compile("(\\d{1,3}(?:\\.\\d{3})*,\\d{2}|\\d+(?:[.,]\\d{2}))\\s*(?:€|EUR\\b)", Pattern.CASE_INSENSITIVE);
    private static final Pattern AMT_AFTER_CCY = Pattern.compile("(?:€|EUR)\\s*(\\d{1,3}(?:\\.\\d{3})*,\\d{2}|\\d+(?:[.,]\\d{2}))", Pattern.CASE_INSENSITIVE);
    private static final Pattern CARD_4_RE = Pattern.compile("(?:\\*{2,4}|carta\\s*(?:n\\.?\\s*)?)(\\d{4})\\b", Pattern.CASE_INSENSITIVE);

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null) return;
        String pkg = sbn.getPackageName();
        if (pkg == null || !WATCHED_PACKAGES.contains(pkg)) return;

        Notification notif = sbn.getNotification();
        if (notif == null || notif.extras == null) return;

        Bundle extras = notif.extras;
        String title = safeStr(extras.getCharSequence(Notification.EXTRA_TITLE));
        String text = safeStr(extras.getCharSequence(Notification.EXTRA_TEXT));
        String bigText = safeStr(extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
        String body = !bigText.isEmpty() ? bigText : text;
        String combined = (title + " " + body).trim();
        if (combined.isEmpty()) return;

        String low = combined.toLowerCase(Locale.ITALY);

        // Ignore OTP / 3DS / login / promo alerts
        if (low.contains("codice") || low.contains("otp") || low.contains("autorizza")
                || low.contains("conferma l'accesso") || low.contains("verifica la tua identit")
                || low.contains("pin ") || low.contains("password")) {
            return;
        }

        double amt = extractAmount(combined);
        if (amt <= 0.0) return;

        String method = detectMethod(pkg, low);
        String card = extractCardLast4(combined);
        boolean isBper = pkg.contains("bper") || low.contains("bper");
        if (isBper) method = "BPER";
        String target = isBper ? "bper" : "spese";

        boolean isIn = low.contains("ricevuto") || low.contains("accredito")
                || low.contains("rimborso") || low.contains("storno")
                || low.contains("ti ha inviato") || low.contains("bonifico da")
                || low.contains("cashback") || low.contains("bonus");
        String dir = isIn ? "IN" : "OUT";

        String merchant = extractMerchant(title, body, pkg);
        long postTime = sbn.getPostTime() > 0 ? sbn.getPostTime() : System.currentTimeMillis();
        String isoDate = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(postTime));

        enqueuePayment(getApplicationContext(), pkg, isoDate, postTime, amt, dir, method, card, target, merchant, title, body);
        SalvadaclaudioPlugin.emitNewNotification();
    }

    private static String safeStr(CharSequence cs) {
        return cs == null ? "" : cs.toString().replaceAll("\\s+", " ").trim();
    }

    private static double extractAmount(String text) {
        Matcher m = AMT_BEFORE_CCY.matcher(text);
        if (m.find()) return parseAmount(m.group(1));
        m = AMT_AFTER_CCY.matcher(text);
        if (m.find()) return parseAmount(m.group(1));
        return 0.0;
    }

    private static double parseAmount(String raw) {
        if (raw == null) return 0.0;
        String s = raw.trim();
        if (s.contains(",") && s.contains(".")) {
            s = s.replace(".", "").replace(",", ".");
        } else if (s.contains(",")) {
            s = s.replace(",", ".");
        }
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }

    private static String detectMethod(String pkg, String low) {
        if (pkg.contains("bper") || low.contains("bper")) return "BPER";
        if (pkg.contains("traderepublic") || low.contains("trade republic")) return "Trade Republic";
        if (pkg.contains("ing") || low.contains("ing ") || low.contains("arancio")) return "ING";
        if (pkg.contains("revolut") || low.contains("revolut")) return "Revolut";
        if (pkg.contains("bbva") || low.contains("bbva")) return "BBVA";
        if (pkg.contains("paypal")) return "PayPal";
        if (pkg.contains("spay")) return "Samsung Wallet";
        return "Google Wallet";
    }

    private static String extractCardLast4(String text) {
        Matcher m = CARD_4_RE.matcher(text);
        return m.find() ? m.group(1) : "";
    }

    private static String extractMerchant(String title, String body, String pkg) {
        // Google Wallet usually puts the merchant name directly in EXTRA_TITLE
        if (pkg.contains("walletnfcrel") && !title.isEmpty() && !title.toLowerCase(Locale.ITALY).contains("google wallet")) {
            return title.length() > 64 ? title.substring(0, 64) : title;
        }
        // Italian bank notifications often contain "presso <MERCHANT>" or "a <MERCHANT>"
        Matcher mPresso = Pattern.compile("\\bpresso\\s+([^.,;\\n]+)", Pattern.CASE_INSENSITIVE).matcher(body);
        if (mPresso.find()) {
            String res = mPresso.group(1).trim();
            if (res.length() >= 2) return res.length() > 64 ? res.substring(0, 64) : res;
        }
        String fallback = !title.isEmpty() ? title : body;
        return fallback.length() > 64 ? fallback.substring(0, 64) : fallback;
    }

    private static synchronized void enqueuePayment(
            Context ctx, String pkg, String isoDate, long ts, double amt,
            String dir, String method, String card, String target,
            String merchant, String title, String body) {
        try {
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            JSONArray arr = new JSONArray(prefs.getString(KEY_PENDING, "[]"));

            // Smart 90-second cross-app deduplication (e.g. Google Wallet + bank app firing together)
            for (int i = 0; i < arr.length(); i++) {
                JSONObject ex = arr.getJSONObject(i);
                long exTs = ex.optLong("ts", 0);
                double exAmt = ex.optDouble("amt", 0);
                if (Math.abs(ts - exTs) < 90_000L && Math.abs(amt - exAmt) < 0.01) {
                    // If the new notification is from a real bank app (more specific than Wallet), upgrade method/target!
                    String exMethod = ex.optString("method", "");
                    if (("Google Wallet".equals(exMethod) || "Samsung Wallet".equals(exMethod))
                            && !"Google Wallet".equals(method)) {
                        ex.put("method", method);
                        ex.put("target", target);
                        if (!card.isEmpty()) ex.put("card", card);
                        prefs.edit().putString(KEY_PENDING, arr.toString()).apply();
                    }
                    return;
                }
            }

            JSONObject item = new JSONObject();
            item.put("id", "ntf_" + ts + "_" + Math.abs(pkg.hashCode() % 1000));
            item.put("pkg", pkg);
            item.put("date", isoDate);
            item.put("ts", ts);
            item.put("amt", Math.round(amt * 100.0) / 100.0);
            item.put("dir", dir);
            item.put("method", method);
            item.put("card", card);
            item.put("target", target);
            item.put("merchant", merchant);
            item.put("title", title);
            item.put("rawText", body);

            arr.put(item);
            // Keep max 100 queued items
            if (arr.length() > 100) {
                JSONArray trimmed = new JSONArray();
                for (int i = arr.length() - 100; i < arr.length(); i++) {
                    trimmed.put(arr.get(i));
                }
                arr = trimmed;
            }
            prefs.edit().putString(KEY_PENDING, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }
}
