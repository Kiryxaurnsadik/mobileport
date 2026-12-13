package net.kdt.pojavlaunch.atlantworld;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.view.ViewCompat;

import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;

import java.text.DateFormat;
import java.util.Date;

/** Reader window for one Discord news post, styled like the launcher. */
public final class NewsWindow {
    public static final int[] TAG_TEXT = {R.string.aw_tag_news, R.string.aw_tag_tech, R.string.aw_tag_event,
            R.string.aw_tag_update, R.string.aw_tag_announce};
    public static final int[] TAG_COLOR = {0xFFF97316, 0xFFDC2626, 0xFFA855F7, 0xFF16A34A, 0xFF2563EB};

    private NewsWindow() {}

    public static void bindTag(TextView view, int tag) {
        int t = tag >= 0 && tag < TAG_TEXT.length ? tag : 0;
        view.setText(TAG_TEXT[t]);
        ViewCompat.setBackgroundTintList(view, ColorStateList.valueOf(TAG_COLOR[t]));
    }

    public static void show(Activity activity, AtlantWorldApi.NewsItem item, String discordUrl) {
        View root = LayoutInflater.from(activity).inflate(R.layout.dialog_aw_news, null, false);
        Dialog dialog = AwDialog.show(activity, root, 720);

        bindTag(root.findViewById(R.id.aw_news_full_tag), item.tag);
        StringBuilder meta = new StringBuilder();
        if (item.timestamp > 0) meta.append(DateFormat.getDateInstance(DateFormat.LONG).format(new Date(item.timestamp)));
        if (item.author != null && !item.author.isEmpty()) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append(item.author);
        }
        ((TextView) root.findViewById(R.id.aw_news_full_meta)).setText(meta);
        ((TextView) root.findViewById(R.id.aw_news_full_title)).setText(item.title);
        ((TextView) root.findViewById(R.id.aw_news_full_text)).setText(item.text);
        root.findViewById(R.id.aw_news_full_close).setOnClickListener(v -> dialog.dismiss());
        root.findViewById(R.id.aw_news_full_discord).setOnClickListener(v -> Tools.openURL(activity, discordUrl));

        if (item.imageUrl == null || item.imageUrl.isEmpty()) return;
        View box = root.findViewById(R.id.aw_news_full_image_box);
        ImageView image = root.findViewById(R.id.aw_news_full_image);
        View loadButton = root.findViewById(R.id.aw_news_full_image_load);
        box.setVisibility(View.VISIBLE);
        if (item.imageWidth > 0 && item.imageHeight > 0) {
            // Picture keeps its proportions, but never taller than about half the window.
            root.post(() -> {
                int w = root.getWidth();
                int h = Math.min(Math.round(w * (float) item.imageHeight / item.imageWidth), (int) (root.getHeight() * 0.55f));
                box.getLayoutParams().height = Math.max(h, 120);
                box.requestLayout();
            });
        }
        String small = AtlantWorldApi.thumbnailUrl(item.imageUrl, item.imageWidth, item.imageHeight, AwImages.listWidth(activity));
        String big = AtlantWorldApi.thumbnailUrl(item.imageUrl, item.imageWidth, item.imageHeight, 960);
        if (!AwImages.isDataSaver(activity) || AwImages.isOnDisk(activity, big)) {
            AwImages.load(image, big, 960, true, b -> { if (b == null) box.setVisibility(View.GONE); });
            return;
        }
        // Data saver: show the small preview already downloaded for the list, the big one only on tap.
        AwImages.load(image, small, 480, false, null);
        loadButton.setVisibility(View.VISIBLE);
        loadButton.setOnClickListener(v -> {
            loadButton.setVisibility(View.GONE);
            AwImages.load(image, big, 960, true, null);
        });
    }
}
