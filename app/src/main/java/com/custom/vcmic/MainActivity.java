package com.custom.vcmic;

import android.Manifest;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class MainActivity extends AppCompatActivity {
    private volatile boolean micActive = false;
    private volatile float volumeBoost = 2.0f;
    private volatile float echoLevel = 0.0f;
    private TextView gainView, statusView;
    private ProgressBar gainBar;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.RECORD_AUDIO}, 101);
        prefs = getSharedPreferences("DaddyMicPrefs", MODE_PRIVATE);

        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 40, 40, 40);
        scroll.addView(layout);

        statusView = new TextView(this);
        statusView.setText("Status: Ready");
        layout.addView(statusView);

        EditText apiIdInput = new EditText(this);
        apiIdInput.setHint("API ID (e.g. 31894088)");
        apiIdInput.setText(prefs.getString("api_id", ""));
        layout.addView(apiIdInput);

        EditText apiHashInput = new EditText(this);
        apiHashInput.setHint("API HASH");
        apiHashInput.setText(prefs.getString("api_hash", ""));
        layout.addView(apiHashInput);

        EditText phoneInput = new EditText(this);
        phoneInput.setHint("Phone Number (+919876543210)");
        layout.addView(phoneInput);

        Button sendOtpBtn = new Button(this);
        sendOtpBtn.setText("1. SEND OTP");
        layout.addView(sendOtpBtn);

        EditText otpInput = new EditText(this);
        otpInput.setHint("Enter Telegram OTP");
        layout.addView(otpInput);

        EditText passInput = new EditText(this);
        passInput.setHint("2FA Password (Optional)");
        layout.addView(passInput);

        Button verifyOtpBtn = new Button(this);
        verifyOtpBtn.setText("2. VERIFY OTP & SAVE LOGIN");
        layout.addView(verifyOtpBtn);

        Button logoutBtn = new Button(this);
        logoutBtn.setText("LOGOUT / CHANGE ID");
        layout.addView(logoutBtn);

        EditText chatInput = new EditText(this);
        chatInput.setHint("Group Username (@group) or Chat ID (-100...)");
        layout.addView(chatInput);

        gainView = new TextView(this);
        gainView.setText("Live Gain: 0 dB | MONO");
        gainView.setPadding(0, 30, 0, 10);
        layout.addView(gainView);

        gainBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        gainBar.setMax(100);
        layout.addView(gainBar);

        TextView volLabel = new TextView(this);
        volLabel.setText("Volume Boost: 2.0x");
        layout.addView(volLabel);

        SeekBar volSeek = new SeekBar(this);
        volSeek.setMax(40);
        volSeek.setProgress(10);
        volSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                volumeBoost = 1.0f + (p / 10.0f);
                volLabel.setText("Volume Boost: " + volumeBoost + "x");
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        layout.addView(volSeek);

        Button echoBtn = new Button(this);
        echoBtn.setText("Echo: ZERO (Tap to Toggle)");
        echoBtn.setOnClickListener(v -> {
            if (echoLevel == 0.0f) {
                echoLevel = 0.45f;
                echoBtn.setText("Echo: ON (Medium)");
            } else {
                echoLevel = 0.0f;
                echoBtn.setText("Echo: ZERO");
            }
        });
        layout.addView(echoBtn);

        Button startBtn = new Button(this);
        startBtn.setText("JOIN VC & START MIC");
        layout.addView(startBtn);

        Button stopBtn = new Button(this);
        stopBtn.setText("STOP & LEAVE VC");
        layout.addView(stopBtn);

        setContentView(scroll);

        Runnable updateLoginUI = () -> {
            boolean loggedIn = !prefs.getString("session", "").isEmpty();
            int vis = loggedIn ? View.GONE : View.VISIBLE;
            phoneInput.setVisibility(vis);
            sendOtpBtn.setVisibility(vis);
            otpInput.setVisibility(vis);
            passInput.setVisibility(vis);
            verifyOtpBtn.setVisibility(vis);
            logoutBtn.setVisibility(loggedIn ? View.VISIBLE : View.GONE);
            if (loggedIn) statusView.setText("Status: Logged In (Saved)");
        };
        updateLoginUI.run();

        sendOtpBtn.setOnClickListener(v -> {
            String apiId = apiIdInput.getText().toString().trim();
            String apiHash = apiHashInput.getText().toString().trim();
            String phone = phoneInput.getText().toString().trim();
            statusView.setText("Sending OTP...");
            new Thread(() -> {
                try {
                    Python.getInstance().getModule("vc_mic").callAttr("send_otp", apiId, apiHash, phone);
                    runOnUiThread(() -> statusView.setText("OTP Sent! Check Telegram."));
                } catch (Exception e) {
                    runOnUiThread(() -> statusView.setText("Error: " + e.getMessage()));
                }
            }).start();
        });

        verifyOtpBtn.setOnClickListener(v -> {
            String apiId = apiIdInput.getText().toString().trim();
            String apiHash = apiHashInput.getText().toString().trim();
            String phone = phoneInput.getText().toString().trim();
            String code = otpInput.getText().toString().trim();
            String pass = passInput.getText().toString().trim();
            statusView.setText("Verifying OTP...");
            new Thread(() -> {
                try {
                    String res = Python.getInstance().getModule("vc_mic")
                            .callAttr("verify_otp", phone, code, pass).toString();
                    runOnUiThread(() -> {
                        if (res.startsWith("OK:")) {
                            prefs.edit()
                                    .putString("api_id", apiId)
                                    .putString("api_hash", apiHash)
                                    .putString("session", res.substring(3))
                                    .apply();
                            updateLoginUI.run();
                        } else {
                            statusView.setText("Status: " + res);
                        }
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> statusView.setText("Error: " + e.getMessage()));
                }
            }).start();
        });

        logoutBtn.setOnClickListener(v -> {
            prefs.edit().remove("session").apply();
            statusView.setText("Status: Logged Out");
            updateLoginUI.run();
        });

        startBtn.setOnClickListener(v -> {
            if (micActive) return;
            String session = prefs.getString("session", "");
            if (session.isEmpty()) {
                statusView.setText("Pehle Phone + OTP se Login karein!");
                return;
            }
            micActive = true;
            String apiId = prefs.getString("api_id", "");
            String apiHash = prefs.getString("api_hash", "");
            String chat = chatInput.getText().toString().trim();
            statusView.setText("Status: Mic Live in VC");

            PyObject pyMod = Python.getInstance().getModule("vc_mic");
            new Thread(() -> pyMod.callAttr("start_vc_bot", apiId, apiHash, session, chat)).start();
            new Thread(() -> captureAndStreamMic(pyMod)).start();
        });

        stopBtn.setOnClickListener(v -> {
            micActive = false;
            statusView.setText("Status: Stopped");
            Python.getInstance().getModule("vc_mic").callAttr("stop_vc_bot");
        });
    }

    private void captureAndStreamMic(PyObject pyMod) {
        int sampleRate = 48000;
        int frameBytes = 1920;
        int minBuf = Math.max(frameBytes * 2, AudioRecord.getMinBufferSize(
                sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT));

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;

        AudioRecord recorder = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf);
        recorder.startRecording();

        byte[] buffer = new byte[frameBytes];
        short[] echoBuf = new short[14400];
        int echoIdx = 0;

        while (micActive) {
            int read = recorder.read(buffer, 0, frameBytes);
            if (read > 0) {
                ByteBuffer bb = ByteBuffer.wrap(buffer, 0, read).order(ByteOrder.LITTLE_ENDIAN);
                int samples = read / 2;
                long sumSq = 0;

                for (int i = 0; i < samples; i++) {
                    short s = bb.getShort(i * 2);
                    float boosted = s * volumeBoost;
                    if (echoLevel > 0.01f) {
                        boosted += echoBuf[echoIdx] * echoLevel;
                    }
                    if (boosted > 32767f) boosted = 32767f;
                    if (boosted < -32768f) boosted = -32768f;

                    short out = (short) boosted;
                    echoBuf[echoIdx] = out;
                    echoIdx = (echoIdx + 1) % echoBuf.length;

                    bb.putShort(i * 2, out);
                    sumSq += (long) out * out;
                }

                double rms = Math.sqrt(sumSq / (double) Math.max(1, samples));
                int db = (int) (20 * Math.log10(Math.max(1.0, rms)));
                runOnUiThread(() -> {
                    gainView.setText("Live Gain: " + db + " dB | MONO");
                    gainBar.setProgress(Math.min(100, db));
                });

                pyMod.callAttr("push_audio_chunk", (Object) buffer);
            }
        }
        recorder.stop();
        recorder.release();
    }
}
