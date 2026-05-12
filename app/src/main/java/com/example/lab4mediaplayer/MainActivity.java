package com.example.lab4mediaplayer;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.graphics.Color;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

public class MainActivity extends Activity {

    private static final int REQUEST_PICK_MEDIA = 1001;

    private ExoPlayer player;
    private PlayerView playerView;
    private TextView statusText;
    private EditText urlInput;
    private RadioButton audioRadio;

    private Uri currentUri;
    private String currentSourceLabel = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().setStatusBarColor(Color.WHITE);
        getWindow().setNavigationBarColor(Color.WHITE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);

        setContentView(R.layout.activity_main);

        View rootView = findViewById(R.id.rootScrollView);
        applySystemBarInsets(rootView);

        playerView = findViewById(R.id.playerView);
        statusText = findViewById(R.id.statusText);
        urlInput = findViewById(R.id.urlInput);
        audioRadio = findViewById(R.id.audioRadio);

        Button selectFileButton = findViewById(R.id.selectFileButton);
        Button playUrlButton = findViewById(R.id.playUrlButton);
        Button playButton = findViewById(R.id.playButton);
        Button pauseButton = findViewById(R.id.pauseButton);
        Button stopButton = findViewById(R.id.stopButton);

        player = new ExoPlayer.Builder(this).build();
        playerView.setPlayer(player);

        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_READY) {
                    setStatus("Готово до відтворення: " + currentSourceLabel);
                } else if (playbackState == Player.STATE_BUFFERING) {
                    setStatus("Буферизація: " + currentSourceLabel);
                } else if (playbackState == Player.STATE_ENDED) {
                    setStatus("Відтворення завершено: " + currentSourceLabel);
                }
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                setStatus("Помилка відтворення: " + error.getMessage());
            }
        });

        selectFileButton.setOnClickListener(v -> openMediaPicker());

        playUrlButton.setOnClickListener(v -> {
            String url = urlInput.getText().toString().trim();
            if (url.isEmpty()) {
                showToast("Введіть URL файлу");
                return;
            }
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                showToast("URL має починатися з http:// або https://");
                return;
            }
            playUri(Uri.parse(url), "Інтернет: " + url);
        });

        playButton.setOnClickListener(v -> {
            if (currentUri == null) {
                showToast("Спочатку виберіть файл або введіть URL");
                return;
            }
            if (player.getMediaItemCount() == 0) {
                prepareCurrentMedia();
            }
            player.play();
            setStatus("Відтворення: " + currentSourceLabel);
        });

        pauseButton.setOnClickListener(v -> {
            player.pause();
            setStatus("Пауза: " + currentSourceLabel);
        });

        stopButton.setOnClickListener(v -> {
            player.stop();
            player.clearMediaItems();
            setStatus("Зупинено: " + currentSourceLabel);
        });
    }

    private void applySystemBarInsets(View rootView) {
        final int startLeft = rootView.getPaddingLeft();
        final int startTop = rootView.getPaddingTop();
        final int startRight = rootView.getPaddingRight();
        final int startBottom = rootView.getPaddingBottom();

        rootView.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(
                    startLeft + insets.getSystemWindowInsetLeft(),
                    startTop + insets.getSystemWindowInsetTop(),
                    startRight + insets.getSystemWindowInsetRight(),
                    startBottom + insets.getSystemWindowInsetBottom()
            );
            return insets;
        });

        rootView.requestApplyInsets();
    }

    private void openMediaPicker() {
        String mimeType = audioRadio.isChecked() ? "audio/*" : "video/*";

        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(mimeType);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);

        startActivityForResult(intent, REQUEST_PICK_MEDIA);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode != REQUEST_PICK_MEDIA || resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }

        Uri sourceUri = data.getData();

        try {
            final int takeFlags = data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION;
            getContentResolver().takePersistableUriPermission(sourceUri, takeFlags);
        } catch (Exception ignored) {

        }

        try {
            File internalFile = copyUriToInternalStorage(sourceUri);
            Uri internalUri = Uri.fromFile(internalFile);
            playUri(internalUri, "Внутрішнє сховище додатку: " + internalFile.getName());
        } catch (IOException exception) {
            playUri(sourceUri, "Обране сховище пристрою: " + getDisplayName(sourceUri));
        }
    }

    private void playUri(Uri uri, String sourceLabel) {
        currentUri = uri;
        currentSourceLabel = sourceLabel;
        prepareCurrentMedia();
        player.play();
        setStatus("Запущено: " + currentSourceLabel);
    }

    private void prepareCurrentMedia() {
        player.stop();
        player.clearMediaItems();
        MediaItem mediaItem = MediaItem.fromUri(currentUri);
        player.setMediaItem(mediaItem);
        player.prepare();
    }

    private File copyUriToInternalStorage(Uri uri) throws IOException {
        String displayName = getDisplayName(uri);
        if (displayName == null || displayName.trim().isEmpty()) {
            displayName = audioRadio.isChecked() ? "audio_file" : "video_file";
        }

        displayName = sanitizeFileName(displayName);
        File mediaDirectory = new File(getFilesDir(), "media");
        if (!mediaDirectory.exists() && !mediaDirectory.mkdirs()) {
            throw new IOException("Не вдалося створити папку media у внутрішньому сховищі");
        }

        File outputFile = new File(mediaDirectory, System.currentTimeMillis() + "_" + displayName);

        try (InputStream inputStream = getContentResolver().openInputStream(uri);
             FileOutputStream outputStream = new FileOutputStream(outputFile)) {

            if (inputStream == null) {
                throw new IOException("Не вдалося відкрити файл");
            }

            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, bytesRead);
            }
        }

        return outputFile;
    }

    private String getDisplayName(Uri uri) {
        String result = null;

        if ("content".equals(uri.getScheme())) {
            try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (nameIndex >= 0) {
                        result = cursor.getString(nameIndex);
                    }
                }
            } catch (Exception ignored) {
            }
        }

        if (result == null) {
            result = uri.getLastPathSegment();
        }

        return result;
    }

    private String sanitizeFileName(String name) {
        return name.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private void setStatus(String message) {
        statusText.setText("Стан: " + message);
    }

    private void showToast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onStop() {
        super.onStop();
        player.pause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        playerView.setPlayer(null);
        player.release();
    }
}
