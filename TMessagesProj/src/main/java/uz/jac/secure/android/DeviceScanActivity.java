package uz.jac.secure.android;

import android.content.Context;
import android.view.View;

import org.telegram.messenger.R;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;

/**
 * The device scanner on a page of its own: the verdict ring with "Scan now",
 * what the scan found, and the device checks (root, USB debugging, security
 * updates, cloud password). Opened by the "Device security" card in Settings
 * and by the scanner's own bulletins and alarm.
 *
 * It used to sit at the top of {@link HumogramSettingsActivity}; the owner
 * split them (2026-11-25): Humogram's page is settings only, this one is the
 * scanner only and fits on one screen when nothing needs attention - which
 * is why the explanatory line under "Scan now" is left out here.
 */
public class DeviceScanActivity extends UniversalFragment {

    private DeviceScanSection scan;
    private SecurityCheckupSection checkup;

    @Override
    public View createView(Context context) {
        // Before super.createView: that is where the list is filled first.
        final DeviceScanSection.Host refill = animated -> {
            if (listView != null && listView.adapter != null) {
                listView.adapter.update(animated);
            }
        };
        scan = new DeviceScanSection(this, context, refill);
        scan.setShowIntro(false);
        checkup = new SecurityCheckupSection(this, refill);

        fragmentView = super.createView(context);

        // Rounded section cards drawn by the list, as on Settings.
        listView.adapter.setApplyBackground(false);
        listView.setSections();
        actionBar.setAdaptiveBackground(listView);

        scan.start(context);
        return fragmentView;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (checkup != null) {
            checkup.onResume();
        }
        if (scan != null) {
            // Re-fills the list too, which re-runs the device checks after a
            // trip to system settings.
            scan.onResume();
        }
    }

    @Override
    public void onFragmentDestroy() {
        if (scan != null) {
            scan.onDestroy();
        }
        if (checkup != null) {
            checkup.onDestroy();
        }
        super.onFragmentDestroy();
    }

    @Override
    protected CharSequence getTitle() {
        return JacStrings.get(getContext(), R.string.jac_seccard_title);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        if (scan != null) {
            scan.fillItems(items, checkup != null ? () -> checkup.fillItems(items) : null);
        } else if (checkup != null) {
            checkup.fillItems(items);
        }
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (scan != null && scan.onClick(item, view)) {
            return;
        }
        if (checkup != null) {
            checkup.onClick(item);
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }
}
