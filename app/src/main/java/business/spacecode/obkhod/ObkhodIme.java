package business.spacecode.obkhod;

import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.ColorDrawable;
import android.inputmethodservice.InputMethodService;
import android.view.View;
import android.view.Window;
import android.view.inputmethod.EditorInfo;

public class ObkhodIme extends InputMethodService {
    private KeyboardView kv;

    @Override
    public View onCreateInputView() {
        Window w = getWindow().getWindow();
        if (w != null) {
            w.setFormat(PixelFormat.TRANSLUCENT);
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        kv = new KeyboardView(this);
        return kv;
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (kv != null) kv.start(info);
    }

    @Override
    public boolean onEvaluateFullscreenMode() {
        return false;
    }

    /** Клавиатура полупрозрачная и лежит поверх приложения: приложение не сжимается,
     *  касания принимаются только на клавишах. */
    @Override
    public void onComputeInsets(Insets out) {
        super.onComputeInsets(out);
        if (kv == null || !kv.isShown()) return;
        out.contentTopInsets += kv.getHeight();
        out.visibleTopInsets += kv.getHeight();
        kv.touchRegion(out.touchableRegion);
        out.touchableInsets = Insets.TOUCHABLE_INSETS_REGION;
    }
}
