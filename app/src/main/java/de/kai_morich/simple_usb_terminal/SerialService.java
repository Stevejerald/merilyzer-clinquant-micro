package de.kai_morich.simple_usb_terminal;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.util.Scanner;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.app.NotificationCompat;

import java.io.IOException;
import java.util.ArrayDeque;

/**
 * create notification and queue serial data while activity is not in the foreground
 * use listener chain: SerialSocket -> SerialService -> UI fragment
 */
public class SerialService extends Service implements SerialListener {

    class SerialBinder extends Binder {
        SerialService getService() { return SerialService.this; }
    }

    private enum QueueType {Connect, ConnectError, Read, IoError}

    private static class QueueItem {
        QueueType type;
        ArrayDeque<byte[]> datas;
        Exception e;

        QueueItem(QueueType type) { this.type=type; if(type==QueueType.Read) init(); }
        QueueItem(QueueType type, Exception e) { this.type=type; this.e=e; }
        QueueItem(QueueType type, ArrayDeque<byte[]> datas) { this.type=type; this.datas=datas; }

        void init() { datas = new ArrayDeque<>(); }
        void add(byte[] data) { datas.add(data); }
    }

    private final Handler mainLooper;
    private final IBinder binder;
    private final ArrayDeque<QueueItem> queue1, queue2;
    private final QueueItem lastRead;

    private SerialSocket socket;
    private SerialListener listener;
    private boolean connected;
    
    // Background Matching Context
    private byte[] backgroundBuffer = new byte[0];
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final String API_BASE = "http://172.16.11.160:7005/api";
    private static final byte SOF = (byte) 0xAA;
    private static final byte EOF_BYTE = (byte) 0xF5;

    /**
     * Lifecylce
     */
    public SerialService() {
        mainLooper = new Handler(Looper.getMainLooper());
        binder = new SerialBinder();
        queue1 = new ArrayDeque<>();
        queue2 = new ArrayDeque<>();
        lastRead = new QueueItem(QueueType.Read);
    }

    @Override
    public void onDestroy() {
        cancelNotification();
        disconnect();
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    /**
     * Api
     */
    public void connect(SerialSocket socket) throws IOException {
        socket.connect(this);
        this.socket = socket;
        connected = true;
    }

    public void disconnect() {
        connected = false; // ignore data,errors while disconnecting
        cancelNotification();
        if(socket != null) {
            socket.disconnect();
            socket = null;
        }
    }

    public void write(byte[] data) throws IOException {
        if(!connected)
            throw new IOException("not connected");
        socket.write(data);
    }

    public void attach(SerialListener listener) {
        if(Looper.getMainLooper().getThread() != Thread.currentThread())
            throw new IllegalArgumentException("not in main thread");
        initNotification();
        cancelNotification();
        // use synchronized() to prevent new items in queue2
        // new items will not be added to queue1 because mainLooper.post and attach() run in main thread
        synchronized (this) {
            this.listener = listener;
        }
        for(QueueItem item : queue1) {
            switch(item.type) {
                case Connect:       listener.onSerialConnect      (); break;
                case ConnectError:  listener.onSerialConnectError (item.e); break;
                case Read:          listener.onSerialRead         (item.datas); break;
                case IoError:       listener.onSerialIoError      (item.e); break;
            }
        }
        for(QueueItem item : queue2) {
            switch(item.type) {
                case Connect:       listener.onSerialConnect      (); break;
                case ConnectError:  listener.onSerialConnectError (item.e); break;
                case Read:          listener.onSerialRead         (item.datas); break;
                case IoError:       listener.onSerialIoError      (item.e); break;
            }
        }
        queue1.clear();
        queue2.clear();
    }

    public void detach() {
        if(connected)
            createNotification();
        // items already in event queue (posted before detach() to mainLooper) will end up in queue1
        // items occurring later, will be moved directly to queue2
        // detach() and mainLooper.post run in the main thread, so all items are caught
        listener = null;
    }

    private void initNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel nc = new NotificationChannel(Constants.NOTIFICATION_CHANNEL, "Background service", NotificationManager.IMPORTANCE_LOW);
            nc.setShowBadge(false);
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            nm.createNotificationChannel(nc);
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    public boolean areNotificationsEnabled() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel nc = nm.getNotificationChannel(Constants.NOTIFICATION_CHANNEL);
        return nm.areNotificationsEnabled() && nc != null && nc.getImportance() > NotificationManager.IMPORTANCE_NONE;
    }

    private void createNotification() {
        Intent disconnectIntent = new Intent()
                .setPackage(getPackageName())
                .setAction(Constants.INTENT_ACTION_DISCONNECT);
        Intent restartIntent = new Intent()
                .setClassName(this, Constants.INTENT_CLASS_MAIN_ACTIVITY)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER);
        int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0;
        PendingIntent disconnectPendingIntent = PendingIntent.getBroadcast(this, 1, disconnectIntent, flags);
        PendingIntent restartPendingIntent = PendingIntent.getActivity(this, 1, restartIntent,  flags);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, Constants.NOTIFICATION_CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(getResources().getColor(R.color.colorPrimary))
                .setContentTitle(getResources().getString(R.string.app_name))
                .setContentText(socket != null ? "Connected to "+socket.getName() : "Background Service")
                .setContentIntent(restartPendingIntent)
                .setOngoing(true)
                .addAction(new NotificationCompat.Action(R.drawable.ic_clear_white_24dp, "Disconnect", disconnectPendingIntent));
        // @drawable/ic_notification created with Android Studio -> New -> Image Asset using @color/colorPrimaryDark as background color
        // Android < API 21 does not support vectorDrawables in notifications, so both drawables used here, are created as .png instead of .xml
        Notification notification = builder.build();
        startForeground(Constants.NOTIFY_MANAGER_START_FOREGROUND_SERVICE, notification);
    }

    private void cancelNotification() {
        stopForeground(true);
    }

    /**
     * SerialListener
     */
    public void onSerialConnect() {
        if(connected) {
            synchronized (this) {
                if (listener != null) {
                    mainLooper.post(() -> {
                        if (listener != null) {
                            listener.onSerialConnect();
                        } else {
                            queue1.add(new QueueItem(QueueType.Connect));
                        }
                    });
                } else {
                    queue2.add(new QueueItem(QueueType.Connect));
                }
            }
        }
    }

    public void onSerialConnectError(Exception e) {
        if(connected) {
            synchronized (this) {
                if (listener != null) {
                    mainLooper.post(() -> {
                        if (listener != null) {
                            listener.onSerialConnectError(e);
                        } else {
                            queue1.add(new QueueItem(QueueType.ConnectError, e));
                            disconnect();
                        }
                    });
                } else {
                    queue2.add(new QueueItem(QueueType.ConnectError, e));
                    disconnect();
                }
            }
        }
    }

    public void onSerialRead(ArrayDeque<byte[]> datas) { throw new UnsupportedOperationException(); }

    /**
     * reduce number of UI updates by merging data chunks.
     * Data can arrive at hundred chunks per second, but the UI can only
     * perform a dozen updates if receiveText already contains much text.
     *
     * On new data inform UI thread once (1).
     * While not consumed (2), add more data (3).
     */
    public void onSerialRead(byte[] data) {
        if(connected) {
            synchronized (this) {
                if (listener != null) {
                    boolean first;
                    synchronized (lastRead) {
                        first = lastRead.datas.isEmpty(); // (1)
                        lastRead.add(data); // (3)
                    }
                    if(first) {
                        mainLooper.post(() -> {
                            ArrayDeque<byte[]> datas;
                            synchronized (lastRead) {
                                datas = lastRead.datas;
                                lastRead.init(); // (2)
                            }
                            if (listener != null) {
                                listener.onSerialRead(datas);
                            } else {
                                queue1.add(new QueueItem(QueueType.Read, datas));
                                processBackgroundData(datas);
                            }
                        });
                    }
                } else {
                    if(queue2.isEmpty() || queue2.getLast().type != QueueType.Read)
                        queue2.add(new QueueItem(QueueType.Read));
                    queue2.getLast().add(data);
                    
                    ArrayDeque<byte[]> backgroundQueue = new ArrayDeque<>();
                    backgroundQueue.add(data);
                    processBackgroundData(backgroundQueue);
                }
            }
        }
    }

    private void processBackgroundData(ArrayDeque<byte[]> datas) {
        for (byte[] data : datas) {
            byte[] combined = new byte[backgroundBuffer.length + data.length];
            System.arraycopy(backgroundBuffer, 0, combined, 0, backgroundBuffer.length);
            System.arraycopy(data, 0, combined, backgroundBuffer.length, data.length);
            backgroundBuffer = combined;
        }

        int startIdx = -1;
        for (int i = 0; i < backgroundBuffer.length; i++) {
            if (backgroundBuffer[i] == SOF) {
                startIdx = i;
                break;
            }
        }

        if (startIdx != -1) {
            int endIdx = -1;
            for (int i = startIdx + 1; i < backgroundBuffer.length; i++) {
                if (backgroundBuffer[i] == EOF_BYTE) {
                    endIdx = i;
                    break;
                }
            }

            if (endIdx != -1) {
                byte[] frame = java.util.Arrays.copyOfRange(backgroundBuffer, startIdx, endIdx + 1);
                backgroundBuffer = java.util.Arrays.copyOfRange(backgroundBuffer, endIdx + 1, backgroundBuffer.length);
                matchAndSyncFrame(frame);
            }
        }
        
        if (backgroundBuffer.length > 4096) backgroundBuffer = new byte[0];
    }

    private void matchAndSyncFrame(byte[] frame) {
        if (frame.length < 22) return;
        String machineSampleId = new String(frame, 3, 6).trim();
        if (machineSampleId.isEmpty() || machineSampleId.equals("000000")) return;

        Log.d("SerialService", "Background Match Detected ID: " + machineSampleId);

        executor.execute(() -> {
            try {
                android.content.SharedPreferences prefs = getSharedPreferences("LIS_PREFS", Context.MODE_PRIVATE);
                String token = prefs.getString("token", "");

                // 1. Find Worklist Entry
                URL wlUrl = new URL(API_BASE + "/lab/worklist-by-id/" + machineSampleId);
                HttpURLConnection wlConn = (HttpURLConnection) wlUrl.openConnection();
                wlConn.setRequestProperty("Authorization", "Bearer " + token);
                
                if (wlConn.getResponseCode() == 200) {
                    Scanner s = new Scanner(wlConn.getInputStream(), "UTF-8");
                    JSONObject wlRes = new JSONObject(s.useDelimiter("\\A").next());
                    if (!wlRes.optBoolean("success") || !wlRes.has("test")) return;
                    JSONObject test = wlRes.getJSONObject("test");

                    // 2. Parse Frame
                    int testCode = frame[1] & 0xFF;
                    int unitCode = frame[2] & 0xFF;
                    float val = ByteBuffer.wrap(frame).getFloat(9);
                    
                    String[] TEST_NAMES = { "UNKNOWN", "ALP", "ALT", "AMY", "AST", "CHO", "CKMB", "CKNAC", "GGT", "GLU", "LDH", "TRIG", "UREA", "URIC-ACID", "ALB", "TBIL", "CAL-A", "CAL-O", "CHL", "CREAT", "DBIL", "HDL", "PHO", "TP", "MICRO PROTEIN", "HBA1C", "ASO LATEX", "CRP LATEX", "RF LATEX", "D DIMER", "DYE340", "DYE505", "DYE620" };
                    String pName = (testCode < TEST_NAMES.length) ? TEST_NAMES[testCode] : "Test-" + testCode;

                    // 3. Sync Results
                    JSONArray arr = new JSONArray();
                    JSONObject o = new JSONObject();
                    o.put("parameter_name", pName);
                    o.put("result_value", String.format("%.1f", val));
                    o.put("flag", "Normal");
                    arr.put(o);

                    JSONObject body = new JSONObject();
                    body.put("sample_id", test.getString("sample_id"));
                    body.put("bill_item_id", test.getInt("bill_item_id"));
                    body.put("test_id", test.getInt("test_id"));
                    body.put("machine_no", "Cliniquant-Micro-Mobile");
                    body.put("results", arr);
                    body.put("status", "Test Done");

                    HttpURLConnection syncConn = (HttpURLConnection) new URL(API_BASE + "/lab/save-test-results").openConnection();
                    syncConn.setRequestMethod("POST");
                    syncConn.setRequestProperty("Content-Type", "application/json");
                    syncConn.setRequestProperty("Authorization", "Bearer " + token);
                    syncConn.setDoOutput(true);
                    syncConn.getOutputStream().write(body.toString().getBytes("UTF-8"));
                    
                    if (syncConn.getResponseCode() == 200) {
                        Log.d("SerialService", "Background Sync Success for " + machineSampleId);
                    }
                }
            } catch (Exception e) {
                Log.e("BackgroundSync", e.toString());
            }
        });
    }

    public void onSerialIoError(Exception e) {
        if(connected) {
            synchronized (this) {
                if (listener != null) {
                    mainLooper.post(() -> {
                        if (listener != null) {
                            listener.onSerialIoError(e);
                        } else {
                            queue1.add(new QueueItem(QueueType.IoError, e));
                            disconnect();
                        }
                    });
                } else {
                    queue2.add(new QueueItem(QueueType.IoError, e));
                    disconnect();
                }
            }
        }
    }

}
