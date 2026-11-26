package org.telegram.ui;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;

public class LauncherIconController {
    public static void tryFixLauncherIconIfNeeded() {
        for (LauncherIcon icon : LauncherIcon.values()) {
            if (isEnabled(icon)) {
                return;
            }
        }

        setIcon(LauncherIcon.DEFAULT);
    }

    public static boolean isEnabled(LauncherIcon icon) {
        Context ctx = ApplicationLoader.applicationContext;
        int i = ctx.getPackageManager().getComponentEnabledSetting(icon.getComponentName(ctx));
        return i == PackageManager.COMPONENT_ENABLED_STATE_ENABLED || i == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && icon == LauncherIcon.DEFAULT;
    }

    public static void setIcon(LauncherIcon icon) {
        Context ctx = ApplicationLoader.applicationContext;
        PackageManager pm = ctx.getPackageManager();
        for (LauncherIcon i : LauncherIcon.values()) {
            pm.setComponentEnabledSetting(i.getComponentName(ctx), i == icon ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED :
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        }
    }

    public enum LauncherIcon {
        // Humogram: one icon, ours.
        //
        // The other five were Telegram's plane in six liveries, offered in the
        // settings picker as identities this app could take on. Shipping a
        // third-party app that can dress itself as Telegram is Play's
        // Impersonation policy squarely, and the activity-alias entries that
        // backed them are gone from the manifest -- leaving the enum entries
        // would crash setIcon(), which calls setComponentEnabledSetting on
        // every value.
        DEFAULT("DefaultIcon", R.drawable.icon_background_sa, R.mipmap.icon_foreground_sa, R.string.AppIconDefault),

        // Humogram: our own alternative icons, the bird in ten materials the
        // owner picked (renders from Higgsfield, 2026-11-25). Each is one
        // full-bleed picture as the background layer with an empty foreground,
        // backed by an activity-alias of the same key in the manifest.
        HUMO_ATLAS("HumoIconAtlas", R.drawable.humo_icon_1, R.drawable.humo_icon_empty, R.string.jac_icon_atlas),
        HUMO_GOLD("HumoIconGold", R.drawable.humo_icon_2, R.drawable.humo_icon_empty, R.string.jac_icon_gold),
        HUMO_PEARL("HumoIconPearl", R.drawable.humo_icon_3, R.drawable.humo_icon_empty, R.string.jac_icon_pearl),
        HUMO_LAPIS("HumoIconLapis", R.drawable.humo_icon_4, R.drawable.humo_icon_empty, R.string.jac_icon_lapis),
        HUMO_CHROME("HumoIconChrome", R.drawable.humo_icon_5, R.drawable.humo_icon_empty, R.string.jac_icon_chrome),
        HUMO_COTTON("HumoIconCotton", R.drawable.humo_icon_6, R.drawable.humo_icon_empty, R.string.jac_icon_cotton),
        HUMO_FLOWERS("HumoIconFlowers", R.drawable.humo_icon_7, R.drawable.humo_icon_empty, R.string.jac_icon_flowers),
        HUMO_ICE("HumoIconIce", R.drawable.humo_icon_8, R.drawable.humo_icon_empty, R.string.jac_icon_ice),
        HUMO_MATRIX("HumoIconMatrix", R.drawable.humo_icon_9, R.drawable.humo_icon_empty, R.string.jac_icon_matrix),
        HUMO_MILITARY("HumoIconMilitary", R.drawable.humo_icon_10, R.drawable.humo_icon_empty, R.string.jac_icon_military);

        public final String key;
        public final int background;
        public final int foreground;
        public final int title;
        public final boolean premium;

        private ComponentName componentName;

        public ComponentName getComponentName(Context ctx) {
            if (componentName == null) {
                componentName = new ComponentName(ctx.getPackageName(), "org.telegram.messenger." + key);
            }
            return componentName;
        }

        LauncherIcon(String key, int background, int foreground, int title) {
            this(key, background, foreground, title, false);
        }

        LauncherIcon(String key, int background, int foreground, int title, boolean premium) {
            this.key = key;
            this.background = background;
            this.foreground = foreground;
            this.title = title;
            this.premium = premium;
        }
    }
}
