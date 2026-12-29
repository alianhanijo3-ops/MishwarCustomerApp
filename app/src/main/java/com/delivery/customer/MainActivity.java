package com.delivery.customer;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONObject;
import org.osmdroid.api.IMapController;
import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private static final String FIREBASE_URL = "https://deliverytracker-6c9e0-default-rtdb.firebaseio.com";

    private MapView mapView;
    private Marker driverMarker;
    private TextView tvCustomerStatus, tvLastUpdate;
    private Handler handler = new Handler(Looper.getMainLooper());
    private boolean firstZoomDone = false;

    private final Runnable pollRunnable = new Runnable() {
        @Override
        public void run() {
            fetchDriverData();
            handler.postDelayed(this, 4000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Configuration.getInstance().load(this, PreferenceManager.getDefaultSharedPreferences(this));
        Configuration.getInstance().setUserAgentValue(getPackageName());

        setContentView(R.layout.activity_main);

        tvCustomerStatus = findViewById(R.id.tvCustomerStatus);
        tvLastUpdate = findViewById(R.id.tvLastUpdate);
        mapView = findViewById(R.id.mapView);

        mapView.setTileSource(TileSourceFactory.MAPNIK);
        mapView.setMultiTouchControls(true);

        driverMarker = new Marker(mapView);
        driverMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
        mapView.getOverlays().add(driverMarker);

        handler.post(pollRunnable);
    }

    private void fetchDriverData() {
        new Thread(() -> {
            try {
                URL url = new URL(FIREBASE_URL + "/driver.json");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);

                if (conn.getResponseCode() == 200) {
                    BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line);
                    }
                    reader.close();

                    String body = sb.toString().trim();
                    if (!body.equals("null") && !body.isEmpty()) {
                        JSONObject obj = new JSONObject(body);
                        double lat = obj.optDouble("lat", 0.0);
                        double lng = obj.optDouble("lng", 0.0);
                        String status = obj.optString("status", "unknown");
                        long updated = obj.optLong("updated", 0L);

                        runOnUiThread(() -> updateUI(lat, lng, status, updated));
                    }
                }
                conn.disconnect();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }).start();
    }

    private void updateUI(double lat, double lng, String status, long updated) {
        if ("available".equals(status)) {
            tvCustomerStatus.setText("حالة السائق: فاضي 🟢");
        } else if ("busy".equals(status)) {
            tvCustomerStatus.setText("حالة السائق: مشغول 🔴");
        } else {
            tvCustomerStatus.setText("حالة السائق: غير معروف");
        }

        if (updated > 0) {
            String time = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date(updated));
            tvLastUpdate.setText("آخر تحديث: " + time);
        }

        if (lat != 0.0 || lng != 0.0) {
            GeoPoint point = new GeoPoint(lat, lng);
            driverMarker.setPosition(point);
            driverMarker.setTitle("موقع السائق");
            IMapController controller = mapView.getController();
            if (!firstZoomDone) {
                controller.setZoom(15.5);
                firstZoomDone = true;
            }
            controller.animateTo(point);
            mapView.invalidate();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mapView != null) mapView.onResume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mapView != null) mapView.onPause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(pollRunnable);
    }
}
