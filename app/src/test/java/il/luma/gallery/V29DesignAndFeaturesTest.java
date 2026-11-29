package il.luma.gallery;

import static org.junit.Assert.*;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Collections;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "w320dp-h640dp-mdpi")
public class V29DesignAndFeaturesTest {
  @Test
  public void allToolsOpensCategorizedVisualGrid() {
    try (var controller = Robolectric.buildActivity(ModernActivity.class).setup()) {
      ModernActivity a = controller.get();
      a.allTools();
      ShadowLooper.idleMainLooper();
      AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
      assertNotNull(dialog);
      assertTrue(dialog.isShowing());
      View decor = dialog.getWindow().getDecorView();
      assertNotNull(findText(decor, "כל כלי הגלריה"));
      assertNotNull(findText(decor, "ארגון וחיפוש"));
      assertNotNull(findText(decor, "יצירה ועריכה"));
      assertNotNull(findText(decor, "ספרייה ופרטיות"));
      assertNotNull(findText(decor, "מערכת ו־AI"));
      assertNotNull(findText(decor, "סטודיו סטיקרים"));
      assertTrue(hasScroll(decor));
      dialog.dismiss();
    }
  }

  @Test
  public void newGalleryIconsDrawCleanly() {
    String[] names = {
      "chevron", "next", "prev", "shuffle", "timer", "pause", "collage", "sticker"
    };
    Bitmap bmp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888);
    Canvas canvas = new Canvas(bmp);
    for (String name : names) {
      GalleryIcons icon = new GalleryIcons(name, 0xffffffff);
      icon.setBounds(0, 0, 48, 48);
      icon.draw(canvas);
    }
  }

  @Test
  public void audioPlayerShowsQueueAndSleepTimerControls() {
    try (var controller = Robolectric.buildActivity(ModernActivity.class).setup()) {
      ModernActivity a = controller.get();
      MusicCatalog.Song song = new MusicCatalog.Song(1L, "song.mp3", "שיר בדיקה", "אמן", 120000L);
      AudioPlayer player =
          new AudioPlayer(a, song.fileMedia(), 0L, Collections.singletonList(song), 0);
      player.show();
      View content = player.getWindow().getDecorView().findViewById(android.R.id.content);
      assertNotNull(findText(content, "טיימר"));
      assertNotNull(findText(content, "אקראי"));
      assertNotNull(findDescription(content, "השיר הקודם"));
      assertNotNull(findDescription(content, "השיר הבא"));
      player.dismiss();
    }
  }

  @Test
  public void compactFiltersShowsVisualChips() {
    try (var controller = Robolectric.buildActivity(ModernActivity.class).setup()) {
      ModernActivity a = controller.get();
      a.compactFilters();
      ShadowLooper.idleMainLooper();
      AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
      assertNotNull(dialog);
      assertTrue(dialog.isShowing());
      View decor = dialog.getWindow().getDecorView();
      assertNotNull(findText(decor, "סינון מדיה"));
      assertNotNull(findText(decor, "קיבוץ ומיון"));
      assertNotNull(findText(decor, "לפי ימים"));
      assertTrue(hasScroll(decor));
      dialog.dismiss();
    }
  }

  private static View findText(View root, String text) {
    if (root instanceof TextView tv && text.equals(tv.getText().toString())) return tv;
    if (root instanceof ViewGroup group) {
      for (int i = 0; i < group.getChildCount(); i++) {
        View found = findText(group.getChildAt(i), text);
        if (found != null) return found;
      }
    }
    return null;
  }

  private static View findDescription(View root, String desc) {
    if (desc.equals(root.getContentDescription())) return root;
    if (root instanceof ViewGroup group) {
      for (int i = 0; i < group.getChildCount(); i++) {
        View found = findDescription(group.getChildAt(i), desc);
        if (found != null) return found;
      }
    }
    return null;
  }

  private static boolean hasScroll(View root) {
    if (root instanceof ScrollView) return true;
    if (root instanceof ViewGroup group) {
      for (int i = 0; i < group.getChildCount(); i++) {
        if (hasScroll(group.getChildAt(i))) return true;
      }
    }
    return false;
  }
}
