package il.luma.gallery;

import android.app.PendingIntent;
import android.content.Intent;
import android.net.Uri;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.session.*;
import androidx.media3.session.MediaLibraryService.LibraryParams;
import androidx.media3.session.MediaLibraryService.MediaLibrarySession;
import com.google.common.collect.ImmutableList;
import com.google.common.util.concurrent.*;
import java.util.*;
import java.util.concurrent.Executors;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class CarMusicService extends MediaLibraryService {
  private final ListeningExecutorService worker =
      MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor());
  static final String SHOW_PLAYER = "il.luma.gallery.SHOW_MUSIC";
  private ExoPlayer player;
  private MediaLibrarySession session;

  @Override public void onCreate() {
    super.onCreate();
    player = PlaybackEngines.local(this);
    Intent show = new Intent(this, ModernActivity.class).setAction(SHOW_PLAYER)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    PendingIntent open = PendingIntent.getActivity(this, 28, show,
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    session = new MediaLibrarySession.Builder(this, player, new Library())
        .setSessionActivity(open).build();
  }

  @Override public MediaLibrarySession onGetSession(MediaSession.ControllerInfo controller) {
    return session;
  }

  @Override public void onDestroy() {
    worker.shutdownNow();
    if (session != null) session.release();
    if (player != null) player.release();
    super.onDestroy();
  }

  private boolean unlocked() {
    return !getSharedPreferences("luma", MODE_PRIVATE).getBoolean("appLock", false);
  }

  private final class Library implements MediaLibrarySession.Callback {
    @Override public MediaSession.ConnectionResult onConnect(MediaSession session,
        MediaSession.ControllerInfo controller) {
      if (controller.getUid() != getApplicationInfo().uid && !controller.isTrusted())
        return MediaSession.ConnectionResult.reject();
      return MediaLibrarySession.Callback.super.onConnect(session, controller);
    }

    @Override public ListenableFuture<LibraryResult<MediaItem>> onGetLibraryRoot(
        MediaLibrarySession session, MediaSession.ControllerInfo browser, LibraryParams params) {
      MediaItem root = new MediaItem.Builder().setMediaId(MusicCatalog.ROOT)
          .setMediaMetadata(new MediaMetadata.Builder().setTitle("מוזיקה במכשיר")
              .setIsBrowsable(true).setIsPlayable(false).build()).build();
      return Futures.immediateFuture(LibraryResult.ofItem(root, params));
    }

    @Override public ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> onGetChildren(
        MediaLibrarySession session, MediaSession.ControllerInfo browser, String parentId,
        int page, int pageSize, LibraryParams params) {
      if (!MusicCatalog.ROOT.equals(parentId) || page < 0 || pageSize <= 0)
        return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE));
      return worker.submit(() -> {
        List<MusicCatalog.Song> songs = unlocked() ? MusicCatalog.read(CarMusicService.this) : List.of();
        long offset = (long) page * pageSize;
        if (offset >= songs.size()) return LibraryResult.ofItemList(List.of(), params);
        int end = (int) Math.min((long) songs.size(), offset + pageSize);
        List<MediaItem> items = new ArrayList<>();
        for (int i = (int) offset; i < end; i++) items.add(songs.get(i).item());
        return LibraryResult.ofItemList(items, params);
      });
    }

    @Override public ListenableFuture<LibraryResult<MediaItem>> onGetItem(MediaLibrarySession session,
        MediaSession.ControllerInfo browser, String mediaId) {
      return worker.submit(() -> {
        MusicCatalog.Song song = unlocked() ? MusicCatalog.find(CarMusicService.this, mediaId) : null;
        return song == null ? LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            : LibraryResult.ofItem(song.item(), null);
      });
    }

    @Override public ListenableFuture<List<MediaItem>> onAddMediaItems(MediaSession session,
        MediaSession.ControllerInfo controller, List<MediaItem> requested) {
      return worker.submit(() -> {
        List<MediaItem> resolved = new ArrayList<>();
        for (MediaItem item : requested) {
          boolean ownApp = controller.getUid() == getApplicationInfo().uid;
          if (ownApp && item.mediaId.startsWith("phone:")) {
            Uri source = item.requestMetadata.mediaUri;
            if (source == null && item.localConfiguration != null) source = item.localConfiguration.uri;
            if (source != null && "content".equals(source.getScheme()))
              resolved.add(item.buildUpon().setUri(source)
                  .setRequestMetadata(MediaItem.RequestMetadata.EMPTY).build());
            continue;
          }
          if (!unlocked()) continue;
          MusicCatalog.Song song = MusicCatalog.find(CarMusicService.this, item.mediaId);
          if (song == null && item.requestMetadata.searchQuery != null) {
            String query = item.requestMetadata.searchQuery.trim().toLowerCase(Locale.ROOT);
            for (MusicCatalog.Song candidate : MusicCatalog.read(CarMusicService.this)) {
              String description = (candidate.title() + " " + candidate.artist()).toLowerCase(Locale.ROOT);
              if (query.isEmpty() || description.contains(query)) {
                song = candidate;
                break;
              }
            }
          }
          if (song != null) resolved.add(song.item());
        }
        return resolved;
      });
    }
  }
}
