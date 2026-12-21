package it.claudio.salvadaclaudio;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Window;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        // Capacitor 6: custom plugins must be registered BEFORE super.onCreate
        registerPlugin(SalvadaclaudioPlugin.class);
        super.onCreate(savedInstanceState);
        captureLaunchAction(getIntent());

        try {
            Window window = getWindow();
            window.setStatusBarColor(Color.parseColor("#090D16"));
            window.setNavigationBarColor(Color.parseColor("#111827"));
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        captureLaunchAction(intent);
    }

    private void captureLaunchAction(Intent intent) {
        if (intent == null) return;
        String action = intent.getStringExtra("open_action");
        if (action != null && !action.isEmpty()) {
            SalvadaclaudioPlugin.setPendingLaunchAction(action);
            intent.removeExtra("open_action");
        }
    }
}
