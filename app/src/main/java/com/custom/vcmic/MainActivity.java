package com.custom.vcmic;

import android.Manifest;
import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class MainActivity extends Activity {
    private volatile boolean micActive = false;
    private volatile float volumeBoost = 2.0f;
    private volatile float echoLevel = 0.0f;
    private TextView gainView, statusView;
    private ProgressBar gainBar;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 101);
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

        EditText otpInput = new EditText(this);
        otpInput.setHint("Enter OTP Code");
        layout.addView(otpInput);

        Button saveLoginBtn = new Button(this);
        saveLoginBtn.setText("SAVE ID & LOGIN");
        layout.addView(saveLoginBtn);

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
        startBtn.setText("START MONO MIC");
        layout.addView(startBtn);

        Button stopBtn = new Button(this);
        stopBtn.setText("STOP MIC");
        layout.addView(stopBtn);

        setContentView(scroll);

        Runnable updateUI = () -> {
            boolean loggedIn = !prefs.getString("phone", "").isEmpty();
            int vis = loggedIn ? View.GONE : View.VISIBLE;
            phoneInput.setVisibility(vis);
            otpInput.setVisibility(vis);
            saveLoginBtn.setVisibility(vis);
            logoutBtn.setVisibility(loggedIn ? View.VISIBLE : View.GONE);
            if (loggedIn) statusView.setText("Status: Logged In (" + prefs.getString("phone", "") + ")");
        };
        updateUI.run();

        saveLoginBtn.setOnClickListener(v -> {
            prefs.edit()
                    .putString("api_id", apiIdInput.getText().toString().trim())
                    .putString("api_hash", apiHashInput.getText().toString().trim())
                    .putString("phone", phoneInput.getText().toString().trim())
                    .apply();
            updateUI.run();
        });

        logoutBtn.setOnClickListener(v -> {
            prefs.edit().remove("phone").apply();
            statusView.setText("Status: Logged Out");
            updateUI.run();
        });

        startBtn.setOnClickListener(v -> {
            if (micActive) return;
            micActive = true;
            statusView.setText("Status: Mono Mic Live (" + chatInput.getText().toString().trim() + ")");
            new Thread(this::runAudioEngine).start();
        });

        stopBtn.setOnClickListener(v -> {
            micActive = false;
            statusView.setText("Status: Stopped");
        });
    }

    private void runAudioEngine() {
        int sampleRate = 48000;
        int frameBytes = 1920;
        int minBuf = Math.max(frameBytes * 2, AudioRecord.getMinBufferSize(
                sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT));

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;

        AudioRecord recorder = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf);

        AudioTrack player = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build())
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build();

        recorder.startRecording();
        player.play();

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

                player.write(buffer, 0, read);
            }
        }
        recorder.stop();
        recorder.release();
        player.stop();
        player.release();
    }
}
