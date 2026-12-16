package systems.sieber.remotespotlight;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.StrictMode;
import android.os.VibrationEffect;
import android.os.Vibrator;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import android.util.Log;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.snackbar.Snackbar;
import com.google.zxing.Result;

import java.util.Timer;
import java.util.TimerTask;

import me.dm7.barcodescanner.zxing.ZXingScannerView;

public class ControlActivity extends AppCompatActivity implements ZXingScannerView.ResultHandler {

    ControlActivity me;
    TcpClient mTcpClient;
    FeatureCheck fc;
    SharedPreferences mSettings;

    ClipboardManager mClipboard;
    String mLastClipboardText;
    boolean mSyncClipboard;

    boolean sendValues = false;

    String mAddress;
    int mPort;
    String mAuthCode;

    private final int REQUEST_HELP = 1;

    @SuppressLint("ClickableViewAccessibility")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // edge-to-edge: draw below the status and the (transparent) navigation bar
        if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            boolean nightMode = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            EdgeToEdge.enable(this,
                    SystemBarStyle.dark(Color.TRANSPARENT),
                    nightMode ? SystemBarStyle.dark(Color.TRANSPARENT) : SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            );
        }
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_control);
        initWindowInsets();
        me = this;
        mSettings = getSharedPreferences(ConnectActivity.PREFS_NAME, 0);

        // init toolbar
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if(getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        // do feature check
        fc = new FeatureCheck(this);
        fc.init();

        // show volume button hint
        if(!mSettings.getBoolean("volume-hint-shown", false)) {
            Snackbar.make(findViewById(R.id.controlMainView), getResources().getString(R.string.volume_button_hint), Snackbar.LENGTH_LONG).show();
            SharedPreferences.Editor edit = mSettings.edit();
            edit.putBoolean("volume-hint-shown", true);
            edit.apply();
        }

        // set up InputView
        final View et = findViewById(R.id.editTextControlKeyboardImmediately);
        et.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if(event.getAction() == KeyEvent.ACTION_UP) {
                    return false;
                }
                char unicodeChar = (char) event.getUnicodeChar();
                if(keyCode == KeyEvent.KEYCODE_ENTER) {
                    // handle ENTER
                    Log.i("KEYEVENT", "ENTER");
                    sendReturn();
                    return true;
                } else if(keyCode == KeyEvent.KEYCODE_DEL) {
                    // handle DEL
                    Log.i("KEYEVENT", "DEL");
                    sendBackspace();
                    return true;
                } else if(unicodeChar != 0) {
                    // handle normal chars
                    Log.i("KEYEVENT", "CHAR:" + unicodeChar);
                    if(fc == null || !fc.unlockedKeyboard) {
                        dialogInApp(getResources().getString(R.string.feature_locked_keyboard), getResources().getString(R.string.feature_locked_text));
                        return true;
                    }
                    sendMessage(unicodeChar + "");
                    return true;
                }
                // handle special chars (non-ASCII)
                Log.i("KEYEVENT", "CHARS:"+event.getCharacters());
                if(event.getCharacters() == null) return false;
                if(fc == null || !fc.unlockedKeyboard) {
                    dialogInApp(getResources().getString(R.string.feature_locked_keyboard), getResources().getString(R.string.feature_locked_text));
                    return true;
                }
                sendMessage(event.getCharacters() + "");
                return true;
            }
        });

        CompoundButton cb = findViewById(R.id.checkBoxControlKeyboardSendImmediately);
        cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if(isChecked) {
                    findViewById(R.id.viewKeyboardInput).setVisibility(View.VISIBLE);
                    findViewById(R.id.editTextControlKeyboardText).setVisibility(View.GONE);
                    findViewById(R.id.buttonSendText).setVisibility(View.INVISIBLE);
                    findViewById(R.id.viewKeyboardInput).requestFocus();
                    showKeyboard();
                } else {
                    findViewById(R.id.viewKeyboardInput).setVisibility(View.GONE);
                    findViewById(R.id.editTextControlKeyboardText).setVisibility(View.VISIBLE);
                    findViewById(R.id.buttonSendText).setVisibility(View.VISIBLE);
                    findViewById(R.id.editTextControlKeyboardText).requestFocus();
                }
            }
        });

        (findViewById(R.id.buttonSpotlight)).setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch( event.getAction() ) {
                    case MotionEvent.ACTION_DOWN:
                        if(mTcpClient != null) mTcpClient.sendMessage("START");
                        sendValues = true;
                        break;
                    case MotionEvent.ACTION_UP:
                        if(mTcpClient != null) mTcpClient.sendMessage("STOP");
                        sendValues = false;
                        break;
                }
                return false;
            }
        });
        (findViewById(R.id.buttonMouseLeft)).setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch( event.getAction() ) {
                    case MotionEvent.ACTION_DOWN:
                        if(mTcpClient != null) mTcpClient.sendMessage("MDOWN");
                        break;
                    case MotionEvent.ACTION_UP:
                        if(mTcpClient != null) mTcpClient.sendMessage("MUP");
                        break;
                }
                return false;
            }
        });
        (findViewById(R.id.buttonMouseRight)).setOnTouchListener(new View.OnTouchListener() {
            @SuppressWarnings("SwitchStatementWithTooFewBranches")
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch( event.getAction() ) {
                    case MotionEvent.ACTION_DOWN:
                        if(mTcpClient != null) mTcpClient.sendMessage("MRIGHT");
                        break;
                }
                return false;
            }
        });
        (findViewById(R.id.buttonTouchpad)).setOnTouchListener(new View.OnTouchListener() {
            // behaves like a physical touchpad:
            // - tap = left click (sent delayed, so that a following touch can turn it into a drag)
            // - tap + touch again and move = drag (left button held until finger is lifted)
            // - double tap = double click
            private final int MAX_TAP_MOVEMENT_PX = 15;
            private final long MAX_TAP_DURATION_MS = 250;
            private final long DOUBLE_TAP_TIMEOUT_MS = 250;
            private final Handler handler = new Handler(Looper.getMainLooper());
            private final Runnable pendingClick = new Runnable() {
                @Override
                public void run() {
                    clickPending = false;
                    if(mTcpClient != null) mTcpClient.sendMessage("MLEFT");
                }
            };
            private int lastX;
            private int lastY;
            private int downX;
            private int downY;
            private long downTime;
            private boolean tracking = false;
            private boolean clickPending = false;
            private boolean dragging = false;
            private boolean movedBeyondTap = false;
            @Override
            public boolean onTouch(View view, MotionEvent event) {
                final int X = (int) event.getRawX();
                final int Y = (int) event.getRawY();
                switch(event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downTime = System.currentTimeMillis();
                        lastX = X;
                        lastY = Y;
                        downX = X;
                        downY = Y;
                        tracking = true;
                        movedBeyondTap = false;
                        if(clickPending) {
                            // second touch shortly after a tap -> press and hold the left button
                            handler.removeCallbacks(pendingClick);
                            clickPending = false;
                            dragging = true;
                            if(mTcpClient != null) mTcpClient.sendMessage("MDOWN");
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        tracking = false;
                        final boolean isTap = !movedBeyondTap
                                && System.currentTimeMillis() - downTime < MAX_TAP_DURATION_MS
                                && event.getActionMasked() == MotionEvent.ACTION_UP;
                        if(dragging) {
                            dragging = false;
                            if(mTcpClient != null) {
                                mTcpClient.sendMessage("MUP");
                                // second tap without movement -> complete the double click
                                if(isTap) mTcpClient.sendMessage("MLEFT");
                            }
                        } else if(isTap) {
                            clickPending = true;
                            handler.postDelayed(pendingClick, DOUBLE_TAP_TIMEOUT_MS);
                        }
                        break;
                    case MotionEvent.ACTION_POINTER_DOWN:
                    case MotionEvent.ACTION_POINTER_UP:
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if(Math.abs(downX - X) > MAX_TAP_MOVEMENT_PX || Math.abs(downY - Y) > MAX_TAP_MOVEMENT_PX)
                            movedBeyondTap = true;
                        if(tracking && mTcpClient != null && (X - lastX != 0 || Y - lastY != 0))
                            mTcpClient.sendMessage("M"+"|"+(X - lastX)+"|"+(Y - lastY));
                        lastX = X;
                        lastY = Y;
                        break;
                }
                return true;
            }
        });

        //dv = (DemoView) findViewById(R.id.view_demo);

        SensorManager sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        Sensor rotationVectorSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        if(rotationVectorSensor == null) {
            Log.e("sensors", "Sensor not available.");
        }
        SensorEventListener sensorListener = new SensorEventListener() {
            @Override
            public void onSensorChanged(SensorEvent sensorEvent) {
                //dv.update(-sensorEvent.values[2] * 10, -sensorEvent.values[0] * 10);
                if(mTcpClient != null && sendValues) {
                    if(Math.abs(sensorEvent.values[2]) > 0.01f && Math.abs(sensorEvent.values[0]) > 0.01f)
                        mTcpClient.sendMessage("S"+"|"+Float.toString(-sensorEvent.values[2])+"|"+Float.toString(-sensorEvent.values[0]));
                }
            }
            @Override
            public void onAccuracyChanged(Sensor sensor, int i) {
            }
        };
        sensorManager.registerListener(
                sensorListener,
                rotationVectorSensor,
                SensorManager.SENSOR_DELAY_GAME
        );

        StrictMode.ThreadPolicy policy = new StrictMode.ThreadPolicy.Builder().permitAll().build();
        StrictMode.setThreadPolicy(policy);

        // setup clipboard listener
        mClipboard = (ClipboardManager) this.getSystemService(CLIPBOARD_SERVICE);
        mSyncClipboard = mSettings.getBoolean("sync-clipboard", false);

        // establish connection to server
        Intent intent = getIntent();
        mAddress = intent.getStringExtra("address");
        mPort = intent.getIntExtra("port",4444);
        mAuthCode = intent.getStringExtra("authCode");
        connect();

        // send periodic ping packets
        TimerTask taskCheckEvent = new TimerTask() {
            @Override
            public void run() {
                // server will disconnect if no message received within 5 seconds
                if(mTcpClient != null) mTcpClient.sendMessage("PING");
            }
        };
        new Timer(false).schedule(taskCheckEvent, 0, 2000);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_control, menu);
        menu.findItem(R.id.action_sync_clipboard).setChecked(mSyncClipboard);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if(id == R.id.action_show_mouse) {
            findViewById(R.id.linearLayoutControlDefaults).setVisibility(View.VISIBLE);
            findViewById(R.id.linearLayoutControlKeyboard).setVisibility(View.GONE);
            findViewById(R.id.constraintLayoutControlScanner).setVisibility(View.GONE);
            stopScanner();
            hideKeyboard( (EditText)findViewById(R.id.editTextControlKeyboardText) );
        } else if(id == R.id.action_open_keyboard) {
            findViewById(R.id.linearLayoutControlDefaults).setVisibility(View.GONE);
            findViewById(R.id.linearLayoutControlKeyboard).setVisibility(View.VISIBLE);
            findViewById(R.id.constraintLayoutControlScanner).setVisibility(View.GONE);
            stopScanner();
            showKeyboard();
        } else if(id == R.id.action_start_scanner) {
            findViewById(R.id.linearLayoutControlDefaults).setVisibility(View.GONE);
            findViewById(R.id.linearLayoutControlKeyboard).setVisibility(View.GONE);
            findViewById(R.id.constraintLayoutControlScanner).setVisibility(View.VISIBLE);
            setupCamera();
            hideKeyboard( (EditText)findViewById(R.id.editTextControlKeyboardText) );
        } else if(id == R.id.action_sync_clipboard) {
            item.setChecked(!item.isChecked());
            mSyncClipboard = item.isChecked();
            SharedPreferences.Editor edit = mSettings.edit();
            edit.putBoolean("sync-clipboard", mSyncClipboard);
            edit.apply();
        } else {
            if(id == android.R.id.home) {
                finish();
            }
            return super.onOptionsItemSelected(item);
        }
        return true;
    }

    private void connect() {
        new ConnectTask(mAddress, mPort).executeOnExecutor(AsyncTask.THREAD_POOL_EXECUTOR);
    }

    private void askReconnect() {
        AlertDialog.Builder ad = new AlertDialog.Builder(this);
        ad.setTitle(getString(R.string.connfailed_title));
        ad.setIcon(getDrawable(R.drawable.ic_warning_orange_24dp));
        ad.setPositiveButton(getString(R.string.reconnect), new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                connect();
            }
        });
        ad.setNeutralButton(getString(R.string.cancel), new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                finish();
            }
        });
        ad.setCancelable(false);
        ad.show();
    }

    private void dialogInApp(String title, String text) {
        AlertDialog.Builder ad = new AlertDialog.Builder(this);
        ad.setTitle(title);
        ad.setMessage(text);
        ad.setIcon(getDrawable(R.drawable.ic_warning_orange_24dp));
        ad.setPositiveButton(getString(R.string.ok), new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                dialog.dismiss();
            }
        });
        ad.setNeutralButton(getString(R.string.more), new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                startActivityForResult(new Intent(me, HelpActivity.class), REQUEST_HELP);
            }
        });
        ad.show();
    }

    /** edge-to-edge: keep the controls clear of the system bars; the camera image and the scanner bar background extend below the navigation bar */
    private void initWindowInsets() {
        applyBottomInsets(findViewById(R.id.linearLayoutControlDefaults), WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
        applyBottomInsets(findViewById(R.id.linearLayoutControlKeyboard), WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
        applyBottomInsets(findViewById(R.id.linearLayoutControlScannerBar), WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
    }
    private void applyBottomInsets(View view, final int insetTypes) {
        final int paddingLeft = view.getPaddingLeft();
        final int paddingRight = view.getPaddingRight();
        final int paddingBottom = view.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(insetTypes);
            v.setPadding(paddingLeft + insets.left, v.getPaddingTop(), paddingRight + insets.right, paddingBottom + insets.bottom);
            return windowInsets;
        });
    }

    private void showKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if(imm != null) {
            imm.toggleSoftInput(InputMethodManager.SHOW_FORCED, 0);
        }
        findViewById(R.id.editTextControlKeyboardImmediately).requestFocus();
    }
    private void hideKeyboard(EditText et) {
        InputMethodManager imm = (InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE);
        if(imm != null) {
            imm.hideSoftInputFromWindow(et.getWindowToken(), 0);
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if(keyCode == KeyEvent.KEYCODE_BACK)
            finish();
        else if(keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if(mTcpClient != null) mTcpClient.sendMessage("VOLUMEDOWN");
            return true;
        } else if(keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            if(mTcpClient != null) mTcpClient.sendMessage("VOLUMEUP");
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void finish() {
        if(mTcpClient != null) mTcpClient.stopClient();
        super.finish();
    }

    @Override
    public void onResume() {
        super.onResume();
        // the text recognition camera is bound to the activity lifecycle and resumes automatically
        if(findViewById(R.id.constraintLayoutControlScanner).getVisibility() == View.VISIBLE
                && mScannerView != null && mScanMode == SCAN_MODE_CODE) {
            mScannerView.startCamera();
        }
        if(findViewById(R.id.linearLayoutControlKeyboard).getVisibility() == View.VISIBLE
                && ((CompoundButton) findViewById(R.id.checkBoxControlKeyboardSendImmediately)).isChecked()) {
            showKeyboard();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if(hasFocus && mSyncClipboard) {
            CharSequence clipboardText = mClipboard.getText();
            if(clipboardText != null && !clipboardText.toString().equals(mLastClipboardText)) {
                mLastClipboardText = clipboardText.toString();
                if(mTcpClient != null) mTcpClient.sendMessage("CLIPBOARD|"+mLastClipboardText);
            }
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        hideKeyboard( (EditText)findViewById(R.id.editTextControlKeyboardText) );
        if(mScannerView != null) mScannerView.stopCamera();
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if(requestCode == REQUEST_HELP) {
            Log.i("FEATURECHECK", "init new feature check");
            fc = new FeatureCheck(this);
            fc.init();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if(mTextScanner != null) mTextScanner.close();
    }

    @Override
    public void handleResult(Result rawResult) {
        sendScanned(rawResult.getText());
    }

    private void sendScanned(String code) {
        vibrate();
        if(fc != null && fc.unlockedScanner) {
            if(mTcpClient != null) {
                mTcpClient.sendMessage("TEXT|"+code);
                if(((CheckBox) findViewById(R.id.checkBoxControlScannerReturn)).isChecked())
                    mTcpClient.sendMessage("RETURN");
            }
            dialogScanned(code);
        } else {
            dialogInApp(getResources().getString(R.string.feature_locked_scanner), getResources().getString(R.string.feature_locked_text));
        }
    }

    private void dialogScanned(String text) {
        new AlertDialog.Builder(this)
                .setMessage( text )
                .setPositiveButton(getResources().getString(R.string.next_scan), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int whichButton) {
                        if(mScanMode == SCAN_MODE_CODE) mScannerView.resumeCameraPreview(me);
                    }})
                //.setNegativeButton(getResources().getString(R.string.abort), null)
                .show();
    }

    private void vibrate() {
        Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if(v != null) {
                v.vibrate(VibrationEffect.createOneShot(100, VibrationEffect.DEFAULT_AMPLITUDE));
            }
        } else {
            //deprecated in API 26
            if(v != null) {
                v.vibrate(100);
            }
        }
    }

    public void sendMessageFromTextBox(View v) {
        if(fc != null && fc.unlockedKeyboard) {
            EditText et = findViewById(R.id.editTextControlKeyboardText);
            for(String line : et.getText().toString().split("\n")) {
                sendMessage(line);
                try {
                    Thread.sleep(5);
                } catch(InterruptedException e) {
                    e.printStackTrace();
                }
                sendReturn();
                try {
                    Thread.sleep(5);
                } catch(InterruptedException e) {
                    e.printStackTrace();
                }
            }
            et.setText("");
        } else {
            dialogInApp(getResources().getString(R.string.feature_locked_keyboard), getResources().getString(R.string.feature_locked_text));
        }
    }
    public void sendMessage(String text) {
        if(!text.equals("")) {
            if(mTcpClient != null) mTcpClient.sendMessage("TEXT|"+text);
        }
    }
    public void sendReturn() {
        if(mTcpClient != null) mTcpClient.sendMessage("RETURN");
    }
    public void sendBackspace() {
        if(mTcpClient != null) mTcpClient.sendMessage("BACKSPACE");
    }
    public void sendEscape(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("ESCAPE");
    }
    public void sendUp(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("UP");
    }
    public void sendDown(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("DOWN");
    }
    public void sendLeft(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("LEFT");
    }
    public void sendRight(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("RIGHT");
    }
    public void sendPrev(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("PREV");
    }
    public void sendNext(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("NEXT");
    }
    public void sendMediaPrev(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("PLAYPREV");
    }
    public void sendMediaPlayPause(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("PLAYPAUSE");
    }
    public void sendMediaNext(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("PLAYNEXT");
    }
    public void sendVolumeDown(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("VOLUMEDOWN");
    }
    public void sendVolumeUp(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("VOLUMEUP");
    }
    public void sendF1(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("F1");
    }
    public void sendF2(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("F2");
    }
    public void sendF3(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("F3");
    }
    public void sendF4(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("F4");
    }
    public void sendF5(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("F5");
    }
    public void sendF6(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("F6");
    }
    public void sendF7(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("F7");
    }
    public void sendF8(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("F8");
    }
    public void sendF9(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("F9");
    }
    public void sendF10(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("F10");
    }
    public void sendF11(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("F11");
    }
    public void sendF12(View v) {
        if(mTcpClient != null) mTcpClient.sendMessage("F12");
    }

    private final static int CAMERA_PERMISSION = 1;
    private final static String SCAN_MODE_SETTING = "scan-mode";
    private final static int SCAN_MODE_CODE = 0;
    private final static int SCAN_MODE_TEXT = 1;
    private ZXingScannerView mScannerView;
    private TextScanner mTextScanner;
    private int mScanMode = SCAN_MODE_CODE;
    private void setupCamera() {
        if(mScannerView == null) {
            // init barcode scanner
            mScannerView = findViewById(R.id.scannerView);
            mScannerView.setFlash(false);
            mScannerView.setAutoFocus(true);
            mScannerView.setAspectTolerance(0.5f);

            // init text recognition (only available in the Google build)
            if(TextScanner.isAvailable()) {
                TextOverlayView overlay = findViewById(R.id.textOverlay);
                overlay.setOnTextSelectedListener(new TextOverlayView.OnTextSelectedListener() {
                    @Override
                    public void onTextSelected(String text) {
                        sendScanned(text);
                    }
                });
                mTextScanner = new TextScanner(this, (FrameLayout) findViewById(R.id.frameLayoutTextScanner), overlay);
                mScanMode = mSettings.getInt(SCAN_MODE_SETTING, SCAN_MODE_CODE) == SCAN_MODE_TEXT ? SCAN_MODE_TEXT : SCAN_MODE_CODE;
                MaterialButtonToggleGroup toggleGroup = findViewById(R.id.toggleGroupScanMode);
                toggleGroup.check(mScanMode == SCAN_MODE_TEXT ? R.id.buttonScanModeText : R.id.buttonScanModeCode);
                toggleGroup.setVisibility(View.VISIBLE);
                toggleGroup.addOnButtonCheckedListener(new MaterialButtonToggleGroup.OnButtonCheckedListener() {
                    @Override
                    public void onButtonChecked(MaterialButtonToggleGroup group, int checkedId, boolean isChecked) {
                        if(!isChecked) return;
                        int mode = checkedId == R.id.buttonScanModeText ? SCAN_MODE_TEXT : SCAN_MODE_CODE;
                        if(mode == mScanMode) return;
                        mScanMode = mode;
                        mSettings.edit().putInt(SCAN_MODE_SETTING, mode).apply();
                        applyScanMode();
                    }
                });
            }
        }

        // check camera permission
        if(hasCameraPermission()) {
            applyScanMode();
        } else {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CAMERA}, CAMERA_PERMISSION);
        }
    }

    private boolean hasCameraPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if(requestCode == CAMERA_PERMISSION && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED
                && findViewById(R.id.constraintLayoutControlScanner).getVisibility() == View.VISIBLE) {
            applyScanMode();
        }
    }

    /** switches between the barcode scanner (old camera API) and the text recognition (CameraX) - only one can use the camera */
    private void applyScanMode() {
        if(mScanMode == SCAN_MODE_TEXT && mTextScanner != null) {
            mScannerView.stopCamera();
            mScannerView.setVisibility(View.GONE);
            findViewById(R.id.frameLayoutTextScanner).setVisibility(View.VISIBLE);
            mTextScanner.start();
        } else {
            if(mTextScanner != null) mTextScanner.stop();
            findViewById(R.id.frameLayoutTextScanner).setVisibility(View.GONE);
            mScannerView.setVisibility(View.VISIBLE);
            mScannerView.setResultHandler(this);
            mScannerView.startCamera();
        }
    }

    private void stopScanner() {
        if(mScannerView != null) mScannerView.stopCamera();
        if(mTextScanner != null) mTextScanner.stop();
    }

    public enum messageType {
        normalExit,
        authFailed,
        connectionFailed,
        connectionClosed
    }
    private void finishWithMessage(messageType m) {
        Intent returnIntent = getIntent();
        returnIntent.putExtra("result",m);
        setResult(Activity.RESULT_OK,returnIntent);
        finish();
    }

    public void showSoftKeyboard(View v) {
        showKeyboard();
    }


    public class ConnectTask extends AsyncTask<String, String, TcpClient> {

        private final String address;
        private final int port;

        ConnectTask(String _address, int _port) {
            address = _address;
            port = _port;
        }

        @Override
        protected TcpClient doInBackground(String... message) {
            try {
                mTcpClient = new TcpClient(address, port,
                        new TcpClient.OnMessageReceived() {
                            @Override
                            // here the messageReceived method is implemented
                            public void messageReceived(String message) {
                                if(message.equals("HELLO!")) {
                                    Log.d("Sending authcode", "--> "+mAuthCode);
                                    mTcpClient.sendMessage(mAuthCode);
                                }
                                // this method calls the onProgressUpdate
                                publishProgress(message);
                            }
                        },
                        new TcpClient.OnConnectionClosed() {
                            @Override
                            public void connectionClosed(boolean authFailed) {
                                if(authFailed) finishWithMessage(messageType.authFailed);
                                else finishWithMessage(messageType.connectionClosed);
                            }
                        },
                        new TcpClient.OnConnectionFailed() {
                            @Override
                            public void connectionFailed() {
                                finishWithMessage(messageType.connectionFailed);
                            }
                        });
                mTcpClient.run();
            } catch(ConnectionAbortException e) {
                publishProgress("RECONNECT");
            }
            return null;
        }

        @Override
        protected void onProgressUpdate(String... values) {
            super.onProgressUpdate(values);
            if(values[0].equals("RECONNECT")) {
                askReconnect();
            } else if(values[0].startsWith("CLIPBOARD|")
            && mSyncClipboard) {
                String t = values[0].substring(10);
                mLastClipboardText = t;
                mClipboard.setText(t);
            }
        }

    }
}
