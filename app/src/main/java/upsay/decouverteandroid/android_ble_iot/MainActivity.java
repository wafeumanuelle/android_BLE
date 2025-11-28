package upsay.decouverteandroid.android_ble_iot;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";
    private static final long SCAN_PERIOD = 10000;

    // UUID Heart Rate
    private static final UUID HEART_RATE_SERVICE_UUID = UUID.fromString("0000180D-0000-1000-8000-00805F9B34FB");
    private static final UUID HEART_RATE_MEASUREMENT_CHAR_UUID = UUID.fromString("00002A37-0000-1000-8000-00805F9B34FB");
    private static final UUID CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB");

    private BluetoothAdapter bluetoothAdapter;
    private BluetoothLeScanner bluetoothLeScanner;
    private BluetoothGatt bluetoothGatt;

    private boolean isScanning = false;
    private final Handler scanHandler = new Handler(Looper.getMainLooper());
    private final Handler connectionHandler = new Handler(Looper.getMainLooper());

    private Button scanButton;
    private ListView devicesListView;
    private TextView heartRateTextView;
    private ProgressBar scanProgressBar;
    private ArrayAdapter<String> devicesArrayAdapter;
    private final List<BluetoothDevice> discoveredDevices = new ArrayList<>();
    private final List<String> deviceListInfo = new ArrayList<>();

    private final ActivityResultLauncher<String[]> requestPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), permissions -> {
                boolean allGranted = permissions.values().stream().allMatch(granted -> granted);
                if (allGranted) {
                    activateBluetoothAndStartScan();
                } else {
                    Toast.makeText(this, "❌ Permissions refusées", Toast.LENGTH_LONG).show();
                }
            });

    private final ActivityResultLauncher<Intent> enableBluetoothLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    startBleScan();
                } else {
                    Toast.makeText(this, "❌ Bluetooth non activé", Toast.LENGTH_SHORT).show();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        scanButton = findViewById(R.id.scan_button);
        devicesListView = findViewById(R.id.devices_list_view);
        heartRateTextView = findViewById(R.id.heart_rate_text_view);
        scanProgressBar = findViewById(R.id.scan_progress_bar);

        BluetoothManager bluetoothManager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        if (bluetoothManager != null) {
            bluetoothAdapter = bluetoothManager.getAdapter();
        }

        setupUI();
    }

    private void setupUI() {
        scanButton.setOnClickListener(v -> activateBluetoothAndStartScan());

        devicesArrayAdapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, deviceListInfo);
        devicesListView.setAdapter(devicesArrayAdapter);

        devicesListView.setOnItemClickListener((parent, view, position, id) -> {
            if (position < discoveredDevices.size()) {
                connectToDevice(discoveredDevices.get(position));
            }
        });

        scanProgressBar.setVisibility(ProgressBar.GONE);
    }

    private void activateBluetoothAndStartScan() {
        if (bluetoothAdapter == null) {
            Toast.makeText(this, "❌ Bluetooth non supporté", Toast.LENGTH_LONG).show();
            return;
        }

        if (!hasRequiredPermissions()) {
            requestRequiredPermissions();
            return;
        }

        if (!bluetoothAdapter.isEnabled()) {
            Intent enableBtIntent = new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE);
            enableBluetoothLauncher.launch(enableBtIntent);
        } else {
            if (isScanning) {
                stopBleScan();
            } else {
                startBleScan();
            }
        }
    }

    private boolean hasRequiredPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
                    && ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        } else {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        }
    }

    private void requestRequiredPermissions() {
        String[] permissions;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions = new String[]{
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT
            };
        } else {
            permissions = new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION
            };
        }
        requestPermissionLauncher.launch(permissions);
    }

    private void startBleScan() {
        if (isScanning) return;

        if (!hasRequiredPermissions()) {
            Toast.makeText(this, "⏸ Permissions manquantes", Toast.LENGTH_SHORT).show();
            return;
        }

        isScanning = true;
        scanButton.setText("Arrêter le Scan");
        scanProgressBar.setVisibility(ProgressBar.VISIBLE);

        discoveredDevices.clear();
        deviceListInfo.clear();
        devicesArrayAdapter.notifyDataSetChanged();

        scanHandler.postDelayed(this::stopBleScan, SCAN_PERIOD);

        if (bluetoothAdapter != null) {
            bluetoothLeScanner = bluetoothAdapter.getBluetoothLeScanner();
            if (bluetoothLeScanner != null) {
                bluetoothLeScanner.startScan(leScanCallback);
            }
        }
    }

    private void stopBleScan() {
        if (!isScanning) return;

        isScanning = false;
        scanButton.setText("Scanner les appareils");
        scanProgressBar.setVisibility(ProgressBar.GONE);
        scanHandler.removeCallbacksAndMessages(null);

        if (bluetoothLeScanner != null) {
            try {
                bluetoothLeScanner.stopScan(leScanCallback);
            } catch (Exception ignored) {
            }
            bluetoothLeScanner = null;
        }
    }

    private final ScanCallback leScanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            BluetoothDevice device = result.getDevice();
            String name = device.getName();
            if (name == null || name.isEmpty()) return;

            if (!discoveredDevices.contains(device)) {
                discoveredDevices.add(device);
                deviceListInfo.add(name + "\n" + device.getAddress());
                runOnUiThread(() -> devicesArrayAdapter.notifyDataSetChanged());
            }
        }

        @Override
        public void onScanFailed(int errorCode) {
            runOnUiThread(() -> stopBleScan());
        }
    };

    private void connectToDevice(BluetoothDevice device) {
        if (device == null) return;

        if (isScanning) stopBleScan();

        disconnectFromDevice();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "❌ Permission CONNECT manquante", Toast.LENGTH_SHORT).show();
                return;
            }
        }

        bluetoothGatt = device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE);

        // Timeout 5s
        scanHandler.postDelayed(() -> {
            if (bluetoothGatt != null) {
                BluetoothManager manager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
                int state = manager != null ? manager.getConnectionState(device, BluetoothProfile.GATT) : -1;
                if (state != BluetoothProfile.STATE_CONNECTED) {
                    disconnectFromDevice();
                }
            }
        }, 5000);
    }

    private void disconnectFromDevice() {
        if (bluetoothGatt != null) {
            try {
                connectionHandler.removeCallbacksAndMessages(null);
                bluetoothGatt.disconnect();
                bluetoothGatt.close();
            } catch (Exception ignored) {
            } finally {
                bluetoothGatt = null;
            }
        }
    }

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt gatt, int status, int newState) {
            runOnUiThread(() -> {
                connectionHandler.removeCallbacksAndMessages(null);
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    gatt.discoverServices();
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    heartRateTextView.setText("---");
                    disconnectFromDevice();
                }
            });
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt gatt, int status) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                BluetoothGattService service = gatt.getService(HEART_RATE_SERVICE_UUID);
                if (service != null) {
                    BluetoothGattCharacteristic characteristic = service.getCharacteristic(HEART_RATE_MEASUREMENT_CHAR_UUID);
                    if (characteristic != null) {
                        gatt.setCharacteristicNotification(characteristic, true);
                        BluetoothGattDescriptor descriptor = characteristic.getDescriptor(CCCD_UUID);
                        if (descriptor != null) {
                            descriptor.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                            gatt.writeDescriptor(descriptor);
                        }
                    }
                }
            }
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic) {
            if (HEART_RATE_MEASUREMENT_CHAR_UUID.equals(characteristic.getUuid())) {
                int heartRate = parseHeartRate(characteristic);
                runOnUiThread(() -> heartRateTextView.setText(String.valueOf(heartRate)));
            }
        }
    };

    private int parseHeartRate(BluetoothGattCharacteristic characteristic) {
        byte[] data = characteristic.getValue();
        if (data == null || data.length == 0) return 0;

        int flag = characteristic.getIntValue(BluetoothGattCharacteristic.FORMAT_UINT8, 0);
        int format = (flag & 0x01) == 1 ? BluetoothGattCharacteristic.FORMAT_UINT16 : BluetoothGattCharacteristic.FORMAT_UINT8;
        return characteristic.getIntValue(format, 1);
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopBleScan();
    }

    @Override
    protected void onStop() {
        super.onStop();
        disconnectFromDevice();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopBleScan();
        disconnectFromDevice();
        scanHandler.removeCallbacksAndMessages(null);
        connectionHandler.removeCallbacksAndMessages(null);
    }
}
