package app.thraize.nori.domain

/** A MangaDex chapter language, with the flag shown in language pickers. */
data class MangaLanguage(val code: String, val name: String, val flag: String)

/** The languages worth surfacing in the picker, English first. */
val MangaLanguages: List<MangaLanguage> = listOf(    MangaLanguage("en", "English", "🇬🇧"),
    MangaLanguage("ja", "Japanese", "🇯🇵"),
    MangaLanguage("ko", "Korean", "🇰🇷"),
    MangaLanguage("zh", "Chinese", "🇨🇳"),
    MangaLanguage("zh-hk", "Chinese (HK)", "🇭🇰"),
    MangaLanguage("es-la", "Spanish (LatAm)", "🇲🇽"),
    MangaLanguage("es", "Spanish", "🇪🇸"),
    MangaLanguage("pt-br", "Portuguese (BR)", "🇧🇷"),
    MangaLanguage("pt", "Portuguese", "🇵🇹"),
    MangaLanguage("fr", "French", "🇫🇷"),
    MangaLanguage("de", "German", "🇩🇪"),
    MangaLanguage("it", "Italian", "🇮🇹"),
    MangaLanguage("ru", "Russian", "🇷🇺"),
    MangaLanguage("uk", "Ukrainian", "🇺🇦"),
    MangaLanguage("pl", "Polish", "🇵🇱"),
    MangaLanguage("tr", "Turkish", "🇹🇷"),
    MangaLanguage("vi", "Vietnamese", "🇻🇳"),
    MangaLanguage("th", "Thai", "🇹🇭"),
    MangaLanguage("id", "Indonesian", "🇮🇩"),
    MangaLanguage("ms", "Malay", "🇲🇾"),
    MangaLanguage("tl", "Filipino", "🇵🇭"),
    MangaLanguage("ar", "Arabic", "🇸🇦"),
    MangaLanguage("hi", "Hindi", "🇮🇳"),
    MangaLanguage("bn", "Bengali", "🇧🇩"),
    MangaLanguage("fa", "Persian", "🇮🇷"),
    MangaLanguage("he", "Hebrew", "🇮🇱"),
    MangaLanguage("nl", "Dutch", "🇳🇱"),
    MangaLanguage("sv", "Swedish", "🇸🇪"),
    MangaLanguage("no", "Norwegian", "🇳🇴"),
    MangaLanguage("da", "Danish", "🇩🇰"),
    MangaLanguage("fi", "Finnish", "🇫🇮"),
    MangaLanguage("cs", "Czech", "🇨🇿"),
    MangaLanguage("ro", "Romanian", "🇷🇴"),
    MangaLanguage("hu", "Hungarian", "🇭🇺"),
    MangaLanguage("el", "Greek", "🇬🇷"),
    MangaLanguage("bg", "Bulgarian", "🇧🇬"),
    MangaLanguage("hr", "Croatian", "🇭🇷"),
    MangaLanguage("sk", "Slovak", "🇸🇰"),
    MangaLanguage("sr", "Serbian", "🇷🇸"),
    MangaLanguage("lt", "Lithuanian", "🇱🇹"),
    MangaLanguage("ca", "Catalan", "🏳️"),
    MangaLanguage("sw", "Swahili", "🇰🇪"),
    MangaLanguage("af", "Afrikaans", "🇿🇦"),
)

/** Looks up a code from the API; unknown codes still get a readable label. */
fun languageFor(code: String): MangaLanguage =
    MangaLanguages.firstOrNull { it.code.equals(code, ignoreCase = true) }
        ?: MangaLanguage(code, code.uppercase(), "🏳️")

/** No language filter: every language MangaDex has for a title. */
val AllLanguages = MangaLanguage("", "All languages", "🌐")

/** What the header pill shows for a saved language list (empty = all languages). */
fun languageSelection(codes: List<String>): MangaLanguage =
    codes.firstOrNull()?.let(::languageFor) ?: AllLanguages
