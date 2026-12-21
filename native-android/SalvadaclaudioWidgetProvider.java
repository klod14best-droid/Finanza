package it.claudio.salvadaclaudio;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.RemoteViews;

public class SalvadaclaudioWidgetProvider extends AppWidgetProvider {

    public static final String PREFS_NAME = "salvadaclaudio_widget_prefs";
    public static final String KEY_NET_WORTH = "net_worth";
    public static final String KEY_MONTH_EXP = "month_exp";
    public static final String KEY_MONTH_LBL = "month_lbl";
    public static final String KEY_PRIVACY = "privacy_mode";

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int appWidgetId : appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId);
        }
    }

    public static void updateAllWidgets(Context context) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(context);
        ComponentName cn = new ComponentName(context, SalvadaclaudioWidgetProvider.class);
        int[] ids = mgr.getAppWidgetIds(cn);
        if (ids != null) {
            for (int id : ids) {
                updateWidget(context, mgr, id);
            }
        }
    }

    private static void updateWidget(Context context, AppWidgetManager appWidgetManager, int appWidgetId) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        boolean privacy = prefs.getBoolean(KEY_PRIVACY, false);
        String nw = privacy ? "••••• €" : prefs.getString(KEY_NET_WORTH, "— €");
        String exp = privacy ? "•••• €" : prefs.getString(KEY_MONTH_EXP, "— €");
        String lbl = prefs.getString(KEY_MONTH_LBL, "Salvadaclaudio");

        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_salvadaclaudio);
        views.setTextViewText(R.id.w_lbl_month, lbl);
        views.setTextViewText(R.id.w_net_worth, nw);
        views.setTextViewText(R.id.w_month_exp, "Spese: " + exp);

        // Tap body -> open app normally
        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openPi = PendingIntent.getActivity(
                context, 1001, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        views.setOnClickPendingIntent(R.id.widget_root, openPi);

        // Tap "+ Spesa" button -> open app directly on Nuovo Movimento modal
        Intent addIntent = new Intent(context, MainActivity.class);
        addIntent.setAction("it.claudio.salvadaclaudio.ADD_TX");
        addIntent.putExtra("open_action", "add_tx");
        addIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent addPi = PendingIntent.getActivity(
                context, 1002, addIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        views.setOnClickPendingIntent(R.id.w_btn_add, addPi);

        appWidgetManager.updateAppWidget(appWidgetId, views);
    }
}
