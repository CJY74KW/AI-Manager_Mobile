package com.smartnoti.assistant.ui

import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView

/** 목록 위아래에 고정 화면 하나를 붙이는 어댑터 (ConcatAdapter 용) */
class SingleViewAdapter(private val view: View) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    override fun getItemCount() = 1
    override fun getItemViewType(position: Int) = view.hashCode()
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
        object : RecyclerView.ViewHolder(view) {}.also { it.setIsRecyclable(false) }
    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit
}
