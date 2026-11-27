package com.lockguard.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.Image;
import android.media.ImageReader;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;
import android.util.Size;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.Locale;

public class CameraCaptureService extends Service {
    private static final String TAG = "LockGuardCapture";
    private static final String CHANNEL_ID = "lockguard_capture_channel";
    private static final int NOTIF_ID = 1042;

    public static final String EXTRA_ATTEMPT_NUMBER = "extra_attempt_number";
    public static final String EXTRA_NIGHT_FLASH = "extra_night_flash";
    public static final String EXTRA_ALARM_SOUND = "extra_alarm_sound";
    public static final String EXTRA_STEALTH_MODE = "extra_stealth_mode";

    private HandlerThread backgroundThread;
    private Handler backgroundHandler;
    private CameraDevice cameraDevice;
    private CameraCaptureSession captureSession;
    private ImageReader imageReader;
    private PowerManager.WakeLock captureWakeLock;

    private boolean nightFlash = true;
    private boolean alarmSound = false;
    private boolean stealthMode = false;
    private int attemptNumber = 1;

    @Override
    public void onCreate() {
        super.onCreate();
        backgroundThread = new HandlerThread("LockGuardCameraWorker");
        backgroundThread.start();
        backgroundHandler = new Handler(backgroundThread.getLooper());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            attemptNumber = intent.getIntExtra(EXTRA_ATTEMPT_NUMBER, 1);
            nightFlash = intent.getBooleanExtra(EXTRA_NIGHT_FLASH, new SettingsManager(this).isNightFlashEnabled());
            alarmSound = intent.getBooleanExtra(EXTRA_ALARM_SOUND, new SettingsManager(this).isAlarmSoundEnabled());
            stealthMode = intent.getBooleanExtra(EXTRA_STEALTH_MODE, new SettingsManager(this).isStealthModeEnabled());
        }

        createNotificationChannel();
        Notification notification = buildServiceNotification(stealthMode);
        startForeground(NOTIF_ID, notification);

        // Short wake lock only for the few milliseconds needed to snap and write the JPEG
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null && captureWakeLock == null) {
            captureWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LockGuard:CaptureLock");
            captureWakeLock.acquire(8000L);
        }

        if (alarmSound && !stealthMode) {
            playDeterrentTone();
        }

        backgroundHandler.post(this::openFrontCameraAndCapture);
        return START_NOT_STICKY;
    }

    private void playDeterrentTone() {
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                int maxVol = am.getStreamMaxVolume(AudioManager.STREAM_ALARM);
                am.setStreamVolume(AudioManager.STREAM_ALARM, Math.max(1, maxVol / 2), 0);
            }
            ToneGenerator toneGen = new ToneGenerator(AudioManager.STREAM_ALARM, 90);
            toneGen.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 700);
            backgroundHandler.postDelayed(toneGen::release, 800L);
        } catch (Exception e) {
            Log.w(TAG, "Unable to play alarm tone", e);
        }
    }

    private void openFrontCameraAndCapture() {
        CameraManager manager = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
        if (manager == null) {
            finishAndStop();
            return;
        }

        try {
            String frontCameraId = findFrontCameraId(manager);
            if (frontCameraId == null) {
                Log.w(TAG, "No front camera available");
                finishAndStop();
                return;
            }

            CameraCharacteristics characteristics = manager.getCameraCharacteristics(frontCameraId);
            Size targetSize = chooseCaptureSize(characteristics);
            imageReader = ImageReader.newInstance(targetSize.getWidth(), targetSize.getHeight(), ImageFormat.JPEG, 1);
            imageReader.setOnImageAvailableListener(reader -> {
                Image image = null;
                try {
                    image = reader.acquireLatestImage();
                    if (image != null) {
                        saveJpegImage(image);
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Error saving captured image", e);
                } finally {
                    if (image != null) image.close();
                    finishAndStop();
                }
            }, backgroundHandler);

            manager.openCamera(frontCameraId, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(@NonNull CameraDevice camera) {
                    cameraDevice = camera;
                    createCaptureSession();
                }

                @Override
                public void onDisconnected(@NonNull CameraDevice camera) {
                    camera.close();
                    cameraDevice = null;
                    finishAndStop();
                }

                @Override
                public void onError(@NonNull CameraDevice camera, int error) {
                    camera.close();
                    cameraDevice = null;
                    Log.e(TAG, "Camera error: " + error);
                    finishAndStop();
                }
            }, backgroundHandler);

        } catch (SecurityException se) {
            Log.e(TAG, "CAMERA permission missing", se);
            finishAndStop();
        } catch (CameraAccessException cae) {
            Log.e(TAG, "Camera access exception", cae);
            finishAndStop();
        }
    }

    private String findFrontCameraId(CameraManager manager) throws CameraAccessException {
        for (String id : manager.getCameraIdList()) {
            CameraCharacteristics chars = manager.getCameraCharacteristics(id);
            Integer lensFacing = chars.get(CameraCharacteristics.LENS_FACING);
            if (lensFacing != null && lensFacing == CameraCharacteristics.LENS_FACING_FRONT) {
                return id;
            }
        }
        String[] ids = manager.getCameraIdList();
        return ids.length > 0 ? ids[0] : null;
    }

    private Size chooseCaptureSize(CameraCharacteristics characteristics) {
        Size[] sizes = null;
        if (characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) != null) {
            sizes = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    .getOutputSizes(ImageFormat.JPEG);
        }
        if (sizes != null && sizes.length > 0) {
            // Pick a balanced medium resolution (~1280x720 or closest) for fast capture and low storage/battery usage
            Size best = sizes[sizes.length - 1];
            for (Size s : sizes) {
                if (s.getWidth() >= 640 && s.getWidth() <= 1600) {
                    best = s;
                    break;
                }
            }
            return best;
        }
        return new Size(640, 480);
    }

    private void createCaptureSession() {
        try {
            if (cameraDevice == null || imageReader == null) {
                finishAndStop();
                return;
            }

            cameraDevice.createCaptureSession(
                    Collections.singletonList(imageReader.getSurface()),
                    new CameraCaptureSession.StateCallback() {
                        @Override
                        public void onConfigured(@NonNull CameraCaptureSession session) {
                            captureSession = session;
                            issueStillCaptureRequest();
                        }

                        @Override
                        public void onConfigureFailed(@NonNull CameraCaptureSession session) {
                            Log.e(TAG, "Capture session configure failed");
                            finishAndStop();
                        }
                    },
                    backgroundHandler
            );
        } catch (Exception e) {
            Log.e(TAG, "Failed to create capture session", e);
            finishAndStop();
        }
    }

    private void issueStillCaptureRequest() {
        try {
            if (cameraDevice == null || captureSession == null || imageReader == null) {
                finishAndStop();
                return;
            }

            CaptureRequest.Builder builder = cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            builder.addTarget(imageReader.getSurface());
            builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO);

            // Night flash support when not in stealth mode and hardware supports AE mode
            if (nightFlash && !stealthMode) {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH);
            } else {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
                builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF);
            }

            captureSession.capture(builder.build(), new CameraCaptureSession.CaptureCallback() {
                @Override
                public void onCaptureFailed(@NonNull CameraCaptureSession session,
                                           @NonNull CaptureRequest request,
                                           @NonNull android.hardware.camera2.CaptureFailure failure) {
                    Log.e(TAG, "Still capture failed");
                    finishAndStop();
                }
            }, backgroundHandler);

        } catch (Exception e) {
            Log.e(TAG, "Error issuing still capture request", e);
            finishAndStop();
        }
    }

    private void saveJpegImage(Image image) throws IOException {
        ByteBuffer buffer = image.getPlanes()[0].getBuffer();
        byte[] bytes = new byte[buffer.remaining()];
        buffer.get(bytes);

        File outDir = new File(getFilesDir(), "captures");
        if (!outDir.exists() && !outDir.mkdirs()) {
            throw new IOException("Could not create captures directory");
        }

        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        File outFile = new File(outDir, "intruder_" + stamp + "_att" + attemptNumber + ".jpg");

        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            fos.write(bytes);
            fos.flush();
        }
        Log.d(TAG, "Saved capture: " + outFile.getAbsolutePath());
    }

    private void finishAndStop() {
        try {
            if (captureSession != null) {
                captureSession.close();
                captureSession = null;
            }
        } catch (Exception ignored) {}

        try {
            if (cameraDevice != null) {
                cameraDevice.close();
                cameraDevice = null;
            }
        } catch (Exception ignored) {}

        try {
            if (imageReader != null) {
                imageReader.close();
                imageReader = null;
            }
        } catch (Exception ignored) {}

        if (captureWakeLock != null && captureWakeLock.isHeld()) {
            try {
                captureWakeLock.release();
            } catch (Exception ignored) {}
        }

        stopForeground(true);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (backgroundThread != null) {
            backgroundThread.quitSafely();
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                int importance = stealthMode ? NotificationManager.IMPORTANCE_MIN : NotificationManager.IMPORTANCE_LOW;
                NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "LockGuard Service", importance);
                channel.setDescription("On-demand intruder capture worker");
                nm.createNotificationChannel(channel);
            }
        }
    }

    private Notification buildServiceNotification(boolean quietStealth) {
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(quietStealth ? getString(R.string.stealth_active) : getString(R.string.capturing_alert))
                .setOngoing(true)
                .setPriority(quietStealth ? NotificationCompat.PRIORITY_MIN : NotificationCompat.PRIORITY_LOW);
        return builder.build();
    }
}
