package com.google.android.glass.widget;

import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;

public abstract class CardScrollAdapter extends BaseAdapter {
    public abstract int getCount();
    public abstract Object getItem(int position);
    public abstract View getView(int position, View recycled, ViewGroup parent);
    public abstract int getPosition(Object item);
    @Override public int getItemViewType(int position) { return 0; }
    @Override public int getViewTypeCount() { return 1; }
    @Override public long getItemId(int position) { return position; }
    public int getHomePosition() { return 0; }
}
