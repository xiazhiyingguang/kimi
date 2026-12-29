package com.wanderpop.app.ui.buddy

/**
 * 内容标签的“展示名”和“存储值”分开：
 * 云端存量帖子和用户记忆里仍是旧标签值（室内避雨 / 避坑日记 / 夜游），
 * 界面统一显示更好听的叫法，发帖写回时再映射回原值，避免动存量数据。
 */
private val TAG_LABELS =
    mapOf(
        "室内避雨" to "避雨佳处",
        "避坑日记" to "避坑景点",
    )

private val TAG_VALUES = TAG_LABELS.entries.associate { (store, label) -> label to store }

/** 存储值 → 界面展示名；自定义标签等未知值原样返回 */
fun tagLabel(tag: String): String = TAG_LABELS[tag] ?: tag

/** 界面展示名 → 存储值（发帖选标签时写回用） */
fun tagValue(label: String): String = TAG_VALUES[label] ?: label