package uz.jac.secure.android;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;
import org.telegram.ui.Components.blur3.source.BlurredBackgroundSourceColor;

/**
 * Humogram: the round button behind a header icon, the way Telegram for iOS
 * draws its navigation bar - a circle (or, behind a word, a capsule) of the
 * same glass upstream uses for the search field and the tab bar, so the
 * shape, rim and shadow are Telegram's own. ACCENT is the one filled button,
 * in the colours of the floating compose button it replaces.
 *
 * The view keeps its own size and touch area; only the drawing is inset to a
 * {@link #HEIGHT_DP} shape in its middle. Colours are read from the theme when
 * drawn, so a theme switch needs nothing from the caller.
 */
public final class HeaderGlass extends Drawable {

    /** The whole look, on or off. */
    public static final boolean ENABLED = true;

    public static final int CIRCLE = 0;
    public static final int CAPSULE = 1;
    public static final int ACCENT = 2;

    private static final int HEIGHT_DP = 38;
    private static final int GAP_DP = 10;

    /**
     * Whether a header whose buttons ripple in {@code selectorColor} is the
     * stock themed header. Bars a screen paints itself (the photo viewer, a
     * profile cover, action mode) pass their own colour and keep upstream's
     * plain ripple: a theme-coloured circle would not belong on them.
     */
    public static boolean isStockHeader(int selectorColor, @Nullable Theme.ResourcesProvider resourcesProvider) {
        return ENABLED && selectorColor != 0 && selectorColor == Theme.getColor(Theme.key_actionBarDefaultSelector, resourcesProvider);
    }

    public static boolean isAccent(@Nullable Drawable drawable) {
        return drawable instanceof HeaderGlass && ((HeaderGlass) drawable).style == ACCENT;
    }

    /** What an icon on an ACCENT button is painted in. */
    public static int accentContentColor(@Nullable Theme.ResourcesProvider resourcesProvider) {
        return Theme.getColor(Theme.key_chats_actionIcon, resourcesProvider);
    }

    private final int style;
    private final Theme.ResourcesProvider resourcesProvider;
    private final BlurredBackgroundSourceColor source = new BlurredBackgroundSourceColor();
    private final BlurredBackgroundDrawable glass;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF shape = new RectF();
    private final RectF rim = new RectF();
    private int builtFor;
    private boolean pressed;
    private int alpha = 255;

    public HeaderGlass(int style, @Nullable Theme.ResourcesProvider resourcesProvider) {
        this.style = style;
        this.resourcesProvider = resourcesProvider;
        glass = source.createDrawable();
        glass.setColorProvider(BlurredBackgroundProviderImpl.topPanel(resourcesProvider));
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(Math.max(1, dp(0.8f)));
    }

    /**
     * The thin light rim iOS draws round every glass button (and its filled
     * one): the text colour at a low alpha, so light on the dark theme and a
     * faint grey line on the white one; over the accent fill, white.
     */
    private void drawRim(Canvas canvas, float r) {
        final int base;
        final float a;
        if (style == ACCENT) {
            base = 0xFFFFFFFF;
            a = 0.28f;
        } else {
            base = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
            a = Theme.isCurrentThemeDark() ? 0.16f : 0.09f;
        }
        rimPaint.setColor(Theme.multAlpha(base, a * alpha / 255f));
        final float half = rimPaint.getStrokeWidth() / 2f;
        rim.set(shape.left + half, shape.top + half, shape.right - half, shape.bottom - half);
        canvas.drawRoundRect(rim, r - half, r - half, rimPaint);
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        super.onBoundsChange(bounds);
        // A circle never fills its button: at least GAP_DP stays clear across
        // it, so neighbouring buttons (48dp, or narrower in a chat header)
        // keep a visible gap instead of touching.
        float h = Math.min(dp(HEIGHT_DP), bounds.height());
        if (style != CAPSULE) {
            h = Math.max(dp(28), Math.min(h, bounds.width() - dp(GAP_DP)));
        }
        final float w = style == CAPSULE ? Math.max(h, bounds.width()) : h;
        shape.set(bounds.exactCenterX() - w / 2f, bounds.exactCenterY() - h / 2f, bounds.exactCenterX() + w / 2f, bounds.exactCenterY() + h / 2f);
        glass.setRadius(h / 2f);
        glass.setBounds((int) shape.left, (int) shape.top, (int) shape.right, (int) shape.bottom);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        final float r = shape.height() / 2f;
        if (style == ACCENT) {
            final int fill = Theme.getColor(Theme.key_chats_actionBackground, resourcesProvider);
            paint.setColor(pressed ? ColorUtils.blendARGB(fill, 0xFF000000, 0.15f) : fill);
            paint.setAlpha(paint.getAlpha() * alpha / 255);
            canvas.drawRoundRect(shape, r, r, paint);
            drawRim(canvas, r);
            return;
        }
        final int window = Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider);
        final int target = Theme.getColor(Theme.key_glass_targetMainTopPanel, resourcesProvider);
        final int key = window * 31 + target;
        if (key != builtFor) {
            builtFor = key;
            source.setColor(window);
            glass.updateColors();
        }
        glass.draw(canvas);
        drawRim(canvas, r);
        if (pressed) {
            paint.setColor(Theme.getColor(Theme.key_actionBarDefaultSelector, resourcesProvider));
            paint.setAlpha(paint.getAlpha() * alpha / 255);
            canvas.drawRoundRect(shape, r, r, paint);
        }
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(@NonNull int[] state) {
        boolean nowPressed = false;
        for (int s : state) {
            if (s == android.R.attr.state_pressed) {
                nowPressed = true;
                break;
            }
        }
        if (nowPressed != pressed) {
            pressed = nowPressed;
            invalidateSelf();
            return true;
        }
        return false;
    }

    @Override
    public void setAlpha(int alpha) {
        this.alpha = alpha;
        glass.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public int getAlpha() {
        return alpha;
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
