package de.kai_morich.simple_usb_terminal;

import android.content.Context;
import android.hardware.usb.UsbManager;

public class UsbConnection {
    public static boolean isConnected(Context context) {
        if (context == null) return false;
        UsbManager usbManager = (UsbManager) context.getSystemService(Context.USB_SERVICE);
        return usbManager != null && !usbManager.getDeviceList().isEmpty();
    }
}
