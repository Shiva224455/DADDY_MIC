package com.custom.vcmic;

import android.Manifest;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Bundle;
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
    private TextView gainView;
    private ProgressBar gainBar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.RECORD_AUDIO}, 101);

        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 40, 40, 40);
        scroll.addView(layout);

        EditText apiIdInput = new EditText(this);
        apiIdInput.setHint("API ID (e.g. 1234567)");
        layout.addView(apiIdInput);

        EditText apiHashInput = new EditText(this);
        apiHashInput.setHint("API HASH");
        layout.addView(apiHashInput);

        EditText sessionInput = new EditText(this);
        sessionInput.setHint("Pyrogram Session String");
        layout.addView(sessionInput);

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

        startBtn.setOnClickListener(v -> {
            if (micActive) return;
            micActive = true;
            String apiId = apiIdInput.getText().toString().trim();
            String apiHash = apiHashInput.getText().toString().trim();
            String session = sessionInput.getText().toString().trim();
            String chat = chatInput.getText().toString().trim();

            PyObject pyMod = Python.getInstance().getModule("vc_mic");
            new Thread(() -> pyMod.callAttr("start_vc_bot", apiId, apiHash, session, chat)).start();
            new Thread(() -> captureAndStreamMic(pyMod)).start();
        });

        stopBtn.setOnClickListener(v -> {
            micActive = false;
            Python.getInstance().getModule("vc_mic").callAttr("stop_vc_bot");
        });
    }

    private void captureAndStreamMic(PyObject pyMod) {
        int sampleRate = 48000;
        int frameBytes = 1920; // 20ms Mono PCM16
        int minBuf = Math.max(frameBytes * 2, AudioRecord.getMinBufferSize(
                sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT));

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;

        AudioRecord recorder = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf);
        recorder.startRecording();

        byte[] buffer = new byte[frameBytes];
        short[] echoBuf = new short[14400]; // 0.3s echo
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
