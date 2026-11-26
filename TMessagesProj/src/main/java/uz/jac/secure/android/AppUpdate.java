package uz.jac.secure.android;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.SystemClock;

import com.google.android.play.core.appupdate.AppUpdateInfo;
import com.google.android.play.core.appupdate.AppUpdateManager;
import com.google.android.play.core.appupdate.AppUpdateManagerFactory;
import com.google.android.play.core.appupdate.AppUpdateOptions;
import com.google.android.play.core.appupdate.testing.FakeAppUpdateManager;
import com.google.android.play.core.install.InstallState;
import com.google.android.play.core.install.InstallStateUpdatedListener;
import com.google.android.play.core.install.model.AppUpdateType;
import com.google.android.play.core.install.model.InstallStatus;
import com.google.android.play.core.install.model.UpdateAvailability;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;

import java.io.File;

/**
 * "A newer Humogram is out": asks Google Play, and offers the update without
 * insisting on it.
 *
 * <pre>
 * AppUpdate.check(context);            // DialogsActivity.onResume
 * AppUpdate.shouldShowHint(context)    // DialogsActivity.updateDialogsHint
 * AppUpdate.checkNow(fragment);        // the row on the Humogram page
 * </pre>
 *
 * <h3>Why Play is the one that is asked</h3>
 *
 * Upstream's own updater ({@code help.getAppUpdate}, {@code UpdateAppAlertDialog})
 * is for Telegram's standalone APK: the server answers for Telegram's api_id and
 * has nothing to say about ours. A version number on a server of our own would
 * be wrong in a worse way — Play rolls a release out in stages and after a
 * review of unknown length, so "1.0.15 exists" is not "this phone can install
 * 1.0.15", and a prompt that opens a store page with no Update button on it
 * teaches people to ignore the prompt. Play's In-App Updates API answers the
 * question actually being asked: can <em>this install</em> be updated
 * <em>now</em>.
 *
 * <h3>Why it is a hint and not a dialog</h3>
 *
 * The app already opens with the scanner's notice and the cloud-password
 * reminder. A third dialog on the same launch is the one that gets all three
 * dismissed unread. So this is the strip at the top of the chat list
 * ({@code DialogsHintCell}, the same one that asks for a rating): it waits to
 * be noticed, a tap acts on it and the cross puts it away.
 *
 * <h3>Optional, all the way through</h3>
 *
 * A tap starts Play's <em>flexible</em> flow: Play shows its own sheet with the
 * download size and a way to decline, downloads in the background while the
 * app stays usable, and nothing is installed until the strip — now reading
 * "downloaded" — is tapped again. The cross, or declining Play's sheet, hides
 * the offer for {@link #SNOOZE_MS}; a newer version brings it back sooner.
 * Nothing here can block the app: a messenger that locks a person out of their
 * chats until they update, on mobile data, is not doing them a favour.
 *
 * <h3>When Play has no answer</h3>
 *
 * An install that did not come from Play (a debug build, a sideloaded APK) gets
 * an error rather than an answer. The automatic check then stays silent. The
 * row on the Humogram page was pressed by a person, and behind a pressed button
 * "nothing happened" is a broken button — so there the store listing opens
 * instead, as {@link RateApp} does.
 *
 * <p>Everything here runs on the UI thread: Play delivers its results there,
 * and the one callback that is not documented to ({@link #LISTENER}) is posted.
 */
public final class AppUpdate {

    /** Nothing to offer. */
    public static final int NONE = 0;
    /** Play has a newer version for this install. */
    public static final int AVAILABLE = 1;
    /** Accepted in Play's sheet; downloading in the background. */
    public static final int DOWNLOADING = 2;
    /** Downloaded; installs when the user says so (the app restarts). */
    public static final int READY = 3;

    /**
     * How often Play is asked while the app stays alive. A cold start always
     * asks; this is for the phone that keeps the process for days.
     */
    private static final long CHECK_EVERY_MS = 6 * 60 * 60 * 1000L;

    /** How long a dismissed offer stays away, for the version it was made for. */
    private static final long SNOOZE_MS = 3 * 24 * 60 * 60 * 1000L;

    private static final String KEY_SNOOZE_VERSION = "update_snooze_version";
    private static final String KEY_SNOOZE_UNTIL = "update_snooze_until";

    /**
     * Debug builds only: an empty file of this name in the app's files
     * directory swaps Play for the library's own test double, which reports an
     * update and lets {@link #simulate} play the download.
     *
     * <pre>adb shell run-as uz.humogram.app.beta touch files/fake_update</pre>
     *
     * A debug build is not a Play install, so without this there is no way to
     * see any of these screens before a release reaches the store.
     */
    private static final String FAKE_MARKER = "fake_update";

    private static AppUpdateManager manager;
    private static boolean fake;

    /** Play's last answer. Starts one flow and is then spent, so it is cleared on use. */
    private static AppUpdateInfo info;

    private static int state = NONE;
    private static int version;
    private static int percent = -1;

    private static long checkedAt;
    private static boolean checking;
    private static boolean listening;

    /** Play's sheet is up, or about to be: a second tap must not ask for a second one. */
    private static boolean starting;

    /** "Downloaded" was put away: until the next launch, by when Play has usually installed it. */
    private static boolean readyDismissed;

    private interface Done {
        void run(boolean answered);
    }

    private static final InstallStateUpdatedListener LISTENER =
            installState -> AndroidUtilities.runOnUIThread(() -> onInstallState(installState));

    private AppUpdate() {
    }

    // ---- Asking Play ---------------------------------------------------------

    /** The automatic check: at a cold start, then at most every {@link #CHECK_EVERY_MS}. */
    public static void check(Context context) {
        if (context == null || checking) {
            return;
        }
        if (checkedAt != 0 && SystemClock.elapsedRealtime() - checkedAt < CHECK_EVERY_MS) {
            return;
        }
        query(context, null);
    }

    /**
     * The row on the Humogram page. Always asks, forgets an earlier "not now"
     * (the person is asking), and always answers: the update flow, a bulletin,
     * or the store listing when Play cannot be asked.
     */
    public static void checkNow(BaseFragment fragment) {
        if (fragment == null || fragment.getContext() == null) {
            return;
        }
        final Context context = fragment.getContext().getApplicationContext();
        query(context, answered -> {
            final Activity activity = fragment.getParentActivity();
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
                return;
            }
            if (!answered) {
                RateApp.openStore(activity);
                return;
            }
            if (state == AVAILABLE) {
                clearSnooze(context);
                changed();
                start(activity);
            } else if (state == READY) {
                install();
            } else if (state == DOWNLOADING) {
                BulletinFactory.of(fragment).createSimpleBulletin(R.raw.info,
                        JacStrings.get(context, R.string.jac_update_in_progress)).show();
            } else {
                BulletinFactory.of(fragment).createSimpleBulletin(R.raw.done,
                        JacStrings.get(context, R.string.jac_update_latest)).show();
            }
        });
    }

    private static void query(Context context, Done done) {
        final AppUpdateManager m = manager(context);
        if (m == null) {
            if (done != null) {
                done.run(false);
            }
            return;
        }
        checking = true;
        // Stamped before the answer, so an install Play cannot answer for is
        // asked about once per interval rather than on every resume.
        checkedAt = SystemClock.elapsedRealtime();
        try {
            m.getAppUpdateInfo().addOnCompleteListener(task -> {
                checking = false;
                final boolean answered = task.isSuccessful() && task.getResult() != null;
                if (answered) {
                    apply(task.getResult());
                } else if (BuildVars.LOGS_ENABLED) {
                    FileLog.d("app update: Play gave no answer: " + task.getException());
                }
                if (done != null) {
                    done.run(answered);
                }
            });
        } catch (Throwable t) {
            checking = false;
            FileLog.e(t);
            if (done != null) {
                done.run(false);
            }
        }
    }

    private static AppUpdateManager manager(Context context) {
        if (manager != null) {
            return manager;
        }
        try {
            final Context app = context.getApplicationContext();
            if (BuildVars.DEBUG_VERSION && new File(ApplicationLoader.getFilesDirFixed(), FAKE_MARKER).exists()) {
                final FakeAppUpdateManager testDouble = new FakeAppUpdateManager(app);
                testDouble.setUpdateAvailable(installedVersionCode(app) + 10);
                fake = true;
                manager = testDouble;
            } else {
                manager = AppUpdateManagerFactory.create(app);
            }
        } catch (Throwable t) {
            FileLog.e(t);
        }
        return manager;
    }

    private static void apply(AppUpdateInfo fresh) {
        info = fresh;
        final int status = fresh.installStatus();
        if (status == InstallStatus.DOWNLOADED) {
            // Accepted and downloaded in an earlier run of the app.
            set(READY, fresh.availableVersionCode(), -1);
        } else if (status == InstallStatus.PENDING || status == InstallStatus.DOWNLOADING
                || status == InstallStatus.INSTALLING) {
            listen();
            set(DOWNLOADING, fresh.availableVersionCode(),
                    percentOf(fresh.bytesDownloaded(), fresh.totalBytesToDownload()));
        } else if (fresh.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE) {
            set(AVAILABLE, fresh.availableVersionCode(), -1);
        } else {
            set(NONE, 0, -1);
        }
    }

    // ---- The strip at the top of the chat list -------------------------------

    public static boolean shouldShowHint(Context context) {
        if (state == NONE || context == null) {
            return false;
        }
        if (state == READY) {
            // Not subject to the snooze: this update was asked for.
            return !readyDismissed;
        }
        return !snoozed(context);
    }

    public static CharSequence hintTitle(Context context) {
        if (state == READY) {
            return JacStrings.get(context, R.string.jac_update_ready_title);
        }
        if (state == DOWNLOADING) {
            return percent >= 0
                    ? JacStrings.get(context, R.string.jac_update_downloading_percent, percent)
                    : JacStrings.get(context, R.string.jac_update_downloading_title);
        }
        return JacStrings.get(context, R.string.jac_update_hint_title);
    }

    public static CharSequence hintText(Context context) {
        if (state == READY) {
            return JacStrings.get(context, R.string.jac_update_ready_text);
        }
        if (state == DOWNLOADING) {
            return JacStrings.get(context, R.string.jac_update_downloading_text);
        }
        return JacStrings.get(context, R.string.jac_update_hint_text);
    }

    /** A tap on the strip: start the update, or install the one that is waiting. */
    public static void onHintTap(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (state == READY) {
            install();
        } else if (state == AVAILABLE && !starting) {
            if (info != null) {
                start(activity);
                return;
            }
            // The answer was spent on a flow that did not finish: ask again.
            query(activity.getApplicationContext(), answered -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                if (!answered) {
                    RateApp.openStore(activity);
                } else if (state == AVAILABLE) {
                    start(activity);
                }
            });
        }
        // DOWNLOADING: nothing to do but wait; the strip shows the progress.
    }

    /** The cross on the strip. */
    public static void onHintClosed(Context context) {
        if (state == READY) {
            readyDismissed = true;
        } else {
            snooze(context);
        }
    }

    // ---- Play's flow ---------------------------------------------------------

    private static void start(Activity activity) {
        if (starting) {
            // Two presses of the row, two answers from Play, one sheet.
            return;
        }
        final AppUpdateManager m = manager;
        final AppUpdateInfo answer = info;
        if (m == null || answer == null || !answer.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)) {
            // Play has the update but will not run it in the background here
            // (it says why only to itself). Its listing still has the button.
            RateApp.openStore(activity);
            return;
        }
        info = null;
        starting = true;
        listen();
        try {
            m.startUpdateFlow(answer, activity, AppUpdateOptions.defaultOptions(AppUpdateType.FLEXIBLE))
                    .addOnCompleteListener(task -> {
                        starting = false;
                        final Integer result = task.isSuccessful() ? task.getResult() : null;
                        if (result != null && result == Activity.RESULT_OK) {
                            // Accepted. The listener reports the rest; until its
                            // first word, show that something is happening.
                            if (state == AVAILABLE) {
                                set(DOWNLOADING, version, -1);
                            }
                            if (fake) {
                                simulate((FakeAppUpdateManager) m);
                            }
                        } else if (result != null && result == Activity.RESULT_CANCELED) {
                            // "No thanks" in Play's sheet is the same answer as the cross.
                            snooze(activity);
                            changed();
                        } else {
                            if (BuildVars.LOGS_ENABLED) {
                                FileLog.d("app update: flow did not start: " + task.getException());
                            }
                            if (!activity.isFinishing() && !activity.isDestroyed()) {
                                RateApp.openStore(activity);
                            }
                        }
                    });
        } catch (Throwable t) {
            starting = false;
            FileLog.e(t);
            RateApp.openStore(activity);
        }
    }

    /** Hands the downloaded update to Play. The app is closed and reopened by it. */
    private static void install() {
        final AppUpdateManager m = manager;
        if (m == null) {
            return;
        }
        try {
            m.completeUpdate().addOnCompleteListener(task -> {
                if (!task.isSuccessful()) {
                    FileLog.e(task.getException());
                } else if (fake) {
                    ((FakeAppUpdateManager) m).installCompletes();
                }
            });
        } catch (Throwable t) {
            FileLog.e(t);
        }
    }

    private static void onInstallState(InstallState installState) {
        switch (installState.installStatus()) {
            case InstallStatus.PENDING:
            case InstallStatus.DOWNLOADING:
                set(DOWNLOADING, version,
                        percentOf(installState.bytesDownloaded(), installState.totalBytesToDownload()));
                break;
            case InstallStatus.DOWNLOADED:
                readyDismissed = false;
                set(READY, version, -1);
                break;
            case InstallStatus.INSTALLED:
                stopListening();
                set(NONE, 0, -1);
                break;
            case InstallStatus.CANCELED:
                // Stopped from the download notification: a "not now" as well.
                snooze(ApplicationLoader.applicationContext);
                // fall through
            case InstallStatus.FAILED:
                stopListening();
                // Whatever is true now, Play knows it and this does not.
                checkedAt = 0;
                set(NONE, 0, -1);
                break;
            default:
                break;
        }
    }

    private static void listen() {
        if (!listening && manager != null) {
            manager.registerListener(LISTENER);
            listening = true;
        }
    }

    private static void stopListening() {
        if (listening && manager != null) {
            manager.unregisterListener(LISTENER);
            listening = false;
        }
    }

    /** The test double has no Play behind it; play the part of the download. */
    private static void simulate(FakeAppUpdateManager testDouble) {
        final long step = 900;
        testDouble.userAcceptsUpdate();
        AndroidUtilities.runOnUIThread(() -> {
            testDouble.downloadStarts();
            testDouble.setTotalBytesToDownload(100);
        }, step);
        for (int i = 1; i <= 4; i++) {
            final long done = i * 25L;
            AndroidUtilities.runOnUIThread(() -> testDouble.setBytesDownloaded(done), step * (i + 1));
        }
        AndroidUtilities.runOnUIThread(testDouble::downloadCompletes, step * 6);
    }

    // ---- State ---------------------------------------------------------------

    private static void set(int newState, int newVersion, int newPercent) {
        if (state == newState && version == newVersion && percent == newPercent) {
            return;
        }
        state = newState;
        version = newVersion;
        percent = newPercent;
        changed();
    }

    /**
     * Tells the chat list to redraw the strip. Upstream's own name for "there
     * is an app update"; its other listener ({@code MainTabsActivity}) updates
     * the standalone build's button, which this build does not have.
     */
    private static void changed() {
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.appUpdateAvailable);
    }

    private static int percentOf(long done, long total) {
        if (total <= 0) {
            return -1;
        }
        return (int) Math.max(0, Math.min(100, done * 100 / total));
    }

    private static boolean snoozed(Context context) {
        try {
            final SharedPreferences prefs = HumogramConfig.prefs(context);
            if (prefs.getInt(KEY_SNOOZE_VERSION, 0) != version) {
                return false;
            }
            final long left = prefs.getLong(KEY_SNOOZE_UNTIL, 0) - System.currentTimeMillis();
            // More than a full snooze left means the clock was moved; do not
            // let that hide the offer for good.
            return left > 0 && left <= SNOOZE_MS;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void snooze(Context context) {
        try {
            HumogramConfig.prefs(context).edit()
                    .putInt(KEY_SNOOZE_VERSION, version)
                    .putLong(KEY_SNOOZE_UNTIL, System.currentTimeMillis() + SNOOZE_MS)
                    .apply();
        } catch (Throwable ignored) {
        }
    }

    private static void clearSnooze(Context context) {
        try {
            HumogramConfig.prefs(context).edit().remove(KEY_SNOOZE_VERSION).remove(KEY_SNOOZE_UNTIL).apply();
        } catch (Throwable ignored) {
        }
    }

    /** The installed version, as "1.0.14" — the value shown on the Humogram page's row. */
    public static String installedVersionName(Context context) {
        try {
            final PackageInfo pkg = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return pkg.versionName != null ? pkg.versionName : "";
        } catch (Throwable t) {
            return "";
        }
    }

    private static int installedVersionCode(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionCode;
        } catch (Throwable t) {
            return 0;
        }
    }
}
