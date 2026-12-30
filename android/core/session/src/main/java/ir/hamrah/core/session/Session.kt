package ir.hamrah.core.session

enum class Role { CUSTOMER, DRIVER, RESTAURANT, COURIER }
data class Session(val userId: String, val role: Role)
interface SessionReader { fun current(): Session? }
