package il.luma.gallery;

import android.app.Dialog;
import android.graphics.Color;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import android.content.ComponentName;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import com.google.common.util.concurrent.ListenableFuture;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.Locale;

/** A view onto the media service; closing it does not stop playback. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class AudioPlayer extends Dialog {
  private final ModernActivity host;
  private final MainActivity.Media media;
  private final long initialPosition;
  private final Handler timer = new Handler(Looper.getMainLooper());
  private MediaController player;
  private ListenableFuture<MediaController> connection;
  private TextView track, artist;
  private ImageView artwork;
  private byte[] lastArtwork;
  private Button repeat, rate;
  private final float[] speeds = {.75f, 1f, 1.25f, 1.5f, 2f};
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
    root.setBackground(new android.graphics.drawable.GradientDrawable(
        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
        new int[]{0xff251c39, 0xff110e19, 0xff0c0b11}));
    root.setOnApplyWindowInsetsListener((v, insets) -> {
      var safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
      v.setPadding(safe.left + host.dp(18), safe.top + host.dp(8), safe.right + host.dp(18),
          safe.bottom + host.dp(16));
      return insets;
    });
    root.setPadding(host.dp(16), host.dp(8), host.dp(16), host.dp(14));
    LinearLayout header = host.row();
    header.addView(StudioUI.close(host, this::dismiss));
    TextView title = host.label("מתנגן עכשיו", 17, Color.WHITE, true);
    header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
    edit =
        StudioUI.control(
            host,
            "עריכה",
            () -> {
              MainActivity.Media source = editableMedia();
              if (!ready() || source == null) return;
              long position = player.getCurrentPosition();
              player.pause();
              dismiss();
              host.openAudioEditor(source, position);
            },
            false);
    header.addView(edit, new LinearLayout.LayoutParams(host.dp(80), -2));
    root.addView(header);

    FrameLayout stage = new FrameLayout(host);
    stage.setBackground(GlassStyle.surface(host.dp(30), 0xee302347, true));
    stage.setClipToOutline(true);
    artwork = new ImageView(host);
    artwork.setScaleType(ImageView.ScaleType.FIT_CENTER);
    artwork.setImageDrawable(new GalleryIcons("sound", StudioUI.ACCENT));
    artwork.setPadding(host.dp(50), host.dp(28), host.dp(50), host.dp(28));
    stage.addView(artwork, new FrameLayout.LayoutParams(-1, -1));
    LinearLayout.LayoutParams stagePosition = new LinearLayout.LayoutParams(-1, 0, 1);
    stagePosition.setMargins(0, host.dp(14), 0, host.dp(15));
    root.addView(stage, stagePosition);

    track = host.label(media == null ? "מתנגן עכשיו" : media.name, 24, Color.WHITE, true);
    track.setMaxLines(2);
    track.setEllipsize(android.text.TextUtils.TruncateAt.END);
    root.addView(track);
    artist = host.label("", 14, 0xffd4c1ed, false);
    artist.setSingleLine(true);
    artist.setEllipsize(android.text.TextUtils.TruncateAt.END);
    root.addView(artist);
    status = host.label("מתחבר לנגן…", 13, StudioUI.ACCENT, false);
    root.addView(status);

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
    LinearLayout options = host.row();
    repeat = StudioUI.control(host, "חזרה כבויה", () -> {
      if (player != null) player.setRepeatMode(player.getRepeatMode() == Player.REPEAT_MODE_OFF
          ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
    }, false);
    rate = StudioUI.control(host, "×1", this::chooseSpeed, false);
    options.addView(repeat, new LinearLayout.LayoutParams(0, -2, 1));
    options.addView(rate, new LinearLayout.LayoutParams(0, -2, 1));
    root.addView(options);
    setContentView(root);
    root.requestApplyInsets();
    play.setEnabled(false);
    edit.setEnabled(false);
    seek.setEnabled(false);
    rewind.setEnabled(false);
    forward.setEnabled(false);
    connection = new MediaController.Builder(host,
        new SessionToken(host, new ComponentName(host, CarMusicService.class))).buildAsync();
    connection.addListener(this::connected, host.getMainExecutor());
  }

  private void connected() {
    if (connection == null) return;
    try {
      player = connection.get();
      player.addListener(new Player.Listener() {
        @Override public void onEvents(Player source, Player.Events events) { update(); }
        @Override public void onPlayerError(PlaybackException error) {
          failed = true;
          status.setText("לא ניתן לנגן את קובץ השמע במכשיר הזה.");
          update();
        }
      });
      if (media != null && !trackId(media).equals(player.getCurrentMediaItem() == null
          ? "" : player.getCurrentMediaItem().mediaId)) {
        var request = new MediaItem.RequestMetadata.Builder().setMediaUri(media.uri).build();
        player.setMediaItem(new MediaItem.Builder().setMediaId(trackId(media))
            .setUri(media.uri).setRequestMetadata(request)
            .setMediaMetadata(new MediaMetadata.Builder().setTitle(media.name)
                .setIsPlayable(true).setIsBrowsable(false).build()).build(), initialPosition);
        player.prepare();
      }
      update();
      timer.post(tick);
    } catch (Exception error) {
      status.setText("שירות הניגון אינו זמין כרגע.");
    }
  }

  static String trackId(MainActivity.Media media) {
    return "phone:" + UUID.nameUUIDFromBytes(media.uri.toString().getBytes(StandardCharsets.UTF_8));
  }

  private MainActivity.Media editableMedia() {
    MainActivity.Media item = media == null ? host.lastAudioMedia : media;
    if (item == null || player == null || player.getCurrentMediaItem() == null) return null;
    return trackId(item).equals(player.getCurrentMediaItem().mediaId) ? item : null;
  }

  private void chooseSpeed() {
    if (player == null) return;
    new PrivacyDialogBuilder(host).setTitle("מהירות ניגון")
        .setItems(new String[]{"×0.75","×1","×1.25","×1.5","×2"}, (d, i) -> {
          if (player != null) player.setPlaybackSpeed(speeds[i]);
        }).show();
  }

  private void renderMetadata() {
    MediaMetadata metadata = player.getMediaMetadata();
    CharSequence title = metadata.title == null ? (media == null ? "מתנגן עכשיו" : media.name) : metadata.title;
    CharSequence by = metadata.artist == null ? "" : metadata.artist;
    if (!android.text.TextUtils.equals(track.getText(), title)) track.setText(title);
    if (!android.text.TextUtils.equals(artist.getText(), by)) artist.setText(by);
    artist.setVisibility(artist.getText().length() == 0 ? View.GONE : View.VISIBLE);
    byte[] image = metadata.artworkData;
    if (java.util.Arrays.equals(lastArtwork, image)) return;
    lastArtwork = image;
    artwork.setPadding(0, 0, 0, 0);
    artwork.setImageDrawable(null);
    if (image == null || image.length > 12 * 1024 * 1024) {
      artwork.setPadding(host.dp(50), host.dp(28), host.dp(50), host.dp(28));
      artwork.setImageDrawable(new GalleryIcons("sound", StudioUI.ACCENT));
      return;
    }
    host.thumbs.execute(() -> {
      BitmapFactory.Options opts = new BitmapFactory.Options();
      opts.inJustDecodeBounds = true;
      BitmapFactory.decodeByteArray(image, 0, image.length, opts);
      opts.inJustDecodeBounds = false;
      opts.inSampleSize = 1;
      while (Math.max(opts.outWidth, opts.outHeight) / opts.inSampleSize > 720)
        opts.inSampleSize *= 2;
      Bitmap bitmap = BitmapFactory.decodeByteArray(image, 0, image.length, opts);
      host.runOnUiThread(() -> {
        if (isShowing() && lastArtwork == image && bitmap != null) artwork.setImageBitmap(bitmap);
        else if (bitmap != null) bitmap.recycle();
      });
    });
  }

  private boolean ready() {
    return player != null && !failed && player.getDuration() > 0;
  }

  private void update() {
    if (player == null) return;
    boolean loaded = ready();
    play.setEnabled(!failed && player.getPlaybackState() != Player.STATE_IDLE);
    edit.setEnabled(loaded && editableMedia() != null);
    repeat.setEnabled(player.getCurrentMediaItem() != null);
    rate.setEnabled(player.getCurrentMediaItem() != null);
    repeat.setText(player.getRepeatMode() == Player.REPEAT_MODE_OFF ? "חזרה כבויה" : "חזרה על השיר");
    rate.setText("×" + player.getPlaybackParameters().speed);
    if (!dragging) renderMetadata();
    seek.setEnabled(loaded && player.isCurrentMediaItemSeekable());
    rewind.setEnabled(seek.isEnabled());
    forward.setEnabled(seek.isEnabled());
    play.setText(
        player.getPlayWhenReady() && player.getPlaybackState() != Player.STATE_ENDED
            ? "השהה"
            : "נגן");
    if (!failed && player.getCurrentMediaItem() == null) status.setText("בחר שיר מספריית המוזיקה.");
    if (loaded) {
      status.setText(player.isPlaying() ? "מתנגן ברקע" : "מוכן לניגון");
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

  @Override
  public void dismiss() {
    timer.removeCallbacks(tick);
    if (connection != null) {
      MediaController.releaseFuture(connection);
      connection = null;
    }
    player = null;
    super.dismiss();
  }
}
