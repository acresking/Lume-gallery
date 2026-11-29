package il.luma.gallery;

import android.content.*;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.nio.file.Files;
import java.util.List;
import org.json.*;

/** Read-only contract for explicitly exported WhatsApp packs. Drafts are outside this root. */
public final class StickerPackProvider extends ContentProvider {
  private static final String[] PACK = {
    "sticker_pack_identifier",
    "sticker_pack_name",
    "sticker_pack_publisher",
    "sticker_pack_icon",
    "android_play_store_link",
    "ios_app_download_link",
    "sticker_pack_publisher_email",
    "sticker_pack_publisher_website",
    "sticker_pack_privacy_policy_website",
    "sticker_pack_license_agreement_website",
    "image_data_version",
    "whatsapp_will_not_cache_stickers",
    "animated_sticker_pack"
  };
  private static final String[] STICKER = {
    "sticker_file_name", "sticker_emoji", "sticker_accessibility_text"
  };

  @Override
  public boolean onCreate() {
    return true;
  }

  private File folder(String id) {
    if (!id.matches("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}")) return null;
    return new File(StickerStudio.published(getContext()), id);
  }

  private JSONObject metadata(String id) {
    File dir = folder(id);
    if (dir == null) return null;
    File manifest = new File(dir, "pack.json");
    if (!manifest.isFile() || manifest.length() > 20000) return null;
    try {
      return new JSONObject(
          new String(
              Files.readAllBytes(manifest.toPath()), java.nio.charset.StandardCharsets.UTF_8));
    } catch (IOException | JSONException e) {
      return null;
    }
  }

  private void requireWhatsApp() {
    if (android.os.Binder.getCallingUid() == android.os.Process.myUid()) return;
    String caller = getCallingPackage();
    if (!"com.whatsapp".equals(caller) && !"com.whatsapp.w4b".equals(caller))
      throw new SecurityException("Sticker packs are shared with WhatsApp only");
  }

  @Override
  public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
    requireWhatsApp();
    List<String> path = uri.getPathSegments();
    if (path.isEmpty()) return null;
    MatrixCursor cursor;
    if (path.get(0).equals("metadata") && path.size() <= 2) {
      cursor = new MatrixCursor(PACK);
      if (path.size() == 2) addPack(cursor, path.get(1));
      else {
        String[] ids = StickerStudio.published(getContext()).list();
        if (ids != null) for (String id : ids) addPack(cursor, id);
      }
    } else if (path.get(0).equals("stickers") && path.size() == 2) {
      cursor = new MatrixCursor(STICKER);
      JSONObject pack = metadata(path.get(1));
      JSONArray values = pack == null ? null : pack.optJSONArray("items");
      if (values != null)
        for (int i = 0; i < values.length(); i++) {
          JSONObject item = values.optJSONObject(i);
          if (item != null)
            cursor.addRow(
                new Object[] {
                  item.optString("file"), item.optString("emoji", "😀"), item.optString("text")
                });
        }
    } else return null;
    return cursor;
  }

  private void addPack(MatrixCursor cursor, String id) {
    JSONObject data = metadata(id);
    if (data == null) return;
    cursor.addRow(
        new Object[] {
          id,
          data.optString("name", "Lume"),
          "Lume Gallery",
          "tray.png",
          "",
          "",
          "",
          "",
          "",
          "",
          "1",
          0,
          0
        });
  }

  @Override
  public String getType(Uri uri) {
    List<String> path = uri.getPathSegments();
    if (path.size() == 3 && path.get(0).equals("stickers_asset")) {
      if ("tray.png".equals(path.get(2))) return "image/png";
      if (path.get(2).matches("sticker-[0-9]{1,2}\\.webp")) return "image/webp";
    }
    if (!path.isEmpty() && ("metadata".equals(path.get(0)) || "stickers".equals(path.get(0))))
      return "vnd.android.cursor.dir/vnd."
          + StickerStudio.authority(getContext())
          + "."
          + path.get(0);
    return null;
  }

  @Override
  public AssetFileDescriptor openAssetFile(Uri uri, String mode) throws FileNotFoundException {
    requireWhatsApp();
    List<String> path = uri.getPathSegments();
    if (!"r".equals(mode)
        || path.size() != 3
        || !path.get(0).equals("stickers_asset")
        || getType(uri) == null) throw new FileNotFoundException("Sticker file unavailable");
    JSONObject pack = metadata(path.get(1));
    if (pack == null) throw new FileNotFoundException("Sticker pack unavailable");
    String name = path.get(2);
    if (!name.equals("tray.png")) {
      JSONArray items = pack.optJSONArray("items");
      boolean found = false;
      if (items != null)
        for (int i = 0; i < items.length(); i++) {
          JSONObject item = items.optJSONObject(i);
          if (item != null && name.equals(item.optString("file"))) found = true;
        }
      if (!found) throw new FileNotFoundException("Sticker unavailable");
    }
    File file = new File(folder(path.get(1)), name);
    return new AssetFileDescriptor(
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), 0, file.length());
  }

  @Override
  public Uri insert(Uri uri, ContentValues values) {
    throw new UnsupportedOperationException();
  }

  @Override
  public int update(Uri uri, ContentValues values, String selection, String[] args) {
    throw new UnsupportedOperationException();
  }

  @Override
  public int delete(Uri uri, String selection, String[] args) {
    throw new UnsupportedOperationException();
  }
}
