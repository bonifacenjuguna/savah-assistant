package savah.assistant.tools

/** What the phone tools need from Android. Tests use a pretend one. Each call returns the sentence to show. */
interface PhoneControl {
    fun battery(): String = missing()
    fun storage(): String = missing()
    fun network(): String = missing()
    fun torch(on: Boolean): String = missing()
    fun volume(percent: Int): String = missing()
    fun media(action: String): String = missing()
    fun vibrate(ms: Long): String = missing()
    fun copy(text: String): String = missing()
    fun settingsPage(page: String): String = missing()
    fun link(url: String): String = missing()

    fun notify(title: String, text: String): String = missing()
    fun share(text: String): String = missing()
    fun dial(number: String): String = missing()
    fun sms(number: String, text: String): String = missing()
    fun email(to: String, subject: String, body: String): String = missing()
    fun map(place: String): String = missing()
    fun webSearch(query: String): String = missing()
    fun alarm(hour: Int, minute: Int, label: String): String = missing()
    fun timer(seconds: Int): String = missing()
    fun apps(contains: String): String = missing()
    fun memory(): String = missing()
    fun screenState(): String = missing()
    fun deviceInfo(): String = missing()
    fun ringer(): String = missing()

    private fun missing(): String = throw IllegalStateException("The phone is not available in this registry.")

    companion object {
        val Unavailable: PhoneControl = object : PhoneControl {}
    }
}
