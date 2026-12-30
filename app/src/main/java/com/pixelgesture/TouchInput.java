package com.pixelgesture;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

/** One real MotionEvent projection, shared by the system gesture strips and safe local practice. */
final class TouchInput {
    private TouchInput() {}

    static void configure(TouchGesture gesture, Context context, SharedPreferences prefs, int mask) {
        configure(gesture, context, prefs.getString(AppConfig.TOUCH_SENSITIVITY, TouchProfile.STANDARD),
                prefs.getString(AppConfig.TAP_TIMING, TouchProfile.SYSTEM), mask);
    }

    static void configure(TouchGesture gesture, Context context, String sensitivity, String timing, int mask) {
        ViewConfiguration system = ViewConfiguration.get(context);
        gesture.configure(system.getScaledTouchSlop(), system.getScaledDoubleTapSlop(),
                Math.round(TouchProfile.swipeDp(sensitivity) * context.getResources().getDisplayMetrics().density),
                ViewConfiguration.getLongPressTimeout(),
                TouchProfile.betweenTaps(timing, ViewConfiguration.getDoubleTapTimeout()), mask);
    }

    static boolean invalid(MotionEvent event) {
        return event.getPointerCount() != 1 || event.getActionMasked() == MotionEvent.ACTION_CANCEL
                || (event.getFlags() & MotionEvent.FLAG_CANCELED) != 0
                || (event.getButtonState() & (MotionEvent.BUTTON_SECONDARY | MotionEvent.BUTTON_TERTIARY)) != 0;
    }

    static void dispatch(TouchGesture gesture, MotionEvent event) {
        if (invalid(event)) {
            gesture.cancel();
            return;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            gesture.down(event.getX(), event.getY(), event.getEventTime());
        } else if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
            // A trip out and back within one batched event is still movement.
            for (int i = 0; i < event.getHistorySize(); i++)
                gesture.sample(event.getHistoricalX(i), event.getHistoricalY(i));
            if (action == MotionEvent.ACTION_MOVE) gesture.sample(event.getX(), event.getY());
            else gesture.up(event.getX(), event.getY(), event.getEventTime());
        }
    }
}
