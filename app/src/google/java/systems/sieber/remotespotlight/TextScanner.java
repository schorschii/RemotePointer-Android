package systems.sieber.remotespotlight;

import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.mlkit.vision.MlKitAnalyzer;
import androidx.camera.view.CameraController;
import androidx.camera.view.LifecycleCameraController;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Text recognition (ML Kit) on the CameraX preview; recognized lines are shown as frames in the overlay.
 * ML Kit is proprietary, so this is only part of the Google build.
 */
class TextScanner {

    private final AppCompatActivity mActivity;
    private final FrameLayout mContainer;
    private final TextOverlayView mOverlay;

    // created on first use
    private PreviewView mPreviewView;
    private LifecycleCameraController mCameraController;
    private TextRecognizer mTextRecognizer;
    private boolean mRunning = false;

    TextScanner(AppCompatActivity activity, FrameLayout container, TextOverlayView overlay) {
        mActivity = activity;
        mContainer = container;
        mOverlay = overlay;
    }

    static boolean isAvailable() {
        return true;
    }

    void start() {
        if(mTextRecognizer == null) {
            mTextRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        }
        if(mCameraController == null) {
            mPreviewView = new PreviewView(mActivity);
            mPreviewView.setScaleType(PreviewView.ScaleType.FILL_CENTER);
            // below the overlay
            mContainer.addView(mPreviewView, 0, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            mCameraController = new LifecycleCameraController(mActivity);
            mCameraController.setImageAnalysisBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST);
            // the analyzer delivers the text boxes in the coordinates of the preview view (incl. rotation and scaling)
            mCameraController.setImageAnalysisAnalyzer(
                    ContextCompat.getMainExecutor(mActivity),
                    new MlKitAnalyzer(
                            Collections.singletonList(mTextRecognizer),
                            CameraController.COORDINATE_SYSTEM_VIEW_REFERENCED,
                            ContextCompat.getMainExecutor(mActivity),
                            result -> {
                                if(!mRunning) return;
                                Text text = result.getValue(mTextRecognizer);
                                mOverlay.setLines(text == null ? new ArrayList<>() : getLines(text));
                            }
                    )
            );
            mPreviewView.setController(mCameraController);
        }
        mRunning = true;
        // bound to the activity lifecycle: pauses and resumes automatically with the activity
        mCameraController.bindToLifecycle(mActivity);
    }

    void stop() {
        mRunning = false;
        if(mCameraController != null) mCameraController.unbind();
        mOverlay.clear();
    }

    void close() {
        stop();
        if(mTextRecognizer != null) mTextRecognizer.close();
    }

    private static List<TextOverlayView.Line> getLines(Text text) {
        List<TextOverlayView.Line> lines = new ArrayList<>();
        for(Text.TextBlock block : text.getTextBlocks()) {
            for(Text.Line line : block.getLines()) {
                String value = line.getText().trim();
                if(value.isEmpty() || line.getBoundingBox() == null) continue;
                lines.add(new TextOverlayView.Line(line.getBoundingBox(), value));
            }
        }
        return lines;
    }

}
