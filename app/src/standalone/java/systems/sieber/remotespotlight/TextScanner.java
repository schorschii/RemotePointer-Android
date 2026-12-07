package systems.sieber.remotespotlight;

import android.widget.FrameLayout;

import androidx.appcompat.app.AppCompatActivity;

/**
 * Text recognition is not available in the standalone (FOSS) build,
 * because ML Kit is proprietary. The scan mode switch is hidden.
 */
class TextScanner {

    TextScanner(AppCompatActivity activity, FrameLayout container, TextOverlayView overlay) { }

    static boolean isAvailable() {
        return false;
    }

    void start() { }

    void stop() { }

    void close() { }

}
