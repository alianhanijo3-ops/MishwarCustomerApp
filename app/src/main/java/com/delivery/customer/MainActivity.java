package com.delivery.customer;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.widget.Button;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONObject;
import org.osmdroid.api.IMapController;
import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.XYTileSource;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private static final String FIREBASE_URL = "https://deliverytracker-6c9e0-default-rtdb.firebaseio.com";
    private static final String DRIVER_PHONE = "0778085406";

    private MapView mapView;
    private Marker driverMarker;
    private TextView tvCustomerStatus, tvCoordsCustomer, tvLastUpdate;
    private Button btnCallDriver;
    private final Handler handler = new Handler(Looper.getMainLooper());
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

        Configuration osmConfig = Configuration.getInstance();
        osmConfig.load(this, PreferenceManager.getDefaultSharedPreferences(this));
        osmConfig.setUserAgentValue(getPackageName() + "/1.0");
        File basePath = new File(getCacheDir(), "osmdroid");
        File tileCache = new File(basePath, "tiles");
        osmConfig.setOsmdroidBasePath(basePath);
        osmConfig.setOsmdroidTileCache(tileCache);

        setContentView(R.layout.activity_main);

        tvCustomerStatus = findViewById(R.id.tvCustomerStatus);
        tvCoordsCustomer = findViewById(R.id.tvCoordsCustomer);
        tvLastUpdate = findViewById(R.id.tvLastUpdate);
        btnCallDriver = findViewById(R.id.btnCallDriver);
        mapView = findViewById(R.id.mapView);

        XYTileSource googleLikeTiles = new XYTileSource(
                "CartoVoyager",
                0,
                20,
                256,
                ".png",
                new String[]{
                        "https://a.basemaps.cartocdn.com/rastertiles/voyager/",
                        "https://b.basemaps.cartocdn.com/rastertiles/voyager/",
                        "https://c.basemaps.cartocdn.com/rastertiles/voyager/"
                }
        );

        mapView.setTileSource(googleLikeTiles);
        mapView.setMultiTouchControls(true);
        mapView.setBuiltInZoomControls(false);
        mapView.setUseDataConnection(true);

        driverMarker = new Marker(mapView);
        driverMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER);
        driverMarker.setIcon(createCarIcon());
        mapView.getOverlays().add(driverMarker);

        btnCallDriver.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_DIAL);
            intent.setData(Uri.parse("tel:" + DRIVER_PHONE));
            startActivity(intent);
        });

        handler.post(pollRunnable);
    }

    private BitmapDrawable createCarIcon() {
        int size = 110;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);

        Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgPaint.setColor(Color.WHITE);
        canvas.drawCircle(size / 2f, size / 2f, size / 2f - 4f, bgPaint);

        Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        borderPaint.setColor(Color.parseColor("#1E88E5"));
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(6f);
        canvas.drawCircle(size / 2f, size / 2f, size / 2f - 4f, borderPaint);

        Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setTextSize(58f);
        textPaint.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float y = size / 2f - (fm.ascent + fm.descent) / 2f;
        canvas.drawText("🚘", size / 2f, y, textPaint);

        return new BitmapDrawable(getResources(), bitmap);
    }

    private void fetchDriverData() {
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(FIREBASE_URL + "/driver.json");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(7000);
                conn.setReadTimeout(7000);

                int code = conn.getResponseCode();
                if (code == 200) {
                    BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line);
                    }
                    reader.close();

                    String body = sb.toString().trim();
                    if (body.equals("null") || body.isEmpty()) {
                        runOnUiThread(() -> {
                            tvCustomerStatus.setText("حالة السائق: لا توجد بيانات في قاعدة البيانات");
                            tvCoordsCustomer.setText("تأكد من تشغيل البث في تطبيق السائق");
                        });
                        return;
                    }

                    JSONObject obj = new JSONObject(body);
                    double lat = obj.optDouble("lat", Double.NaN);
                    double lng = obj.optDouble("lng", Double.NaN);
                    String status = obj.optString("status", "unknown");
                    long updated = obj.optLong("updated", 0L);

                    runOnUiThread(() -> updateUI(lat, lng, status, updated));
                } else {
                    final int errCode = code;
                    runOnUiThread(() -> tvCustomerStatus.setText("خطأ اتصال Firebase: " + errCode));
                }
            } catch (Exception e) {
                final String errMsg = e.getClass().getSimpleName() + ": " + e.getMessage();
                runOnUiThread(() -> tvCustomerStatus.setText("تعذر جلب البيانات (" + errMsg + ")"));
            } finally {
                if (conn != null) conn.disconnect();
            }
        }).start();
    }

    private void updateUI(double lat, double lng, String status, long updated) {
        if ("available".equals(status)) {
            tvCustomerStatus.setText("حالة السائق: فاضي 🟢");
        } else if ("busy".equals(status)) {
            tvCustomerStatus.setText("حالة السائق: مشغول 🔴");
        } else {
            tvCustomerStatus.setText("حالة السائق: غير معروف (" + status + ")");
        }

        if (updated > 0) {
            String time = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date(updated));
            tvLastUpdate.setText("آخر تحديث: " + time);
        }

        if (!Double.isNaN(lat) && !Double.isNaN(lng) && (lat != 0.0 || lng != 0.0)) {
            tvCoordsCustomer.setText(String.format(Locale.US, "الموقع: %.5f, %.5f", lat, lng));
            GeoPoint point = new GeoPoint(lat, lng);
            driverMarker.setPosition(point);
            driverMarker.setTitle("موقع السائق");
            IMapController controller = mapView.getController();
            if (!firstZoomDone) {
                controller.setZoom(16.0);
                firstZoomDone = true;
            }
            controller.animateTo(point);
            mapView.invalidate();
        } else {
            tvCoordsCustomer.setText("الموقع: لم يتم استلام إحداثيات GPS بعد");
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
