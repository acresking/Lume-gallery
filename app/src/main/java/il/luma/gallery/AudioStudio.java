package il.luma.gallery;

import android.app.Dialog;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.transformer.*;
import androidx.media3.ui.PlayerControlView;
import java.io.File;
import java.util.*;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class AudioStudio extends Dialog {
  final ModernActivity host;
  final MainActivity.Media media;
  ExoPlayer player;
  private PlayerControlView controls;
  private SeekBar startSlider, endSlider;
  private final long initialPosition;
  private boolean updatingBounds;
  EditText from, to;
  Button save, preview;
  long duration = C.TIME_UNSET;
  float gain = 1, speed = 1;
  boolean fades;

  AudioStudio(ModernActivity host, MainActivity.Media media, long initialPosition) {
    super(host, android.R.style.Theme_Material_NoActionBar);
    this.host = host;
    this.media = media;
    this.initialPosition = initialPosition;
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    LinearLayout surface = host.column();
    surface.setBackgroundColor(StudioUI.BACKGROUND);
    surface.setOnApplyWindowInsetsListener((v, insets) -> {
      var safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
      v.setPadding(safe.left, safe.top, safe.right, safe.bottom);
      return insets;
    });
    ScrollView scroll = new ScrollView(host);
    scroll.setFillViewport(true);
    scroll.setVerticalScrollBarEnabled(false);
    LinearLayout body = host.column();
    body.setBackgroundColor(StudioUI.BACKGROUND);
    body.setPadding(host.dp(16), host.dp(12), host.dp(16), host.dp(16));
    scroll.addView(body);
    LinearLayout top = host.row();
    top.setPadding(host.dp(14), host.dp(7), host.dp(14), host.dp(3));
    top.addView(StudioUI.close(host, this::returnToPlayer));
    var title = host.label("עורך שמע", 23, -1, true);
    top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
    surface.addView(top);
    TextView name = host.label(media.name, 14, StudioUI.ACCENT, false);
    name.setMaxLines(2);
    name.setPadding(0, 0, 0, host.dp(8));
    body.addView(name);
    player = PlaybackEngines.local(host);
    player.setAudioAttributes(AudioAttributes.DEFAULT, true);
    player.setHandleAudioBecomingNoisy(true);
    controls = new PlayerControlView(host);
    controls.setShowTimeoutMs(0);
    controls.setPlayer(player);
    LinearLayout transport = card(body, "תצוגה מקדימה");
    transport.addView(controls);
    LinearLayout trim = card(body, "חיתוך");
    from = seconds(trim, "התחלה בשניות", "0");
    startSlider = boundary(trim, from, "התחלת הקטע");
    to = seconds(trim, "סיום בשניות", "");
    endSlider = boundary(trim, to, "סוף הקטע");
    LinearLayout sound = card(body, "עוצמה ומהירות");
    TextView volume = host.label("עוצמה · 100%", 14, -1, true);
    sound.addView(volume);
    SeekBar level = new SeekBar(host);
    level.setMax(100);
    level.setProgress(100);
    StudioUI.slider(level);
    sound.addView(level, new LinearLayout.LayoutParams(-1, host.dp(48)));
    level.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onProgressChanged(SeekBar bar, int value, boolean user) {
            gain = value / 100f;
            if (player != null) player.setVolume(gain);
            volume.setText("עוצמה · " + value + "%");
          }

          public void onStartTrackingTouch(SeekBar bar) {}

          public void onStopTrackingTouch(SeekBar bar) {}
        });
    Spinner rate = new Spinner(host);
    rate.setContentDescription("מהירות ניגון ויצוא");
    rate.setAdapter(
        new ArrayAdapter<>(
            getContext(),
            android.R.layout.simple_spinner_dropdown_item,
            new String[] {"×0.5", "×0.75", "×1", "×1.25", "×1.5", "×2"}));
    rate.setSelection(2);
    rate.setOnItemSelectedListener(
        new android.widget.AdapterView.OnItemSelectedListener() {
          public void onItemSelected(
              AdapterView<?> view, android.view.View item, int index, long id) {
            speed = new float[] {.5f, .75f, 1f, 1.25f, 1.5f, 2f}[index];
            if (player != null) player.setPlaybackSpeed(speed);
          }

          public void onNothingSelected(AdapterView<?> view) {}
        });
    sound.addView(rate, new LinearLayout.LayoutParams(-1, host.dp(48)));
    CheckBox fading = new CheckBox(getContext());
    fading.setText("כניסה ויציאה הדרגתיות ביצוא");
    fading.setOnCheckedChangeListener((button, enabled) -> fades = enabled);
    sound.addView(fading);
    preview = StudioUI.control(host, "נגן את הקטע שנבחר", this::playSelection, false);
    save = StudioUI.control(host, "יצוא עותק M4A", this::chooseName, true);
    preview.setEnabled(false);
    save.setEnabled(false);
    LinearLayout actions = host.row();
    actions.setPadding(host.dp(14), host.dp(8), host.dp(14), host.dp(12));
    actions.setBackground(GlassStyle.surface(host.dp(22), 0xf21c1728, false));
    var actionPosition = new LinearLayout.LayoutParams(0, -2, 1);
    actionPosition.setMarginEnd(host.dp(6));
    actions.addView(preview, actionPosition);
    actions.addView(save, new LinearLayout.LayoutParams(0, -2, 1));
    var errorText = host.label("", 14, StudioUI.ACCENT, true);
    errorText.setGravity(Gravity.CENTER);
    body.addView(errorText);
    player.addListener(
        new Player.Listener() {
          @Override
          public void onPlaybackStateChanged(int playbackState) {
            if (duration == C.TIME_UNSET
                && playbackState == Player.STATE_READY
                && player.getDuration() > 0) {
              duration = player.getDuration();
              to.setText(secondsLabel(duration));
              startSlider.setEnabled(player.isCurrentMediaItemSeekable());
              endSlider.setEnabled(player.isCurrentMediaItemSeekable());
              preview.setEnabled(true);
              save.setEnabled(true);
            }
          }

          @Override
          public void onPlayerError(PlaybackException error) {
            preview.setEnabled(false);
            save.setEnabled(false);
            errorText.setText("פורמט השמע או הקידוד אינם נתמכים במכשיר הזה.");
          }
        });
    player.setMediaItem(MediaItem.fromUri(media.uri), initialPosition);
    player.prepare();
    surface.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    surface.addView(actions);
    setContentView(surface);
    surface.requestApplyInsets();
  }

  private void returnToPlayer() {
    dismiss();
    if (!host.destroyed && !host.isFinishing()) host.openAudioPlayer(media, initialPosition);
  }

  @Override
  public void onBackPressed() {
    returnToPlayer();
  }

  private LinearLayout card(LinearLayout parent, String title) {
    LinearLayout content = host.column();
    content.setPadding(host.dp(12), host.dp(10), host.dp(12), host.dp(10));
    StudioUI.panel(host, content);
    content.addView(host.label(title, 16, -1, true));
    LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(-1, -2);
    slot.topMargin = host.dp(10);
    parent.addView(content, slot);
    return content;
  }

  private String secondsLabel(long ms) {
    return String.format(Locale.ROOT, "%.3f", ms / 1000d);
  }

  private SeekBar boundary(LinearLayout parent, EditText field, String description) {
    SeekBar slider = new SeekBar(getContext());
    slider.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_LTR);
    slider.setMax(1000);
    slider.setProgress(field == from ? 0 : 1000);
    slider.setEnabled(false);
    slider.setContentDescription(description);
    StudioUI.slider(slider);
    slider.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onProgressChanged(SeekBar bar, int value, boolean user) {
            if (!user || duration <= 0) return;
            if (field == from && endSlider != null)
              value = Math.min(value, endSlider.getProgress() - 1);
            if (field == to && startSlider != null)
              value = Math.max(value, startSlider.getProgress() + 1);
            updatingBounds = true;
            bar.setProgress(value);
            field.setText(secondsLabel(duration * value / 1000));
            updatingBounds = false;
          }

          public void onStartTrackingTouch(SeekBar bar) {}

          public void onStopTrackingTouch(SeekBar bar) {}
        });
    field.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {
            if (updatingBounds || duration <= 0) return;
            try {
              double seconds = Double.parseDouble(s.toString().trim().replace(',', '.'));
              if (Double.isFinite(seconds))
                slider.setProgress(
                    (int) Math.max(0, Math.min(1000, seconds * 1_000_000 / duration)));
            } catch (NumberFormatException ignored) {
            }
          }

          public void afterTextChanged(android.text.Editable e) {}
        });
    parent.addView(slider, new LinearLayout.LayoutParams(-1, host.dp(48)));
    return slider;
  }

  private EditText seconds(LinearLayout body, String caption, String value) {
    body.addView(host.label(caption, 13, -1, false));
    EditText field = new EditText(getContext());
    field.setTextColor(-1);
    field.setPadding(host.dp(10), 0, host.dp(10), 0);
    field.setBackground(GlassStyle.surface(host.dp(12), 0xff302640, false));
    field.setMinHeight(host.dp(42));
    field.setSingleLine(true);
    field.setText(value);
    field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
    body.addView(field);
    return field;
  }

  private long[] range() {
    try {
      double start = Double.parseDouble(from.getText().toString().trim().replace(',', '.'));
      double end = Double.parseDouble(to.getText().toString().trim().replace(',', '.'));
      long first = Math.round(start * 1000), last = Math.round(end * 1000);
      if (Double.isFinite(start)
          && Double.isFinite(end)
          && first >= 0
          && last > first
          && last <= duration) return new long[] {first, last};
    } catch (NumberFormatException ignored) {
    }
    host.message("חיתוך שמע", "בחר זמני התחלה וסיום תקינים בתוך משך הקובץ.");
    return null;
  }

  private MediaItem clip(long[] range) {
    return new MediaItem.Builder()
        .setUri(media.uri)
        .setClippingConfiguration(
            new MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(range[0])
                .setEndPositionMs(range[1])
                .build())
        .build();
  }

  private void playSelection() {
    long[] range = range();
    if (range == null) return;
    player.setMediaItem(clip(range));
    player.prepare();
    player.play();
  }

  private void chooseName() {
    long[] range = range();
    if (range == null) return;
    MediaFileActions.export(
        host,
        media,
        new String[] {"שמע AAC · .m4a"},
        new String[] {"m4a"},
        0,
        (name, ignored) -> export(range, name));
  }

  private void export(long[] range, String name) {
    if (host.transformer != null) {
      host.message("יצוא פעיל", "כבר מתבצע יצוא אחר.");
      return;
    }
    long length = range[1] - range[0];
    long fade = fades ? Math.min(1000, length / 3) : 0;
    ArrayList<androidx.media3.common.audio.AudioProcessor> effects = new ArrayList<>();
    effects.add(new GainFadeProcessor(gain, fade, fade, length));
    if (speed != 1) {
      var sonic = new androidx.media3.common.audio.SonicAudioProcessor();
      sonic.setSpeed(speed);
      effects.add(sonic);
    }
    var input =
        new EditedMediaItem.Builder(clip(range))
            .setRemoveVideo(true)
            .setEffects(new Effects(effects, Collections.emptyList()))
            .build();
    File output = new File(host.getCacheDir(), UUID.randomUUID() + ".m4a");
    host.exportFile = output;
    try {
      host.transformer =
          new Transformer.Builder(host)
              .setAudioMimeType(MimeTypes.AUDIO_AAC)
              .addListener(
                  new Transformer.Listener() {
                    @Override
                    public void onCompleted(Composition c, ExportResult result) {
                      host.transformer = null;
                      host.work(
                          () -> {
                            try {
                              EditorFiles.saveNamedFile(host, output, "audio/mp4", name);
                              host.runOnUiThread(
                                  () ->
                                      Toast.makeText(
                                              host, "עותק שמע נשמר ב־Music/Lume", Toast.LENGTH_LONG)
                                          .show());
                            } finally {
                              output.delete();
                            }
                          });
                    }

                    @Override
                    public void onError(Composition c, ExportResult result, ExportException error) {
                      host.transformer = null;
                      output.delete();
                      host.message("יצוא שמע", "לא ניתן להמיר את הקידוד הזה במכשיר.");
                    }
                  })
              .build();
      host.transformer.start(input, output.getAbsolutePath());
      dismiss();
      Toast.makeText(host, "מייצא עותק שמע…", Toast.LENGTH_SHORT).show();
    } catch (RuntimeException error) {
      host.transformer = null;
      output.delete();
      host.message("יצוא שמע", "המרת הקובץ לא התחילה.");
    }
  }

  @Override
  public void show() {
    AppPrivacy.apply(getWindow(), host);
    super.show();
    getWindow().setLayout(-1, -1);
  }

  void pause() {
    if (player != null) player.pause();
  }

  @Override
  public void dismiss() {
    if (player != null) {
      if (controls != null) controls.setPlayer(null);
      player.release();
      player = null;
    }
    super.dismiss();
  }
}
