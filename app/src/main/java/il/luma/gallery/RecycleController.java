package il.luma.gallery;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;
import java.util.*;

/** Consent is issued to Android; only provider-confirmed state transitions count as success. */
final class RecycleController {
  static final int REQUEST = 74;
  final ModernActivity host;
  MediaRecycle.Action pending;
  ArrayList<Uri> pendingUris = new ArrayList<>();
  boolean busy;
  int requestedCount;
  RecycleBinDialog bin;

  RecycleController(ModernActivity a, Bundle state) {
    host = a;
    if (state != null)
      try {
        String action = state.getString("lume.recycle.action");
        if (action != null) {
          pending = MediaRecycle.Action.valueOf(action);
          pendingUris = MediaRecycle.validated(state.getStringArrayList("lume.recycle.uris"));
          requestedCount = state.getInt("lume.recycle.total", pendingUris.size());
          busy = true;
        }
      } catch (Exception ignored) {
        pending = null;
        pendingUris.clear();
        busy = false;
      }
  }

  void save(Bundle state) {
    if (pending == null) return;
    state.putString("lume.recycle.action", pending.name());
    state.putInt("lume.recycle.total", requestedCount);
    ArrayList<String> uris = new ArrayList<>();
    for (Uri uri : pendingUris) uris.add(uri.toString());
    state.putStringArrayList("lume.recycle.uris", uris);
  }

  void show() {
    if (bin != null) bin.dismiss();
    bin = new RecycleBinDialog(host, this);
    bin.show();
  }

  void request(MediaRecycle.Action action, Collection<String> values) {
    if (busy) {
      host.message("פעולה פעילה", "סיים את האישור הקודם לפני פעולה נוספת");
      return;
    }
    final ArrayList<Uri> uris;
    try {
      uris = MediaRecycle.validated(values);
    } catch (Exception e) {
      host.message("סל המחזור", e.getMessage());
      return;
    }
    busy = true;
    changed();
    host.status.setText("בודק את מצב הקבצים במכשיר…");
    host.io.execute(
        () -> {
          ArrayList<Uri> eligible = new ArrayList<>();
          int unknown = 0;
          for (Uri uri : uris) {
            MediaRecycle.State state = MediaRecycle.state(host.getContentResolver(), uri);
            if (MediaRecycle.eligible(action, state)) eligible.add(uri);
            else if (state == MediaRecycle.State.UNKNOWN) unknown++;
          }
          final int unavailable = unknown;
          host.runOnUiThread(
              () -> {
                if (host.destroyed) return;
                if (eligible.isEmpty()) {
                  busy = false;
                  changed();
                  host.message(
                      "הפעולה לא בוצעה",
                      unavailable > 0
                          ? "לא ניתן לאמת הרשאה או מצב של הקבצים. הם לא הוסתרו באפליקציה."
                          : "מצב הקבצים השתנה. רענן את הסל ובחר שוב");
                  host.load();
                  return;
                }
                pending = action;
                pendingUris = eligible;
                requestedCount = uris.size();
                try {
                  host.startIntentSenderForResult(
                      MediaRecycle.request(host.getContentResolver(), action, eligible)
                          .getIntentSender(),
                      REQUEST,
                      null,
                      0,
                      0,
                      0);
                } catch (Exception e) {
                  pending = null;
                  pendingUris.clear();
                  busy = false;
                  changed();
                  host.message("הפעולה לא התחילה", e.getMessage());
                }
              });
        });
  }

  boolean result(int request, int result) {
    if (request != REQUEST) return false;
    final MediaRecycle.Action action = pending;
    final ArrayList<Uri> uris = new ArrayList<>(pendingUris);
    final int requested = Math.max(requestedCount, uris.size());
    requestedCount = 0;
    pending = null;
    pendingUris.clear();
    if (result != Activity.RESULT_OK || action == null) {
      busy = false;
      changed();
      host.load();
      Toast.makeText(host, "הפעולה לא אושרה · לא הוצגה מחיקה כהצלחה", Toast.LENGTH_SHORT).show();
      return true;
    }
    busy = true;
    host.status.setText("מאמת את השינוי בסל המכשיר…");
    host.io.execute(
        () -> {
          int verified = 0;
          for (Uri uri : uris)
            if (MediaRecycle.completed(action, MediaRecycle.state(host.getContentResolver(), uri)))
              verified++;
          final int done = verified;
          host.runOnUiThread(
              () -> {
                if (host.destroyed) return;
                busy = false;
                if (done > 0) host.mediaOperationCompleted();
                host.load();
                changed();
                String verb =
                    action == MediaRecycle.Action.TRASH
                        ? "הועברו לסל המכשיר"
                        : action == MediaRecycle.Action.RESTORE
                            ? "שוחזרו למכשיר"
                            : "נמחקו לצמיתות מהמכשיר";
                if (done == requested)
                  Toast.makeText(host, done + " פריטים " + verb, Toast.LENGTH_LONG).show();
                else
                  host.message(
                      "תוצאת הפעולה",
                      done
                          + " מתוך "
                          + uris.size()
                          + " פריטים "
                          + verb
                          + ". השאר לא אומתו; הם לא הוסתרו באופן מקומי. רענן ובדוק הרשאות.");
              });
        });
    return true;
  }

  void changed() {
    if (bin != null && bin.isShowing()) bin.reload();
  }

  void close() {
    if (bin != null) bin.dismiss();
  }
}
