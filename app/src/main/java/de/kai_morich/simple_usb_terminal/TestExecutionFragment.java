package de.kai_morich.simple_usb_terminal;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.hoho.android.usbserial.driver.UsbSerialDriver;
import com.hoho.android.usbserial.driver.UsbSerialPort;
import com.hoho.android.usbserial.driver.UsbSerialProber;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Professional Test Execution Screen for LIS App
 * Replaces the raw Terminal screen for the end-user.
 */
public class TestExecutionFragment extends Fragment implements SerialListener {

    private enum Connected { False, Pending, True }

    private final Handler mainLooper = new Handler(Looper.getMainLooper());
    private SerialService service;
    private Connected connected = Connected.False;
    private int baudRate;
    
    // LIS Context
    private String sampleId, testName, patientName;
    private int billItemId, testId;
    private boolean isSubmitted = false;
    private boolean isHL7 = false;

    // UI Components
    private TextView tvStatus, tvTestName, tvSampleId, tvPatientName, tvPreviewValue, tvPreviewLabel;
    private ProgressBar progress;
    private ImageView successIcon;
    private LinearLayout resultsContainer, resultsList;
    private Button btnSubmit, btnCancel;

    // Protocol Logic
    private static final byte SOF = (byte) 0xAA;
    private static final byte EOF_BYTE = (byte) 0xF5;
    private byte[] rawBuffer = new byte[0];
    private final ArrayList<ParsedResult> parsedResults = new ArrayList<>();
    
    private static final String API_BASE = "http://172.16.11.160:7005/api";
    private final ExecutorService netExecutor = Executors.newSingleThreadExecutor();

    private static final String[] TEST_NAMES = { "UNKNOWN", "ALP", "ALT", "AMY", "AST", "CHO", "CKMB", "CKNAC", "GGT", "GLU", "LDH", "TRIG", "UREA", "URIC-ACID", "ALB", "TBIL", "CAL-A", "CAL-O", "CHL", "CREAT", "DBIL", "HDL", "PHO", "TP", "MICRO PROTEIN", "HBA1C", "ASO LATEX", "CRP LATEX", "RF LATEX", "D DIMER", "DYE340", "DYE505", "DYE620" };
    private static final String[] UNIT_NAMES = { "g/L", "ug/dL", "mmol/L", "U/L", "mg/dL", "umol/L", "mg/L", "g/dL", "nmol/L", "U/ml", "ng/ml", "ug/ml", "ug%", "mEq/L", "%", "" };

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        baudRate = getArguments().getInt("baud", 9600);
        sampleId = getArguments().getString("sample_id");
        testName = getArguments().getString("test_name");
        patientName = getArguments().getString("patient_name", "Unknown Patient");
        billItemId = getArguments().getInt("bill_item_id", -1);
        testId = getArguments().getInt("test_id", -1);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_test_execution, container, false);
        
        tvStatus = view.findViewById(R.id.tv_status_message);
        tvTestName = view.findViewById(R.id.tv_test_name);
        tvSampleId = view.findViewById(R.id.tv_sample_id);
        tvPatientName = view.findViewById(R.id.tv_patient_name);

        progress = view.findViewById(R.id.status_progress);
        successIcon = view.findViewById(R.id.status_success_icon);
        resultsContainer = view.findViewById(R.id.layout_results_container);
        resultsList = view.findViewById(R.id.results_list);
        btnSubmit = view.findViewById(R.id.btn_submit);
        btnCancel = view.findViewById(R.id.btn_cancel);

        tvTestName.setText(testName);
        tvSampleId.setText(sampleId);
        tvPatientName.setText(patientName);

        btnSubmit.setOnClickListener(v -> postResults());
        btnCancel.setOnClickListener(v -> getParentFragmentManager().popBackStack());

        return view;
    }

    @Override
    public void onStart() {
        super.onStart();
        Intent intent = new Intent(getActivity(), SerialService.class);
        getActivity().bindService(intent, new android.content.ServiceConnection() {
            @Override public void onServiceConnected(android.content.ComponentName name, android.os.IBinder ibinder) {
                service = ((SerialService.SerialBinder) ibinder).getService();
                service.attach(TestExecutionFragment.this);
                connect();
            }
            @Override public void onServiceDisconnected(android.content.ComponentName name) { service = null; }
        }, Context.BIND_AUTO_CREATE);
    }

    private void connect() {
        try {
            UsbManager usbManager = (UsbManager) getActivity().getSystemService(Context.USB_SERVICE);
            UsbSerialDriver targetDriver = null;
            UsbDevice targetDevice = null;
            
            for(UsbDevice device : usbManager.getDeviceList().values()) {
                UsbSerialDriver driver = UsbSerialProber.getDefaultProber().probeDevice(device);
                if(driver == null) driver = CustomProber.getCustomProber().probeDevice(device);
                if(driver != null) {
                    targetDriver = driver;
                    targetDevice = device;
                    break;
                }
            }

            if (targetDriver == null) {
                tvStatus.setText("No USB Analyzer found.");
                progress.setVisibility(View.GONE);
                return;
            }

            UsbDeviceConnection connection = usbManager.openDevice(targetDevice);
            if (connection == null) {
                tvStatus.setText("USB Permission Denied.");
                progress.setVisibility(View.GONE);
                return;
            }

            UsbSerialPort port = targetDriver.getPorts().get(0);
            port.open(connection);
            
            int dataBits = 8;
            int parity = UsbSerialPort.PARITY_NONE;
            int baud = baudRate;

            // Intelligent Protocol Selection (Matching LIS-Agent logic)
            if (testName.toLowerCase().contains("celquant") || baudRate == 115200) {
                isHL7 = true;
                baud = 115200;
                dataBits = 7;
                parity = UsbSerialPort.PARITY_EVEN;
                tvStatus.setText("Connected (CelQuant HL7 - 7E1)");
            } else {
                isHL7 = false;
                tvStatus.setText("Connected (Standard Binary - 8N1)");
            }

            port.setParameters(baud, dataBits, UsbSerialPort.STOPBITS_1, parity);

            SerialSocket socket = new SerialSocket(getActivity().getApplicationContext(), connection, port);
            service.connect(socket);
        } catch (Exception e) {
            onSerialConnectError(e);
        }
    }

    @Override
    public void onSerialConnect() {
        connected = Connected.True;
        mainLooper.post(() -> tvStatus.setText("Connected. Waiting for analyzer data..."));
    }

    @Override
    public void onSerialConnectError(Exception e) {
        mainLooper.post(() -> {
            tvStatus.setText("Connection Failed: " + e.getMessage());
            progress.setVisibility(View.GONE);
        });
    }

    @Override
    public void onSerialRead(byte[] data) {
        if (isSubmitted) return; // Ignore any data after submission
        
        byte[] combined = new byte[rawBuffer.length + data.length];
        System.arraycopy(rawBuffer, 0, combined, 0, rawBuffer.length);
        System.arraycopy(data, 0, combined, rawBuffer.length, data.length);
        rawBuffer = combined;

        if (isHL7) {
            processHL7Framing();
        } else {
            processBinaryFraming();
        }
    }

    private void processBinaryFraming() {
        int startIdx = -1;
        for (int i = 0; i < rawBuffer.length; i++) { if (rawBuffer[i] == SOF) { startIdx = i; break; } }
        
        if (startIdx != -1) {
            int endIdx = -1;
            for (int i = startIdx + 1; i < rawBuffer.length; i++) { if (rawBuffer[i] == EOF_BYTE) { endIdx = i; break; } }
            
            if (endIdx != -1) {
                byte[] frame = Arrays.copyOfRange(rawBuffer, startIdx, endIdx + 1);
                rawBuffer = Arrays.copyOfRange(rawBuffer, endIdx + 1, rawBuffer.length);
                ParsedResult result = parseFrame(frame);
                if (result != null) {
                    parsedResults.add(result);
                    mainLooper.post(() -> showResult(result));
                }
            }
        }
    }

    private void processHL7Framing() {
        String raw = new String(rawBuffer);
        int start = raw.indexOf("\u000b"); // \x0B
        int end = raw.indexOf("\u001c\r"); // \x1C\x0D

        if (start != -1 && end != -1 && end > start) {
            String msg = raw.substring(start + 1, end);
            rawBuffer = raw.substring(end + 2).getBytes();
            
            List<ParsedResult> results = parseHL7(msg);
            for (ParsedResult r : results) {
                parsedResults.add(r);
                mainLooper.post(() -> showResult(r));
            }
        }
    }

    private void showResult(ParsedResult r) {
        // Prevent duplicate parameters in same session
        for(ParsedResult existing : parsedResults) {
            if(existing.paramName.equals(r.paramName) && existing != r) {
                // If it's a newer version of the same parameter, we could update it, 
                // but usually machines send multiple parameters sequentially (GLU, UREA, etc.)
                return; 
            }
        }

        tvStatus.setText("Parameters Captured: " + parsedResults.size());
        progress.setVisibility(View.GONE);
        successIcon.setVisibility(View.VISIBLE);
        resultsContainer.setVisibility(View.VISIBLE);
        
        // Add row to UI
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, 16, 0, 16);
        
        TextView tvName = new TextView(getContext());
        tvName.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1.5f));
        tvName.setText(r.paramName);
        tvName.setTextColor(0xFF2D3748);
        
        TextView tvVal = new TextView(getContext());
        tvVal.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1.0f));
        tvVal.setText(r.value);
        tvVal.setGravity(android.view.Gravity.CENTER);
        tvVal.setTextColor(0xFF2D3748);
        tvVal.setTypeface(null, android.graphics.Typeface.BOLD);
        
        TextView tvUnit = new TextView(getContext());
        tvUnit.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1.0f));
        tvUnit.setText(r.unit);
        tvUnit.setGravity(android.view.Gravity.END);
        tvUnit.setTextColor(0xFF718096);
        
        row.addView(tvName);
        row.addView(tvVal);
        row.addView(tvUnit);
        resultsList.addView(row);
        
        btnSubmit.setEnabled(true);
    }

    private List<ParsedResult> parseHL7(String msg) {
        List<ParsedResult> results = new ArrayList<>();
        String[] lines = msg.split("[\\r\\n]+");
        
        for (String line : lines) {
            if (line.startsWith("OBX|")) {
                String[] f = line.split("\\|");
                if (f.length < 6) continue;
                
                String idField = f[3];
                String value = f[5];
                String unit = f.length > 6 ? f[6] : "";
                String refRange = f.length > 7 ? f[7] : "";
                
                String[] idParts = idField.split("\\^");
                String label = idParts.length > 1 ? idParts[1] : idParts[0];
                
                // Map common CBC labels (matching LIS-Agent LABEL_MAP)
                String paramName = label.toUpperCase().replaceAll("\\s+", "");
                if (paramName.equals("LYM#")) paramName = "Lymph#";
                if (paramName.equals("LYM%")) paramName = "Lymph%";
                if (paramName.equals("HB")) paramName = "HGB";
                
                try {
                    Double.parseDouble(value); // Validate numeric
                    results.add(new ParsedResult(paramName, value, unit, "", refRange));
                } catch (Exception ignored) {}
            }
        }
        return results;
    }

    private ParsedResult parseFrame(byte[] frame) {
        if (frame.length < 22) return null;
        int testCode = frame[1] & 0xFF;
        int unitCode = frame[2] & 0xFF;
        String tName = (testCode < TEST_NAMES.length) ? TEST_NAMES[testCode] : "Test-" + testCode;
        String uName = (unitCode < UNIT_NAMES.length) ? UNIT_NAMES[unitCode] : "";
        String pId = new String(frame, 3, 6).trim();
        ByteBuffer bb = ByteBuffer.wrap(frame);
        float val = bb.getFloat(9);
        float high = bb.getFloat(13);
        float low = bb.getFloat(17);
        return new ParsedResult(tName, String.format("%.1f", val), uName, pId, String.format("%.1f - %.1f", low, high));
    }

    private void postResults() {
        btnSubmit.setEnabled(false);
        tvStatus.setText("Submitting results...");
        netExecutor.execute(() -> {
            try {
                android.content.SharedPreferences prefs = getActivity().getSharedPreferences("LIS_PREFS", Context.MODE_PRIVATE);
                String token = prefs.getString("token", "");
                JSONArray arr = new JSONArray();
                for (ParsedResult r : parsedResults) {
                    JSONObject o = new JSONObject();
                    o.put("parameter_name", r.paramName); o.put("result_value", r.value); o.put("parameter_unit", r.unit); o.put("reference_range", r.refRange); o.put("flag", "Normal");
                    arr.put(o);
                }
                JSONObject body = new JSONObject();
                body.put("sample_id", sampleId); body.put("machine_no", "Cliniquant-Micro-01"); body.put("bill_item_id", billItemId); body.put("test_id", testId); body.put("test_name", testName); body.put("results", arr);
                if(!parsedResults.isEmpty()) {
                    try {
                        body.put("patient_id", Integer.parseInt(parsedResults.get(0).patientId));
                    } catch(Exception ignored) {}
                }

                HttpURLConnection conn = (HttpURLConnection) new URL(API_BASE + "/lab/save-test-results").openConnection();
                conn.setRequestMethod("POST"); conn.setRequestProperty("Content-Type", "application/json"); conn.setRequestProperty("Authorization", "Bearer " + token);
                conn.setDoOutput(true);
                OutputStream os = conn.getOutputStream(); os.write(body.toString().getBytes("UTF-8")); os.close();
                
                int code = conn.getResponseCode();
                mainLooper.post(() -> {
                    if (code == 200 || code == 201) {
                        isSubmitted = true;
                        Toast.makeText(getActivity(), "Results Synced Successfully", Toast.LENGTH_SHORT).show();
                        tvStatus.setText("COMPLETED - Results Sent");
                        tvStatus.setTextColor(0xFF38A169); // Green
                        btnSubmit.setVisibility(View.GONE);
                        btnCancel.setText("Close");
                    } else {
                        Toast.makeText(getActivity(), "Sync Failed: " + code, Toast.LENGTH_SHORT).show();
                        btnSubmit.setEnabled(true);
                    }
                });
            } catch (Exception e) {
                mainLooper.post(() -> { Toast.makeText(getActivity(), "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show(); btnSubmit.setEnabled(true); });
            }
        });
    }

    @Override public void onSerialRead(ArrayDeque<byte[]> datas) { for (byte[] d : datas) onSerialRead(d); }
    @Override public void onSerialIoError(Exception e) { onSerialConnectError(e); }

    static class ParsedResult {
        String paramName, value, unit, patientId, refRange;
        ParsedResult(String p, String v, String u, String pid, String r) { paramName = p; value = v; unit = u; patientId = pid; refRange = r; }
    }
}
