package com.simple.micapp;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private boolean isMicRunning = false;
    private Thread micThread;

    // Control values matching your screenshots
    private int gainDb = 20;          // 0 to 32 dB
    private boolean isStereo = false; // Mono / Stereo
    private int sampleRate = 44100;   // 44KHz / 48KHz
    private int outStream = AudioManager.STREAM_MUSIC; // Music / Call
    private int eqPreset = 0;         // Normal / Bass / Treble

    private TextView micCenterBtn, statusLabel;
    private TextView valGain, valPhonic, valEq, valRate, valOut;
    private AudioManager audioManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        // Main Black Root Layout
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);

        // 1. Top Header Bar
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setPadding(35, 30, 35, 25);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView appTitle = new TextView(this);
        appTitle.setText("🎙️ Microphone");
        appTitle.setTextColor(Color.WHITE);
        appTitle.setTextSize(20);
        appTitle.setTypeface(null, Typeface.BOLD);
        header.addView(appTitle, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView settingsBtn = new TextView(this);
        settingsBtn.setText("⚙️");
        settingsBtn.setTextSize(20);
        settingsBtn.setOnClickListener(v -> showSettingsDialog());
        header.addView(settingsBtn);

        root.addView(header);

        // Blue Divider Line (like screenshot)
        View blueLine = new View(this);
        blueLine.setBackgroundColor(Color.parseColor("#1E88E5"));
        root.addView(blueLine, new LinearLayout.LayoutParams(-1, 4));

        // 2. Top Control Strip (Gain, Phonic, Equalizer, Rate, Out)
        LinearLayout controlBar = new LinearLayout(this);
        controlBar.setOrientation(LinearLayout.HORIZONTAL);
        controlBar.setPadding(10, 25, 10, 25);
        controlBar.setBackgroundColor(Color.parseColor("#0D0D0D"));

        valGain = addControlTile(controlBar, "Gain", gainDb + "dB", v -> cycleGain());
        valPhonic = addControlTile(controlBar, "Phonic", "Mono", v -> togglePhonic());
        valEq = addControlTile(controlBar, "Equalizer", "Normal", v -> cycleEq());
        valRate = addControlTile(controlBar, "Rate", "44KHz", v -> toggleRate());
        valOut = addControlTile(controlBar, "Out", "Music", v -> toggleOut());

        root.addView(controlBar);

        // 3. Center Area: Big Mic Button + Right Vertical Volume Slider
        LinearLayout centerArea = new LinearLayout(this);
        centerArea.setOrientation(LinearLayout.HORIZONTAL);
        centerArea.setGravity(Gravity.CENTER);
        centerArea.setPadding(30, 30, 30, 30);

        // Mic Container
        LinearLayout micBox = new LinearLayout(this);
        micBox.setOrientation(LinearLayout.VERTICAL);
        micBox.setGravity(Gravity.CENTER);

        micCenterBtn = new TextView(this);
        micCenterBtn.setText("🎙️");
        micCenterBtn.setTextSize(75);
        micCenterBtn.setGravity(Gravity.CENTER);
        updateMicCircle(false);

        micCenterBtn.setOnClickListener(v -> {
            if (!isMicRunning) {
                checkPermissionAndStart();
            } else {
                stopMic();
            }
        });

        statusLabel = new TextView(this);
        statusLabel.setText("TAP MIC TO START");
        statusLabel.setTextColor(Color.GRAY);
        statusLabel.setTextSize(14);
        statusLabel.setPadding(0, 30, 0, 0);
        statusLabel.setGravity(Gravity.CENTER);

        micBox.addView(micCenterBtn, new LinearLayout.LayoutParams(340, 340));
        micBox.addView(statusLabel);

        centerArea.addView(micBox, new LinearLayout.LayoutParams(0, -1, 1f));

        // Right Side Volume Slider
        SeekBar volSlider = new SeekBar(this);
        int maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        volSlider.setMax(maxVol);
        volSlider.setProgress(curVol);
        volSlider.setRotation(270);
        volSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    audioManager.setStreamVolume(outStream, progress, 0);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        LinearLayout sliderWrap = new LinearLayout(this);
        sliderWrap.setGravity(Gravity.CENTER);
        sliderWrap.addView(volSlider, new LinearLayout.LayoutParams(450, 100));
        centerArea.addView(sliderWrap, new LinearLayout.LayoutParams(110, -1));

        root.addView(centerArea, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
    }

    private TextView addControlTile(LinearLayout parent, String title, String initVal, View.OnClickListener listener) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(6, 12, 6, 12);
        tile.setOnClickListener(listener);

        TextView top = new TextView(this);
        top.setText(title);
        top.setTextColor(Color.LTGRAY);
        top.setTextSize(12);
        top.setGravity(Gravity.CENTER);

        TextView bottom = new TextView(this);
        bottom.setText(initVal);
        bottom.setTextColor(Color.parseColor("#42A5F5"));
        bottom.setTextSize(13);
        bottom.setTypeface(null, Typeface.BOLD);
        bottom.setPadding(0, 10, 0, 0);
        bottom.setGravity(Gravity.CENTER);

        tile.addView(top);
        tile.addView(bottom);
        parent.addView(tile, new LinearLayout.LayoutParams(0, -2, 1f));
        return bottom;
    }

    private void updateMicCircle(boolean active) {
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(active ? Color.parseColor("#1B5E20") : Color.parseColor("#1C1C1C"));
        circle.setStroke(6, active ? Color.parseColor("#4CAF50") : Color.parseColor("#424242"));
        micCenterBtn.setBackground(circle);
    }

    private void cycleGain() {
        gainDb += 4;
        if (gainDb > 32) gainDb = 0;
        valGain.setText(gainDb + "dB");
    }

    private void togglePhonic() {
        isStereo = !isStereo;
        valPhonic.setText(isStereo ? "Stereo" : "Mono");
        restartIfRunning();
    }

    private void cycleEq() {
        eqPreset = (eqPreset + 1) % 3;
        String[] names = {"Normal", "Bass+", "Voice+"};
        valEq.setText(names[eqPreset]);
        restartIfRunning();
    }

    private void toggleRate() {
        sampleRate = (sampleRate == 44100) ? 48000 : 44100;
        valRate.setText((sampleRate / 1000) + "KHz");
        restartIfRunning();
    }

    private void toggleOut() {
        outStream = (outStream == AudioManager.STREAM_MUSIC)
                ? AudioManager.STREAM_VOICE_CALL
                : AudioManager.STREAM_MUSIC;
        valOut.setText(outStream == AudioManager.STREAM_MUSIC ? "Music" : "Call");
        restartIfRunning();
    }

    private void showSettingsDialog() {
        String[] options = {
            "Speakerphone Mode: " + (audioManager.isSpeakerphoneOn() ? "ON" : "OFF"),
            "Reset Gain to 0dB"
        };
        new AlertDialog.Builder(this)
            .setTitle("Audio Settings")
            .setItems(options, (d, which) -> {
                if (which == 0) {
                    boolean next = !audioManager.isSpeakerphoneOn();
                    audioManager.setSpeakerphoneOn(next);
                    Toast.makeText(this, "Speakerphone: " + (next ? "ON" : "OFF"), Toast.LENGTH_SHORT).show();
                } else {
                    gainDb = 0;
                    valGain.setText("0dB");
                }
            }).show();
    }

    private void restartIfRunning() {
        if (isMicRunning) {
            stopMic();
            startMic();
        }
    }

    private void checkPermissionAndStart() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 101);
        } else {
            startMic();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == 101 && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startMic();
        } else {
            Toast.makeText(this, "Microphone permission zaroori hai", Toast.LENGTH_SHORT).show();
        }
    }

    private void startMic() {
        isMicRunning = true;
        updateMicCircle(true);
        statusLabel.setText("LIVE MIC ON (" + gainDb + "dB)");
        statusLabel.setTextColor(Color.parseColor("#4CAF50"));

        micThread = new Thread(() -> {
            int inCh = isStereo ? AudioFormat.CHANNEL_IN_STEREO : AudioFormat.CHANNEL_IN_MONO;
            int outCh = isStereo ? AudioFormat.CHANNEL_OUT_STEREO : AudioFormat.CHANNEL_OUT_MONO;

            int minBuf = AudioRecord.getMinBufferSize(sampleRate, inCh, AudioFormat.ENCODING_PCM_16BIT);
            if (minBuf <= 0) minBuf = 4096;

            AudioRecord recorder = new AudioRecord(
                    MediaRecorder.AudioSource.MIC, sampleRate, inCh,
                    AudioFormat.ENCODING_PCM_16BIT, minBuf);

            AudioTrack player = new AudioTrack(
                    outStream, sampleRate, outCh,
                    AudioFormat.ENCODING_PCM_16BIT, minBuf, AudioTrack.MODE_STREAM);

            BassBoost bass = null;
            Equalizer eq = null;
            try {
                int sessionId = player.getAudioSessionId();
                if (eqPreset == 1) {
                    bass = new BassBoost(0, sessionId);
                    bass.setStrength((short) 800);
                    bass.setEnabled(true);
                } else if (eqPreset == 2) {
                    eq = new Equalizer(0, sessionId);
                    short bands = eq.getNumberOfBands();
                    if (bands > 0) {
                        eq.setBandLevel((short) (bands - 1), (short) 1000);
                    }
                    eq.setEnabled(true);
                }
            } catch (Exception ignored) {}

            byte[] buffer = new byte[minBuf];
            recorder.startRecording();
            player.play();

            while (isMicRunning) {
                int read = recorder.read(buffer, 0, buffer.length);
                if (read > 0) {
                    // Apply Gain boost (dB) cleanly without distortion
                    float multiplier = (float) Math.pow(10.0, gainDb / 20.0);
                    for (int i = 0; i < read - 1; i += 2) {
                        short sample = (short) ((buffer[i] & 0xFF) | (buffer[i + 1] << 8));
                        int boosted = (int) (sample * multiplier);
                        if (boosted > 32767) boosted = 32767;
                        if (boosted < -32768) boosted = -32768;
                        buffer[i] = (byte) (boosted & 0xFF);
                        buffer[i + 1] = (byte) ((boosted >> 8) & 0xFF);
                    }
                    player.write(buffer, 0, read);
                }
            }

            if (bass != null) bass.release();
            if (eq != null) eq.release();
            recorder.stop();
            recorder.release();
            player.stop();
            player.release();
        });
        micThread.start();
    }

    private void stopMic() {
        isMicRunning = false;
        updateMicCircle(false);
        statusLabel.setText("TAP MIC TO START");
        statusLabel.setTextColor(Color.GRAY);
    }
}
