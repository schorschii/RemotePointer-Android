package systems.sieber.remotespotlight;

import android.content.Context;
import android.text.Editable;
import android.text.InputType;
import android.util.AttributeSet;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

public class InputView extends View {

    public InputView(Context context) {
        super(context);
        commonInit();
    }
    public InputView(Context context, AttributeSet attrs) {
        super(context, attrs);
        commonInit();
    }
    private void commonInit() {
        setFocusableInTouchMode(true);
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        BaseInputConnection fic = new BaseInputConnection(this, false) {
            // Some keyboards (e.g. Samsung) send backspace as deleteSurroundingText()
            // instead of a KEYCODE_DEL key event. Since this connection holds no text,
            // the default implementation would silently do nothing.
            // Other keyboards (e.g. SwiftKey) track their own idea of the text and may
            // request deleting multiple chars at once (e.g. reverting autocorrect), which
            // must not be forwarded 1:1 since the remote text is unknown to the IME.
            // Therefore, treat every call as (at most) a single key press.
            @Override
            public boolean deleteSurroundingText(int beforeLength, int afterLength) {
                Editable editable = getEditable();
                if(editable != null && editable.length() > 0) {
                    // text is still in our local (composing) buffer and not yet sent
                    return super.deleteSurroundingText(beforeLength, afterLength);
                }
                if(beforeLength > 0) sendDelKey(KeyEvent.KEYCODE_DEL);
                if(afterLength > 0) sendDelKey(KeyEvent.KEYCODE_FORWARD_DEL);
                return true;
            }
            @Override
            public boolean deleteSurroundingTextInCodePoints(int beforeLength, int afterLength) {
                return deleteSurroundingText(beforeLength, afterLength);
            }
            private void sendDelKey(int keyCode) {
                sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
                sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, keyCode));
            }
        };
        outAttrs.actionLabel = null;
        outAttrs.inputType = InputType.TYPE_NULL;
        outAttrs.imeOptions = EditorInfo.IME_ACTION_NEXT;
        return fic;
    }

    @Override
    public boolean onCheckIsTextEditor() {
        return true;
    }

}
