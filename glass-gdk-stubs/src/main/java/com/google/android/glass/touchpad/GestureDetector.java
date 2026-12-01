package com.google.android.glass.touchpad;

import android.content.Context;
import android.view.MotionEvent;

public class GestureDetector {
    public interface BaseListener { boolean onGesture(Gesture gesture); }
    public interface FingerListener { void onFingerCountChanged(int previous, int current); }
    public interface OneFingerScrollListener { boolean onOneFingerScroll(float displacement, float delta, float velocity); }
    public interface ScrollListener { boolean onScroll(float displacement, float delta, float velocity); }
    public interface TwoFingerScrollListener { boolean onTwoFingerScroll(float displacement, float delta, float velocity); }

    public GestureDetector(Context context) {}
    public GestureDetector setBaseListener(BaseListener listener) { return this; }
    public GestureDetector setFingerListener(FingerListener listener) { return this; }
    public GestureDetector setOneFingerScrollListener(OneFingerScrollListener listener) { return this; }
    public GestureDetector setScrollListener(ScrollListener listener) { return this; }
    public GestureDetector setTwoFingerScrollListener(TwoFingerScrollListener listener) { return this; }
    public GestureDetector setAlwaysConsumeEvents(boolean consume) { return this; }
    public boolean onMotionEvent(MotionEvent event) { return false; }
    public static boolean isForward(Gesture gesture) { return false; }
    public static boolean isForward(float velocity) { return velocity > 0; }
}
