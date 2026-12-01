package com.google.android.glass.timeline;

import android.app.PendingIntent;
import android.content.Context;
import android.widget.RemoteViews;

public class LiveCard {
    public enum PublishMode { REVEAL, SILENT }
    public LiveCard(Context context, String tag) {}
    public void publish(PublishMode mode) {}
    public void unpublish() {}
    public boolean isPublished() { return false; }
    public void navigate() {}
    public LiveCard setViews(RemoteViews views) { return this; }
    public LiveCard setAction(PendingIntent action) { return this; }
}
