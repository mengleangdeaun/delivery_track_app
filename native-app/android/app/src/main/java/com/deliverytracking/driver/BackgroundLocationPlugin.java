package com.deliverytracking.driver;

import android.content.Intent;
import android.os.Build;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "BackgroundLocation")
public class BackgroundLocationPlugin extends Plugin {

    @Override
    public void load() {
        LocationService.setListener(new LocationService.LocationUpdateListener() {
            @Override
            public void onLocationUpdate(double latitude, double longitude, float speed, float heading, float accuracy) {
                JSObject data = new JSObject();
                data.put("latitude", latitude);
                data.put("longitude", longitude);
                data.put("speed", speed);
                data.put("heading", heading);
                data.put("accuracy", accuracy);
                
                // Broadcast coordinates to the web frontend using the Capacitor event framework
                notifyListeners("onLocationUpdate", data);
            }
        });
    }

    @PluginMethod
    public void startTracking(PluginCall call) {
        String token = call.getString("token");
        String baseUrl = call.getString("baseUrl");

        if (token == null || baseUrl == null) {
            call.reject("Token and baseUrl are required");
            return;
        }

        Intent serviceIntent = new Intent(getContext(), LocationService.class);
        serviceIntent.putExtra("token", token);
        serviceIntent.putExtra("baseUrl", baseUrl);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getContext().startForegroundService(serviceIntent);
        } else {
            getContext().startService(serviceIntent);
        }

        call.resolve();
    }

    @PluginMethod
    public void stopTracking(PluginCall call) {
        Intent serviceIntent = new Intent(getContext(), LocationService.class);
        getContext().stopService(serviceIntent);
        call.resolve();
    }
}
