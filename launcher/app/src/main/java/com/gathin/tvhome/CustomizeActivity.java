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
 * - Wallpaper (Auto-rotate Mix / Repository / My collection, None, or one picture from wallpapers/ or
 *   my-wallpapers/) - OK opens live preview picker
 * - Rotate wallpaper every (5 minutes to 1 day)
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
    private HorizontalScrollView pickerScroll;
    private File pendingPreview;
    /** The full-screen preview decodes 150 ms after focus settles, so holding Right does not decode every picture. */
    private final Runnable previewTask = () -> showLivePreview(pendingPreview);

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
        pickerScroll = findViewById(R.id.pickerScrollView);
        // The strip must never hold focus itself: its own arrow handling gave up on the next tile and kept focus,
        // so Left / Right only scrolled and no wallpaper could be picked. The tiles move focus themselves.
        pickerScroll.setFocusable(false);

        // The interval row shows what Home uses. Unset, the theme decides (cinematic: every minute), which the row
        // cannot show, so pin the hour the row displays once, and rebuild Home with it.
        if (settings().getInt(Config.WALLPAPER_MINUTES_KEY, -1) <= 0) {
            settings().edit().putInt(Config.WALLPAPER_MINUTES_KEY, 60).apply();
            markHomeChanged();
        }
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

        // 8. Wallpaper: three rotation modes, None, then single pictures (mine first, then the repository's)
        List<String> wpLabels = new ArrayList<>();
        List<String> wpValues = new ArrayList<>();
        for (String[] option : wallpaperOptions()) {
            wpLabels.add(option[0]);
            wpValues.add(option[1]);
        }
        rows.add(new RowSpec("wallpaper", "Wallpaper (OK to preview)",
                wpLabels.toArray(new String[0]),
                wpValues.toArray(new String[0])));

        // 8b. How often the auto-rotate modes change the picture (overrides the theme's interval)
        rows.add(new RowSpec(Config.WALLPAPER_MINUTES_KEY, "Rotate wallpaper every",
                new String[]{"5 minutes", "15 minutes", "30 minutes", "1 hour", "2 hours", "6 hours", "1 day"},
                new String[]{"5", "15", "30", "60", "120", "360", "1440"}));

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
                if ("wallpaper".equals(spec.key)) {
                    saved = currentWallpaperValue();
                } else if (Config.WALLPAPER_MINUTES_KEY.equals(spec.key)) {
                    saved = String.valueOf(currentRotationMinutes());
                }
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
            applyWallpaperValue(val);
        } else if (Config.WALLPAPER_MINUTES_KEY.equals(spec.key)) {
            settings().edit().putInt(Config.WALLPAPER_MINUTES_KEY, Integer.parseInt(val)).apply();
            markHomeChanged();
        }
    }

    // --- Wallpaper choice: one source of truth, launcher_settings, which Config reads when Home is built ---

    private static final String ROTATE_PREFIX = "rotate:";

    private SharedPreferences settings() {
        return getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
    }

    private File repoWallpaperDir() {
        return new File(getExternalFilesDir(null), "wallpapers");
    }

    private File myWallpaperDir() {
        return new File(getExternalFilesDir(null), Config.MY_WALLPAPERS_DIR);
    }

    /** {label, value} for every wallpaper choice, in the order the row and the picker show them. */
    private List<String[]> wallpaperOptions() {
        List<String[]> options = new ArrayList<>();
        options.add(new String[]{"Auto-rotate: Mix (mine + repository)", ROTATE_PREFIX + WallpaperRotation.SET_MIX});
        options.add(new String[]{"Auto-rotate: Repository originals", ROTATE_PREFIX + WallpaperRotation.SET_REPO});
        options.add(new String[]{"Auto-rotate: My collection", ROTATE_PREFIX + WallpaperRotation.SET_MINE});
        options.add(new String[]{"None (Pitch Black)", WallpaperRotation.CHOICE_NONE});
        for (File f : WallpaperRotation.images(myWallpaperDir())) {
            options.add(new String[]{"Mine: " + f.getName(), f.getName()});
        }
        for (File f : WallpaperRotation.images(repoWallpaperDir())) {
            options.add(new String[]{"Repository: " + f.getName(), f.getName()});
        }
        return options;
    }

    private String currentWallpaperValue() {
        String choice = settings().getString(Config.WALLPAPER_CHOICE_KEY, null);
        if (choice != null) return choice;
        return ROTATE_PREFIX + settings().getString(Config.WALLPAPER_SET_KEY, WallpaperRotation.SET_MIX);
    }

    private int currentRotationMinutes() {
        int chosen = settings().getInt(Config.WALLPAPER_MINUTES_KEY, -1);
        return chosen > 0 ? chosen : 60;
    }

    /** A rotation mode clears the single-picture choice; a picture or None sets it. Home rebuilds either way. */
    private void applyWallpaperValue(String val) {
        SharedPreferences.Editor editor = settings().edit();
        if (val.startsWith(ROTATE_PREFIX)) {
            editor.remove(Config.WALLPAPER_CHOICE_KEY)
                    .putString(Config.WALLPAPER_SET_KEY, val.substring(ROTATE_PREFIX.length()));
            // Rotation needs an interval: keep the chosen one, or start at an hour when none was ever chosen.
            if (settings().getInt(Config.WALLPAPER_MINUTES_KEY, -1) <= 0) {
                editor.putInt(Config.WALLPAPER_MINUTES_KEY, 60);
            }
        } else {
            editor.putString(Config.WALLPAPER_CHOICE_KEY, val);
        }
        editor.apply();
        markHomeChanged();
    }

    /** Home rebuilds from Config when Customize closes (result) and on resume (the settings change count). */
    private void markHomeChanged() {
        themeChanged = true;
        long next = settings().getLong(Config.SETTINGS_REVISION_KEY, 0) + 1;
        settings().edit().putLong(Config.SETTINGS_REVISION_KEY, next).apply();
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

            // A theme's wallpapers/ collection is not copied: wallpapers/ holds the curated Repository set (every
            // theme's pictures, renamed so two themes' 001.jpg do not overwrite each other), and copying would add
            // duplicates to the Repository and Mix rotations.

            // Drop a single-picture pick so the theme's own wallpaper (or the chosen rotation mode) shows.
            settings().edit().remove(Config.WALLPAPER_CHOICE_KEY).apply();
            selectRowValue("wallpaper", currentWallpaperValue());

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

    /** One picker tile: a rotation mode or None (text), or a picture (thumbnail). */
    private static final class PickerEntry {
        final String label;
        final String value;
        final File file;

        PickerEntry(String label, String value, File file) {
            this.label = label;
            this.value = value;
            this.file = file;
        }
    }

    private void openWallpaperPicker() {
        isPickerOpen = true;
        rowsScrollView.setVisibility(View.GONE);
        pickerOverlay.setVisibility(View.VISIBLE);
        pickerEmpty.setVisibility(View.GONE);
        pickerBottomBar.setVisibility(View.VISIBLE);

        initialWallpaper = currentWallpaperValue();
        clearThumbnails();

        List<PickerEntry> entries = new ArrayList<>();
        for (String[] option : wallpaperOptions()) {
            String value = option[1];
            File file = null;
            if (!value.startsWith(ROTATE_PREFIX) && !WallpaperRotation.CHOICE_NONE.equals(value)) {
                file = new File(option[0].startsWith("Mine: ") ? myWallpaperDir() : repoWallpaperDir(), value);
            }
            entries.add(new PickerEntry(option[0], value, file));
        }

        final float density = getResources().getDisplayMetrics().density;
        final int itemW = Math.round(160 * density);
        final int itemH = Math.round(90 * density);
        final int itemMargin = Math.round(12 * density);
        final int total = entries.size();

        View initialFocusView = null;
        for (int i = 0; i < total; i++) {
            PickerEntry entry = entries.get(i);
            FrameLayout item = createPickerItem(entry, itemW, itemH, itemMargin, i, total);
            pickerThumbnails.addView(item);
            if (initialFocusView == null && entry.value.equalsIgnoreCase(initialWallpaper)) {
                initialFocusView = item;
            }
        }
        if (initialFocusView == null) initialFocusView = pickerThumbnails.getChildAt(0);
        initialFocusView.requestFocus();
        final View focusTarget = initialFocusView;
        pickerScroll.post(() -> pickerScroll.scrollTo(Math.max(0,
                focusTarget.getLeft() + focusTarget.getWidth() / 2 - pickerScroll.getWidth() / 2), 0));
    }

    private FrameLayout createPickerItem(PickerEntry entry, int w, int h, int margin, int index, int total) {
        final float density = getResources().getDisplayMetrics().density;
        final FrameLayout item = new FrameLayout(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.setMargins(0, 0, margin, 0);
        item.setLayoutParams(lp);
        item.setFocusable(true);
        item.setClickable(true);

        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(6 * density);
        bg.setColor(entry.file == null ? 0xFF151820 : 0xFF101216);
        bg.setStroke(Math.round(2 * density), 0x40FFFFFF);
        item.setBackground(bg);

        final TextView text;
        if (entry.file == null) {
            text = new TextView(this);
            text.setText(entry.label.replace("Auto-rotate: ", "Auto-rotate\n"));
            text.setTextColor(0xFFCCCCCC);
            text.setTextSize(12);
            text.setGravity(Gravity.CENTER);
            int pad = Math.round(6 * density);
            text.setPadding(pad, pad, pad, pad);
            item.addView(text, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            text = null;
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            FrameLayout.LayoutParams ivLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            int pad = Math.round(3 * density);
            ivLp.setMargins(pad, pad, pad, pad);
            Bitmap thumb = decodeUpright(entry.file, w, h);
            if (thumb != null) {
                thumbnailBitmaps.add(thumb);
                iv.setImageBitmap(thumb);
            }
            item.addView(iv, ivLp);
        }

        item.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                bg.setStroke(Math.round(3 * density), 0xFF00E5FF);
                if (text != null) {
                    bg.setColor(0xFF202838);
                    text.setTextColor(0xFFFFFFFF);
                }
                pickerLabel.setText("Wallpaper (" + (index + 1) + "/" + total + "): " + entry.label);
                pendingPreview = entry.file;
                wallpaperPreview.removeCallbacks(previewTask);
                wallpaperPreview.postDelayed(previewTask, 150);
            } else {
                bg.setStroke(Math.round(2 * density), 0x40FFFFFF);
                if (text != null) {
                    bg.setColor(0xFF151820);
                    text.setTextColor(0xFFCCCCCC);
                }
            }
        });

        item.setOnClickListener(v -> {
            applySelectedWallpaper(entry.value);
            closeWallpaperPicker();
        });
        item.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                applySelectedWallpaper(entry.value);
                closeWallpaperPicker();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                int next = index + (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
                if (next >= 0 && next < pickerThumbnails.getChildCount()) {
                    View target = pickerThumbnails.getChildAt(next);
                    target.requestFocus();
                    int x = target.getLeft() + target.getWidth() / 2 - pickerScroll.getWidth() / 2;
                    pickerScroll.smoothScrollTo(Math.max(0, x), 0);
                    v.playSoundEffect(keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                            ? SoundEffectConstants.NAVIGATION_RIGHT : SoundEffectConstants.NAVIGATION_LEFT);
                }
                return true;   // the ends of the strip stay put instead of handing focus to the strip
            }
            return false;
        });
        return item;
    }

    private void showLivePreview(File file) {
        if (currentPreviewBitmap != null) {
            wallpaperPreview.setImageDrawable(null);
            currentPreviewBitmap.recycle();
            currentPreviewBitmap = null;
        }
        if (file == null) {
            wallpaperPreview.setVisibility(View.GONE);
            return;
        }
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        currentPreviewBitmap = decodeUpright(file, screenW, screenH);
        if (currentPreviewBitmap != null) {
            wallpaperPreview.setImageBitmap(currentPreviewBitmap);
            wallpaperPreview.setVisibility(View.VISIBLE);
        } else {
            wallpaperPreview.setVisibility(View.GONE);
        }
    }

    private void applySelectedWallpaper(String value) {
        applyWallpaperValue(value);
        Toast.makeText(this, value.startsWith(ROTATE_PREFIX) ? "Auto-rotate on" : "Wallpaper applied",
                Toast.LENGTH_SHORT).show();
    }

    /** Closes the picker; Back changes nothing (nothing is saved until OK), OK has already saved. */
    private void closeWallpaperPicker() {
        isPickerOpen = false;
        wallpaperPreview.removeCallbacks(previewTask);
        pendingPreview = null;
        if (currentPreviewBitmap != null) {
            wallpaperPreview.setImageDrawable(null);
            currentPreviewBitmap.recycle();
            currentPreviewBitmap = null;
        }
        wallpaperPreview.setVisibility(View.GONE);

        clearThumbnails();
        pickerOverlay.setVisibility(View.GONE);
        rowsScrollView.setVisibility(View.VISIBLE);

        int index = selectRowValue("wallpaper", currentWallpaperValue());
        if (index >= 0 && rowsContainer.getChildCount() > index) {
            rowsContainer.getChildAt(index).requestFocus();
        }
    }

    /** Shows {@code value} on the row with {@code key}; returns the row's index, or -1. */
    private int selectRowValue(String key, String value) {
        for (int i = 0; i < rows.size(); i++) {
            RowSpec r = rows.get(i);
            if (!key.equals(r.key)) continue;
            for (int j = 0; j < r.values.length; j++) {
                if (r.values[j].equalsIgnoreCase(value)) {
                    r.currentIndex = j;
                    if (r.valueView != null) updateValueText(r);
                    break;
                }
            }
            return i;
        }
        return -1;
    }

    private void clearThumbnails() {
        pickerThumbnails.removeAllViews();
        for (Bitmap b : thumbnailBitmaps) {
            if (b != null && !b.isRecycled()) {
                b.recycle();
            }
        }
        thumbnailBitmaps.clear();
    }

    /** Decodes a picture about reqW x reqH and turned upright by its EXIF orientation (phone photos). */
    private Bitmap decodeUpright(File file, int reqW, int reqH) {
        try {
            int degrees = WallpaperOrientation.degrees(file);
            if (WallpaperOrientation.sideways(degrees)) {
                int swap = reqW;
                reqW = reqH;
                reqH = swap;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), opts);
            int sampleSize = 1;
            while ((opts.outWidth / (sampleSize * 2) >= reqW) && (opts.outHeight / (sampleSize * 2) >= reqH)) {
                sampleSize *= 2;
            }
            opts.inJustDecodeBounds = false;
            opts.inSampleSize = Math.max(1, sampleSize);
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            return WallpaperOrientation.apply(BitmapFactory.decodeFile(file.getPath(), opts), degrees);
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public void onBackPressed() {
        if (isPickerOpen) {
            closeWallpaperPicker();
            return;
        }
        setResult(RESULT_OK, new Intent().putExtra("recreate", themeChanged));
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        wallpaperPreview.removeCallbacks(previewTask);
        if (currentPreviewBitmap != null) {
            currentPreviewBitmap.recycle();
            currentPreviewBitmap = null;
        }
        clearThumbnails();
        super.onDestroy();
    }
}
