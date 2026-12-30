package ir.hamrah.core.network

data class Meta(val requestId: String, val serverTime: String, val version: Long? = null)
data class ApiError(val code: String, val retryable: Boolean)
data class Envelope<T>(val data: T?, val error: ApiError?, val meta: Meta)
