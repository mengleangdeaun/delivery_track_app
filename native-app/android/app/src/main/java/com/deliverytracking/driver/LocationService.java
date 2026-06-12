package com.deliverytracking.driver;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.os.Build;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;

import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public class LocationService extends Service {
    private static final String TAG = "DLVR_LocationService";
    private static final String CHANNEL_ID = "DLVR_Tracking_Channel";
    private static final int NOTIFICATION_ID = 101;

    private FusedLocationProviderClient fusedLocationClient;
    private LocationCallback locationCallback;
    private String authToken;
    private String baseUrl;

    public interface LocationUpdateListener {
        void onLocationUpdate(double latitude, double longitude, float speed, float heading, float accuracy);
    }

    private static LocationUpdateListener uiListener = null;

    public static void setListener(LocationUpdateListener listener) {
        uiListener = listener;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);

        locationCallback = new LocationCallback() {
            @Override
            public void onLocationResult(LocationResult locationResult) {
                if (locationResult == null) return;
                for (Location location : locationResult.getLocations()) {
                    handleNewLocation(location);
                }
            }
        };
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            authToken = intent.getStringExtra("token");
            baseUrl = intent.getStringExtra("baseUrl");
        }

        createNotificationChannel();
        Notification notification = createNotification();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }

        startLocationUpdates();
        Log.d(TAG, "Foreground service started with token and baseUrl: " + baseUrl);

        return START_NOT_STICKY;
    }

    private void startLocationUpdates() {
        LocationRequest locationRequest = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5000)
                .setMinUpdateIntervalMillis(2000)
                .build();

        try {
            fusedLocationClient.requestLocationUpdates(locationRequest, locationCallback, Looper.getMainLooper());
        } catch (SecurityException e) {
            Log.e(TAG, "Location permissions not granted: " + e.getMessage());
        }
    }

    private void handleNewLocation(Location location) {
        double lat = location.getLatitude();
        double lng = location.getLongitude();
        float speed = location.getSpeed(); // m/s
        float heading = location.getBearing(); // degrees [0, 360)
        float accuracy = location.getAccuracy();

        Log.d(TAG, String.format("New GPS update: Lat=%.6f, Lng=%.6f, Speed=%.2f m/s, Heading=%.1f", lat, lng, speed, heading));

        // 1. Notify the WebView UI if running in the foreground
        if (uiListener != null) {
            uiListener.onLocationUpdate(lat, lng, speed, heading, accuracy);
        }

        // 2. HTTP POST directly to the Laravel API
        sendLocationToServer(lat, lng, speed, heading);
    }

    private void sendLocationToServer(final double lat, final double lng, final float speed, final float heading) {
        if (authToken == null || baseUrl == null) {
            Log.w(TAG, "Cannot report location: token or baseUrl is null");
            return;
        }

        new Thread(new Runnable() {
            @Override
            public void run() {
                HttpURLConnection conn = null;
                try {
                    String cleanBaseUrl = baseUrl;
                    // Replace localhost/127.0.0.1 with emulator loopback host if needed
                    if (cleanBaseUrl.contains("localhost") || cleanBaseUrl.contains("127.0.0.1")) {
                        cleanBaseUrl = cleanBaseUrl.replace("localhost", "10.0.2.2").replace("127.0.0.1", "10.0.2.2");
                    }
                    
                    URL url = new URL(cleanBaseUrl + "/api/driver/location");
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("PATCH");
                    conn.setRequestProperty("Content-Type", "application/json");
                    conn.setRequestProperty("Accept", "application/json");
                    conn.setRequestProperty("Authorization", "Bearer " + authToken);
                    conn.setDoOutput(true);
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(8000);

                    JSONObject json = new JSONObject();
                    json.put("latitude", lat);
                    json.put("longitude", lng);
                    json.put("speed", speed);
                    json.put("heading", heading);

                    OutputStream os = conn.getOutputStream();
                    os.write(json.toString().getBytes("UTF-8"));
                    os.close();

                    int responseCode = conn.getResponseCode();
                    Log.d(TAG, "Server responded with code: " + responseCode);
                } catch (Exception e) {
                    Log.e(TAG, "Failed to send location report to server: " + e.getMessage());
                } finally {
                    if (conn != null) {
                        conn.disconnect();
                    }
                }
            }
        }).start();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Driver Location Tracking",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Shows notifications when shift location tracking is active");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    private Notification createNotification() {
        Intent notificationIntent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this,
                0,
                notificationIntent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
        );

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Driver Shift Active")
                .setContentText("Location tracking is running in the background")
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        fusedLocationClient.removeLocationUpdates(locationCallback);
        Log.d(TAG, "Location service destroyed");
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
