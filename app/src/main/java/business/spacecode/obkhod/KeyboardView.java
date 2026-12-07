package business.spacecode.obkhod;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.util.SparseArray;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowMetrics;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Клавиатура, раскладывающая клавиши только по живым клеткам сенсора.
 * Все расчёты ведутся в экранных координатах той же сетки, что и в тесте.
 * Ряды клавиш кладутся снизу вверх; полоса, где мало живых столбцов, пропускается.
 * Внутри ряда клавиши делят между собой только живые столбцы.
 */
public class KeyboardView extends View {
    static final int SHIFT = -1, DEL = -2, ENTER = -3, LANG = -4, SYM = -5,
            SELALL = -6, COPY = -7, CUT = -8, PASTE = -9, LEFT = -10, RIGHT = -11;
    /** Минимальная ширина клавиши в клетках сетки. */
    static final float MIN_KEY_CELLS = 1.6f;

    static final class Key {
        final String label;
        final int code;
        final float weight;
        final List<RectF> rects = new ArrayList<>(); // экранные координаты

        Key(String label, int code, float weight) {
            this.label = label;
            this.code = code;
            this.weight = weight;
        }
    }

    private final ObkhodIme ime;
    /** Ярко-зелёный для символов и контуров клавиш. */
    static final int NEON = 0xFF39FF14;
    private final Paint edgeP = new Paint();
    private final Paint keyP = new Paint(), specP = new Paint(), downP = new Paint(), onP = new Paint(),
            bgP = new Paint(), deadP = new Paint(), txt = new Paint(), small = new Paint();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SparseArray<Key> pressed = new SparseArray<>();
    private final int[] loc = new int[2];

    private Mask mask = new Mask();
    private int keyCells = 3;
    private float edgeW = 3, symH = 1, symW = 1;
    /** Положение клавиатуры: столбцы сетки [colFrom, colTo) и подъём от низа в долях экрана. */
    private int colFrom = Mask.COLS / 2, colTo = Mask.COLS;
    private float lift;
    private Key repeatKey;
    private EditorInfo ei = new EditorInfo();
    private boolean ru = true;
    private int mode = 0;            // 0 буквы, 1 символы
    private int shift = 0;           // 0 выкл, 1 одна буква, 2 капслок
    private long lastShiftTap, langDownAt;
    private int corrections;

    private int screenW, screenH, screenBottom = -1;
    private float cellW, cellH, kbTop;
    private final List<Key[]> rows = new ArrayList<>();
    private final List<float[]> bands = new ArrayList<>(); // {top, bottom} экранные

    private final Runnable repeatDel = new Runnable() {
        @Override
        public void run() {
            if (repeatKey != null) fire(repeatKey);
            handler.postDelayed(this, 55);
        }
    };

    public KeyboardView(ObkhodIme ime) {
        super(ime);
        this.ime = ime;
        bgP.setColor(0xFF1B1B1F);
        deadP.setColor(0xFF0B0B0C);
        keyP.setColor(0xFF3C3C44);
        specP.setColor(0xFF2A2A30);
        downP.setColor(0xFF6A6A80);
        onP.setColor(0xFF2F6FB5);
        for (Paint p : new Paint[]{keyP, specP, downP, onP}) p.setAntiAlias(true);
        txt.setColor(NEON);
        edgeP.setColor(NEON);
        edgeP.setStyle(Paint.Style.STROKE);
        edgeP.setAntiAlias(true);
        txt.setAntiAlias(true);
        txt.setTextAlign(Paint.Align.CENTER);
        small.set(txt);
    }

    void start(EditorInfo info) {
        ei = info != null ? info : new EditorInfo();
        mask = Mask.load(getContext());
        ru = Mask.prefs(getContext()).getBoolean("ru", L.RU);
        readPrefs();
        int cls = ei.inputType & InputType.TYPE_MASK_CLASS;
        mode = (cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE
                || cls == InputType.TYPE_CLASS_DATETIME) ? 1 : 0;
        shift = 0;
        autoCaps();
        corrections = 0;
        pressed.clear();
        handler.removeCallbacks(repeatDel);
        requestLayout();
        invalidate();
    }

    private void readPrefs() {
        android.content.SharedPreferences p = Mask.prefs(getContext());
        keyCells = p.getInt("khn", 5);
        colFrom = Math.round(p.getInt("kbl", 50) * Mask.COLS / 100f);
        colTo = Math.round(p.getInt("kbr", 100) * Mask.COLS / 100f);
        colFrom = Math.max(0, Math.min(colFrom, Mask.COLS - 4));
        colTo = Math.max(colFrom + 4, Math.min(colTo, Mask.COLS));
        lift = p.getInt("lift", 0) / 100f;
        applyOpacity(p.getInt("opacity", 60));
        edgeW = p.getInt("edge", 3);
        symH = p.getInt("symh", 100) / 100f;
        symW = p.getInt("symw", 100) / 100f;
    }

    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener prefListener = (p, key) -> {
        if ("mask".equals(key)) mask = Mask.load(getContext());
        readPrefs();
        requestLayout();
        invalidate();
    };

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Mask.prefs(getContext()).registerOnSharedPreferenceChangeListener(prefListener);
    }

    @Override
    protected void onDetachedFromWindow() {
        Mask.prefs(getContext()).unregisterOnSharedPreferenceChangeListener(prefListener);
        handler.removeCallbacks(repeatDel);
        super.onDetachedFromWindow();
    }

    /** Непрозрачность клавиатуры в процентах: фон полосы прозрачнее клавиш, текст всегда чёткий. */
    private void applyOpacity(int pct) {
        int a = Math.max(15, Math.min(100, pct)) * 255 / 100;
        bgP.setColor(0x1B1B1F | ((a / 2) << 24));
        keyP.setColor(0x3C3C44 | (a << 24));
        specP.setColor(0x2A2A30 | (a << 24));
        downP.setColor(0xFF6A6A80);
        onP.setColor(0x2F6FB5 | (Math.max(a, 200) << 24));
        txt.setShadowLayer(4, 0, 0, 0xFF000000);
        small.setShadowLayer(4, 0, 0, 0xFF000000);
    }

    /** Область, куда клавиатура принимает касания (координаты окна). Остальное уходит в приложение. */
    void touchRegion(android.graphics.Region out) {
        int[] win = new int[2];
        getLocationInWindow(win);
        getLocationOnScreen(loc);
        int dx = loc[0] - win[0], dy = loc[1] - win[1];
        out.setEmpty();
        for (Key[] r : rows)
            for (Key k : r)
                for (RectF f : k.rects)
                    out.union(new android.graphics.Rect((int) f.left - dx, (int) f.top - dy,
                            (int) Math.ceil(f.right) - dx, (int) Math.ceil(f.bottom) - dy));
    }

    // ---------- раскладки ----------

    private static Key[] chars(String s) {
        Key[] k = new Key[s.codePointCount(0, s.length())];
        int i = 0;
        for (int off = 0; off < s.length(); ) {
            int cp = s.codePointAt(off);
            k[i++] = new Key(new String(Character.toChars(cp)), cp, 1);
            off += Character.charCount(cp);
        }
        return k;
    }

    private static Key[] row(Object... parts) {
        List<Key> l = new ArrayList<>();
        for (Object o : parts) {
            if (o instanceof Key) l.add((Key) o);
            else for (Key k : (Key[]) o) l.add(k);
        }
        return l.toArray(new Key[0]);
    }

    private Key[] bottomRow() {
        return row(new Key(mode == 0 ? "?123" : (ru ? "АБВ" : "ABC"), SYM, 1.4f),
                new Key(ru ? "RU" : "EN", LANG, 1.1f),
                new Key(",", ',', 1),
                new Key(ru ? "пробел" : "space", ' ', 4),
                new Key(".", '.', 1),
                new Key("⏎", ENTER, 1.5f));
    }

    private Key[] editRow() {
        return row(new Key(L.t("All", "Всё"), SELALL, 1), new Key(L.t("Copy", "Копир"), COPY, 1), new Key(L.t("Cut", "Вырез"), CUT, 1),
                new Key(L.t("Paste", "Встав"), PASTE, 1), new Key("◀", LEFT, 1), new Key("▶", RIGHT, 1));
    }

    private Key[][] definition() {
        Key sh = new Key("⇧", SHIFT, 1.4f), del = new Key("⌫", DEL, 1.4f);
        if (mode == 1) return new Key[][]{
                editRow(),
                chars("1234567890"),
                chars("@#₽_&-+()/"),
                row(chars("%=*\"':;!?"), del),
                bottomRow()};
        if (ru) return new Key[][]{
                editRow(),
                chars("йцукенгшщзхъ"),
                chars("фывапролджэ"),
                row(sh, chars("ячсмитьбюё"), del),
                bottomRow()};
        return new Key[][]{
                editRow(),
                chars("qwertyuiop"),
                chars("asdfghjkl"),
                row(sh, chars("zxcvbnm"), del),
                bottomRow()};
    }

    // ---------- раскладка по живым клеткам ----------

    private int[] usableCols(int top, int bottom, boolean ignoreMask) {
        int[] tmp = new int[Mask.COLS];
        int n = 0;
        for (int c = colFrom; c < colTo; c++) {
            boolean ok = true;
            if (!ignoreMask) for (int r = top; r < bottom && ok; r++) ok = mask.ok(c, r);
            if (ok) tmp[n++] = c;
        }
        int[] res = new int[n];
        System.arraycopy(tmp, 0, res, 0, n);
        return res;
    }

    private int estimateBottom() {
        WindowManager wm = getContext().getSystemService(WindowManager.class);
        WindowMetrics m = wm.getMaximumWindowMetrics();
        int nav = m.getWindowInsets().getInsets(WindowInsets.Type.navigationBars()).bottom;
        return m.getBounds().height() - nav;
    }

    private void computeLayout() {
        Point p = Mask.realSize(getContext());
        screenW = p.x;
        screenH = p.y;
        boolean useMask = mask.usable() && mask.w == screenW && mask.h == screenH;
        cellW = screenW / (float) Mask.COLS;
        cellH = screenH / (float) Mask.ROWS;
        if (screenBottom < 0) screenBottom = estimateBottom();

        rows.clear();
        bands.clear();
        Key[][] def = definition();
        int b = (int) Math.floor((screenBottom - lift * screenH) / cellH + 1e-3);
        int minTop = 1;
        for (int i = def.length - 1; i >= 0; i--) {
            Key[] keys = def[i];
            // в узком режиме клавиши узкие (меньше клетки), зато высокие
            int range = colTo - colFrom;
            int need = Math.min(range, (int) Math.ceil(keys.length * (range < 20 ? 0.9f : MIN_KEY_CELLS)));
            int chosenB = -1, bestB = b, bestN = -1;
            int[] cols = null;
            for (int bb = b; bb - keyCells >= minTop; bb--) {
                int[] c = usableCols(bb - keyCells, bb, !useMask);
                if (c.length >= need) {
                    chosenB = bb;
                    cols = c;
                    break;
                }
                if (c.length > bestN) {
                    bestN = c.length;
                    bestB = bb;
                }
            }
            if (cols == null) { // нигде нет места — берём лучшую полосу
                chosenB = bestB;
                cols = usableCols(chosenB - keyCells, chosenB, !useMask);
                if (cols.length < keys.length) cols = usableCols(chosenB - keyCells, chosenB, true);
            }
            int top = chosenB - keyCells;
            placeRow(keys, cols, top * cellH, chosenB * cellH);
            rows.add(0, keys);
            bands.add(0, new float[]{top * cellH, chosenB * cellH});
            b = top;
        }
        kbTop = bands.get(0)[0];
    }

    private void placeRow(Key[] keys, int[] cols, float y0, float y1) {
        float total = 0;
        for (Key k : keys) total += k.weight;
        float acc = 0;
        for (Key k : keys) {
            k.rects.clear();
            float s = acc / total * cols.length, e = (acc + k.weight) / total * cols.length;
            acc += k.weight;
            int from = (int) Math.floor(s), to = (int) Math.ceil(e - 1e-4);
            RectF cur = null;
            for (int u = from; u < to && u < cols.length; u++) {
                float a = Math.max(s, u) - u, z = Math.min(e, u + 1) - u;
                float x0 = (cols[u] + a) * cellW, x1 = (cols[u] + z) * cellW;
                if (cur != null && u > 0 && cols[u] == cols[u - 1] + 1) cur.right = x1;
                else {
                    cur = new RectF(x0, y0, x1, y1);
                    k.rects.add(cur);
                }
            }
        }
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        computeLayout();
        int h = (int) Math.ceil(screenBottom - kbTop);
        setMeasuredDimension(MeasureSpec.getSize(wSpec), h);
    }

    // ---------- отрисовка ----------

    @Override
    protected void onDraw(Canvas c) {
        getLocationOnScreen(loc);
        int realBottom = loc[1] + getHeight();
        if (Math.abs(realBottom - screenBottom) > 1 && corrections < 4 && getHeight() > 0) {
            corrections++;
            screenBottom = realBottom;
            post(this::requestLayout);
        }
        c.translate(-loc[0], -loc[1]);
        float pad = Math.min(cellW, cellH) * 0.12f, rad = pad * 2;
        for (int i = 0; i < rows.size(); i++) {
            float[] band = bands.get(i);
            float left = screenW, right = 0;
            for (Key k : rows.get(i)) for (RectF r : k.rects) { left = Math.min(left, r.left); right = Math.max(right, r.right); }
            c.drawRect(left, band[0], right, band[1], bgP);
            for (Key k : rows.get(i)) {
                if (k.rects.isEmpty()) continue;
                boolean down = isDown(k);
                boolean special = k.code < 0 || k.code == ' ';
                Paint bg = down ? downP : (k.code == SHIFT && shift > 0) ? onP : special ? specP : keyP;
                RectF widest = k.rects.get(0);
                for (RectF r : k.rects) {
                    c.drawRoundRect(r.left + pad, r.top + pad, r.right - pad, r.bottom - pad, rad, rad, bg);
                    float ew = down ? Math.max(edgeW * 2, 4) : edgeW;
                    if (ew > 0) {
                        edgeP.setStrokeWidth(ew);
                        c.drawRoundRect(r.left + pad, r.top + pad, r.right - pad, r.bottom - pad, rad, rad, edgeP);
                    }
                    if (r.width() > widest.width()) widest = r;
                }
                String label = label(k);
                float bandH = band[1] - band[0], kw = widest.width() - 2 * pad;
                Paint tp = label.length() > 1 ? small : txt;
                // высота символа задаётся размером шрифта, ширина — растяжкой по X
                float base = label.length() > 1 ? bandH * 0.28f : bandH * 0.42f;
                tp.setTextSize(Math.min(base * symH, bandH * 0.9f));
                tp.setTextScaleX(symW / symH);
                float tw = tp.measureText(label);
                if (tw > kw * 0.95f && tw > 0) tp.setTextScaleX(tp.getTextScaleX() * kw * 0.95f / tw);
                float ty = widest.centerY() - (tp.descent() + tp.ascent()) / 2;
                c.drawText(label, widest.centerX(), ty, tp);
            }
        }
    }

    private String label(Key k) {
        if (k.code == SHIFT) return shift == 2 ? "⇪" : "⇧";
        if (k.code > 0 && shift > 0 && mode == 0) return k.label.toUpperCase();
        return k.label;
    }

    private boolean isDown(Key k) {
        for (int i = 0; i < pressed.size(); i++) if (pressed.valueAt(i) == k) return true;
        return false;
    }

    // ---------- касания ----------

    private Key find(float x, float y) {
        int best = 0;
        float bestD = Float.MAX_VALUE;
        for (int i = 0; i < bands.size(); i++) {
            float[] b = bands.get(i);
            float d = y < b[0] ? b[0] - y : y > b[1] ? y - b[1] : 0;
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        if (rows.isEmpty()) return null;
        Key res = null;
        bestD = Float.MAX_VALUE;
        for (Key k : rows.get(best))
            for (RectF r : k.rects) {
                float d = x < r.left ? r.left - x : x > r.right ? x - r.right : 0;
                if (d < bestD) {
                    bestD = d;
                    res = k;
                }
            }
        return res;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int act = e.getActionMasked(), idx = e.getActionIndex(), id = e.getPointerId(idx);
        switch (act) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                Key k = find(e.getRawX(idx), e.getRawY(idx));
                if (k == null) break;
                pressed.put(id, k);
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                if (k.code == DEL || k.code == LEFT || k.code == RIGHT) {
                    fire(k);
                    repeatKey = k;
                    handler.removeCallbacks(repeatDel);
                    handler.postDelayed(repeatDel, 400);
                } else if (k.code == LANG) langDownAt = SystemClock.uptimeMillis();
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                Key k = pressed.get(id);
                pressed.remove(id);
                if (k == null) break;
                if (k.code == LEFT || k.code == RIGHT) handler.removeCallbacks(repeatDel);
                else if (k.code == DEL) {
                    handler.removeCallbacks(repeatDel);
                    try {
                        autoCaps();
                    } catch (RuntimeException ignored) {
                    }
                }
                else fire(k);
                break;
            }
            case MotionEvent.ACTION_CANCEL:
                pressed.clear();
                handler.removeCallbacks(repeatDel);
                break;
        }
        invalidate();
        return true;
    }

    // ---------- ввод ----------

    private void autoCaps() {
        if (mode != 0 || shift == 2) return;
        InputConnection ic = ime.getCurrentInputConnection();
        if (ic == null || (ei.inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return;
        shift = ic.getCursorCapsMode(ei.inputType) != 0 ? 1 : 0;
    }

    private void fire(Key k) {
        try {
            fireUnsafe(k);
        } catch (RuntimeException e) {
            android.util.Log.e("Obkhod", "key " + k.label, e);
        }
        invalidate();
    }

    private void fireUnsafe(Key k) {
        InputConnection ic = ime.getCurrentInputConnection();
        switch (k.code) {
            case SHIFT: {
                long now = SystemClock.uptimeMillis();
                if (shift == 0) shift = 1;
                else if (shift == 1 && now - lastShiftTap < 400) shift = 2;
                else shift = 0;
                lastShiftTap = now;
                break;
            }
            case SYM:
                mode ^= 1;
                shift = 0;
                autoCaps();
                requestLayout();
                break;
            case LANG:
                if (SystemClock.uptimeMillis() - langDownAt > 500) {
                    InputMethodManager imm = getContext().getSystemService(InputMethodManager.class);
                    imm.showInputMethodPicker();
                } else {
                    ru = !ru;
                    Mask.prefs(getContext()).edit().putBoolean("ru", ru).apply();
                    requestLayout();
                }
                break;
            case ENTER: {
                if (ic == null) break;
                int action = ei.imeOptions & EditorInfo.IME_MASK_ACTION;
                if ((ei.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0
                        && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED)
                    ic.performEditorAction(action);
                else ime.sendKeyChar('\n');
                break;
            }
            case SELALL:
                if (ic != null) ic.performContextMenuAction(android.R.id.selectAll);
                break;
            case COPY:
                if (ic != null) ic.performContextMenuAction(android.R.id.copy);
                break;
            case CUT:
                if (ic != null) ic.performContextMenuAction(android.R.id.cut);
                break;
            case PASTE:
                if (ic != null) ic.performContextMenuAction(android.R.id.paste);
                break;
            case LEFT:
                ime.sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT);
                break;
            case RIGHT:
                ime.sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_RIGHT);
                break;
            case DEL:
                ime.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
                if (shift != 2) shift = 0; // заглавную проверим, когда отпустят ⌫
                break;
            default: {
                if (ic == null) break;
                String s = new String(Character.toChars(k.code));
                if (shift > 0 && mode == 0) s = s.toUpperCase();
                ic.commitText(s, 1);
                if (shift == 1) shift = 0;
                if (k.code == ' ' || k.code == '.' || k.code == '!' || k.code == '?') autoCaps();
            }
        }
        invalidate();
    }
}
