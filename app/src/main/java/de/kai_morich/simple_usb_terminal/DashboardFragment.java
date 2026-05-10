package de.kai_morich.simple_usb_terminal;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AnimationUtils;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.cardview.widget.CardView;
import androidx.fragment.app.Fragment;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class DashboardFragment extends Fragment {

    // --- Stat Cards ---
    private TextView tvTotalTests, tvPending, tvCompleted, tvCritical;
    private TextView tvTotalTestsLabel, tvPendingLabel, tvCompletedLabel, tvCriticalLabel;

    // --- Device Status ---
    private View deviceStatusDot;
    private TextView tvDeviceStatus, tvDeviceModel, tvLastSync;

    // --- Greeting & Date ---
    private TextView tvGreeting, tvDate;

    // --- Quick Actions ---
    private CardView cardNewSample, cardViewReports, cardPatients, cardSettings;

    // --- Recent Activity ---
    private LinearLayout layoutRecentActivity;

    // --- Swipe Refresh ---
    private SwipeRefreshLayout swipeRefreshLayout;

    // --- Simulated live data ---
    private final Handler refreshHandler = new Handler(Looper.getMainLooper());
    private Runnable refreshRunnable;

    private int totalTests = 128;
    private int pending = 14;
    private int completed = 109;
    private int critical = 5;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_dashboard, container, false);
        bindViews(view);
        setupGreeting();
        setupStatCards();
        setupDeviceStatus();
        setupQuickActions();
        setupRecentActivity();
        setupSwipeRefresh();
        startAutoRefresh();
        return view;
    }

    // ─────────────────────────────────────────────
    //  View Binding
    // ─────────────────────────────────────────────
    private void bindViews(View v) {
        tvGreeting          = v.findViewById(R.id.tv_greeting);
        tvDate              = v.findViewById(R.id.tv_date);

        tvTotalTests        = v.findViewById(R.id.tv_total_tests);
        tvPending           = v.findViewById(R.id.tv_pending);
        tvCompleted         = v.findViewById(R.id.tv_completed);
        tvCritical          = v.findViewById(R.id.tv_critical);

        deviceStatusDot     = v.findViewById(R.id.device_status_dot);
        tvDeviceStatus      = v.findViewById(R.id.tv_device_status);
        tvDeviceModel       = v.findViewById(R.id.tv_device_model);
        tvLastSync          = v.findViewById(R.id.tv_last_sync);

        cardNewSample       = v.findViewById(R.id.card_new_sample);
        cardViewReports     = v.findViewById(R.id.card_view_reports);
        cardPatients        = v.findViewById(R.id.card_patients);
        cardSettings        = v.findViewById(R.id.card_settings);

        layoutRecentActivity = v.findViewById(R.id.layout_recent_activity);
        swipeRefreshLayout   = v.findViewById(R.id.swipe_refresh_layout);
    }

    // ─────────────────────────────────────────────
    //  Greeting & Date
    // ─────────────────────────────────────────────
    private void setupGreeting() {
        int hour = new java.util.Calendar.Builder().build().get(java.util.Calendar.HOUR_OF_DAY);
        String greet;
        if (hour < 12)      greet = "Good Morning";
        else if (hour < 17) greet = "Good Afternoon";
        else                greet = "Good Evening";

        tvGreeting.setText(greet + ", Lab Staff");

        String date = new SimpleDateFormat("EEEE, dd MMM yyyy", Locale.getDefault())
                .format(new Date());
        tvDate.setText(date);
    }

    // ─────────────────────────────────────────────
    //  Stat Cards
    // ─────────────────────────────────────────────
    private void setupStatCards() {
        tvTotalTests.setText(String.valueOf(totalTests));
        tvPending.setText(String.valueOf(pending));
        tvCompleted.setText(String.valueOf(completed));
        tvCritical.setText(String.valueOf(critical));
    }

    // ─────────────────────────────────────────────
    //  Device Status
    // ─────────────────────────────────────────────
    private void setupDeviceStatus() {
        boolean connected = UsbConnection.isConnected(getContext()); // your real check
        updateDeviceStatus(connected);
    }

    private void updateDeviceStatus(boolean connected) {
        if (connected) {
            deviceStatusDot.setBackgroundTintList(
                    ColorStateList.valueOf(Color.parseColor("#2ECC71")));
            tvDeviceStatus.setText("Analyser Connected");
            tvDeviceStatus.setTextColor(Color.parseColor("#2ECC71"));
        } else {
            deviceStatusDot.setBackgroundTintList(
                    ColorStateList.valueOf(Color.parseColor("#E74C3C")));
            tvDeviceStatus.setText("No Device Connected");
            tvDeviceStatus.setTextColor(Color.parseColor("#E74C3C"));
        }

        tvDeviceModel.setText("Meril BioAnalyser v2");
        String syncTime = new SimpleDateFormat("hh:mm a", Locale.getDefault()).format(new Date());
        tvLastSync.setText("Last sync: " + syncTime);
    }

    // ─────────────────────────────────────────────
    //  Quick Actions
    // ─────────────────────────────────────────────
    private void setupQuickActions() {
        cardNewSample.setOnClickListener(v -> {
            animateCard(v);
            navigateTo(new WorklistFragment());
        });

        cardViewReports.setOnClickListener(v -> {
            animateCard(v);
            // navigateTo(new ReportsFragment());
            Toast.makeText(getContext(), "Reports coming soon", Toast.LENGTH_SHORT).show();
        });

        cardPatients.setOnClickListener(v -> {
            animateCard(v);
            // navigateTo(new PatientsFragment());
            Toast.makeText(getContext(), "Patients coming soon", Toast.LENGTH_SHORT).show();
        });

        cardSettings.setOnClickListener(v -> {
            animateCard(v);
            navigateTo(new MachinesFragment());
        });
    }

    private void animateCard(View card) {
        card.animate()
                .scaleX(0.94f).scaleY(0.94f).setDuration(80)
                .withEndAction(() ->
                        card.animate().scaleX(1f).scaleY(1f).setDuration(80).start())
                .start();
    }

    private void navigateTo(Fragment fragment) {
        if (getActivity() != null) {
            getParentFragmentManager()
                    .beginTransaction()
                    .setCustomAnimations(
                            android.R.anim.slide_in_left,
                            android.R.anim.slide_out_right)
                    .replace(R.id.fragment, fragment)
                    .addToBackStack(null)
                    .commit();
        }
    }

    // ─────────────────────────────────────────────
    //  Recent Activity Feed
    // ─────────────────────────────────────────────
    private void setupRecentActivity() {
        layoutRecentActivity.removeAllViews();

        String[][] activities = {
                {"SMP-2041", "CBC Analysis",       "Completed", "#2ECC71"},
                {"SMP-2040", "Lipid Profile",       "Pending",   "#F39C12"},
                {"SMP-2039", "Blood Glucose",       "Critical",  "#E74C3C"},
                {"SMP-2038", "Thyroid Panel",       "Completed", "#2ECC71"},
                {"SMP-2037", "Urine Routine",       "Completed", "#2ECC71"},
        };

        for (String[] entry : activities) {
            layoutRecentActivity.addView(buildActivityRow(entry[0], entry[1], entry[2], entry[3]));
        }
    }

    private View buildActivityRow(String sampleId, String testName,
                                   String status, String statusColor) {
        if (getContext() == null) return new View(getContext());

        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, 18, 0, 18);

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        row.setLayoutParams(rowParams);

        // Left info block
        LinearLayout infoBlock = new LinearLayout(getContext());
        infoBlock.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        infoBlock.setLayoutParams(infoParams);

        TextView tvSampleId = new TextView(getContext());
        tvSampleId.setText(sampleId);
        tvSampleId.setTextSize(13f);
        tvSampleId.setTextColor(Color.parseColor("#8896AB"));

        TextView tvTestName = new TextView(getContext());
        tvTestName.setText(testName);
        tvTestName.setTextSize(15f);
        tvTestName.setTextColor(Color.parseColor("#1A2B48"));

        infoBlock.addView(tvSampleId);
        infoBlock.addView(tvTestName);

        // Right status badge
        TextView tvStatus = new TextView(getContext());
        tvStatus.setText(status);
        tvStatus.setTextSize(12f);
        tvStatus.setTextColor(Color.parseColor(statusColor));
        tvStatus.setPadding(18, 8, 18, 8);
        tvStatus.setBackgroundResource(R.drawable.bg_status_badge);
        tvStatus.setBackgroundTintList(ColorStateList.valueOf(
                Color.parseColor(statusColor + "22")));

        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        statusParams.gravity = android.view.Gravity.CENTER_VERTICAL;
        tvStatus.setLayoutParams(statusParams);

        row.addView(infoBlock);
        row.addView(tvStatus);

        // Divider
        View divider = new View(getContext());
        LinearLayout.LayoutParams divParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1);
        divParams.topMargin = 0;
        divider.setLayoutParams(divParams);
        divider.setBackgroundColor(Color.parseColor("#EEF1F6"));

        LinearLayout wrapper = new LinearLayout(getContext());
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.addView(row);
        wrapper.addView(divider);

        return wrapper;
    }

    // ─────────────────────────────────────────────
    //  Swipe-to-Refresh
    // ─────────────────────────────────────────────
    private void setupSwipeRefresh() {
        swipeRefreshLayout.setColorSchemeColors(
                Color.parseColor("#1A6FD4"),
                Color.parseColor("#2ECC71"),
                Color.parseColor("#E74C3C"));

        swipeRefreshLayout.setOnRefreshListener(() -> {
            refreshHandler.postDelayed(() -> {
                totalTests += (int)(Math.random() * 3);
                pending    = Math.max(0, pending - 1);
                completed  = totalTests - pending - critical;
                setupStatCards();
                updateDeviceStatus(UsbConnection.isConnected(getContext()));
                setupRecentActivity();
                swipeRefreshLayout.setRefreshing(false);
                Toast.makeText(getContext(), "Dashboard refreshed", Toast.LENGTH_SHORT).show();
            }, 1200);
        });
    }

    // ─────────────────────────────────────────────
    //  Auto-refresh every 30 seconds
    // ─────────────────────────────────────────────
    private void startAutoRefresh() {
        refreshRunnable = new Runnable() {
            @Override
            public void run() {
                if (isAdded()) {
                    updateDeviceStatus(UsbConnection.isConnected(getContext()));
                    String syncTime = new SimpleDateFormat("hh:mm a", Locale.getDefault())
                            .format(new Date());
                    tvLastSync.setText("Last sync: " + syncTime);
                    refreshHandler.postDelayed(this, 30_000);
                }
            }
        };
        refreshHandler.postDelayed(refreshRunnable, 30_000);
    }

    // ─────────────────────────────────────────────
    //  Lifecycle
    // ─────────────────────────────────────────────
    @Override
    public void onDestroyView() {
        super.onDestroyView();
        refreshHandler.removeCallbacks(refreshRunnable);
    }
}