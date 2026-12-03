package com.foodagent.app.core.network

import org.json.JSONObject

/**
 * Unified streaming event frame consumed by `ChatViewModel.handleSseFrame`.
 * Kept in `com.foodagent.app.core.network` so existing UI and mappers remain zero-diff compatible.
 */
data class SseFrame(
    val id: String?,
    val event: String,
    val json: JSONObject?,
    val rawData: String
)
