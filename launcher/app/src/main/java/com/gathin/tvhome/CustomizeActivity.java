package com.gathin.tvhome;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SoundEffectConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Phase 3: Remote-friendly Customize screen.
 * Each row changes with Left/Right:
 * - App name position (Above dock / Below selected tile only / Below all tiles)
 * - Top-button size (Small / Large)
 * - Dock background opacity (20%, 50%, 75%, 95%)
 * - Glass tint colour (Neutral, Teal, Blue, Purple, Gold)
 * - Highlight style (Glass Slab, Thin Rim, Halo Glow)
 * - Clock (12-hour, 24-hour)
 * - Greeting (On, Off)
 * - Wallpaper (None / Wallpapers in getExternalFilesDir(null)/wallpapers/) - OK opens live preview picker
 * - Theme Preset (Current / Aurora / Cinematic / Dussehra / Glass / Ruska / Scenes / etc.)
 * - Arrange Apps (Press OK to start arranging)
 */
public class CustomizeActivity extends Activity {

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    private SharedPreferences prefs;
    private LinearLayout rowsContainer;
    private ScrollView rowsScrollView;
    private FrameLayout pickerOverlay;
    private LinearLayout pickerBottomBar;
    private TextView pickerLabel;
    private TextView pickerEmpty;
    private LinearLayout pickerThumbnails;
    private ImageView wallpaperPreview;

    private boolean isPickerOpen = false;
    private boolean themeChanged = false;
    private String initialWallpaper = "none";
    private Bitmap currentPreviewBitmap = null;
    private final List<Bitmap> thumbnailBitmaps = new ArrayList<>();

    static final class RowSpec {
        final String key;
        final String title;
        final String[] displayNames;
        final String[] values;
        final boolean isAction;
        int currentIndex;
        TextView valueView;

        RowSpec(String key, String title, String[] displayNames, String[] values) {
            this.key = key;
            this.title = title;
            this.displayNames = displayNames;
            this.values = values;
            this.isAction = false;
        }

        RowSpec(String key, String title) {
            this.key = key;
            this.title = title;
            this.displayNames = new String[]{"Press OK to start"};
            this.values = new String[]{"action"};
            this.isAction = true;
        }
    }

    private final List<RowSpec> rows = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_customize);
        prefs = getSharedPreferences("customize_prefs", MODE_PRIVATE);
        rowsContainer = findViewById(R.id.rowsContainer);
        rowsScrollView = findViewById(R.id.rowsScrollView);
        pickerOverlay = findViewById(R.id.pickerOverlay);
        pickerBottomBar = findViewById(R.id.pickerBottomBar);
        pickerLabel = findViewById(R.id.pickerLabel);
        pickerEmpty = findViewById(R.id.pickerEmpty);
        pickerThumbnails = findViewById(R.id.pickerThumbnails);
        wallpaperPreview = findViewById(R.id.wallpaperPreview);

        buildRowSpecs();
        renderRows();
    }

    private void buildRowSpecs() {
        rows.clear();

        // 1. App Name Position
        rows.add(new RowSpec("name_position", "App Name Position",
                new String[]{"Above dock", "Below selected tile only", "Below all tiles"},
                new String[]{"above", "below_selected", "below_all"}));

        // 2. Top-Button Size
        rows.add(new RowSpec("top_button_size", "Top-Button Size",
                new String[]{"Small (Compact)", "Large (Expandable)"},
                new String[]{"small", "large"}));

        // 3. Dock Background Opacity
        rows.add(new RowSpec("dock_opacity", "Dock Opacity",
                new String[]{"20% (Almost transparent)", "50% (Translucent)", "75% (Medium)", "95% (Nearly opaque)"},
                new String[]{"20", "50", "75", "95"}));

        // 4. Glass Tint Colour
        rows.add(new RowSpec("glass_tint", "Glass Tint Colour",
                new String[]{"Neutral / Clear", "Teal / Cyan", "Blue / Sky", "Purple / Violet", "Gold / Amber"},
                new String[]{"16777215", "65535", "689407", "11489758", "16766474"})); // decimal ARGB colors

        // 5. Highlight Style
        rows.add(new RowSpec("highlight_style", "Highlight Style",
                new String[]{"Glass Slab (Default)", "Thin Rim", "Halo Glow"},
                new String[]{"glass", "rim", "halo"}));

        // 6. Clock Format
        rows.add(new RowSpec("clock_format", "Clock Format",
                new String[]{"12-hour (h:mm AM/PM)", "24-hour (HH:mm)"},
                new String[]{"12h", "24h"}));

        // 7. Greeting
        rows.add(new RowSpec("greeting", "Greeting",
                new String[]{"On", "Off"},
                new String[]{"true", "false"}));

        // 8. Wallpaper (scan external wallpapers folder)
        List<String> wpLabels = new ArrayList<>();
        List<String> wpValues = new ArrayList<>();
        wpLabels.add("None (Pitch Black)");
        wpValues.add("none");

        File wpDir = new File(getExternalFilesDir(null), "wallpapers");
        if (wpDir.exists() && wpDir.isDirectory()) {
            File[] files = wpDir.listFiles((dir, name) -> {
                String n = name.toLowerCase();
                return n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp");
            });
            if (files != null) {
                Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                for (File f : files) {
                    wpLabels.add(f.getName());
                    wpValues.add(f.getName());
                }
            }
        }
        File singleWp = new File(getExternalFilesDir(null), "wallpaper.jpg");
        if (singleWp.exists() && singleWp.isFile()) {
            wpLabels.add(1, "Theme wallpaper (wallpaper.jpg)");
            wpValues.add(1, "wallpaper.jpg");
        }
        rows.add(new RowSpec("wallpaper", "Wallpaper (OK to preview)",
                wpLabels.toArray(new String[0]),
                wpValues.toArray(new String[0])));

        // 9. Theme Presets (from themes folder on TV)
        List<String> themeLabels = new ArrayList<>();
        List<String> themeValues = new ArrayList<>();
        themeLabels.add("Current / Default");
        themeValues.add("none");

        File themesDir = new File(getExternalFilesDir(null), "themes");
        if (themesDir.exists() && themesDir.isDirectory()) {
            File[] tFiles = themesDir.listFiles(File::isDirectory);
            if (tFiles != null) {
                Arrays.sort(tFiles, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                for (File tf : tFiles) {
                    themeLabels.add(tf.getName());
                    themeValues.add(tf.getName());
                }
            }
        }
        if (themeValues.size() <= 1) {
            String[] defaults = new String[]{"aurora", "cinematic", "default", "dussehra", "glass", "nature-calm", "retro", "ruska", "scenes", "six-columns", "sweden"};
            for (String d : defaults) {
                if (!themeValues.contains(d)) {
                    themeLabels.add(d);
                    themeValues.add(d);
                }
            }
        }
        rows.add(new RowSpec("theme_preset", "Theme Preset",
                themeLabels.toArray(new String[0]),
                themeValues.toArray(new String[0])));

        // 10. Arrange Apps
        rows.add(new RowSpec("arrange_apps", "Arrange Apps"));
    }

    private void renderRows() {
        rowsContainer.removeAllViews();
        float density = getResources().getDisplayMetrics().density;
        int padH = Math.round(20 * density);
        int padV = Math.round(14 * density);
        int marginV = Math.round(6 * density);

        for (int i = 0; i < rows.size(); i++) {
            final RowSpec spec = rows.get(i);

            // Load saved value
            if (!spec.isAction) {
                String saved = prefs.getString(spec.key, spec.values[0]);
                if ("name_position".equals(spec.key) && "below".equals(saved)) {
                    saved = "below_selected";
                }
                spec.currentIndex = 0;
                for (int j = 0; j < spec.values.length; j++) {
                    if (spec.values[j].equalsIgnoreCase(saved)) {
                        spec.currentIndex = j;
                        break;
                    }
                }
            }

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setFocusable(true);
            row.setClickable(true);
            row.setBackgroundResource(R.drawable.customize_row_bg);
            row.setPadding(padH, padV, padH, padV);

            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.setMargins(0, marginV, 0, marginV);
            row.setLayoutParams(rowLp);

            TextView title = new TextView(this);
            title.setText(spec.title);
            title.setTextColor(0xFFE6E6E6);
            title.setTextSize(16);
            LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            title.setLayoutParams(titleLp);
            row.addView(title);

            TextView value = new TextView(this);
            spec.valueView = value;
            updateValueText(spec);
            value.setTextColor(0xFFFFFFFF);
            value.setTextSize(16);
            value.setGravity(Gravity.END);
            LinearLayout.LayoutParams valLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            value.setLayoutParams(valLp);
            row.addView(value);

            row.setOnFocusChangeListener((v, hasFocus) -> {
                title.setTextColor(hasFocus ? 0xFFFFFFFF : 0xFFCCCCCC);
                value.setTextColor(hasFocus ? 0xFF00E5FF : 0xFFE6E6E6);
            });

            row.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;

                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && !spec.isAction) {
                    if (spec.currentIndex > 0) {
                        spec.currentIndex--;
                    } else {
                        spec.currentIndex = spec.values.length - 1;
                    }
                    saveAndApply(spec);
                    updateValueText(spec);
                    v.playSoundEffect(SoundEffectConstants.NAVIGATION_LEFT);
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && !spec.isAction) {
                    if (spec.currentIndex < spec.values.length - 1) {
                        spec.currentIndex++;
                    } else {
                        spec.currentIndex = 0;
                    }
                    saveAndApply(spec);
                    updateValueText(spec);
                    v.playSoundEffect(SoundEffectConstants.NAVIGATION_RIGHT);
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                    if ("wallpaper".equals(spec.key)) {
                        openWallpaperPicker();
                        return true;
                    } else if (spec.isAction) {
                        // Start arrange apps mode in MainActivity
                        setResult(RESULT_OK, new Intent().putExtra("action", "arrange").putExtra("recreate", themeChanged));
                        finish();
                        return true;
                    }
                }
                return false;
            });

            rowsContainer.addView(row);
        }

        if (rowsContainer.getChildCount() > 0) {
            rowsContainer.getChildAt(0).requestFocus();
        }
    }

    private void updateValueText(RowSpec spec) {
        if (spec.isAction) {
            spec.valueView.setText("OK to start \u25B6");
        } else if ("wallpaper".equals(spec.key)) {
            spec.valueView.setText("\u25C0  " + spec.displayNames[spec.currentIndex] + "  \u25B6  [OK: Preview]");
        } else {
            spec.valueView.setText("\u25C0  " + spec.displayNames[spec.currentIndex] + "  \u25B6");
        }
    }

    private void saveAndApply(RowSpec spec) {
        String val = spec.values[spec.currentIndex];
        prefs.edit().putString(spec.key, val).apply();

        if ("theme_preset".equals(spec.key)) {
            applyPresetTheme(val);
        } else if ("wallpaper".equals(spec.key)) {
            getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE).edit()
                    .putString(Config.WALLPAPER_CHOICE_KEY, val).apply();
        }
    }

    private void applyPresetTheme(String theme) {
        File baseDir = getExternalFilesDir(null);
        if (baseDir == null) return;

        if ("default".equalsIgnoreCase(theme) || "none".equalsIgnoreCase(theme)) {
            new File(baseDir, "config.json").delete();
            new File(baseDir, "wallpaper.jpg").delete();
            updateThemeRevision(baseDir);
            themeChanged = true;
            Toast.makeText(this, "Default theme restored", Toast.LENGTH_SHORT).show();
            return;
        }

        File themeDir = new File(new File(baseDir, "themes"), theme);
        if (!themeDir.exists() || !themeDir.isDirectory()) {
            Toast.makeText(this, "Theme folder not found: " + theme, Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            File srcConfig = new File(themeDir, "config.json");
            File dstConfig = new File(baseDir, "config.json");
            if (srcConfig.exists()) {
                copyFile(srcConfig, dstConfig);
            } else {
                dstConfig.delete();
            }

            File srcWall = new File(themeDir, "wallpaper.jpg");
            File dstWall = new File(baseDir, "wallpaper.jpg");
            if (srcWall.exists()) {
                copyFile(srcWall, dstWall);
            } else {
                dstWall.delete();
            }

            File srcWallpapers = new File(themeDir, "wallpapers");
            if (srcWallpapers.exists() && srcWallpapers.isDirectory()) {
                File dstWallpapers = new File(baseDir, "wallpapers");
                dstWallpapers.mkdirs();
                File[] imgs = srcWallpapers.listFiles();
                if (imgs != null) {
                    for (File img : imgs) {
                        if (img.isFile()) {
                            copyFile(img, new File(dstWallpapers, img.getName()));
                        }
                    }
                }
            }

            // Reset custom wallpaper to "none" so the theme's own background shows
            prefs.edit().putString("wallpaper", "none").apply();
            for (RowSpec r : rows) {
                if ("wallpaper".equals(r.key)) {
                    r.currentIndex = 0;
                    updateValueText(r);
                    break;
                }
            }

            updateThemeRevision(baseDir);
            themeChanged = true;
            Toast.makeText(this, "Theme applied: " + theme, Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, "Failed to apply theme: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private static void copyFile(File src, File dst) throws IOException {
        try (InputStream in = new FileInputStream(src);
             OutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
        }
    }

    private void updateThemeRevision(File baseDir) {
        try {
            File revFile = new File(baseDir, "theme_revision");
            try (FileWriter fw = new FileWriter(revFile)) {
                fw.write(UUID.randomUUID().toString());
            }
        } catch (Throwable ignored) {}
        SharedPreferences choices = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        long nextRev = choices.getLong(Config.SETTINGS_REVISION_KEY, 0) + 1;
        choices.edit().putLong(Config.SETTINGS_REVISION_KEY, nextRev).apply();
    }

    // --- Wallpaper Picker with Live Full-Screen Preview ---

    private void openWallpaperPicker() {
        isPickerOpen = true;
        rowsScrollView.setVisibility(View.GONE);
        pickerOverlay.setVisibility(View.VISIBLE);

        initialWallpaper = prefs.getString("wallpaper", "none");
        clearThumbnails();

        File wpDir = new File(getExternalFilesDir(null), "wallpapers");
        File[] files = null;
        if (wpDir.exists() && wpDir.isDirectory()) {
            files = wpDir.listFiles((dir, name) -> {
                String n = name.toLowerCase();
                return n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp");
            });
            if (files != null) {
                Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            }
        }

        if (files == null || files.length == 0) {
            pickerBottomBar.setVisibility(View.GONE);
            String path = (wpDir != null) ? wpDir.getAbsolutePath() : "/sdcard/Android/data/com.gathin.tvhome/files/wallpapers";
            pickerEmpty.setText("No wallpapers found\n" + path);
            pickerEmpty.setVisibility(View.VISIBLE);
            pickerEmpty.setFocusable(true);
            pickerEmpty.requestFocus();
            return;
        }

        pickerEmpty.setVisibility(View.GONE);
        pickerBottomBar.setVisibility(View.VISIBLE);

        final float density = getResources().getDisplayMetrics().density;
        final int itemW = Math.round(160 * density);
        final int itemH = Math.round(90 * density);
        final int itemMargin = Math.round(12 * density);
        final int totalItems = files.length + 1;

        // Item 0: None (Pitch Black)
        FrameLayout noneItem = createNoneThumbnail(itemW, itemH, itemMargin, totalItems);
        pickerThumbnails.addView(noneItem);

        View initialFocusView = "none".equalsIgnoreCase(initialWallpaper) ? noneItem : null;

        for (int i = 0; i < files.length; i++) {
            final File imgFile = files[i];
            final int pos = i + 1;
            FrameLayout item = createThumbnailItem(imgFile, itemW, itemH, itemMargin, pos, totalItems);
            pickerThumbnails.addView(item);

            if (imgFile.getName().equalsIgnoreCase(initialWallpaper)) {
                initialFocusView = item;
            }
        }

        if (initialFocusView != null) {
            initialFocusView.requestFocus();
        } else {
            noneItem.requestFocus();
        }
    }

    private FrameLayout createNoneThumbnail(int w, int h, int margin, int total) {
        final FrameLayout item = new FrameLayout(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.setMargins(0, 0, margin, 0);
        item.setLayoutParams(lp);
        item.setFocusable(true);
        item.setClickable(true);

        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(6 * getResources().getDisplayMetrics().density);
        bg.setColor(0xFF151820);
        bg.setStroke(Math.round(2 * getResources().getDisplayMetrics().density), 0x40FFFFFF);
        item.setBackground(bg);

        final TextView tv = new TextView(this);
        tv.setText("None\n(Pitch Black)");
        tv.setTextColor(0xFFCCCCCC);
        tv.setTextSize(12);
        tv.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams tLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        tv.setLayoutParams(tLp);
        item.addView(tv);

        item.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                bg.setStroke(Math.round(3 * getResources().getDisplayMetrics().density), 0xFF00E5FF);
                bg.setColor(0xFF202838);
                tv.setTextColor(0xFFFFFFFF);
                pickerLabel.setText("Wallpaper (1/" + total + "): None (Pitch Black)");
                showLivePreview(null);
            } else {
                bg.setStroke(Math.round(2 * getResources().getDisplayMetrics().density), 0x40FFFFFF);
                bg.setColor(0xFF151820);
                tv.setTextColor(0xFFCCCCCC);
            }
        });

        item.setOnClickListener(v -> {
            applySelectedWallpaper("none");
            closeWallpaperPicker(true);
        });

        item.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                    applySelectedWallpaper("none");
                    closeWallpaperPicker(true);
                    return true;
                }
            }
            return false;
        });

        return item;
    }

    private FrameLayout createThumbnailItem(File imgFile, int w, int h, int margin, int pos, int total) {
        final FrameLayout item = new FrameLayout(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.setMargins(0, 0, margin, 0);
        item.setLayoutParams(lp);
        item.setFocusable(true);
        item.setClickable(true);

        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(6 * getResources().getDisplayMetrics().density);
        bg.setColor(0xFF101216);
        bg.setStroke(Math.round(2 * getResources().getDisplayMetrics().density), 0x40FFFFFF);
        item.setBackground(bg);

        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        FrameLayout.LayoutParams ivLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        int pad = Math.round(3 * getResources().getDisplayMetrics().density);
        ivLp.setMargins(pad, pad, pad, pad);
        iv.setLayoutParams(ivLp);

        Bitmap thumb = decodeThumbnail(imgFile.getAbsolutePath(), w, h);
        if (thumb != null) {
            thumbnailBitmaps.add(thumb);
            iv.setImageBitmap(thumb);
        }
        item.addView(iv);

        item.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                bg.setStroke(Math.round(3 * getResources().getDisplayMetrics().density), 0xFF00E5FF);
                pickerLabel.setText("Wallpaper (" + (pos + 1) + "/" + total + "): " + imgFile.getName());
                showLivePreview(imgFile.getAbsolutePath());
            } else {
                bg.setStroke(Math.round(2 * getResources().getDisplayMetrics().density), 0x40FFFFFF);
            }
        });

        item.setOnClickListener(v -> {
            applySelectedWallpaper(imgFile.getName());
            closeWallpaperPicker(true);
        });

        item.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                    applySelectedWallpaper(imgFile.getName());
                    closeWallpaperPicker(true);
                    return true;
                }
            }
            return false;
        });

        return item;
    }

    private void showLivePreview(String path) {
        if (currentPreviewBitmap != null) {
            currentPreviewBitmap.recycle();
            currentPreviewBitmap = null;
        }
        if (path == null) {
            wallpaperPreview.setImageDrawable(null);
            wallpaperPreview.setVisibility(View.GONE);
            return;
        }
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        currentPreviewBitmap = decodeSampledBitmap(path, screenW, screenH);
        if (currentPreviewBitmap != null) {
            wallpaperPreview.setImageBitmap(currentPreviewBitmap);
            wallpaperPreview.setVisibility(View.VISIBLE);
        } else {
            wallpaperPreview.setVisibility(View.GONE);
        }
    }

    private void applySelectedWallpaper(String filename) {
        prefs.edit().putString("wallpaper", filename).apply();
        getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE).edit()
                .putString(Config.WALLPAPER_CHOICE_KEY, filename).apply();
        Toast.makeText(this, "Wallpaper applied", Toast.LENGTH_SHORT).show();
    }

    private void closeWallpaperPicker(boolean applied) {
        isPickerOpen = false;
        if (currentPreviewBitmap != null) {
            currentPreviewBitmap.recycle();
            currentPreviewBitmap = null;
        }
        wallpaperPreview.setImageDrawable(null);
        wallpaperPreview.setVisibility(View.GONE);

        clearThumbnails();
        pickerOverlay.setVisibility(View.GONE);
        rowsScrollView.setVisibility(View.VISIBLE);

        if (!applied) {
            // Restore initial wallpaper choice
            prefs.edit().putString("wallpaper", initialWallpaper).apply();
            getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE).edit()
                    .putString(Config.WALLPAPER_CHOICE_KEY, initialWallpaper).apply();
        }

        // Update Wallpaper row display
        String savedWp = prefs.getString("wallpaper", "none");
        for (int i = 0; i < rows.size(); i++) {
            RowSpec r = rows.get(i);
            if ("wallpaper".equals(r.key)) {
                for (int j = 0; j < r.values.length; j++) {
                    if (r.values[j].equalsIgnoreCase(savedWp)) {
                        r.currentIndex = j;
                        updateValueText(r);
                        break;
                    }
                }
                if (rowsContainer.getChildCount() > i) {
                    rowsContainer.getChildAt(i).requestFocus();
                }
                break;
            }
        }
    }

    private void clearThumbnails() {
        for (Bitmap b : thumbnailBitmaps) {
            if (b != null && !b.isRecycled()) {
                b.recycle();
            }
        }
        thumbnailBitmaps.clear();
        pickerThumbnails.removeAllViews();
    }

    private Bitmap decodeThumbnail(String path, int reqW, int reqH) {
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, opts);
            int sampleSize = 1;
            while ((opts.outWidth / (sampleSize * 2) >= reqW) && (opts.outHeight / (sampleSize * 2) >= reqH)) {
                sampleSize *= 2;
            }
            opts.inJustDecodeBounds = false;
            opts.inSampleSize = Math.max(1, sampleSize);
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(path, opts);
        } catch (Throwable t) {
            return null;
        }
    }

    private Bitmap decodeSampledBitmap(String path, int reqW, int reqH) {
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, opts);
            int sampleSize = 1;
            while ((opts.outWidth / (sampleSize * 2) >= reqW) && (opts.outHeight / (sampleSize * 2) >= reqH)) {
                sampleSize *= 2;
            }
            opts.inJustDecodeBounds = false;
            opts.inSampleSize = Math.max(1, sampleSize);
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(path, opts);
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public void onBackPressed() {
        if (isPickerOpen) {
            closeWallpaperPicker(false);
            return;
        }
        setResult(RESULT_OK, new Intent().putExtra("recreate", themeChanged));
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (currentPreviewBitmap != null) {
            currentPreviewBitmap.recycle();
            currentPreviewBitmap = null;
        }
        clearThumbnails();
        super.onDestroy();
    }
}
