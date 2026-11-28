package com.smartnoti.assistant.ui

import android.content.Context
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.smartnoti.assistant.R

/** 넓은 화면에서는 카드를 2단으로, 머리글은 한 줄 전체로 배치 */
fun columnsLayoutManager(context: Context, adapter: RecyclerView.Adapter<*>, isHeader: (Int) -> Boolean) =
    GridLayoutManager(context, context.resources.getInteger(R.integer.list_columns)).apply {
        spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int) =
                if (position < adapter.itemCount && isHeader(position)) spanCount else 1
        }
    }
