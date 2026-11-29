package il.luma.gallery;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;

/** Beveled, translucent surfaces without sampling or blurring the active media frame. */
final class GlassStyle {
  private GlassStyle() {}

  static GradientDrawable surface(int radius, int tint, boolean luminous) {
    int alpha = Color.alpha(tint);
    int top = mix(tint, Color.WHITE, luminous ? .29f : .17f);
    int base = mix(tint, Color.BLACK, luminous ? .04f : .10f);
    GradientDrawable result = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
        new int[]{withAlpha(top, alpha), withAlpha(tint, Math.max(0, alpha - 12)),
            withAlpha(base, alpha)});
    result.setCornerRadius(radius);
    result.setStroke(Math.max(1, radius / 22), withAlpha(mix(tint, Color.WHITE, .58f),
        luminous ? 150 : 92));
    return result;
  }

  static RippleDrawable button(int radius, int tint, boolean luminous) {
    return new RippleDrawable(ColorStateList.valueOf(luminous ? 0x55ffffff : 0x38e5ceff),
        surface(radius, tint, luminous), null);
  }

  private static int withAlpha(int color, int alpha) {
    return (color & 0x00ffffff) | (alpha << 24);
  }

  private static int mix(int first, int second, float fraction) {
    return Color.rgb(
        Math.round(Color.red(first) * (1 - fraction) + Color.red(second) * fraction),
        Math.round(Color.green(first) * (1 - fraction) + Color.green(second) * fraction),
        Math.round(Color.blue(first) * (1 - fraction) + Color.blue(second) * fraction));
  }
}
