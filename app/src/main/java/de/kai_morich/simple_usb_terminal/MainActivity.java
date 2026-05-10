package de.kai_morich.simple_usb_terminal;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.hardware.usb.UsbManager;
import android.os.Bundle;
import android.widget.Toast;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBarDrawerToggle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.navigation.NavigationView;

public class MainActivity extends AppCompatActivity implements FragmentManager.OnBackStackChangedListener, NavigationView.OnNavigationItemSelectedListener {

    private DrawerLayout drawerLayout;
    private BottomNavigationView bottomNav;
    private NavigationView navigationView;
    private BroadcastReceiver usbReceiver;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        drawerLayout = findViewById(R.id.drawer_layout);
        bottomNav = findViewById(R.id.bottom_nav);
        navigationView = findViewById(R.id.nav_view);

        ActionBarDrawerToggle toggle = new ActionBarDrawerToggle(
                this, drawerLayout, toolbar, R.string.navigation_drawer_open, R.string.navigation_drawer_close);
        drawerLayout.addDrawerListener(toggle);
        toggle.syncState();

        navigationView.setNavigationItemSelectedListener(this);
        getSupportFragmentManager().addOnBackStackChangedListener(this);

        setupBottomNav();

        // Force migrate old branch_id '1' to '11' if it exists
        android.content.SharedPreferences prefs = getSharedPreferences("LIS_PREFS", Context.MODE_PRIVATE);
        if ("1".equals(prefs.getString("branch_id", ""))) {
            prefs.edit().putString("branch_id", "11").apply();
        }

        if (savedInstanceState == null) {
            checkAuth();
        } else {
            onBackStackChanged();
        }

        setupUsbReceiver();
    }

    private void setupUsbReceiver() {
        usbReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(intent.getAction())) {
                    Toast.makeText(context, "🔌 Merilyzer Disconnected", Toast.LENGTH_SHORT).show();
                    refreshActiveFragments();
                } else if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(intent.getAction())) {
                    Toast.makeText(context, "🔌 Merilyzer Connected", Toast.LENGTH_SHORT).show();
                    refreshActiveFragments();
                }
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        registerReceiver(usbReceiver, filter);
    }

    private void refreshActiveFragments() {
        Fragment currentFragment = getSupportFragmentManager().findFragmentById(R.id.fragment);
        if (currentFragment instanceof MachinesFragment) {
            ((MachinesFragment) currentFragment).refreshAvailablePorts();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (usbReceiver != null) {
            unregisterReceiver(usbReceiver);
        }
    }

    private void checkAuth() {
        SharedPreferences prefs = getSharedPreferences("LIS_PREFS", Context.MODE_PRIVATE);
        String token = prefs.getString("token", null);
        if (token != null) {
            showAuthenticatedUI();
            replaceFragment(new DashboardFragment(), "dashboard");
        } else {
            hideAuthenticatedUI();
            replaceFragment(new LoginFragment(), "login");
        }
    }

    public void showAuthenticatedUI() {
        bottomNav.setVisibility(View.VISIBLE);
        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED);
    }

    public void hideAuthenticatedUI() {
        bottomNav.setVisibility(View.GONE);
        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED);
    }

    private void setupBottomNav() {
        bottomNav.setOnNavigationItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_dashboard) {
                replaceFragment(new DashboardFragment(), "dashboard");
                return true;
            } else if (id == R.id.nav_worklist) {
                replaceFragment(new WorklistFragment(), "worklist");
                return true;
            }
            return false;
        });
    }

    @Override
    public boolean onNavigationItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.nav_dashboard) {
            replaceFragment(new DashboardFragment(), "dashboard");
        } else if (id == R.id.nav_worklist) {
            replaceFragment(new WorklistFragment(), "worklist");
        } else if (id == R.id.nav_lab_settings) {
            replaceFragment(new MachinesFragment(), "machines");
        } else if (id == R.id.nav_logout) {
            logout();
        }
        drawerLayout.closeDrawer(GravityCompat.START);
        return true;
    }

    private void logout() {
        SharedPreferences prefs = getSharedPreferences("LIS_PREFS", Context.MODE_PRIVATE);
        prefs.edit().clear().apply();
        checkAuth();
    }

    private void replaceFragment(Fragment fragment, String tag) {
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.fragment, fragment, tag)
                .commit();
    }

    @Override
    public void onBackStackChanged() {
        boolean canBack = getSupportFragmentManager().getBackStackEntryCount() > 0;
        getSupportActionBar().setDisplayHomeAsUpEnabled(canBack);
        if (canBack) {
            drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED);
        } else {
            drawerLayout.setDrawerLockMode(View.VISIBLE == bottomNav.getVisibility() ? 
                DrawerLayout.LOCK_MODE_UNLOCKED : DrawerLayout.LOCK_MODE_LOCKED_CLOSED);
        }
    }

    @Override
    public boolean onSupportNavigateUp() {
        onBackPressed();
        return true;
    }

    @Override
    public void onBackPressed() {
        if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
            drawerLayout.closeDrawer(GravityCompat.START);
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(intent.getAction())) {
            Toast.makeText(this, "🔌 Merilyzer Detected", Toast.LENGTH_SHORT).show();
            refreshActiveFragments();
        }
        super.onNewIntent(intent);
    }
}
