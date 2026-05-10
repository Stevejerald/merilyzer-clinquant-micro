package de.kai_morich.simple_usb_terminal;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ImageView;
import android.app.AlertDialog;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.ListFragment;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Scanner;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class WorklistFragment extends ListFragment {

    public static class WorklistItem {
        String patientName;
        String testName;
        String sampleId;
        String shortId;
        int billItemId;
        int testId;
        String status;

        public WorklistItem(String patientName, String testName, String sampleId, String shortId, int billItemId, int testId, String status) {
            this.patientName = patientName;
            this.testName = testName;
            this.sampleId = sampleId;
            this.shortId = shortId;
            this.billItemId = billItemId;
            this.testId = testId;
            this.status = status;
        }
    }

    private final ArrayList<WorklistItem> listItems = new ArrayList<>();
    private ArrayAdapter<WorklistItem> listAdapter;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private static final String API_BASE = "http://172.16.11.160:7005/api";

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setHasOptionsMenu(true);
        listAdapter = new ArrayAdapter<WorklistItem>(getActivity(), 0, listItems) {
            @NonNull
            @Override
            public View getView(int position, @Nullable View view, @NonNull ViewGroup parent) {
                WorklistItem item = listItems.get(position);
                if (view == null)
                    view = getActivity().getLayoutInflater().inflate(R.layout.worklist_item, parent, false);

                TextView txtPatientName = view.findViewById(R.id.text_patient_name);
                TextView txtTestName = view.findViewById(R.id.text_test_name);
                TextView txtRegNo = view.findViewById(R.id.text_reg_no);
                TextView txtShortId = view.findViewById(R.id.text_short_id);
                TextView txtStatus = view.findViewById(R.id.text_status);

                txtPatientName.setText(item.patientName);
                txtTestName.setText(item.testName);
                txtRegNo.setText(item.sampleId != null && !item.sampleId.equals("null") && !item.sampleId.isEmpty() ? "ID: " + item.sampleId : "Reg: " + item.billItemId);
                txtShortId.setText(item.shortId != null && !item.shortId.equals("null") && !item.shortId.isEmpty() ? "Short ID: " + item.shortId : "");
                txtStatus.setText(item.status);

                View btnAction = view.findViewById(R.id.btn_action);
                if (item.status.equals("Pending")) {
                    ((TextView)btnAction).setText("Acknowledge");
                    btnAction.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF2563EB));
                } else {
                    ((TextView)btnAction).setText("🚀 Run Test");
                    btnAction.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF059669));
                }

                final View finalView = view;
                btnAction.setOnClickListener(v -> {
                    if (item.status.equals("Pending")) {
                        handleAcknowledge(item);
                    } else {
                        onListItemClick(getListView(), finalView, position, item.billItemId);
                    }
                });

                return view;
            }
        };
    }

    @Override
    public void onActivityCreated(@Nullable Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);
        setEmptyText("No pending tests");
        setListAdapter(listAdapter);
    }

    @Override
    public void onResume() {
        super.onResume();
        fetchWorklist();
    }

    @Override
    public void onCreateOptionsMenu(@NonNull Menu menu, MenuInflater inflater) {
        inflater.inflate(R.menu.menu_devices, menu); // Reusing the refresh icon
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.refresh) {
            fetchWorklist();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void fetchWorklist() {
        SharedPreferences prefs = getActivity().getSharedPreferences("LIS_PREFS", Context.MODE_PRIVATE);
        String token = prefs.getString("token", "");
        String branchId = prefs.getString("branch_id", "11");
        String roleLevel = prefs.getString("role_level", "Branch");

        executor.execute(() -> {
            try {
                URL url = new URL(API_BASE + "/lab/worklist?branch_id=" + branchId + "&role_level=" + roleLevel);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setRequestProperty("Authorization", "Bearer " + token);

                int responseCode = conn.getResponseCode();
                if (responseCode == 200) {
                    Scanner scanner = new Scanner(conn.getInputStream(), "UTF-8");
                    String response = scanner.useDelimiter("\\A").hasNext() ? scanner.next() : "";
                    scanner.close();

                    JSONObject resObj = new JSONObject(response);
                    JSONArray worklistArr = resObj.getJSONArray("worklist");

                    listItems.clear();
                    for (int i = 0; i < worklistArr.length(); i++) {
                        JSONObject obj = worklistArr.getJSONObject(i);
                        listItems.add(new WorklistItem(
                                obj.getString("patient_name"),
                                obj.getString("test_name"),
                                obj.optString("sample_id", ""),
                                obj.optString("short_id", ""),
                                obj.getInt("bill_item_id"),
                                obj.getInt("test_id"),
                                obj.optString("status", "Pending")));
                    }
                    handler.post(() -> listAdapter.notifyDataSetChanged());
                } else {
                    handler.post(
                            () -> Toast.makeText(getActivity(), "Failed to fetch worklist", Toast.LENGTH_SHORT).show());
                }
            } catch (Exception e) {
                Log.e("WorklistError", e.toString());
                handler.post(() -> {
                    Toast.makeText(getActivity(), "Network Error. Loading mock data.", Toast.LENGTH_SHORT).show();
                    // Mock data
                    listItems.clear();
                    listItems.add(new WorklistItem("Jane Smith", "Complete Blood Count", "LAB-20231015-0001", "S001", 105, 8, "Pending"));
                    listItems.add(new WorklistItem("John Doe", "Lipid Profile", "LAB-20231015-0002", "S002", 106, 9, "Collected"));
                    listAdapter.notifyDataSetChanged();
                });
            }
        });
    }

    private void handleAcknowledge(WorklistItem item) {
        SharedPreferences prefs = getActivity().getSharedPreferences("LIS_PREFS", Context.MODE_PRIVATE);
        String token = prefs.getString("token", "");

        executor.execute(() -> {
            try {
                // 1. Generate Sample ID
                String dateStr = new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.getDefault()).format(new java.util.Date());
                JSONObject idReq = new JSONObject();
                idReq.put("date", dateStr);
                
                HttpURLConnection idConn = (HttpURLConnection) new URL(API_BASE + "/lab/generate-sample-id").openConnection();
                idConn.setRequestMethod("POST");
                idConn.setRequestProperty("Content-Type", "application/json");
                idConn.setRequestProperty("Authorization", "Bearer " + token);
                idConn.setDoOutput(true);
                idConn.getOutputStream().write(idReq.toString().getBytes("UTF-8"));

                if (idConn.getResponseCode() == 200) {
                    Scanner s = new Scanner(idConn.getInputStream(), "UTF-8");
                    JSONObject idRes = new JSONObject(s.useDelimiter("\\A").next());
                    String sampleId = idRes.getString("sampleId");
                    String shortId = idRes.getString("shortId");

                    // 2. Acknowledge Test
                    JSONObject ackReq = new JSONObject();
                    ackReq.put("bill_item_id", item.billItemId);
                    ackReq.put("sample_id", sampleId);
                    ackReq.put("short_id", shortId);
                    ackReq.put("status", "Collected");

                    HttpURLConnection ackConn = (HttpURLConnection) new URL(API_BASE + "/lab/acknowledge-test").openConnection();
                    ackConn.setRequestMethod("POST");
                    ackConn.setRequestProperty("Content-Type", "application/json");
                    ackConn.setRequestProperty("Authorization", "Bearer " + token);
                    ackConn.setDoOutput(true);
                    ackConn.getOutputStream().write(ackReq.toString().getBytes("UTF-8"));

                    if (ackConn.getResponseCode() == 200) {
                        handler.post(() -> {
                            showBarcodeDialog(item, sampleId, shortId);
                            fetchWorklist();
                        });
                    }
                }
            } catch (Exception e) {
                Log.e("AckError", e.toString());
                handler.post(() -> Toast.makeText(getActivity(), "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void showBarcodeDialog(WorklistItem item, String sampleId, String shortId) {
        View view = getLayoutInflater().inflate(R.layout.dialog_barcode, null);
        TextView tvName = view.findViewById(R.id.tv_label_name);
        TextView tvId = view.findViewById(R.id.tv_label_id);
        ImageView ivBarcode = view.findViewById(R.id.iv_barcode);

        tvName.setText(item.patientName);
        tvId.setText("ID: " + shortId);
        
        try {
            ivBarcode.setImageBitmap(BarcodeHelper.generateBarcode(sampleId, 600, 200));
        } catch (Exception e) {
            Log.e("BarcodeError", e.toString());
        }

        new AlertDialog.Builder(getContext())
            .setTitle("Sample Label Generated")
            .setView(view)
            .setPositiveButton("Done", null)
            .show();
    }

    @Override
    public void onListItemClick(@NonNull ListView l, @NonNull View v, int position, long id) {
        WorklistItem item = listItems.get(position);
        if (item.status.equals("Pending")) {
            handleAcknowledge(item);
            return;
        }
        
        Bundle args = new Bundle();
        args.putString("sample_id", item.sampleId);
        args.putString("short_id", item.shortId);
        args.putInt("bill_item_id", item.billItemId);
        args.putInt("test_id", item.testId);
        args.putString("test_name", item.testName);
        args.putString("patient_name", item.patientName);
        args.putInt("baud", 9600); 

        Fragment fragment = new TestExecutionFragment();
        fragment.setArguments(args);
        getParentFragmentManager().beginTransaction()
                .replace(R.id.fragment, fragment, "test_exec")
                .addToBackStack(null)
                .commit();
    }
}
