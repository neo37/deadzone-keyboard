package business.spacecode.obkhod;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.view.Display;

import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/** Карта сенсора: какие клетки экрана отзываются на касание. Координаты — физический экран в портрете. */
final class Mask {
    static final int COLS = 27, ROWS = 60;
    static final String PREFS = "obkhod";

    boolean present;
    boolean[] alive = new boolean[COLS * ROWS];
    int w, h;

    boolean ok(int col, int row) {
        if (!present) return true;
        if (col < 0 || col >= COLS || row < 0 || row >= ROWS) return false;
        return alive[row * COLS + col];
    }

    /** Карта годится только если тест действительно пройден (иначе почти всё «мёртвое»). */
    boolean usable() {
        return present && aliveCount() * 4 >= COLS * ROWS;
    }

    int aliveCount() {
        int n = 0;
        for (boolean b : alive) if (b) n++;
        return n;
    }

    static Point realSize(Context c) {
        DisplayManager dm = c.getSystemService(DisplayManager.class);
        Display d = dm.getDisplay(Display.DEFAULT_DISPLAY);
        Point p = new Point();
        d.getRealSize(p);
        return p;
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static Mask load(Context c) {
        Mask m = new Mask();
        SharedPreferences p = prefs(c);
        String s = p.getString("mask", null);
        if (s != null && s.length() == COLS * ROWS) {
            for (int i = 0; i < s.length(); i++) m.alive[i] = s.charAt(i) == '1';
            m.w = p.getInt("mw", 0);
            m.h = p.getInt("mh", 0);
            m.present = true;
        }
        return m;
    }

    void save(Context c) {
        StringBuilder sb = new StringBuilder();
        for (boolean b : alive) sb.append(b ? '1' : '0');
        prefs(c).edit().putString("mask", sb.toString()).putInt("mw", w).putInt("mh", h).apply();
        present = true;
        // Текстовая копия для `adb shell run-as business.spacecode.obkhod cat files/mask.txt`
        try (FileOutputStream f = c.openFileOutput("mask.txt", Context.MODE_PRIVATE)) {
            f.write(toAscii().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
    }

    static void clear(Context c) {
        prefs(c).edit().remove("mask").apply();
    }

    String toAscii() {
        StringBuilder sb = new StringBuilder();
        sb.append("screen ").append(w).append('x').append(h).append(" grid ").append(COLS).append('x').append(ROWS)
                .append(" alive ").append(aliveCount()).append('/').append(COLS * ROWS).append('\n');
        for (int r = 0; r < ROWS; r++) {
            sb.append(String.format("%2d ", r));
            for (int col = 0; col < COLS; col++) sb.append(alive[r * COLS + col] ? '#' : '.');
            sb.append('\n');
        }
        return sb.toString();
    }
}
