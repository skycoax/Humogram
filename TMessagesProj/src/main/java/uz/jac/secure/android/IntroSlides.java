package uz.jac.secure.android;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.viewpager.widget.ViewPager;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFileDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * The welcome screen's slides (IntroActivity): what Humogram does, one feature
 * per slide, told the way the Play Store graphics tell it - a kicker, a thin
 * line and a heavy line, a sub line - with the real phone render under it.
 *
 * The words are text, not pixels: they follow the app language (and its new
 * alphabet) and the theme. The phones are the same transparent renders the
 * store graphics were cut from (res/drawable-nodpi/humo_intro_N.webp), so they
 * sit on the white theme and the black one alike.
 *
 * Motion: swiping turns the phone in 3D and lets it lag behind the page while
 * the lines of text overtake it one after another ({@link #transformer()});
 * at rest the phone floats and the coloured light behind it breathes; the
 * first slide rises into place when the screen opens.
 *
 * Each phone also plays, once, what the feature does: the real chat, then the
 * warning springing out of it (res/raw/humo_intro_N.webm: VP9 with an alpha
 * channel, so it sits on either theme like the still does). It plays when its
 * slide settles, stays on the last frame, and starts over when the slide is
 * swiped away and back. Telegram's own video-sticker player draws it
 * ({@link AnimatedFileDrawable}); the still is the clip's first frame, shown
 * until the clip has one of its own and in its place if it cannot be decoded.
 *
 * Slide 1 is the poster: HUMO / GRAM in giant type with the phone standing in
 * front of it. Its sub line is the "unofficial app built on the Telegram API"
 * notice the Telegram API Terms require on an in-app intro - keep it.
 */
public final class IntroSlides {

    public static final int COUNT = 5;

    /**
     * Which of the Play Store graphics each slide is (its picture, clip and
     * strings are numbered by that). No. 6 (the chat ID) and No. 7 (chat
     * labels) were dropped from the welcome screen (owner, 2026-11-25).
     */
    private static final int[] NUMBER = {1, 2, 3, 4, 5};
    private static final int[] ART = {
            R.drawable.humo_intro_1, R.drawable.humo_intro_2, R.drawable.humo_intro_3, R.drawable.humo_intro_4,
            R.drawable.humo_intro_5};
    /** res/raw/humo_intro_N.webm, looked up by name: a slide without its clip keeps its still. */
    private static int clipRes(Context context, int index) {
        return context.getResources().getIdentifier("humo_intro_" + NUMBER[index], "raw", context.getPackageName());
    }
    /** A clip's frame is its still grown by this much of the still's width on every side. */
    private static final float CLIP_MARGIN = 0.05f;
    private static final int[] KICKER = {
            R.string.jac_intro_k1, R.string.jac_intro_k2, R.string.jac_intro_k3, R.string.jac_intro_k4,
            R.string.jac_intro_k5};
    private static final int[] LINE_A = {
            0, R.string.jac_intro_a2, R.string.jac_intro_a3, R.string.jac_intro_a4,
            R.string.jac_intro_a5};
    private static final int[] LINE_B = {
            0, R.string.jac_intro_b2, R.string.jac_intro_b3, R.string.jac_intro_b4,
            R.string.jac_intro_b5};
    private static final int[] SUB = {
            R.string.jac_intro_s1, R.string.jac_intro_s2, R.string.jac_intro_s3, R.string.jac_intro_s4,
            R.string.jac_intro_s5};
    /** The light behind each phone: the colour of what that slide is about. */
    private static final int[] GLOW = {
            Theme.key_color_red, Theme.key_color_green, Theme.key_color_red, Theme.key_color_red,
            Theme.key_color_orange};

    private static final int MARGIN_DP = 24;

    private IntroSlides() {
    }

    // ---- the bottom panel, shared with IntroActivity so both agree on it ----

    /** Top of the two buttons in a screen {@code height} px tall: centred as a pair in the last quarter. */
    public static int buttonsTop(int height) {
        final int quarter = height / 4;
        return quarter * 3 + (quarter - (dp(48) * 2 + dp(10))) / 2;
    }

    /** Where the page dots go. */
    public static int dotsTop(int height) {
        return buttonsTop(height) - dp(22);
    }

    /** From here down the screen is solid background: the phones sink behind it. */
    public static int solidTop(int height) {
        return dotsTop(height) - dp(14);
    }

    public static Page createPage(Context context, int position) {
        return new Page(context, position);
    }

    /**
     * The swipe: text lines overtake the page one after another and fade, the
     * phone lags behind it, turns in 3D and sinks, the light follows the phone.
     */
    public static ViewPager.PageTransformer transformer() {
        return (view, position) -> {
            if (!(view instanceof Page)) {
                return;
            }
            final Page page = (Page) view;
            final float w = view.getWidth();
            final float a = Math.min(1f, Math.abs(position));
            for (int i = 0, n = page.text.getChildCount(); i < n; i++) {
                final View line = page.text.getChildAt(i);
                line.setTranslationX(position * w * (0.12f + 0.1f * i));
                line.setAlpha(1f - Math.min(1f, a * (1.25f + 0.25f * i)));
            }
            page.phone.setTranslationX(-position * w * 0.3f);
            page.phone.setTranslationY(a * dp(48));
            page.phone.setRotationY(-position * 32f);
            final float s = 1f - a * 0.14f;
            page.phone.setScaleX(s);
            page.phone.setScaleY(s);
            page.phone.setAlpha(1f - Math.min(1f, a * 1.15f));
            page.glow.setTranslationX(-position * w * 0.3f);
            page.glow.setAlpha(1f - Math.min(1f, a * 1.3f));
            // the clip plays once the slide is mostly in, and rewinds once it is out of
            // sight (the phone is fully faded from 0.87; a settled neighbour can rest a
            // hair short of 1, so 1 itself is never a safe test)
            if (a < 0.5f) {
                page.setActive(true);
            } else if (a > 0.9f) {
                page.setActive(false);
            }
        };
    }

    @SuppressLint("ViewConstructor")
    public static final class Page extends FrameLayout {

        private final int position;
        private final boolean hero;
        private final Glow glow;
        private final LinearLayout text;
        private final TextView kicker, lineA, lineB, sub;
        /** Transformer: translation, 3D turn, scale. */
        private final FrameLayout phone;
        /** Entrance: rises into place. */
        private final FrameLayout phoneMotion;
        /** At rest: floats. The still, and its clip over it. */
        private final FrameLayout phoneArt;
        private final ImageView poster;
        private final BackupImageView clipView;
        private final int artWidth, artHeight;
        private AnimatedFileDrawable clip;
        private boolean clipLoading, active, clipDone, clipStarted;
        private ValueAnimator idle;
        private int phoneLeft, phoneTop, phoneW, phoneH;

        Page(Context context, int position) {
            super(context);
            this.position = position;
            this.hero = position == 0;
            setClipChildren(false);
            setClipToPadding(false);

            glow = new Glow(context, GLOW[position]);
            addView(glow);

            text = new LinearLayout(context);
            text.setOrientation(LinearLayout.VERTICAL);
            text.setClipChildren(false);

            kicker = new TextView(context);
            kicker.setTypeface(AndroidUtilities.bold());
            kicker.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            kicker.setLetterSpacing(0.24f);
            kicker.setSingleLine();
            kicker.setText(upper(JacStrings.get(context, KICKER[position])));

            lineA = headline(context, Typeface.create(hero ? "sans-serif-black" : "sans-serif-light", Typeface.NORMAL));
            lineB = headline(context, Typeface.create("sans-serif-black", Typeface.NORMAL));
            if (hero) {
                lineA.setText("HUMO");
                lineB.setText("GRAM");
            } else {
                lineA.setText(upper(JacStrings.get(context, LINE_A[position])));
                lineB.setText(upper(JacStrings.get(context, LINE_B[position])));
            }

            sub = new TextView(context);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_DIP, hero ? 13 : 15);
            sub.setLineSpacing(dp(3), 1f);
            sub.setText(JacStrings.get(context, SUB[position]));

            if (hero) {
                // tagline, notice, then the giant word the phone stands in front of
                text.addView(kicker, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
                text.addView(sub, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));
                text.addView(lineA, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));
                text.addView(lineB, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
            } else {
                text.addView(kicker, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
                text.addView(lineA, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 12, 0, 0));
                text.addView(lineB, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
                text.addView(sub, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 12, 0, 0));
            }
            addView(text);

            phone = new FrameLayout(context);
            phone.setClipChildren(false);
            phoneMotion = new FrameLayout(context);
            phoneMotion.setClipChildren(false);
            phoneArt = new FrameLayout(context);
            phoneArt.setClipChildren(false);
            poster = new ImageView(context);
            poster.setScaleType(ImageView.ScaleType.FIT_XY);
            poster.setImageResource(ART[position]);
            artWidth = Math.max(1, poster.getDrawable().getIntrinsicWidth());
            artHeight = Math.max(1, poster.getDrawable().getIntrinsicHeight());
            phoneArt.addView(poster, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            clipView = new BackupImageView(context);
            clipView.getImageReceiver().setAllowStartAnimation(false);
            clipView.getImageReceiver().setAllowDecodeSingleFrame(true);
            // sized in onMeasure: the still plus CLIP_MARGIN round it
            phoneArt.addView(clipView, new FrameLayout.LayoutParams(0, 0));
            phoneMotion.addView(phoneArt, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            phone.addView(phoneMotion, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            addView(phone);

            updateColors();
        }

        /**
         * Capitals in the text itself: setAllCaps is a transformation method,
         * and setSingleLine replaces it with its own.
         */
        private static String upper(String s) {
            return s == null ? null : s.toUpperCase(java.util.Locale.ROOT);
        }

        private static TextView headline(Context context, Typeface typeface) {
            final TextView view = new TextView(context);
            view.setTypeface(typeface);
            view.setSingleLine();
            view.setEllipsize(TextUtils.TruncateAt.END);
            view.setIncludeFontPadding(false);
            return view;
        }

        public void updateColors() {
            final int ink = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
            kicker.setTextColor(Theme.multAlpha(ink, 0.85f));
            lineA.setTextColor(ink);
            lineB.setTextColor(ink);
            sub.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
            glow.updateColors();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            final int w = MeasureSpec.getSize(widthMeasureSpec);
            final int h = MeasureSpec.getSize(heightMeasureSpec);
            final int textWidth = w - dp(MARGIN_DP) * 2;

            final float size = hero ? heroSize(textWidth) : headlineSize(textWidth);
            lineA.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
            lineB.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
            if (hero) {
                // giant capitals sit tight on each other: the line box keeps the
                // descent below HUMO and the room above GRAM's capitals, about
                // 0.46 of the size between them; leave 0.07 of it, as the poster does
                ((LinearLayout.LayoutParams) lineB.getLayoutParams()).topMargin = -(int) (size * 0.39f);
                lineA.setLetterSpacing(-0.03f);
                lineB.setLetterSpacing(-0.03f);
            }
            text.measure(MeasureSpec.makeMeasureSpec(textWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));

            final int textTop = textTop();
            if (hero) {
                // the phone stands in front of GRAM, from its middle down
                phoneTop = textTop + text.getMeasuredHeight() - (int) (lineB.getMeasuredHeight() * 0.55f);
            } else {
                phoneTop = textTop + text.getMeasuredHeight() + dp(20);
            }
            final int bottom = solidTop(h) + dp(24);
            final float scale = Math.min((bottom - phoneTop) / (float) artHeight, w * 0.9f / artWidth);
            phoneW = Math.max(1, (int) (artWidth * scale));
            phoneH = Math.max(1, (int) (artHeight * scale));
            phoneLeft = (w - phoneW) / 2;
            final int margin = (int) (phoneW * CLIP_MARGIN);
            final FrameLayout.LayoutParams clipParams = (FrameLayout.LayoutParams) clipView.getLayoutParams();
            clipParams.width = phoneW + margin * 2;
            clipParams.height = phoneH + margin * 2;
            clipParams.leftMargin = clipParams.topMargin = -margin;
            phone.measure(MeasureSpec.makeMeasureSpec(phoneW, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(phoneH, MeasureSpec.EXACTLY));
            phone.setPivotX(phoneW / 2f);
            phone.setPivotY(phoneH * 0.4f);
            phone.setCameraDistance(w * 10f);

            final int glowSize = (int) (Math.max(phoneW, phoneH * 0.75f) * 1.25f);
            glow.measure(MeasureSpec.makeMeasureSpec(glowSize, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(glowSize, MeasureSpec.EXACTLY));

            setMeasuredDimension(w, h);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            final int w = r - l;
            final int textTop = textTop();
            text.layout(dp(MARGIN_DP), textTop, dp(MARGIN_DP) + text.getMeasuredWidth(), textTop + text.getMeasuredHeight());
            phone.layout(phoneLeft, phoneTop, phoneLeft + phoneW, phoneTop + phoneH);
            final int gcx = w / 2;
            final int gcy = phoneTop + (int) (phoneH * 0.42f);
            final int gs = glow.getMeasuredWidth();
            glow.layout(gcx - gs / 2, gcy - gs / 2, gcx + gs / 2, gcy + gs / 2);
        }

        private int textTop() {
            return (AndroidUtilities.isTablet() ? 0 : AndroidUtilities.statusBarHeight) + dp(26);
        }

        private float heroSize(int width) {
            final Paint paint = new Paint();
            paint.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
            paint.setTextSize(100);
            paint.setLetterSpacing(-0.03f);
            final float widest = Math.max(paint.measureText("HUMO"), paint.measureText("GRAM"));
            return Math.min(dp(128), width / widest * 100f * 0.98f);
        }

        /** One size for every slide's lines, the largest at which the longest still fits. */
        private float headlineSize(int width) {
            final Context context = getContext();
            final Paint light = new Paint();
            light.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
            light.setTextSize(100);
            final Paint black = new Paint();
            black.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
            black.setTextSize(100);
            float widest = 1;
            for (int i = 1; i < COUNT; i++) {
                widest = Math.max(widest, light.measureText(JacStrings.get(context, LINE_A[i]).toUpperCase()));
                widest = Math.max(widest, black.measureText(JacStrings.get(context, LINE_B[i]).toUpperCase()));
            }
            return Math.min(dp(34), width / widest * 100f * 0.98f);
        }

        /** The first slide rising into place as the screen opens. */
        public void playEntrance() {
            text.setAlpha(0f);
            text.animate().alpha(1f).setDuration(500).setStartDelay(80).setInterpolator(CubicBezierInterpolator.EASE_OUT).start();
            for (int i = 0, n = text.getChildCount(); i < n; i++) {
                final View line = text.getChildAt(i);
                line.setTranslationY(dp(22));
                line.animate().translationY(0).setDuration(620).setStartDelay(80 + 70L * i).setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).start();
            }
            phoneMotion.setAlpha(0f);
            phoneMotion.setTranslationY(dp(120));
            phoneMotion.setScaleX(0.9f);
            phoneMotion.setScaleY(0.9f);
            phoneMotion.animate().alpha(1f).translationY(0).scaleX(1f).scaleY(1f)
                    .setDuration(900).setStartDelay(260).setInterpolator(new OvershootInterpolator(1.05f)).start();
            glow.appear(1100, 300);
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (idle == null) {
                // one slow loop: the phone floats, the light breathes
                idle = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2));
                idle.setDuration(6400);
                idle.setRepeatCount(ValueAnimator.INFINITE);
                idle.setInterpolator(new LinearInterpolator());
                final float phase = position * 1.3f;
                idle.addUpdateListener(a -> {
                    final float t = (float) a.getAnimatedValue() + phase;
                    phoneArt.setTranslationY((float) Math.sin(t) * dp(7));
                    phoneArt.setRotation((float) Math.sin(t + 1.1f) * 1.1f);
                    glow.setBreath((float) Math.sin(t * 2));
                    // the still gives way once the clip has a frame to show
                    final int posterVisibility = clip != null && clip.hasBitmap() ? INVISIBLE : VISIBLE;
                    if (poster.getVisibility() != posterVisibility) {
                        poster.setVisibility(posterVisibility);
                    }
                    // played through: stop in the clip's still tail (its last 8 frames
                    // repeat the final picture), before the decoder can wrap to frame 0 -
                    // and only once this run has been seen near its start
                    if (clip != null && clip.isRunning() && clip.getDurationMs() > 0) {
                        final int at = clip.getProgressMs();
                        if (at < clip.getDurationMs() / 2) {
                            clipStarted = true;
                        } else if (clipStarted && at >= clip.getDurationMs() - 250) {
                            clipView.getImageReceiver().stopAnimation();
                            clipDone = true;
                            clipStarted = false;
                        }
                    }
                });
                idle.start();
            }
            if (active) {
                loadClip();
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            if (idle != null) {
                idle.cancel();
                idle = null;
            }
            releaseClip();
        }

        private void releaseClip() {
            if (clip != null) {
                clipView.setImageDrawable(null);
                clip.recycle();
                clip = null;
            }
            clipDone = false;
            clipStarted = false;
            poster.setVisibility(VISIBLE);
        }

        /** From the transformer: the slide has settled in, or has left the screen. */
        void setActive(boolean value) {
            if (active != value) {
                active = value;
                updatePlayback();
            }
        }

        private void updatePlayback() {
            if (!active) {
                // out of sight: let the decoder go, the still (the clip's first frame)
                // stands in, and the clip plays from the start when the slide returns.
                // A fresh drawable, not a seek: a rewound one did not always play again
                releaseClip();
                return;
            }
            if (clip == null) {
                loadClip();
                return;
            }
            final ImageReceiver receiver = clipView.getImageReceiver();
            receiver.setAllowStartAnimation(!clipDone);
            if (!clipDone) {
                receiver.startAnimation();
            }
        }

        private void loadClip() {
            if (clip != null || clipLoading) {
                return;
            }
            clipLoading = true;
            final Context app = getContext().getApplicationContext();
            final int index = position;
            Utilities.globalQueue.postRunnable(() -> {
                AnimatedFileDrawable drawable = null;
                try {
                    final File file = clipFile(app, index);
                    if (file != null) {
                        // looping on purpose, and stopped in the still tail: a non-looping
                        // decoder that hits the end twice marks the video static and stops
                        // decoding for good
                        drawable = new AnimatedFileDrawable(file, true, 0, 0, null, null, null, 0, UserConfig.selectedAccount, false, null);
                    }
                } catch (Throwable e) {
                    FileLog.e(e);
                }
                final AnimatedFileDrawable result = drawable;
                AndroidUtilities.runOnUIThread(() -> {
                    clipLoading = false;
                    if (result == null) {
                        return; // the still stays
                    }
                    if (!isAttachedToWindow() || !active || clip != null) {
                        result.recycle();
                        return;
                    }
                    clip = result;
                    clipView.setImageDrawable(result);
                    updatePlayback();
                });
            });
        }

        /** The decoder reads a path: the clip is copied out of the APK into the cache once. */
        private static File clipFile(Context context, int index) {
            final int res = clipRes(context, index);
            if (res == 0) {
                return null;
            }
            final File dir = new File(context.getCacheDir(), "intro");
            final File file = new File(dir, "humo_intro_" + NUMBER[index] + ".webm");
            long length = -1;
            try (AssetFileDescriptor fd = context.getResources().openRawResourceFd(res)) {
                length = fd.getLength();
            } catch (Exception ignore) {
                // stored compressed: no length to compare, copy it again
            }
            if (length > 0 && file.length() == length) {
                return file;
            }
            if (!dir.isDirectory() && !dir.mkdirs()) {
                return null;
            }
            final File tmp = new File(dir, file.getName() + ".tmp");
            try (InputStream in = context.getResources().openRawResource(res);
                 OutputStream out = new FileOutputStream(tmp)) {
                final byte[] buffer = new byte[16 * 1024];
                int n;
                while ((n = in.read(buffer)) > 0) {
                    out.write(buffer, 0, n);
                }
            } catch (Exception e) {
                FileLog.e(e);
                tmp.delete();
                return null;
            }
            file.delete();
            return tmp.renameTo(file) ? file : null;
        }
    }

    /** The soft coloured light behind a phone. */
    private static final class Glow extends View {
        private final int colorKey;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float appear = 1f;
        private float breath;
        private ValueAnimator appearAnimator;

        Glow(Context context, int colorKey) {
            super(context);
            this.colorKey = colorKey;
        }

        void updateColors() {
            rebuild(getWidth(), getHeight());
            invalidate();
        }

        void setBreath(float breath) {
            this.breath = breath;
            invalidate();
        }

        void appear(long duration, long delay) {
            if (appearAnimator != null) {
                appearAnimator.cancel();
            }
            appear = 0f;
            appearAnimator = ValueAnimator.ofFloat(0f, 1f);
            appearAnimator.setDuration(duration);
            appearAnimator.setStartDelay(delay);
            appearAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT);
            appearAnimator.addUpdateListener(a -> {
                appear = (float) a.getAnimatedValue();
                invalidate();
            });
            appearAnimator.start();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            rebuild(w, h);
        }

        private void rebuild(int w, int h) {
            if (w <= 0 || h <= 0) {
                return;
            }
            final int color = Theme.getColor(colorKey);
            final float strength = Theme.isCurrentThemeDark() ? 0.42f : 0.24f;
            paint.setShader(new RadialGradient(w / 2f, h / 2f, Math.min(w, h) / 2f,
                    new int[]{Theme.multAlpha(color, strength), Theme.multAlpha(color, strength * 0.45f), 0},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (appear <= 0f) {
                return;
            }
            final float s = (0.6f + 0.4f * appear) * (1f + 0.05f * breath);
            paint.setAlpha((int) (255 * appear * (0.85f + 0.15f * breath)));
            canvas.save();
            canvas.scale(s, s, getWidth() / 2f, getHeight() / 2f);
            canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, Math.min(getWidth(), getHeight()) / 2f, paint);
            canvas.restore();
        }
    }
}
