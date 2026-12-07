package business.spacecode.obkhod;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Point;
import android.os.Bundle;
import android.util.SparseArray;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

/** Полноэкранная сетка: проводишь пальцем — клетки, где сенсор отозвался, становятся зелёными. */
public class TestActivity extends Activity {
    private TestView view;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        getWindow().setAttributes(lp);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        view = new TestView(this);
        setContentView(view);
        hideBars();
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::saveAndFinish);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideBars();
    }

    private void hideBars() {
        WindowInsetsController c = getWindow().getInsetsController();
        if (c == null) return;
        c.hide(WindowInsets.Type.systemBars());
        c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }

    private void saveAndFinish() {
        view.save();
        Toast.makeText(this, L.t("Touch map saved", "Карта сохранена"), Toast.LENGTH_SHORT).show();
        finish();
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_VOLUME_DOWN) {
            saveAndFinish();
            return true;
        }
        if (code == KeyEvent.KEYCODE_VOLUME_UP) {
            view.reset();
            return true;
        }
        return super.onKeyDown(code, e);
    }

    static final class TestView extends View {
        final boolean[] alive = new boolean[Mask.COLS * Mask.ROWS];
        final Point screen;
        final float cw, ch;
        final Paint ok = new Paint(), dead = new Paint(), line = new Paint(), text = new Paint(), box = new Paint();
        final SparseArray<float[]> last = new SparseArray<>();
        final int[] loc = new int[2];

        TestView(Context c) {
            super(c);
            screen = Mask.realSize(c);
            cw = screen.x / (float) Mask.COLS;
            ch = screen.y / (float) Mask.ROWS;
            ok.setColor(0xFF2E7D32);
            dead.setColor(0xFF6A1010);
            line.setColor(0xFF000000);
            line.setStrokeWidth(2);
            text.setColor(Color.WHITE);
            text.setTextSize(screen.x / 26f);
            text.setTextAlign(Paint.Align.CENTER);
            text.setAntiAlias(true);
            box.setColor(0xB0000000);
        }

        void reset() {
            java.util.Arrays.fill(alive, false);
            invalidate();
        }

        void save() {
            Mask m = new Mask();
            System.arraycopy(alive, 0, m.alive, 0, alive.length);
            m.w = screen.x;
            m.h = screen.y;
            m.save(getContext());
        }

        private void mark(float x, float y) {
            int c = (int) (x / cw), r = (int) (y / ch);
            if (c >= 0 && c < Mask.COLS && r >= 0 && r < Mask.ROWS) alive[r * Mask.COLS + c] = true;
        }

        /** Заполняем промежуток между соседними точками одного пальца, но только короткий:
         *  длинный скачок может означать, что палец прошёл через мёртвую зону. */
        private void segment(int id, float x, float y) {
            float[] p = last.get(id);
            if (p != null) {
                float dx = x - p[0], dy = y - p[1];
                float d = (float) Math.hypot(dx, dy);
                if (d < 1.6f * Math.min(cw, ch)) {
                    int steps = (int) (d / (Math.min(cw, ch) / 3)) + 1;
                    for (int i = 1; i < steps; i++) mark(p[0] + dx * i / steps, p[1] + dy * i / steps);
                }
            }
            mark(x, y);
            last.put(id, new float[]{x, y});
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float ox = e.getRawX() - e.getX(), oy = e.getRawY() - e.getY();
            int act = e.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_POINTER_DOWN)
                last.remove(e.getPointerId(e.getActionIndex()));
            for (int i = 0; i < e.getPointerCount(); i++) {
                int id = e.getPointerId(i);
                for (int h = 0; h < e.getHistorySize(); h++)
                    segment(id, e.getHistoricalX(i, h) + ox, e.getHistoricalY(i, h) + oy);
                segment(id, e.getX(i) + ox, e.getY(i) + oy);
            }
            if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) last.clear();
            else if (act == MotionEvent.ACTION_POINTER_UP) last.remove(e.getPointerId(e.getActionIndex()));
            invalidate();
            return true;
        }

        @Override
        protected void onDraw(Canvas c) {
            getLocationOnScreen(loc);
            c.translate(-loc[0], -loc[1]);
            int n = 0;
            for (int r = 0; r < Mask.ROWS; r++)
                for (int col = 0; col < Mask.COLS; col++) {
                    boolean a = alive[r * Mask.COLS + col];
                    if (a) n++;
                    c.drawRect(col * cw, r * ch, (col + 1) * cw, (r + 1) * ch, a ? ok : dead);
                }
            for (int col = 1; col < Mask.COLS; col++) c.drawLine(col * cw, 0, col * cw, screen.y, line);
            for (int r = 1; r < Mask.ROWS; r++) c.drawLine(0, r * ch, screen.x, r * ch, line);

            String[] msg = {
                    L.t("Paint ALL cells with your finger", "Закрась пальцем ВСЕ клетки"),
                    L.t("Red = touch not detected", "Красная = сенсор не отозвался"),
                    L.t("Use short taps near the edges", "Края — короткими тапами"),
                    L.t("Volume − : save and exit", "Громкость − : сохранить и выйти"),
                    L.t("Volume + : start over", "Громкость + : начать заново"),
                    n + " / " + alive.length + " (" + (100 * n / alive.length) + "%)"};
            float lh = text.getTextSize() * 1.35f, top = screen.y * 0.40f;
            c.drawRect(0, top - lh, screen.x, top + lh * (msg.length - 0.5f), box);
            for (int i = 0; i < msg.length; i++) c.drawText(msg[i], screen.x / 2f, top + i * lh, text);
        }
    }
}
