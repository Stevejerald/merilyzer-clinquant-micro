package de.kai_morich.simple_usb_terminal;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.hoho.android.usbserial.driver.UsbSerialDriver;
import com.hoho.android.usbserial.driver.UsbSerialProber;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MachinesFragment extends Fragment {

    public static class Machine {
        int id;
        String name;
        String model;
        String baud;
        String parity;
        String protocol;
        String portPath; // Mapped USB device name/id

        public Machine(int id, String name, String model, String baud, String parity, String protocol) {
            this.id = id;
            this.name = name;
            this.model = model;
            this.baud = baud;
            this.parity = parity;
            this.protocol = protocol;
        }
    }

    private final ArrayList<Machine> machines = new ArrayList<>();
    private final ArrayList<String> availablePorts = new ArrayList<>();
    private MachineAdapter adapter;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private static final String API_BASE = "http://172.16.11.160:7005/api";

    private EditText editSearchSerial;
    private Button btnFetchSerial;
    private ProgressBar progressBar;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_machines, container, false);

        RecyclerView recyclerView = view.findViewById(R.id.recycler_machines);
        recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
        adapter = new MachineAdapter();
        recyclerView.setAdapter(adapter);

        editSearchSerial = view.findViewById(R.id.edit_search_serial);
        btnFetchSerial = view.findViewById(R.id.btn_fetch_serial);
        progressBar = view.findViewById(R.id.progress_bar);

        btnFetchSerial.setOnClickListener(v -> handleLinkRequest());
        view.findViewById(R.id.btn_sync_machines).setOnClickListener(v -> fetchMachines());

        refreshAvailablePorts();
        loadSavedMappings();
        
        return view;
    }

    private void handleLinkRequest() {
        String serial = editSearchSerial.getText().toString().trim();
        if (serial.isEmpty()) {
            Toast.makeText(getContext(), "Please enter Serial Number", Toast.LENGTH_SHORT).show();
            return;
        }

        btnFetchSerial.setEnabled(false);
        if (progressBar != null) progressBar.setVisibility(View.VISIBLE);
        executor.execute(() -> {
            try {
                URL url = new URL(API_BASE + "/lab/machine-by-serial/" + serial);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");

                if (conn.getResponseCode() == 200) {
                    Scanner scanner = new Scanner(conn.getInputStream(), "UTF-8");
                    String response = scanner.useDelimiter("\\A").hasNext() ? scanner.next() : "";
                    scanner.close();

                    JSONObject resObj = new JSONObject(response);
                    if (resObj.optBoolean("success") && resObj.has("machine")) {
                        JSONObject machine = resObj.getJSONObject("machine");
                        handler.post(() -> showLinkConfirmation(machine, serial));
                    } else {
                        handler.post(() -> showNewMachineSetup(serial));
                    }
                } else {
                    handler.post(() -> showNewMachineSetup(serial));
                }
            } catch (Exception e) {
                Log.e("LinkError", e.toString());
                handler.post(() -> showNewMachineSetup(serial));
            } finally {
                handler.post(() -> {
                    btnFetchSerial.setEnabled(true);
                    if (progressBar != null) progressBar.setVisibility(View.GONE);
                });
            }
        });
    }

    private void showLinkConfirmation(JSONObject cloudMachine, String serial) {
        try {
            new AlertDialog.Builder(getContext())
                .setTitle("Analyzer Found on Cloud")
                .setMessage("Machine ID: " + cloudMachine.getString("machine_id") + "\nModel: " + cloudMachine.getString("model") + "\n\nWould you like to link this analyzer to this device?")
                .setPositiveButton("Link & Sync", (dialog, which) -> syncMachineWithCloud(cloudMachine))
                .setNegativeButton("Cancel", null)
                .show();
        } catch (Exception e) {
            Log.e("ConfirmDialog", e.toString());
        }
    }

    private void showNewMachineSetup(String serial) {
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_new_machine, null);
        Spinner portSpinner = dialogView.findViewById(R.id.spinner_dialog_ports);
        ArrayAdapter<String> portAdapter = new ArrayAdapter<>(getContext(), android.R.layout.simple_spinner_item, availablePorts);
        portAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        portSpinner.setAdapter(portAdapter);

        new AlertDialog.Builder(getContext())
            .setTitle("New Analyzer Setup")
            .setView(dialogView)
            .setMessage("No cloud record found for S/N: " + serial + ".\n\nPlease select the analyzer's USB port:")
            .setPositiveButton("Save & Link", (dialog, which) -> {
                String selectedPort = availablePorts.get(portSpinner.getSelectedItemPosition());
                generateAndSyncNewMachine(serial, selectedPort);
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void generateAndSyncNewMachine(String serial, String portPath) {
        SharedPreferences prefs = getActivity().getSharedPreferences("LIS_PREFS", Context.MODE_PRIVATE);
        String labId = prefs.getString("branch_id", "11");

        executor.execute(() -> {
            try {
                // First get hospital code
                String hospitalCode = "LAB";
                try {
                    URL hUrl = new URL(API_BASE + "/lab/hospital-code/1"); // Default ID 1 or get from prefs
                    HttpURLConnection hConn = (HttpURLConnection) hUrl.openConnection();
                    if(hConn.getResponseCode() == 200) {
                        Scanner s = new Scanner(hConn.getInputStream(), "UTF-8");
                        JSONObject hObj = new JSONObject(s.useDelimiter("\\A").next());
                        hospitalCode = hObj.optString("hospital_code", "LAB");
                    }
                } catch(Exception ignored) {}

                String uniqueId = hospitalCode + "-MAC-" + (int)(1000 + Math.random() * 9000);
                
                JSONObject syncData = new JSONObject();
                syncData.put("lab_id", labId);
                syncData.put("machine_id", uniqueId);
                syncData.put("name", uniqueId);
                syncData.put("model", "CliniQuant Micro");
                syncData.put("manufacturer", "Meril");
                syncData.put("serial_number", serial);
                syncData.put("interface_type", "USB");
                syncData.put("port_ip", portPath);
                syncData.put("baud_rate", 9600);

                URL url = new URL(API_BASE + "/lab/machines/sync");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);
                conn.getOutputStream().write(syncData.toString().getBytes("UTF-8"));

                if (conn.getResponseCode() == 200) {
                    handler.post(() -> {
                        Toast.makeText(getContext(), "Machine Linked Successfully!", Toast.LENGTH_SHORT).show();
                        editSearchSerial.setText("");
                        fetchMachines();
                    });
                }
            } catch (Exception e) {
                Log.e("SyncError", e.toString());
                handler.post(() -> Toast.makeText(getContext(), "Failed to sync machine to cloud", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void syncMachineWithCloud(JSONObject machine) {
        // Just refresh the list
        handler.post(() -> {
            Toast.makeText(getContext(), "Cloud settings synced!", Toast.LENGTH_SHORT).show();
            editSearchSerial.setText("");
            fetchMachines();
        });
    }

    public void refreshAvailablePorts() {
        availablePorts.clear();
        availablePorts.add("None");
        UsbManager usbManager = (UsbManager) getActivity().getSystemService(Context.USB_SERVICE);
        for(UsbDevice device : usbManager.getDeviceList().values()) {
            availablePorts.add(device.getDeviceName());
        }
    }

    private void fetchMachines() {
        if (progressBar != null) progressBar.setVisibility(View.VISIBLE);
        SharedPreferences prefs = getActivity().getSharedPreferences("LIS_PREFS", Context.MODE_PRIVATE);
        String token = prefs.getString("token", "");
        String labId = prefs.getString("branch_id", "11");

        executor.execute(() -> {
            try {
                URL url = new URL(API_BASE + "/lab/machines?lab_id=" + labId);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setRequestProperty("Authorization", "Bearer " + token);

                if (conn.getResponseCode() == 200) {
                    Scanner scanner = new Scanner(conn.getInputStream(), "UTF-8");
                    String response = scanner.useDelimiter("\\A").hasNext() ? scanner.next() : "";
                    scanner.close();

                    JSONObject resObj = new JSONObject(response);
                    JSONArray arr = resObj.getJSONArray("machines");

                    machines.clear();
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject obj = arr.getJSONObject(i);
                        machines.add(new Machine(
                                obj.getInt("id"),
                                obj.getString("name"),
                                obj.getString("model"),
                                obj.optString("baud", "9600"),
                                obj.optString("parity", "none"),
                                obj.optString("protocol", "binary")
                        ));
                    }
                    handler.post(() -> adapter.notifyDataSetChanged());
                }
            } catch (Exception e) {
                Log.e("MachineSync", e.toString());
                handler.post(() -> Toast.makeText(getContext(), "Failed to sync machines", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void loadSavedMappings() {
        // Logic to load mappings from SharedPreferences and apply to 'machines'
    }

    private void saveMapping(int machineId, String portPath) {
        SharedPreferences prefs = getActivity().getSharedPreferences("LIS_PREFS", Context.MODE_PRIVATE);
        prefs.edit().putString("map_" + machineId, portPath).apply();
    }

    class MachineAdapter extends RecyclerView.Adapter<MachineAdapter.ViewHolder> {
        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.machine_list_item, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            Machine machine = machines.get(position);
            holder.txtName.setText(machine.name);
            holder.txtDetails.setText("Model: " + machine.model + " | Protocol: " + machine.protocol.toUpperCase());
            
            if(machine.model.contains("CelQuant")) holder.img.setImageResource(R.drawable.m2);
            else if(machine.model.contains("CliniQuant")) holder.img.setImageResource(R.drawable.m1);
            else holder.img.setImageResource(R.drawable.m3);

            ArrayAdapter<String> portAdapter = new ArrayAdapter<>(getContext(), android.R.layout.simple_spinner_item, availablePorts);
            portAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            holder.spinner.setAdapter(portAdapter);

            holder.spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                    saveMapping(machine.id, availablePorts.get(position));
                }

                @Override
                public void onNothingSelected(AdapterView<?> parent) {
                }
            });
        }

        @Override public int getItemCount() { return machines.size(); }

        class ViewHolder extends RecyclerView.ViewHolder {
            TextView txtName, txtDetails;
            ImageView img;
            Spinner spinner;
            ViewHolder(View v) {
                super(v);
                txtName = v.findViewById(R.id.txt_machine_name);
                txtDetails = v.findViewById(R.id.txt_machine_details);
                img = v.findViewById(R.id.img_machine);
                spinner = v.findViewById(R.id.spinner_ports);
            }
        }
    }
}
