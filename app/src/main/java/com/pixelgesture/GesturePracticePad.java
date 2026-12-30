package com.pixelgesture;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

/** Rehearses configured touch bindings without a service reference, global actions, or preference writes. */
final class GesturePracticePad extends View {
    interface Listener { void recognized(String key, String action); }
    private final SharedPreferences prefs;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path trail = new Path();
    private final float[] xs = new float[128], ys = new float[128];
    private final int surface, line, accent;
    private final float density;
    private int start, count, side = TouchGesture.LEFT;
    private Session session;
    private ValueAnimator pulse;
    private float pulseProgress = -1f;

    GesturePracticePad(Context context, SharedPreferences prefs, Listener listener) {
        super(context);
        this.prefs = prefs;
        this.listener = listener;
        density = getResources().getDisplayMetrics().density;
        surface = context.getColor(R.color.pg_surface_variant);
        line = context.getColor(R.color.pg_hairline);
        accent = context.getColor(R.color.pg_primary);
        setContentDescription(context.getString(R.string.practice_pad_description));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setClickable(true);
    }

    /** Exactly the configured bindings, independent of the service/master being on or off. */
    int selectZone(int side) {
        if (side < 0 || side >= TouchGesture.KEYS.length) throw new IllegalArgumentException("Unknown touch zone");
        cancelSession();
        this.side = side;
        PracticeBinding bindings = PracticeBinding.capture(prefs.getAll(), side);
        session = new Session(side, bindings);
        clearTrace();
        listener.recognized(null, null);
        return Integer.bitCount(bindings.mask);
    }

    private final class Session implements TouchGesture.Output {
        final PracticeBinding bindings;
        final PracticeGesture lease;
        final TouchGesture gesture;
        final Runnable hold, multi;
        Session(int side, PracticeBinding bindings) {
            this.bindings = bindings;
            lease = new PracticeGesture(side, this);
            gesture = lease.input();
            hold = lease::holdTimeout;
            multi = lease::multiTimeout;
            TouchInput.configure(gesture, getContext(), bindings.sensitivity, bindings.timing, bindings.mask);
        }
        @Override public void fire(String key) {
            if (session != this || !isAttachedToWindow() || !hasWindowFocus()) return;
            String action = bindings.actionFor(key);
            if (action == null) return;
            listener.recognized(key, action);
            showPulse();
        }
        @Override public void scheduleHold(long at) { handler.postAtTime(hold, at); }
        @Override public void cancelHold() { handler.removeCallbacks(hold); }
        @Override public void scheduleDouble(long at) { handler.postAtTime(multi, at); }
        @Override public void cancelDouble() { handler.removeCallbacks(multi); }
    }

    private void cancelSession() {
        if (session != null) session.lease.retire();
        session = null;
        handler.removeCallbacksAndMessages(null); // Private handler, only this pad's deadlines.
    }

    private void stopPulse() {
        if (pulse != null) { pulse.removeAllUpdateListeners(); pulse.cancel(); pulse = null; }
        pulseProgress = -1;
    }

    private void clearTrace() {
        start = count = 0;
        stopPulse();
        invalidate();
    }

    private void append(float x, float y) {
        if (!Float.isFinite(x) || !Float.isFinite(y)) return;
        int index = (start + count) % xs.length;
        if (count == xs.length) { index = start; start = (start + 1) % xs.length; }
        else count++;
        xs[index] = x; ys[index] = y;
    }

    private void showPulse() {
        stopPulse();
        if (!ValueAnimator.areAnimatorsEnabled() || count == 0) { invalidate(); return; }
        pulse = ValueAnimator.ofFloat(0f, 1f);
        pulse.setDuration(280);
        pulse.addUpdateListener(a -> { pulseProgress = (Float) a.getAnimatedValue(); invalidate(); });
        pulse.start();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight(), d = density;
        paint.setStyle(Paint.Style.FILL); paint.setColor(surface);
        canvas.drawRoundRect(0, 0, w, h, 12*d, 12*d, paint);
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(d); paint.setColor(line);
        canvas.drawRoundRect(d, d, w-d, h-d, 12*d, 12*d, paint);
        paint.setColor(accent); paint.setStrokeWidth(4*d); paint.setStrokeCap(Paint.Cap.ROUND);
        float inset = 12*d;
        if (side == TouchGesture.LEFT) canvas.drawLine(inset, h*.28f, inset, h*.72f, paint);
        else if (side == TouchGesture.RIGHT) canvas.drawLine(w-inset, h*.28f, w-inset, h*.72f, paint);
        else if (side == TouchGesture.BOTTOM) canvas.drawLine(w*.28f, h-inset, w*.72f, h-inset, paint);
        else if (side == TouchGesture.TOP_LEFT) canvas.drawLine(inset, inset, Math.min(w*.28f, 52*d), inset, paint);
        else canvas.drawLine(Math.max(w*.72f, w-52*d), inset, w-inset, inset, paint);
        if (count == 0) return;
        trail.reset(); trail.moveTo(xs[start], ys[start]);
        for (int i = 1; i < count; i++) {
            int j = (start + i) % xs.length; trail.lineTo(xs[j], ys[j]);
        }
        paint.setStrokeWidth(3*d); paint.setStrokeJoin(Paint.Join.ROUND);
        canvas.drawPath(trail, paint);
        int last = (start + count - 1) % xs.length;
        paint.setStyle(Paint.Style.FILL); canvas.drawCircle(xs[last], ys[last], 4*d, paint);
        if (pulseProgress >= 0 && pulseProgress < 1) {
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2*d);
            paint.setAlpha(Math.round(180*(1-pulseProgress)));
            canvas.drawCircle(xs[last], ys[last], (7+17*pulseProgress)*d, paint); paint.setAlpha(255);
        }
        paint.setStrokeCap(Paint.Cap.BUTT);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        Session current = session;
        if (current == null || !hasWindowFocus()) return false;
        int action = event.getActionMasked();
        if (TouchInput.invalid(event)) {
            current.gesture.cancel(); clearTrace(); listener.recognized(null, null);
            if (getParent()!=null) getParent().requestDisallowInterceptTouchEvent(false);
            return true;
        }
        if (action == MotionEvent.ACTION_DOWN) {
            clearTrace(); listener.recognized(null, null);
            if (getParent()!=null) getParent().requestDisallowInterceptTouchEvent(true);
            append(event.getX(), event.getY());
        } else if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
            for (int i=0;i<event.getHistorySize();i++) append(event.getHistoricalX(i),event.getHistoricalY(i));
            append(event.getX(),event.getY());
        }
        TouchInput.dispatch(current.gesture, event);
        if (action == MotionEvent.ACTION_UP) {
            if (getParent()!=null) getParent().requestDisallowInterceptTouchEvent(false);
            performClick();
        }
        invalidate();
        return true;
    }

    @Override public boolean performClick() { return super.performClick(); }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused) {
            if (session != null) session.gesture.cancel();
            clearTrace();
        }
    }

    void dispose() { cancelSession(); clearTrace(); }

    @Override protected void onDetachedFromWindow() { dispose(); super.onDetachedFromWindow(); }
}
