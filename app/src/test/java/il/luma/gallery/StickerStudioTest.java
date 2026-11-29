package il.luma.gallery;

import static org.junit.Assert.*;

import android.graphics.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class StickerStudioTest {
  @Test
  public void exportsSquareTransparentWebpWithinTheStaticPackLimit() throws Exception {
    Bitmap source = Bitmap.createBitmap(128, 64, Bitmap.Config.ARGB_8888);
    source.eraseColor(Color.RED);
    Bitmap sticker = StickerStudio.render(source, "שלום", true, 40);
    byte[] bytes = StickerStudio.webp(sticker);
    assertTrue(bytes.length <= 100 * 1024);
    assertEquals("RIFF", new String(bytes, 0, 4, java.nio.charset.StandardCharsets.US_ASCII));
    assertEquals("WEBP", new String(bytes, 8, 4, java.nio.charset.StandardCharsets.US_ASCII));
    Bitmap decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
    assertEquals(512, decoded.getWidth());
    assertEquals(512, decoded.getHeight());
    assertEquals(0, Color.alpha(decoded.getPixel(0, 0)));
    assertEquals(255, Color.alpha(decoded.getPixel(256, 218)));
  }
}
