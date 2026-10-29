package com.gathin.tvhome;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SoundEffectConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Phase 3: Remote-friendly Customize screen.
 * Each row changes with Left/Right:
 * - App name position (Above dock / Below tile)
 * - Top-button size (Small / Large)
 * - Dock background opacity (20%, 50%, 75%, 95%)
 * - Glass tint colour (Neutral, Teal, Blue, Purple, Gold)
 * - Highlight style (Glass Slab, Thin Rim, Halo Glow)
 * - Clock (12-hour, 24-hour)
 * - Greeting (On, Off)
 * - Wallpaper (None / Wallpapers in /sdcard/Wallpapers/)
 * - Theme Preset (Custom / Aurora / Cinematic / Dussehra / Glass / Ruska / Scenes / etc.)
 * - Arrange Apps (Press OK to start arranging)
 */
public class CustomizeActivity extends Activity {

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    private SharedPreferences prefs;
    private LinearLayout rowsContainer;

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

        // 8. Wallpaper (scan /sdcard/Wallpapers/)
        List<String> wpLabels = new ArrayList<>();
        List<String> wpValues = new ArrayList<>();
        wpLabels.add("None (Pitch Black)");
        wpValues.add("none");

        File wpDir = new File("/sdcard/Wallpapers");
        if (wpDir.exists() && wpDir.isDirectory()) {
            File[] files = wpDir.listFiles((dir, name) -> name.toLowerCase().endsWith(".jpg") || name.toLowerCase().endsWith(".png"));
            if (files != null) {
                Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                for (File f : files) {
                    wpLabels.add(f.getName());
                    wpValues.add(f.getName());
                }
            }
        }
        rows.add(new RowSpec("wallpaper", "Wallpaper",
                wpLabels.toArray(new String[0]),
                wpValues.toArray(new String[0])));

        // 9. Theme Presets (from themes folder on TV)
        rows.add(new RowSpec("theme_preset", "Theme Preset",
                new String[]{"Current / Custom", "aurora", "cinematic", "default", "dussehra", "glass", "nature-calm", "retro", "ruska", "scenes", "six-columns", "sweden"},
                new String[]{"none", "aurora", "cinematic", "default", "dussehra", "glass", "nature-calm", "retro", "ruska", "scenes", "six-columns", "sweden"}));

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
            final int rowIndex = i;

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
                } else if ((keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) && spec.isAction) {
                    // Start arrange apps mode in MainActivity
                    setResult(RESULT_OK, new Intent().putExtra("action", "arrange"));
                    finish();
                    return true;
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
        } else {
            spec.valueView.setText("\u25C0  " + spec.displayNames[spec.currentIndex] + "  \u25B6");
        }
    }

    private void saveAndApply(RowSpec spec) {
        String val = spec.values[spec.currentIndex];
        prefs.edit().putString(spec.key, val).apply();

        // If theme preset selected, apply corresponding wallpaper and glass tint
        if ("theme_preset".equals(spec.key) && !"none".equals(val)) {
            applyPresetTheme(val);
        }
    }

    private void applyPresetTheme(String theme) {
        String wp = "none";
        int tint = 16777215; // neutral
        switch (theme) {
            case "aurora":
                wp = "aurora.jpg";
                tint = 65535; // teal
                break;
            case "cinematic":
                wp = "cinematic.jpg";
                tint = 16777215;
                break;
            case "glass":
                wp = "glass.jpg";
                tint = 689407; // blue
                break;
            case "ruska":
                wp = "ruska.jpg";
                tint = 16766474; // amber/gold
                break;
            case "dussehra":
                wp = "dussehra.jpg";
                tint = 16766474;
                break;
            case "scenes":
                wp = "01-dusk-peaks.jpg";
                tint = 11489758; // purple
                break;
        }
        prefs.edit().putString("wallpaper", wp).putString("glass_tint", String.valueOf(tint)).apply();
        // Update specs
        for (RowSpec r : rows) {
            if ("wallpaper".equals(r.key)) {
                for (int i = 0; i < r.values.length; i++) {
                    if (r.values[i].equalsIgnoreCase(wp)) {
                        r.currentIndex = i;
                        updateValueText(r);
                        break;
                    }
                }
            } else if ("glass_tint".equals(r.key)) {
                for (int i = 0; i < r.values.length; i++) {
                    if (r.values[i].equals(String.valueOf(tint))) {
                        r.currentIndex = i;
                        updateValueText(r);
                        break;
                    }
                }
            }
        }
    }

    @Override
    public void onBackPressed() {
        setResult(RESULT_OK);
        super.onBackPressed();
    }
}

