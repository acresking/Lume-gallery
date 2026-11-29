package il.luma.gallery;

import android.app.Dialog;
import android.graphics.Color;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import java.util.Locale;

/** Foreground-only player for an externally selected audio file. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class AudioPlayer extends Dialog {
  private final ModernActivity host;
  private final MainActivity.Media media;
  private final long initialPosition;
  private final Handler timer = new Handler(Looper.getMainLooper());
  private ExoPlayer player;
  private boolean dragging, failed;
  private TextView elapsed, total, status;
  private SeekBar seek;
  private Button play, edit, rewind, forward;
  private final Runnable tick =
      new Runnable() {
        @Override
        public void run() {
          if (player == null) return;
          update();
          timer.postDelayed(this, 250);
        }
      };

  AudioPlayer(ModernActivity host, MainActivity.Media media, long position) {
    super(host, android.R.style.Theme_Material_NoActionBar);
    this.host = host;
    this.media = media;
    initialPosition = position;
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    LinearLayout root = host.column();
    root.setBackgroundColor(StudioUI.BACKGROUND);
    root.setPadding(host.dp(16), host.dp(8), host.dp(16), host.dp(14));
    LinearLayout header = host.row();
    header.addView(StudioUI.close(host, this::dismiss));
    TextView title = host.label("נגן מוזיקה", 22, Color.WHITE, true);
    header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
    edit =
        StudioUI.control(
            host,
            "עריכה",
            () -> {
              if (player == null || !ready()) return;
              long position = player.getCurrentPosition();
              dismiss();
              host.openAudioEditor(media, position);
            },
            false);
    header.addView(edit, new LinearLayout.LayoutParams(host.dp(80), -2));
    root.addView(header);

    FrameLayout stage = new FrameLayout(host);
    stage.setBackground(host.rounded(0xff211b30, 30));
    LinearLayout summary = host.column();
    summary.setGravity(Gravity.CENTER);
    summary.setPadding(host.dp(20), host.dp(20), host.dp(20), host.dp(20));
    summary.addView(host.icon("sound", StudioUI.ACCENT, 62));
    TextView name = host.label(media.name, 22, Color.WHITE, true);
    name.setGravity(Gravity.CENTER);
    name.setMaxLines(3);
    name.setEllipsize(android.text.TextUtils.TruncateAt.END);
    name.setPadding(0, host.dp(15), 0, host.dp(4));
    summary.addView(name);
    status = host.label("טוען שמע…", 14, StudioUI.ACCENT, false);
    status.setGravity(Gravity.CENTER);
    summary.addView(status);
    stage.addView(summary, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
    LinearLayout.LayoutParams stagePosition = new LinearLayout.LayoutParams(-1, 0, 1);
    stagePosition.setMargins(0, host.dp(10), 0, host.dp(16));
    root.addView(stage, stagePosition);

    LinearLayout timeline = host.column();
    timeline.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
    seek = new SeekBar(host);
    seek.setMax(1000);
    seek.setContentDescription("מיקום בשיר");
    StudioUI.slider(seek);
    timeline.addView(seek, new LinearLayout.LayoutParams(-1, host.dp(48)));
    LinearLayout time = new LinearLayout(host);
    elapsed = host.label("0:00", 13, Color.WHITE, false);
    total = host.label("—", 13, Color.WHITE, false);
    total.setGravity(Gravity.RIGHT);
    time.addView(elapsed, new LinearLayout.LayoutParams(0, -2, 1));
    time.addView(total);
    timeline.addView(time);
    root.addView(timeline);
    seek.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onProgressChanged(SeekBar s, int p, boolean user) {
            if (user && ready()) elapsed.setText(stamp(player.getDuration() * p / 1000));
          }

          public void onStartTrackingTouch(SeekBar s) {
            dragging = true;
          }

          public void onStopTrackingTouch(SeekBar s) {
            if (ready()) player.seekTo(player.getDuration() * s.getProgress() / 1000);
            dragging = false;
          }
        });

    LinearLayout transport = new LinearLayout(host);
    transport.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
    transport.setGravity(Gravity.CENTER);
    transport.setPadding(0, host.dp(16), 0, host.dp(5));
    rewind = StudioUI.control(host, "−10 שנ׳", () -> jump(-10000), false);
    play = StudioUI.control(host, "נגן", this::toggle, true);
    forward = StudioUI.control(host, "+10 שנ׳", () -> jump(10000), false);
    transport.addView(rewind, new LinearLayout.LayoutParams(0, -2, 1));
    LinearLayout.LayoutParams center = new LinearLayout.LayoutParams(0, -2, 1.35f);
    center.setMargins(host.dp(8), 0, host.dp(8), 0);
    transport.addView(play, center);
    transport.addView(forward, new LinearLayout.LayoutParams(0, -2, 1));
    root.addView(transport);
    setContentView(root);

    player = new ExoPlayer.Builder(host).build();
    player.setAudioAttributes(AudioAttributes.DEFAULT, true);
    player.setHandleAudioBecomingNoisy(true);
    player.addListener(
        new Player.Listener() {
          @Override
          public void onEvents(Player source, Player.Events events) {
            update();
          }

          @Override
          public void onPlayerError(PlaybackException error) {
            failed = true;
            status.setText("לא ניתן לנגן את קובץ השמע במכשיר הזה.");
            update();
          }
        });
    player.setMediaItem(MediaItem.fromUri(media.uri), initialPosition);
    player.prepare();
    update();
    timer.post(tick);
  }

  private boolean ready() {
    return player != null && !failed && player.getDuration() > 0;
  }

  private void update() {
    if (player == null) return;
    boolean loaded = ready();
    play.setEnabled(!failed && player.getPlaybackState() != Player.STATE_IDLE);
    edit.setEnabled(loaded);
    seek.setEnabled(loaded && player.isCurrentMediaItemSeekable());
    rewind.setEnabled(seek.isEnabled());
    forward.setEnabled(seek.isEnabled());
    play.setText(
        player.getPlayWhenReady() && player.getPlaybackState() != Player.STATE_ENDED
            ? "השהה"
            : "נגן");
    if (loaded) {
      status.setText("קובץ שמע");
      long length = player.getDuration(), position = player.getCurrentPosition();
      total.setText(stamp(length));
      if (!dragging) {
        elapsed.setText(stamp(position));
        seek.setProgress((int) (position * 1000 / length));
      }
    }
  }

  private void toggle() {
    if (player == null || failed) return;
    if (player.getPlaybackState() == Player.STATE_ENDED) {
      player.seekTo(0);
      player.play();
    } else if (player.getPlayWhenReady()) player.pause();
    else player.play();
  }

  private void jump(long amount) {
    if (ready())
      player.seekTo(
          Math.max(0, Math.min(player.getDuration(), player.getCurrentPosition() + amount)));
  }

  static String stamp(long ms) {
    long seconds = Math.max(0, ms / 1000);
    return seconds >= 3600
        ? String.format(
            Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
        : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
  }

  @Override
  public void show() {
    AppPrivacy.apply(getWindow(), host);
    getWindow().setWindowAnimations(host.motion() ? R.style.GalleryViewerMotion : 0);
    super.show();
    getWindow().setLayout(-1, -1);
    getWindow().setStatusBarColor(StudioUI.BACKGROUND);
    getWindow().setNavigationBarColor(StudioUI.BACKGROUND);
  }

  void pause() {
    if (player != null) player.pause();
  }

  @Override
  public void dismiss() {
    timer.removeCallbacks(tick);
    if (player != null) {
      ExoPlayer old = player;
      player = null;
      old.release();
    }
    super.dismiss();
  }
}
