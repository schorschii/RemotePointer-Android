package systems.sieber.remotespotlight;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows recognized text lines as frames on the camera preview; tapping a frame selects its text.
 * While the user touches the view, the frames are not replaced (otherwise the tapped frame could disappear).
 */
public class TextOverlayView extends View {

    public interface OnTextSelectedListener {
        void onTextSelected(String text);
    }

    public static class Line {
        final Rect box;
        final String text;
        public Line(Rect box, String text) {
            this.box = box;
            this.text = text;
        }
    }

    /** additional touch area around the frames (dp) */
    private static final float TOUCH_SLOP_DP = 8;

    private final List<Line> mLines = new ArrayList<>();
    private final Paint mFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mTmpRect = new RectF();
    private final float mDensity;
    private boolean mInteracting = false;
    private OnTextSelectedListener mListener;

    public TextOverlayView(Context context) { this(context, null); }
    public TextOverlayView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        mDensity = context.getResources().getDisplayMetrics().density;
        mFillPaint.setStyle(Paint.Style.FILL);
        mFillPaint.setColor(Color.argb(60, 0, 200, 0));
        mStrokePaint.setStyle(Paint.Style.STROKE);
        mStrokePaint.setStrokeWidth(2 * mDensity);
        mStrokePaint.setColor(Color.rgb(0, 220, 0));
    }

    public void setOnTextSelectedListener(OnTextSelectedListener listener) {
        mListener = listener;
    }

    /** replaces the shown frames (ignored while the user touches the view) */
    public void setLines(List<Line> lines) {
        if(mInteracting) return;
        mLines.clear();
        mLines.addAll(lines);
        invalidate();
    }

    public void clear() {
        mInteracting = false;
        mLines.clear();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float radius = 4 * mDensity;
        for(Line line : mLines) {
            mTmpRect.set(line.box);
            mTmpRect.inset(-3 * mDensity, -3 * mDensity);
            canvas.drawRoundRect(mTmpRect, radius, radius, mFillPaint);
            canvas.drawRoundRect(mTmpRect, radius, radius, mStrokePaint);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch(event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mInteracting = true;
                return true;
            case MotionEvent.ACTION_UP:
                mInteracting = false;
                Line line = lineAt(event.getX(), event.getY());
                if(line != null && mListener != null) {
                    performClick();
                    mListener.onTextSelected(line.text);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                mInteracting = false;
                return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    /** the smallest frame containing the point (frames may overlap) */
    private Line lineAt(float x, float y) {
        float slop = TOUCH_SLOP_DP * mDensity;
        Line best = null;
        long bestArea = Long.MAX_VALUE;
        for(Line line : mLines) {
            mTmpRect.set(line.box);
            mTmpRect.inset(-slop, -slop);
            if(!mTmpRect.contains(x, y)) continue;
            long area = (long) line.box.width() * line.box.height();
            if(area < bestArea) {
                best = line;
                bestArea = area;
            }
        }
        return best;
    }

}
