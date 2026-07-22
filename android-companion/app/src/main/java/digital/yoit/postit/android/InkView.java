package digital.yoit.postit.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class InkView extends View {
    private static final class InkPoint {
        final float x;
        final float y;
        final float pressure;

        InkPoint(float x, float y, float pressure) {
            this.x = x;
            this.y = y;
            this.pressure = pressure;
        }
    }

    private static final class InkStroke {
        final String color;
        final float width;
        final List<InkPoint> points = new ArrayList<>();

        InkStroke(String color, float width) {
            this.color = color;
            this.width = width;
        }
    }

    private final List<InkStroke> strokes = new ArrayList<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private InkStroke activeStroke;
    private boolean drawingEnabled;
    private int inkColor = Color.rgb(86, 68, 46);
    private float inkWidth = 3f;
    private Runnable changeListener;

    public InkView(Context context) {
        super(context);
        initialize();
    }

    public InkView(Context context, AttributeSet attrs) {
        super(context, attrs);
        initialize();
    }

    private void initialize() {
        setWillNotDraw(false);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        setBackgroundColor(Color.TRANSPARENT);
    }

    public void setDrawingEnabled(boolean enabled) {
        drawingEnabled = enabled;
        setClickable(enabled);
    }

    public boolean isDrawingEnabled() {
        return drawingEnabled;
    }

    public void setInkColor(int color) {
        inkColor = color;
    }

    public int getInkColor() {
        return inkColor;
    }

    public void setInkWidth(float width) {
        inkWidth = Math.max(1f, Math.min(12f, width));
    }

    public void setOnInkChangedListener(Runnable listener) {
        changeListener = listener;
    }

    public void undo() {
        if (strokes.isEmpty()) return;
        strokes.remove(strokes.size() - 1);
        invalidate();
        changed();
    }

    public void clearInk() {
        if (strokes.isEmpty()) return;
        strokes.clear();
        invalidate();
        changed();
    }

    @SuppressWarnings("unchecked")
    public void load(Object raw) {
        strokes.clear();
        if (!(raw instanceof List<?>)) {
            invalidate();
            return;
        }
        for (Object strokeValue : (List<?>) raw) {
            if (!(strokeValue instanceof Map<?, ?>)) continue;
            Map<String, Object> strokeMap = (Map<String, Object>) strokeValue;
            String color = value(strokeMap.get("color"), "#56442E");
            float width = number(strokeMap.get("width"), 3f);
            InkStroke stroke = new InkStroke(color, width);
            Object pointsValue = strokeMap.get("points");
            if (pointsValue instanceof List<?>) {
                for (Object pointValue : (List<?>) pointsValue) {
                    if (!(pointValue instanceof Map<?, ?>)) continue;
                    Map<String, Object> pointMap = (Map<String, Object>) pointValue;
                    stroke.points.add(new InkPoint(
                        clamp(number(pointMap.get("x"), 0f)),
                        clamp(number(pointMap.get("y"), 0f)),
                        clamp(number(pointMap.get("pressure"), .5f))
                    ));
                }
            }
            if (!stroke.points.isEmpty()) strokes.add(stroke);
        }
        invalidate();
    }

    public List<Map<String, Object>> toFirestore() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (InkStroke stroke : strokes) {
            Map<String, Object> strokeMap = new HashMap<>();
            strokeMap.put("color", stroke.color);
            strokeMap.put("width", (double) stroke.width);
            List<Map<String, Object>> points = new ArrayList<>();
            for (InkPoint point : stroke.points) {
                Map<String, Object> pointMap = new HashMap<>();
                pointMap.put("x", (double) point.x);
                pointMap.put("y", (double) point.y);
                pointMap.put("pressure", (double) point.pressure);
                points.add(pointMap);
            }
            strokeMap.put("points", points);
            result.add(strokeMap);
        }
        return result;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        for (InkStroke stroke : strokes) drawStroke(canvas, stroke);
        if (activeStroke != null) drawStroke(canvas, activeStroke);
    }

    private void drawStroke(Canvas canvas, InkStroke stroke) {
        if (stroke.points.isEmpty()) return;
        paint.setColor(NoteTheme.parse(stroke.color, inkColor));
        paint.setStrokeWidth(stroke.width * getResources().getDisplayMetrics().density);
        if (stroke.points.size() == 1) {
            InkPoint point = stroke.points.get(0);
            canvas.drawCircle(point.x * getWidth(), point.y * getHeight(), paint.getStrokeWidth() / 2f, paint);
            return;
        }
        Path path = new Path();
        InkPoint first = stroke.points.get(0);
        path.moveTo(first.x * getWidth(), first.y * getHeight());
        for (int i = 1; i < stroke.points.size(); i++) {
            InkPoint point = stroke.points.get(i);
            path.lineTo(point.x * getWidth(), point.y * getHeight());
        }
        canvas.drawPath(path, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!drawingEnabled || getWidth() == 0 || getHeight() == 0) return false;
        float x = clamp(event.getX() / getWidth());
        float y = clamp(event.getY() / getHeight());
        float pressure = clamp(event.getPressure() > 0 ? event.getPressure() : .5f);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                activeStroke = new InkStroke(NoteTheme.hex(inkColor), inkWidth);
                activeStroke.points.add(new InkPoint(x, y, pressure));
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (activeStroke == null) return false;
                activeStroke.points.add(new InkPoint(x, y, pressure));
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (activeStroke != null) {
                    activeStroke.points.add(new InkPoint(x, y, pressure));
                    strokes.add(activeStroke);
                    activeStroke = null;
                    invalidate();
                    changed();
                }
                if (event.getActionMasked() == MotionEvent.ACTION_UP) performClick();
                getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            default:
                return false;
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    private void changed() {
        if (changeListener != null) changeListener.run();
    }

    private static float number(Object value, float fallback) {
        return value instanceof Number ? ((Number) value).floatValue() : fallback;
    }

    private static String value(Object value, String fallback) {
        return value instanceof String ? (String) value : fallback;
    }

    private static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
