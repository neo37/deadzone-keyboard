package business.spacecode.obkhod;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

public class MainActivity extends Activity {
    private TextView info;
    private MaskPreview preview;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        int pad = dp(16);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText(getString(R.string.app_name));
        title.setTextSize(26);
        root.addView(title);
        EditText test = new EditText(this);
        test.setHint(L.t("Try the keyboard here", "Проверь клавиатуру здесь"));
        test.setMinLines(2);
        root.addView(test);

        info = new TextView(this);
        info.setTextSize(15);
        info.setPadding(0, dp(8), 0, dp(8));
        root.addView(info);

        preview = new MaskPreview(this);
        root.addView(preview, new LinearLayout.LayoutParams(dp(180), dp(400)));

        root.addView(button(L.t("1. Touchscreen test (grid)", "1. Тест сенсора (сетка)"), v -> startActivity(new Intent(this, TestActivity.class))));
        root.addView(button(L.t("2. Enable the keyboard in Settings", "2. Включить клавиатуру в настройках"),
                v -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))));
        root.addView(button(L.t("3. Switch to this keyboard", "3. Выбрать клавиатуру"),
                v -> getSystemService(InputMethodManager.class).showInputMethodPicker()));

        root.addView(button(L.t("4. Set DeadZone Home as the home screen", "4. Сделать «Рабочий стол-обход» главным экраном"),
                v -> startActivity(new Intent(Settings.ACTION_HOME_SETTINGS))));

        slider(root, L.t("Key height (grid cells of ", "Высота клавиш (клеток сетки по ") + (Mask.realSize(this).y / Mask.ROWS) + " px)", "khn", 2, 8, 5, "");
        slider(root, L.t("Keyboard left edge", "Левый край клавиатуры"), "kbl", 0, 80, 50, L.t("% of width", "% ширины"));
        slider(root, L.t("Keyboard right edge", "Правый край клавиатуры"), "kbr", 20, 100, 100, L.t("% of width", "% ширины"));
        slider(root, L.t("Lift from the bottom", "Подъём клавиатуры от низа"), "lift", 0, 60, 0, L.t("% of height", "% высоты"));
        slider(root, L.t("Keyboard opacity", "Непрозрачность клавиатуры"), "opacity", 15, 100, 60, "%");
        slider(root, L.t("Green outline thickness", "Толщина зелёной обводки"), "edge", 0, 12, 3, " px");
        slider(root, L.t("Label height", "Высота символов"), "symh", 40, 250, 100, "%");
        slider(root, L.t("Label width", "Ширина символов"), "symw", 40, 250, 100, "%");


        root.addView(button(L.t("Reset touch map", "Сбросить карту сенсора"), v -> {
            Mask.clear(this);
            refresh();
        }));

        ScrollView sv = new ScrollView(this);
        sv.setFitsSystemWindows(true);
        sv.addView(root);
        setContentView(sv);
        if (getIntent().getBooleanExtra("showkb", false)) { // для проверки через adb
            test.requestFocus();
            test.postDelayed(() -> getSystemService(InputMethodManager.class).showSoftInput(test, 0), 500);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        Mask m = Mask.load(this);
        if (!m.present) {
            info.setText(L.t("No touch map yet. Run the test: paint the whole grid with your finger, then press Volume −.", "Карты сенсора ещё нет. Сначала пройди тест: закрась пальцем всю сетку, потом нажми громкость −."));
        } else {
            int a = m.aliveCount(), all = Mask.COLS * Mask.ROWS;
            info.setText(L.t("Touch map: " + a + " of " + all + " cells work (", "Карта сенсора: работает " + a + " из " + all + " клеток (") + (100 * a / all)
                    + "%). " + (m.usable() ? L.t("The keyboard avoids the red zones.", "Клавиатура обходит красные зоны.")
                    : L.t("Test not finished (needs ≥25%), so the map is NOT used: the keyboard fills the area set below.", "Тест не закончен (нужно ≥25%), поэтому карта НЕ используется — клавиатура занимает область, заданную ползунками.")));
        }
        preview.mask = m;
        preview.invalidate();
    }

    /** Ползунок настройки; клавиатура подхватывает изменения сразу. */
    private void slider(LinearLayout root, String name, String key, int min, int max, int def, String unit) {
        TextView label = new TextView(this);
        label.setPadding(0, dp(12), 0, 0);
        root.addView(label);
        SeekBar bar = new SeekBar(this);
        bar.setMax(max - min);
        int v = Mask.prefs(this).getInt(key, def);
        bar.setProgress(v - min);
        label.setText(name + ": " + v + unit);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                if (!u) return;
                Mask.prefs(MainActivity.this).edit().putInt(key, p + min).apply();
                label.setText(name + ": " + (p + min) + unit);
            }

            public void onStartTrackingTouch(SeekBar s) {
            }

            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        root.addView(bar);
    }

    private Button button(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    static final class MaskPreview extends View {
        Mask mask;
        final Paint ok = new Paint(), dead = new Paint();

        MaskPreview(Context c) {
            super(c);
            ok.setColor(0xFF2E7D32);
            dead.setColor(0xFFB71C1C);
        }

        @Override
        protected void onDraw(Canvas c) {
            if (mask == null || !mask.present) return;
            float cw = getWidth() / (float) Mask.COLS, ch = getHeight() / (float) Mask.ROWS;
            for (int r = 0; r < Mask.ROWS; r++)
                for (int col = 0; col < Mask.COLS; col++)
                    c.drawRect(col * cw, r * ch, (col + 1) * cw - 1, (r + 1) * ch - 1,
                            mask.ok(col, r) ? ok : dead);
        }
    }
}
