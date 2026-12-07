package business.spacecode.obkhod;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Рабочий стол: все иконки только на правой половине экрана, слева — часы на обоях. */
public class HomeActivity extends Activity {
    static final class App {
        String label, pkg, cls;
    }

    private final List<App> all = new ArrayList<>(), shown = new ArrayList<>();
    private final Map<String, Drawable> icons = new HashMap<>();
    private Adapter adapter;
    private EditText search;
    private TextView searchBtn;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setFitsSystemWindows(true);

        // Левая (мёртвая) половина — только смотреть
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER);
        TextClock time = new TextClock(this);
        time.setFormat24Hour("HH:mm");
        time.setFormat12Hour("HH:mm");
        time.setTextSize(TypedValue.COMPLEX_UNIT_SP, 52);
        time.setTextColor(Color.WHITE);
        time.setShadowLayer(8, 0, 0, Color.BLACK);
        TextClock date = new TextClock(this);
        date.setFormat24Hour("EEEE, d MMMM");
        date.setFormat12Hour("EEEE, d MMMM");
        date.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        date.setTextColor(Color.WHITE);
        date.setShadowLayer(8, 0, 0, Color.BLACK);
        left.addView(time);
        left.addView(date);
        root.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));

        // Правая половина — поиск и сетка иконок
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        search = new EditText(this);
        search.setHint(L.t("Search", "Поиск"));
        search.setSingleLine(true);
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(0xB0FFFFFF);
        search.setBackgroundColor(0x60000000);
        int p = dp(10);
        search.setPadding(p, p, p, p);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void afterTextChanged(Editable s) {
                filter();
            }
        });
        // Поле поиска скрыто: появляется только по кнопке, чтобы клавиатура не выскакивала сама
        searchBtn = new TextView(this);
        searchBtn.setText(L.t("🔍 Search", "🔍 Поиск"));
        searchBtn.setTextColor(Color.WHITE);
        searchBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        searchBtn.setBackgroundColor(0x40000000);
        searchBtn.setPadding(p, p, p, p);
        searchBtn.setOnClickListener(v -> openSearch());
        right.addView(searchBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        search.setVisibility(View.GONE);
        right.addView(search, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        GridView grid = new GridView(this);
        grid.setNumColumns(3);
        grid.setVerticalSpacing(dp(6));
        grid.setPadding(0, dp(8), 0, dp(8));
        grid.setClipToPadding(false);
        adapter = new Adapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((parent, v, pos, id) -> launch(shown.get(pos)));
        grid.setOnItemLongClickListener((parent, v, pos, id) -> {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + shown.get(pos).pkg)));
            return true;
        });
        right.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        root.addView(right, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));

        setContentView(root);
        // Рабочий стол не закрывается кнопкой «назад»: просто сбрасываем поиск
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::closeSearch);
    }

    @Override
    protected void onResume() {
        super.onResume();
        closeSearch();
        load();
    }

    private void openSearch() {
        searchBtn.setVisibility(View.GONE);
        search.setVisibility(View.VISIBLE);
        search.requestFocus();
        getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(search, 0);
    }

    private void closeSearch() {
        getSystemService(android.view.inputmethod.InputMethodManager.class)
                .hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.setText("");
        search.clearFocus();
        search.setVisibility(View.GONE);
        searchBtn.setVisibility(View.VISIBLE);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        closeSearch(); // нажатие «домой» на рабочем столе
    }

    private void load() {
        PackageManager pm = getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        all.clear();
        for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
            if (r.activityInfo.packageName.equals(getPackageName())
                    && r.activityInfo.name.equals(HomeActivity.class.getName())) continue;
            App a = new App();
            a.label = String.valueOf(r.loadLabel(pm));
            a.pkg = r.activityInfo.packageName;
            a.cls = r.activityInfo.name;
            all.add(a);
        }
        Collator col = Collator.getInstance(new Locale("ru"));
        all.sort((x, y) -> col.compare(x.label, y.label));
        filter();
    }

    private void filter() {
        String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for (App a : all) if (q.isEmpty() || a.label.toLowerCase(Locale.ROOT).contains(q)) shown.add(a);
        adapter.notifyDataSetChanged();
    }

    private void launch(App a) {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(a.pkg, a.cls)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(i);
        } catch (Exception ignored) {
        }
    }

    private Drawable icon(App a) {
        String key = a.pkg + "/" + a.cls;
        Drawable d = icons.get(key);
        if (d == null) {
            try {
                d = getPackageManager().getActivityIcon(new android.content.ComponentName(a.pkg, a.cls));
            } catch (Exception e) {
                d = getPackageManager().getDefaultActivityIcon();
            }
            icons.put(key, d);
        }
        return d;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private final class Adapter extends BaseAdapter {
        public int getCount() {
            return shown.size();
        }

        public Object getItem(int i) {
            return shown.get(i);
        }

        public long getItemId(int i) {
            return i;
        }

        public View getView(int i, View v, ViewGroup parent) {
            LinearLayout cell;
            if (v == null) {
                cell = new LinearLayout(HomeActivity.this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(dp(4), dp(8), dp(4), dp(8));
                ImageView img = new ImageView(HomeActivity.this);
                cell.addView(img, new LinearLayout.LayoutParams(dp(56), dp(56)));
                TextView t = new TextView(HomeActivity.this);
                t.setTextColor(Color.WHITE);
                t.setShadowLayer(6, 0, 0, Color.BLACK);
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                t.setGravity(Gravity.CENTER_HORIZONTAL);
                t.setMaxLines(2);
                t.setPadding(0, dp(4), 0, 0);
                cell.addView(t);
            } else cell = (LinearLayout) v;
            App a = shown.get(i);
            ((ImageView) cell.getChildAt(0)).setImageDrawable(icon(a));
            ((TextView) cell.getChildAt(1)).setText(a.label);
            return cell;
        }
    }
}
