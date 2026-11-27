package com.lockguard.app;

import android.Manifest;
import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private static final int REQ_PERMISSIONS = 201;
    private static final int REQ_DEVICE_ADMIN = 202;

    private SettingsManager settings;
    private DevicePolicyManager dpm;
    private ComponentName adminComponent;

    // Sections corresponding to bottom navigation tabs
    private View sectionLockGuard;
    private View sectionPermissions;
    private View sectionLogs;
    private View sectionBatteryGuide;

    // Bottom navigation items
    private LinearLayout navCaptures, navPermissions, navLock, navDownload, navSettings;

    // Lock / Guard controls
    private TextView txtGuardStatusBadge;
    private TextView txtThresholdSummary;
    private Button btnToggleGuard;
    private Button btnTestFailedAttempt;
    private Button btnOpenCapturesFromGuard;
    private Button btnOpenPermissionsFromGuard;

    // Permissions controls
    private TextView txtCameraStatus, txtAdminStatus, txtBatteryStatus, txtNotifStatus;
    private Button btnCheckCamera, btnToggleAdmin, btnRequestBattery, btnRequestNotif;

    // Captures / Logs controls
    private RecyclerView recyclerCaptures;
    private View emptyCapturesView;
    private EditText edtSearchCaptures;
    private final List<CaptureRecord> allRecords = new ArrayList<>();
    private final List<CaptureRecord> filteredRecords = new ArrayList<>();
    private CapturesAdapter capturesAdapter;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        settings = new SettingsManager(this);
        dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        adminComponent = new ComponentName(this, IntruderAdminReceiver.class);

        bindViews();
        setupNavigation();
        setupGuardActions();
        setupPermissionsActions();
        setupCapturesLog();

        requestRuntimePermissionsIfNeeded();
        refreshAllStates();
        showSection("lock");
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshAllStates();
        loadCapturesFromDisk();
    }

    private void bindViews() {
        sectionLockGuard = findViewById(R.id.section_lock_guard);
        sectionPermissions = findViewById(R.id.section_permissions);
        sectionLogs = findViewById(R.id.section_logs);
        sectionBatteryGuide = findViewById(R.id.section_battery_guide);

        navCaptures = findViewById(R.id.nav_captures);
        navPermissions = findViewById(R.id.nav_permissions);
        navLock = findViewById(R.id.nav_lock);
        navDownload = findViewById(R.id.nav_download);
        navSettings = findViewById(R.id.nav_settings);

        txtGuardStatusBadge = findViewById(R.id.txt_guard_status_badge);
        txtThresholdSummary = findViewById(R.id.txt_threshold_summary);
        btnToggleGuard = findViewById(R.id.btn_toggle_guard);
        btnTestFailedAttempt = findViewById(R.id.btn_test_failed_attempt);
        btnOpenCapturesFromGuard = findViewById(R.id.btn_open_captures);
        btnOpenPermissionsFromGuard = findViewById(R.id.btn_open_permissions);

        txtCameraStatus = findViewById(R.id.txt_camera_status);
        txtAdminStatus = findViewById(R.id.txt_admin_status);
        txtBatteryStatus = findViewById(R.id.txt_battery_status);
        txtNotifStatus = findViewById(R.id.txt_notif_status);

        btnCheckCamera = findViewById(R.id.btn_check_camera);
        btnToggleAdmin = findViewById(R.id.btn_toggle_admin);
        btnRequestBattery = findViewById(R.id.btn_request_battery);
        btnRequestNotif = findViewById(R.id.btn_request_notif);

        recyclerCaptures = findViewById(R.id.recycler_captures);
        emptyCapturesView = findViewById(R.id.empty_captures_view);
        edtSearchCaptures = findViewById(R.id.edt_search_captures);
    }

    private void setupNavigation() {
        navCaptures.setOnClickListener(v -> {
            loadCapturesFromDisk();
            showSection("logs");
        });
        navPermissions.setOnClickListener(v -> showSection("permissions"));
        navLock.setOnClickListener(v -> showSection("lock"));
        navDownload.setOnClickListener(v -> showSection("battery"));
        navSettings.setOnClickListener(v -> openSettingsDialog());
    }

    private void showSection(String key) {
        sectionLockGuard.setVisibility("lock".equals(key) ? View.VISIBLE : View.GONE);
        sectionPermissions.setVisibility("permissions".equals(key) ? View.VISIBLE : View.GONE);
        sectionLogs.setVisibility("logs".equals(key) ? View.VISIBLE : View.GONE);
        sectionBatteryGuide.setVisibility("battery".equals(key) ? View.VISIBLE : View.GONE);
    }

    private void setupGuardActions() {
        btnToggleGuard.setOnClickListener(v -> {
            boolean nextState = !settings.isGuardEnabled();
            settings.setGuardEnabled(nextState);
            refreshAllStates();
            Toast.makeText(this, nextState ? "تم تفعيل الحارس" : "تم إيقاف الحارس", Toast.LENGTH_SHORT).show();
        });

        btnTestFailedAttempt.setOnClickListener(v -> {
            if (!hasCameraPermission()) {
                requestRuntimePermissionsIfNeeded();
                return;
            }
            int count = settings.incrementFailedAttempts();
            int threshold = settings.getAttemptThreshold();
            if (count >= threshold) {
                settings.resetFailedAttempts();
                Intent intent = new Intent(this, CameraCaptureService.class);
                intent.putExtra(CameraCaptureService.EXTRA_ATTEMPT_NUMBER, count);
                intent.putExtra(CameraCaptureService.EXTRA_NIGHT_FLASH, settings.isNightFlashEnabled());
                intent.putExtra(CameraCaptureService.EXTRA_ALARM_SOUND, settings.isAlarmSoundEnabled());
                intent.putExtra(CameraCaptureService.EXTRA_STEALTH_MODE, settings.isStealthModeEnabled());
                ContextCompat.startForegroundService(this, intent);
                Toast.makeText(this, "تم تنفيذ لقطة اختبارية", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "محاولة " + count + " من أصل " + threshold, Toast.LENGTH_SHORT).show();
            }
        });

        btnOpenCapturesFromGuard.setOnClickListener(v -> {
            loadCapturesFromDisk();
            showSection("logs");
        });

        btnOpenPermissionsFromGuard.setOnClickListener(v -> showSection("permissions"));
    }

    private void setupPermissionsActions() {
        btnCheckCamera.setOnClickListener(v -> {
            if (!hasCameraPermission()) {
                requestRuntimePermissionsIfNeeded();
            } else {
                Toast.makeText(this, "الكاميرا الأمامية جاهزة ومفعلة", Toast.LENGTH_SHORT).show();
            }
            refreshAllStates();
        });

        btnToggleAdmin.setOnClickListener(v -> {
            if (isAdminActive()) {
                dpm.removeActiveAdmin(adminComponent);
                refreshAllStates();
            } else {
                Intent intent = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
                intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent);
                intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "تفعيل رصد محاولات فشل فتح القفل");
                startActivityForResult(intent, REQ_DEVICE_ADMIN);
            }
        });

        btnRequestBattery.setOnClickListener(v -> {
            try {
                Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                intent.setData(Uri.parse("package:" + getPackageName()));
                startActivity(intent);
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            }
        });

        btnRequestNotif.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_PERMISSIONS);
            } else {
                Toast.makeText(this, "الإشعارات مفعلة", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void setupCapturesLog() {
        recyclerCaptures.setLayoutManager(new LinearLayoutManager(this));
        capturesAdapter = new CapturesAdapter(filteredRecords, (record, position) -> {
            File f = new File(record.filePath);
            if (f.exists()) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
            loadCapturesFromDisk();
        });
        recyclerCaptures.setAdapter(capturesAdapter);

        edtSearchCaptures.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterCaptures(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });
    }

    private void loadCapturesFromDisk() {
        allRecords.clear();
        File dir = new File(getFilesDir(), "captures");
        if (dir.exists() && dir.isDirectory()) {
            File[] files = dir.listFiles((d, name) -> name.endsWith(".jpg"));
            if (files != null && files.length > 0) {
                Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
                for (File f : files) {
                    allRecords.add(new CaptureRecord(f.getAbsolutePath(), CapturesAdapter.formatFileTimestamp(f), 1));
                }
            }
        }
        filterCaptures(edtSearchCaptures != null ? edtSearchCaptures.getText().toString() : "");
    }

    private void filterCaptures(String query) {
        filteredRecords.clear();
        String q = query == null ? "" : query.trim().toLowerCase();
        for (CaptureRecord r : allRecords) {
            if (q.isEmpty() || r.timestamp.toLowerCase().contains(q)) {
                filteredRecords.add(r);
            }
        }
        capturesAdapter.notifyDataSetChanged();
        boolean isEmpty = filteredRecords.isEmpty();
        recyclerCaptures.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        emptyCapturesView.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
    }

    private void openSettingsDialog() {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_guard_settings, null);

        Button btnAtt1 = dialogView.findViewById(R.id.btn_att_1);
        Button btnAtt2 = dialogView.findViewById(R.id.btn_att_2);
        Button btnAtt3 = dialogView.findViewById(R.id.btn_att_3);
        CheckBox chkNightFlash = dialogView.findViewById(R.id.chk_night_flash);
        CheckBox chkAlarmSound = dialogView.findViewById(R.id.chk_alarm_sound);
        CheckBox chkStealthMode = dialogView.findViewById(R.id.chk_stealth_mode);
        Button btnSave = dialogView.findViewById(R.id.btn_save_settings);
        Button btnCancel = dialogView.findViewById(R.id.btn_cancel_settings);

        final int[] selectedThreshold = {settings.getAttemptThreshold()};
        chkNightFlash.setChecked(settings.isNightFlashEnabled());
        chkAlarmSound.setChecked(settings.isAlarmSoundEnabled());
        chkStealthMode.setChecked(settings.isStealthModeEnabled());

        View.OnClickListener thresholdClick = v -> {
            if (v.getId() == R.id.btn_att_1) selectedThreshold[0] = 1;
            else if (v.getId() == R.id.btn_att_2) selectedThreshold[0] = 2;
            else if (v.getId() == R.id.btn_att_3) selectedThreshold[0] = 3;
            updateThresholdButtons(btnAtt1, btnAtt2, btnAtt3, selectedThreshold[0]);
        };

        btnAtt1.setOnClickListener(thresholdClick);
        btnAtt2.setOnClickListener(thresholdClick);
        btnAtt3.setOnClickListener(thresholdClick);
        updateThresholdButtons(btnAtt1, btnAtt2, btnAtt3, selectedThreshold[0]);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .setCancelable(true)
                .create();

        btnSave.setOnClickListener(v -> {
            settings.setAttemptThreshold(selectedThreshold[0]);
            settings.setNightFlashEnabled(chkNightFlash.isChecked());
            settings.setAlarmSoundEnabled(chkAlarmSound.isChecked());
            settings.setStealthModeEnabled(chkStealthMode.isChecked());
            settings.resetFailedAttempts();
            refreshAllStates();
            Toast.makeText(this, "تم حفظ الإعدادات وتطبيقها", Toast.LENGTH_SHORT).show();
            dialog.dismiss();
        });

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private void updateThresholdButtons(Button b1, Button b2, Button b3, int selected) {
        b1.setSelected(selected == 1);
        b2.setSelected(selected == 2);
        b3.setSelected(selected == 3);
    }

    private void refreshAllStates() {
        boolean guardActive = settings.isGuardEnabled();
        txtGuardStatusBadge.setText(guardActive ? "قيد المراقبة" : "متوقف");
        btnToggleGuard.setText(guardActive ? "إيقاف الحارس مؤقتاً" : "تفعيل الحارس");

        int threshold = settings.getAttemptThreshold();
        String thresholdLabel = threshold == 1 ? "من أول خطأ" : "بعد " + threshold + " محاولات";
        txtThresholdSummary.setText("الحساسية: " + thresholdLabel);

        boolean camOk = hasCameraPermission();
        txtCameraStatus.setText(camOk ? "مفعل" : "غير مفعل");

        boolean adminOk = isAdminActive();
        txtAdminStatus.setText(adminOk ? "مفعل" : "غير مفعل");
        btnToggleAdmin.setText(adminOk ? "إلغاء تفعيل مسؤول الجهاز" : "تفعيل مسؤول الجهاز");

        boolean batteryUnrestricted = isBatteryUnrestricted();
        txtBatteryStatus.setText(batteryUnrestricted ? "غير مقيد" : "مقيد");

        boolean notifOk = hasNotificationPermission();
        txtNotifStatus.setText(notifOk ? "مفعل" : "غير مفعل");
    }

    private boolean hasCameraPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    private boolean isAdminActive() {
        return dpm != null && dpm.isAdminActive(adminComponent);
    }

    private boolean isBatteryUnrestricted() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private void requestRuntimePermissionsIfNeeded() {
        List<String> needed = new ArrayList<>();
        if (!hasCameraPermission()) {
            needed.add(Manifest.permission.CAMERA);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission()) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!needed.isEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toArray(new String[0]), REQ_PERMISSIONS);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERMISSIONS) {
            refreshAllStates();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_DEVICE_ADMIN) {
            refreshAllStates();
        }
    }
}
