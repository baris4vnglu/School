package com.zerosoft.zeroradar;

import android.os.Bundle;
import androidx.activity.EdgeToEdge;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    /** Ekran telefonda açık mı? (Araba ekranından sürüş başlatırken gerekir.) */
    public static volatile boolean visible;

    @Override
    public void onStart() {
        super.onStart();
        visible = true;
    }

    @Override
    public void onStop() {
        visible = false;
        super.onStop();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        registerPlugin(ZiroPlugin.class);
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
    }
}
