package de.kai_morich.simple_usb_terminal;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Scanner;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LoginFragment extends Fragment {

    private EditText editEmail, editPassword;
    private Button btnLogin;
    private ProgressBar progressBar;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private static final String API_BASE = "http://172.16.11.160:7005/api";

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_login, container, false);
        editEmail = view.findViewById(R.id.edit_email);
        editPassword = view.findViewById(R.id.edit_password);
        btnLogin = view.findViewById(R.id.btn_login);
        progressBar = view.findViewById(R.id.progress_bar);

        // Pre-fill for convenience
        editEmail.setText("technician@example.com");
        editPassword.setText("yourpassword");

        btnLogin.setOnClickListener(v -> performLogin());

        return view;
    }

    private void performLogin() {
        String email = editEmail.getText().toString().trim();
        String password = editPassword.getText().toString().trim();

        if (email.isEmpty() || password.isEmpty()) {
            Toast.makeText(getActivity(), "Please enter email and password", Toast.LENGTH_SHORT).show();
            return;
        }

        btnLogin.setEnabled(false);
        if (progressBar != null) progressBar.setVisibility(View.VISIBLE);

        executor.execute(() -> {
            try {
                URL url = new URL(API_BASE + "/auth/login");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);

                JSONObject jsonParam = new JSONObject();
                jsonParam.put("email", email);
                jsonParam.put("password", password);

                OutputStream os = conn.getOutputStream();
                os.write(jsonParam.toString().getBytes("UTF-8"));
                os.close();

                int responseCode = conn.getResponseCode();
                if (responseCode == 200) {
                    Scanner scanner = new Scanner(conn.getInputStream(), "UTF-8");
                    String response = scanner.useDelimiter("\\A").hasNext() ? scanner.next() : "";
                    scanner.close();

                    JSONObject resObj = new JSONObject(response);
                    String token = resObj.getString("token");
                    String branchId = resObj.getString("branch_id");
                    String roleLevel = resObj.getString("role_level");

                    // Save token
                    SharedPreferences prefs = getActivity().getSharedPreferences("LIS_PREFS", Context.MODE_PRIVATE);
                    prefs.edit()
                            .putString("token", token)
                            .putString("branch_id", branchId)
                            .putString("role_level", roleLevel)
                            .apply();

                    handler.post(() -> {
                        Toast.makeText(getActivity(), "Login Successful", Toast.LENGTH_SHORT).show();
                        if (getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).showAuthenticatedUI();
                        }
                        getParentFragmentManager().beginTransaction()
                                .replace(R.id.fragment, new DashboardFragment(), "dashboard")
                                .commit();
                    });
                } else {
                    handler.post(() -> Toast
                            .makeText(getActivity(), "Login Failed: " + responseCode, Toast.LENGTH_SHORT).show());
                }
            } catch (Exception e) {
                Log.e("LoginError", e.toString());
                handler.post(() -> {
                    Toast.makeText(getActivity(), "Network Error. Proceeding offline for testing.", Toast.LENGTH_SHORT)
                            .show();
                    // Mock offline login for testing
                    SharedPreferences prefs = getActivity().getSharedPreferences("LIS_PREFS", Context.MODE_PRIVATE);
                    prefs.edit()
                            .putString("token", "dummy_token")
                            .putString("branch_id", "11")
                            .putString("role_level", "Branch")
                            .apply();
                    if (getActivity() instanceof MainActivity) {
                        ((MainActivity) getActivity()).showAuthenticatedUI();
                    }
                    getParentFragmentManager().beginTransaction()
                            .replace(R.id.fragment, new DashboardFragment(), "dashboard")
                            .commit();
                });
            } finally {
                handler.post(() -> {
                    btnLogin.setEnabled(true);
                    if (progressBar != null) progressBar.setVisibility(View.GONE);
                });
            }
        });
    }
}
