package uz.jac.secure.android;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.ui.Components.ChatAvatarContainer;

/**
 * Humogram: the chat's avatar as the right-hand button of the chat header,
 * where Telegram for iOS shows it (and Android its menu). It is the icon of
 * that header button, drawn from the title view's own avatar
 * ({@link ChatAvatarContainer#drawAvatarInto}), so it is always the same
 * picture - photo, letters, Saved Messages - and updates with it.
 *
 * Exactly the size of the glass circle upstream draws behind that button, so
 * the avatar sits in it edge to edge. A tint the header gives its icons is
 * ignored: this is a picture, not a glyph.
 */
public final class ChatHeaderAvatar extends Drawable {

    private static final int SIZE_DP = 46;

    private final ChatAvatarContainer container;

    public ChatHeaderAvatar(@NonNull ChatAvatarContainer container) {
        this.container = container;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        final Rect b = getBounds();
        container.drawAvatarInto(canvas, b.left, b.top, Math.min(b.width(), b.height()));
    }

    @Override
    public int getIntrinsicWidth() {
        return dp(SIZE_DP);
    }

    @Override
    public int getIntrinsicHeight() {
        return dp(SIZE_DP);
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
