package ir.hamrah.core.session

class PreviewSession(private val role: Role) : SessionReader {
    override fun current() = Session("00000000-0000-4000-8000-00000000000" + (role.ordinal + 1), role)
}
