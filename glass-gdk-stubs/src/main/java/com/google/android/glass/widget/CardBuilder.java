package com.google.android.glass.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RemoteViews;

public class CardBuilder {
    public enum Layout { ALERT, AUTHOR, CAPTION, COLUMNS, COLUMNS_FIXED, EMBED_INSIDE, MENU, TEXT, TEXT_FIXED, TITLE }
    public CardBuilder(Context context, Layout layout) {}
    public CardBuilder setText(CharSequence text) { return this; }
    public CardBuilder setText(int text) { return this; }
    public CardBuilder setFootnote(CharSequence text) { return this; }
    public CardBuilder setFootnote(int text) { return this; }
    public CardBuilder setTimestamp(CharSequence text) { return this; }
    public CardBuilder setTimestamp(int text) { return this; }
    public CardBuilder setHeading(CharSequence text) { return this; }
    public CardBuilder setHeading(int text) { return this; }
    public CardBuilder setSubheading(CharSequence text) { return this; }
    public CardBuilder setSubheading(int text) { return this; }
    public CardBuilder addImage(Drawable image) { return this; }
    public CardBuilder addImage(Bitmap image) { return this; }
    public CardBuilder addImage(int image) { return this; }
    public void clearImages() {}
    public CardBuilder setIcon(Drawable icon) { return this; }
    public CardBuilder setIcon(Bitmap icon) { return this; }
    public CardBuilder setIcon(int icon) { return this; }
    public CardBuilder setAttributionIcon(Drawable icon) { return this; }
    public CardBuilder setAttributionIcon(Bitmap icon) { return this; }
    public CardBuilder setAttributionIcon(int icon) { return this; }
    public CardBuilder showStackIndicator(boolean show) { return this; }
    public CardBuilder setEmbeddedLayout(int layout) { return this; }
    public View getView() { return null; }
    public View getView(View recycled, ViewGroup parent) { return null; }
    public RemoteViews getRemoteViews() { return null; }
    public int getItemViewType() { return 0; }
    public static int getViewTypeCount() { return 1; }
}
