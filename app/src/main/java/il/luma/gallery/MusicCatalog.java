package il.luma.gallery;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.os.Build;
import android.provider.MediaStore;
import androidx.media3.common.*;
import java.util.*;

final class MusicCatalog {
  static final int PERMISSION = 81;
  static final String ROOT = "music";
  static final String PREFIX = "track:";
  record Song(long id, String file, String title, String artist, long duration) {
    MainActivity.Media fileMedia() {
      var media = new MainActivity.Media();
      media.uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
      media.mime = "audio/*";
      media.name = file;
      media.path = "";
      media.duration = duration;
      return media;
    }
    MediaItem item() {
      return new MediaItem.Builder().setMediaId(PREFIX + id).setUri(fileMedia().uri)
          .setMediaMetadata(new MediaMetadata.Builder().setTitle(title).setArtist(artist)
              .setIsBrowsable(false).setIsPlayable(true).build()).build();
    }
  }

  static String permission() {
    return Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO
        : Manifest.permission.READ_EXTERNAL_STORAGE;
  }

  static boolean allowed(Context c) {
    return c.checkSelfPermission(permission()) == PackageManager.PERMISSION_GRANTED;
  }

  static List<Song> read(Context c) {
    return query(c, null, null);
  }

  static Song find(Context c, String mediaId) {
    if (!mediaId.startsWith(PREFIX)) return null;
    String id = mediaId.substring(PREFIX.length());
    if (!id.matches("[0-9]{1,19}")) return null;
    List<Song> found = query(c, "_id=?", new String[] {id});
    return found.isEmpty() ? null : found.get(0);
  }

  private static List<Song> query(Context c, String condition, String[] args) {
    List<Song> songs = new ArrayList<>();
    if (!allowed(c)) return songs;
    String visible = "is_trashed=0 AND is_pending=0";
    if (condition != null) visible += " AND (" + condition + ")";
    try (Cursor rows = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        new String[]{"_id","_display_name","title","artist","duration"}, visible, args,
        "title COLLATE NOCASE ASC, _id ASC")) {
      if (rows != null) while (rows.moveToNext()) {
        String file = rows.getString(1), title = rows.getString(2), artist = rows.getString(3);
        if (file == null || file.isBlank()) file = "שמע";
        if (title == null || title.isBlank()) title = file;
        if (artist == null || artist.equals("<unknown>")) artist = "";
        songs.add(new Song(rows.getLong(0), file, title, artist, rows.getLong(4)));
      }
    } catch (SecurityException ignored) {
      return Collections.emptyList();
    }
    return songs;
  }
}
