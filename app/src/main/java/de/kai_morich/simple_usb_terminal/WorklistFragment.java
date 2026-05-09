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
        int billItemId;
        int testId;

        public WorklistItem(String patientName, String testName, String sampleId, int billItemId, int testId) {
            this.patientName = patientName;
            this.testName = testName;
            this.sampleId = sampleId;
            this.billItemId = billItemId;
            this.testId = testId;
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
                TextView txtSampleId = view.findViewById(R.id.text_sample_id);

                txtPatientName.setText(item.patientName);
                txtTestName.setText(item.testName);
                txtSampleId.setText(item.sampleId);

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
        String branchId = prefs.getString("branch_id", "1");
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
                                obj.getString("sample_id"),
                                obj.getInt("bill_item_id"),
                                obj.getInt("test_id")));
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
                    listItems.add(new WorklistItem("Jane Smith", "Complete Blood Count", "LAB-20231015-0001", 105, 8));
                    listItems.add(new WorklistItem("John Doe", "Lipid Profile", "LAB-20231015-0002", 106, 9));
                    listAdapter.notifyDataSetChanged();
                });
            }
        });
    }

    @Override
    public void onListItemClick(@NonNull ListView l, @NonNull View v, int position, long id) {
        WorklistItem item = listItems.get(position);
        Bundle args = new Bundle();
        args.putString("sample_id", item.sampleId);
        args.putInt("bill_item_id", item.billItemId);
        args.putInt("test_id", item.testId);
        args.putString("test_name", item.testName);
        args.putString("patient_name", item.patientName);
        args.putInt("baud", 9600); // Default for Cliniquant Micro

        Fragment fragment = new TestExecutionFragment();
        fragment.setArguments(args);
        getParentFragmentManager().beginTransaction()
                .replace(R.id.fragment, fragment, "test_exec")
                .addToBackStack(null)
                .commit();
    }
}
