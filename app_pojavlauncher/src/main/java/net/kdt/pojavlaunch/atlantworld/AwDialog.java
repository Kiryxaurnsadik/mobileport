package net.kdt.pojavlaunch.atlantworld;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.Window;

import net.kdt.pojavlaunch.R;

/** Full-height window in the launcher style (dark rounded card), instead of a stock AlertDialog. */
final class AwDialog {
    private AwDialog() {}

    static Dialog show(Activity activity, View content, int maxWidthDp) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(content);
        content.setClipToOutline(true); // keep pictures inside the rounded corners
        View close = content.findViewById(R.id.aw_dialog_close);
        if (close != null) close.setOnClickListener(v -> dialog.dismiss());
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            DisplayMetrics dm = activity.getResources().getDisplayMetrics();
            int width = (int) Math.min(dm.widthPixels * 0.92f, maxWidthDp * dm.density);
            int height = (int) (dm.heightPixels * 0.9f);
            window.setLayout(width, height);
            window.setDimAmount(0.7f);
        }
        dialog.show();
        return dialog;
    }
}
