package com.google.android.glass.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.AdapterView;

public class CardScrollView extends AdapterView<CardScrollAdapter> {
    public enum Animation { DELETION, INSERTION, NAVIGATION }
    private CardScrollAdapter adapter;
    public CardScrollView(Context context) { super(context); }
    public CardScrollView(Context context, AttributeSet attrs) { super(context, attrs); }
    public CardScrollView(Context context, AttributeSet attrs, int style) { super(context, attrs, style); }
    public void activate() {}
    public void deactivate() {}
    public boolean animate(int position, Animation animation) { return false; }
    @Override public CardScrollAdapter getAdapter() { return adapter; }
    @Override public void setAdapter(CardScrollAdapter value) { adapter = value; }
    @Override public View getSelectedView() { return null; }
    @Override public void setSelection(int position) {}
}
