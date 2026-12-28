package com.ishark.tvhome.cinematic;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.StatFs;
import android.provider.MediaStore;
import android.provider.Settings;
import android.database.Cursor;
import android.net.Uri;
import android.bluetooth.BluetoothAdapter;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class CinematicHub {
    private static final String PREFS = "config";
    private static final int MEDIA_PERMISSION = 2401;
    private static final String[] THEMES = {"Dusk", "Midnight", "Ocean", "Forest", "Ember"};
    private static final String[] COLORS = {"Cyan", "Blue", "Violet", "Amber"};
    private CinematicHub() {}

    static void control(Activity a) {
        SharedPreferences p = a.getSharedPreferences(PREFS, 0);
        ConnectivityManager cm = (ConnectivityManager) a.getSystemService(Context.CONNECTIVITY_SERVICE);
        String network = "Offline";
        try {
            NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
            if (ni != null && ni.isConnected()) network = ni.getType() == ConnectivityManager.TYPE_WIFI ? "Wi-Fi connected" : "Network connected";
        } catch (Exception ignored) {}
        String bt = "Unavailable";
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null) bt = "Not supported";
            else if (!adapter.isEnabled()) bt = "Bluetooth is OFF";
            else {
                bt = "Bluetooth is ON";
                java.util.Set<android.bluetooth.BluetoothDevice> paired = adapter.getBondedDevices();
                if (paired != null && !paired.isEmpty()) {
                    StringBuilder names = new StringBuilder("\\nPaired devices: ");
                    int count = 0;
                    for (android.bluetooth.BluetoothDevice device : paired) {
                        if (count++ == 4) { names.append(" + more"); break; }
                        if (count > 1) names.append(", ");
                        String name = device.getName();
                        names.append(name == null || name.trim().isEmpty() ? "Unnamed device" : name);
                    }
                    bt += names.toString();
                } else bt += "\\nNo paired devices";
            }
        } catch (SecurityException ignored) {
            bt = "Bluetooth is ON, device names unavailable";
        } catch (Exception ignored) {}
        AudioManager audio = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
        int current = audio == null ? 0 : audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        int max = audio == null ? 15 : audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        StatFs fs = new StatFs(android.os.Environment.getDataDirectory().getPath());
        long free = fs.getAvailableBytes() / (1024L * 1024L);
        long total = fs.getTotalBytes() / (1024L * 1024L);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        ((ActivityManager) a.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(mi);
        String info = network + "\n" + bt + "\nVolume: " + current + " / " + max
                + "\nStorage free: " + free + " MB / " + total + " MB"
                + "\nRAM available: " + (mi.availMem / (1024L * 1024L)) + " MB";
        String[] choices = {"Wi-Fi settings", "Bluetooth settings", "Sound settings", "Display settings", "Android settings", "Adjust volume"};
        new AlertDialog.Builder(a).setTitle("CONTROL CENTER").setMessage(info).setItems(choices, (d, which) -> {
            if (which == 0) launch(a, Settings.ACTION_WIFI_SETTINGS);
            else if (which == 1) launch(a, Settings.ACTION_BLUETOOTH_SETTINGS);
            else if (which == 2) launch(a, Settings.ACTION_SOUND_SETTINGS);
            else if (which == 3) launch(a, Settings.ACTION_DISPLAY_SETTINGS);
            else if (which == 4) launch(a, Settings.ACTION_SETTINGS);
            else volume(a, audio, current, max);
        }).setNegativeButton("Close", null).show();
    }

    private static void volume(Activity a, AudioManager audio, int current, int max) {
        if (audio == null) return;
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(36, 24, 36, 8);
        TextView value = new TextView(a);
        value.setText("Music volume: " + current + " / " + max);
        SeekBar bar = new SeekBar(a);
        bar.setMax(max);
        bar.setProgress(current);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int v, boolean user) {
                value.setText("Music volume: " + v + " / " + max);
                if (user) audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
            }
            public void onStartTrackingTouch(SeekBar b) {}
            public void onStopTrackingTouch(SeekBar b) {}
        });
        box.addView(value);
        box.addView(bar);
        new AlertDialog.Builder(a).setTitle("SOUND").setView(box).setPositiveButton("Done", null).show();
    }

    static void media(Activity a) {
        if (Build.VERSION.SDK_INT >= 23 && a.checkSelfPermission("android.permission.READ_EXTERNAL_STORAGE")
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{"android.permission.READ_EXTERNAL_STORAGE"}, MEDIA_PERMISSION);
            return;
        }
        showMedia(a);
    }

    static void permissionResult(Activity a, int request, int[] grants) {
        if (request == MEDIA_PERMISSION) {
            if (grants.length > 0 && grants[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) showMedia(a);
            else Toast.makeText(a, "Media access was not granted.", Toast.LENGTH_SHORT).show();
        }
    }

    private static final class MediaItem {
        String title;
        Uri uri;
        long duration;
        MediaItem(String t, Uri u, long d) { title=t; uri=u; duration=d; }
    }

    private static void showMedia(Activity a) {
        List<MediaItem> items = new ArrayList<>();
        String[] projection = {MediaStore.Video.Media._ID, MediaStore.Video.Media.TITLE, MediaStore.Video.Media.DURATION};
        Cursor c = null;
        try {
            c = a.getContentResolver().query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, projection,
                    null, null, MediaStore.Video.Media.DATE_ADDED + " DESC");
            if (c != null) while (c.moveToNext() && items.size() < 60) {
                long id = c.getLong(0);
                String title = c.getString(1);
                if (title == null || title.trim().isEmpty()) title = "Video " + id;
                Uri uri = Uri.withAppendedPath(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, String.valueOf(id));
                items.add(new MediaItem(title, uri, c.getLong(2)));
            }
        } catch (Exception ignored) {
        } finally { if (c != null) c.close(); }
        SharedPreferences p = a.getSharedPreferences(PREFS, 0);
        String last = p.getString("cinematic_last_media", "");
        String[] labels = new String[items.size() + 1];
        labels[0] = "Continue watching" + (last.isEmpty() ? "  (empty)" : "  (last opened)");
        for (int i=0; i<items.size(); i++) {
            MediaItem item = items.get(i);
            long mins = item.duration / 60000L;
            labels[i+1] = item.title + (mins > 0 ? "   ·   " + mins + " min" : "");
        }
        new AlertDialog.Builder(a).setTitle("MEDIA CENTER")
            .setItems(labels, (d, which) -> {
                if (which == 0) {
                    String saved = p.getString("cinematic_last_uri", "");
                    if (!saved.isEmpty()) play(a, Uri.parse(saved), p.getString("cinematic_last_media", "Continue watching"));
                    else Toast.makeText(a, "Play a video to start your history.", Toast.LENGTH_SHORT).show();
                } else {
                    MediaItem item = items.get(which - 1);
                    p.edit().putString("cinematic_last_media", item.title).putString("cinematic_last_uri", item.uri.toString()).apply();
                    play(a, item.uri, item.title);
                }
            }).setNeutralButton("Media sessions", (d, w) -> showMediaSessions(a))
            .setNegativeButton("Close", null).show();
        if (items.isEmpty()) Toast.makeText(a, "No local videos found. Grant media access or add videos to device storage.", Toast.LENGTH_LONG).show();
    }

    private static void showMediaSessions(Activity a) {
        String enabled = android.provider.Settings.Secure.getString(
                a.getContentResolver(), "enabled_notification_listeners");
        String own = a.getPackageName();
        if (enabled == null || !enabled.contains(own)) {
            new AlertDialog.Builder(a).setTitle("MEDIA ACCESS")
                    .setMessage("Enable notification access for TV Detox Cinematic to read active media sessions. This allows supported player apps to expose playback details and controls.")
                    .setPositiveButton("Open access settings", (d, w) -> launch(a, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    .setNegativeButton("Cancel", null).show();
            return;
        }
        try {
            android.media.session.MediaSessionManager manager =
                    (android.media.session.MediaSessionManager) a.getSystemService(Context.MEDIA_SESSION_SERVICE);
            List<android.media.session.MediaController> sessions = manager == null ? null
                    : manager.getActiveSessions(new android.content.ComponentName(a, CinematicMediaListener.class));
            if (sessions == null || sessions.isEmpty()) {
                new AlertDialog.Builder(a).setTitle("MEDIA SESSIONS")
                        .setMessage("No active media sessions. Start playback in a supported app, then return here.")
                        .setPositiveButton("OK", null).show();
                return;
            }
            List<android.media.session.MediaController> active = new ArrayList<>(sessions);
            String[] labels = new String[active.size()];
            for (int i = 0; i < active.size(); i++) {
                android.media.session.MediaController controller = active.get(i);
                android.media.MediaMetadata metadata = controller.getMetadata();
                CharSequence title = metadata == null ? null : metadata.getText(android.media.MediaMetadata.METADATA_KEY_TITLE);
                CharSequence artist = metadata == null ? null : metadata.getText(android.media.MediaMetadata.METADATA_KEY_ARTIST);
                labels[i] = (title == null ? controller.getPackageName() : title.toString())
                        + (artist == null ? "" : "  ·  " + artist);
            }
            new AlertDialog.Builder(a).setTitle("ACTIVE MEDIA")
                    .setItems(labels, (d, which) -> showSessionControls(a, active.get(which)))
                    .setNegativeButton("Close", null).show();
        } catch (SecurityException e) {
            new AlertDialog.Builder(a).setTitle("MEDIA ACCESS")
                    .setMessage("Android has not granted media-session access yet. Enable TV Detox Cinematic in Notification Access settings.")
                    .setPositiveButton("Open settings", (d, w) -> launch(a, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    .setNegativeButton("Close", null).show();
        } catch (Exception e) {
            Toast.makeText(a, "Unable to read active media sessions.", Toast.LENGTH_SHORT).show();
        }
    }

    private static void showSessionControls(Activity a, android.media.session.MediaController controller) {
        android.media.session.PlaybackState state = controller.getPlaybackState();
        String status = state == null ? "Playback state unavailable"
                : state.getState() == android.media.session.PlaybackState.STATE_PLAYING ? "Playing"
                : state.getState() == android.media.session.PlaybackState.STATE_PAUSED ? "Paused" : "Player ready";
        String[] actions = {"Play", "Pause", "Previous", "Next"};
        new AlertDialog.Builder(a).setTitle(controller.getPackageName())
                .setMessage(status).setItems(actions, (d, which) -> {
                    android.media.session.MediaController.TransportControls controls = controller.getTransportControls();
                    try {
                        if (which == 0) controls.play();
                        else if (which == 1) controls.pause();
                        else if (which == 2) controls.skipToPrevious();
                        else controls.skipToNext();
                    } catch (Exception e) {
                        Toast.makeText(a, "This player does not support that control.", Toast.LENGTH_SHORT).show();
                    }
                }).setNegativeButton("Close", null).show();
    }

    private static void play(Activity a, Uri uri, String title) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "video/*");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(a, "No compatible video player found.", Toast.LENGTH_SHORT).show();
        }
    }

    static void personalize(Activity a) {
        String[] choices = {"Interface theme", "Accent color", "Tile size", "Typography", "Remote shortcut", "Export settings", "Restore settings"};
        new AlertDialog.Builder(a).setTitle("PERSONALIZATION").setItems(choices, (d, w) -> {
            if (w == 0) choose(a, "Interface theme", THEMES, "cinematic_theme");
            else if (w == 1) choose(a, "Accent color", COLORS, "cinematic_accent");
            else if (w == 2) choose(a, "Tile size", new String[]{"Compact", "Standard", "Large"}, "cinematic_tile_size");
            else if (w == 3) choose(a, "Typography", new String[]{"System", "Serif", "Monospace"}, "cinematic_type");
            else if (w == 4) choose(a, "Remote shortcut", new String[]{"No action", "F1 Settings", "F2 Control Center", "F3 Media Center"}, "cinematic_remote_action");
            else if (w == 5) export(a);
            else restore(a);
        }).setNegativeButton("Close", null).show();
    }

    private static void choose(Activity a, String title, String[] values, String key) {
        SharedPreferences p = a.getSharedPreferences(PREFS, 0);
        String current = p.getString(key, values[0]);
        new AlertDialog.Builder(a).setTitle(title).setSingleChoiceItems(values, index(values, current), (d, which) -> {
            SharedPreferences.Editor edit = p.edit().putString(key, values[which]);
            if ("cinematic_theme".equals(key)) {
                String theme = values[which];
                String wallpaper = "Dusk";
                if ("Midnight".equals(theme)) wallpaper = "Midnight";
                else if ("Ocean".equals(theme)) wallpaper = "Ocean";
                else if ("Forest".equals(theme)) wallpaper = "Forest";
                else if ("Ember".equals(theme)) wallpaper = "Ember";
                edit.putString("wallpaper", wallpaper);
            }
            edit.apply();
            d.dismiss();
            Toast.makeText(a, title + " saved.", Toast.LENGTH_SHORT).show();
            if ("cinematic_theme".equals(key) || "cinematic_accent".equals(key)
                    || "cinematic_tile_size".equals(key) || "cinematic_type".equals(key)) a.recreate();
        }).setNegativeButton("Cancel", null).show();
    }

    private static int index(String[] a, String v) {
        for (int i=0; i<a.length; i++) if (a[i].equals(v)) return i;
        return 0;
    }

    private static void export(Activity a) {
        SharedPreferences p = a.getSharedPreferences(PREFS, 0);
        StringBuilder out = new StringBuilder("TV_DETOX_CINEMATIC_SETTINGS_V1\n");
        for (String key : new String[]{"wallpaper","ambient_rotation","screensaver_enabled","clock","cinematic_theme","cinematic_accent","cinematic_tile_size","cinematic_type","cinematic_remote_action","apps","quick"}) {
            if (p.contains(key)) out.append(key).append('=').append(p.getAll().get(key)).append('\n');
        }
        Intent share = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "TV Detox Cinematic settings").putExtra(Intent.EXTRA_TEXT, out.toString());
        a.startActivity(Intent.createChooser(share, "Export settings"));
    }

    private static void restore(Activity a) {
        EditText input = new EditText(a);
        input.setHint("Paste an exported TV Detox settings backup");
        input.setMinLines(5);
        new AlertDialog.Builder(a).setTitle("RESTORE SETTINGS").setMessage("Paste your exported settings text below.")
            .setView(input).setPositiveButton("Restore", (d, w) -> {
                String raw = input.getText().toString();
                if (!raw.startsWith("TV_DETOX_CINEMATIC_SETTINGS_V1")) {
                    Toast.makeText(a, "Backup format not recognised.", Toast.LENGTH_SHORT).show();
                    return;
                }
                SharedPreferences.Editor e = a.getSharedPreferences(PREFS, 0).edit();
                String[] allowed = {"wallpaper","ambient_rotation","screensaver_enabled","clock","cinematic_theme","cinematic_accent","cinematic_tile_size","cinematic_type","cinematic_remote_action","apps","quick"};
                for (String line : raw.split("\\n")) {
                    int split = line.indexOf('=');
                    if (split < 1) continue;
                    String key = line.substring(0, split), value = line.substring(split+1);
                    boolean ok = false; for (String k : allowed) if (k.equals(key)) ok = true;
                    if (!ok) continue;
                    if ("true".equals(value) || "false".equals(value)) e.putBoolean(key, Boolean.parseBoolean(value));
                    else e.putString(key, value);
                }
                e.apply();
                Toast.makeText(a, "Settings restored. Reopen the launcher to apply all changes.", Toast.LENGTH_LONG).show();
            }).setNegativeButton("Cancel", null).show();
    }

    private static void launch(Activity a, String action) {
        try { a.startActivity(new Intent(action)); }
        catch (Exception e) { try { a.startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) {} }
    }
}
