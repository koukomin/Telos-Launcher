package de.mm20.launcher2.ui.media.docs

object DocumentTypes {
    private val pdf = setOf("pdf")
    private val comic = setOf("cbz", "cbr", "cbt", "cb7")
    private val graphic = setOf("svg", "psd", "ai", "cdr")
    private val office = setOf("docx", "xlsx", "pptx", "odt", "ods", "odp", "rtf", "epub", "doc", "xls", "ppt")
    private val editableOffice = setOf("docx", "xlsx", "pptx", "odt", "ods", "odp")
    private val legacyOffice = setOf("doc", "xls", "ppt")
    private val text = setOf("txt", "md", "markdown", "csv", "tsv", "log", "json", "xml", "html", "htm", "yml", "yaml", "ini", "conf", "prop", "properties", "kt", "java", "py", "js", "css", "sh", "c", "cpp", "h", "rs", "go", "toml", "sql", "gradle", "srt", "vtt", "ass", "gpx", "kml", "tex", "bat")

    fun ext(name: String) = name.substringAfterLast('.', "").lowercase()
    fun isPdf(name: String) = ext(name) in pdf
    fun isComic(name: String) = ext(name) in comic
    fun isGraphic(name: String) = ext(name) in graphic
    fun isOffice(name: String) = ext(name) in office
    /** formats that have an Office document model (preview and editing), RTF and EPUB are plain views */
    fun isOfficeModel(name: String) = ext(name) in editableOffice || ext(name) in legacyOffice
    fun isLegacyOffice(name: String) = ext(name) in legacyOffice
    fun isText(name: String) = ext(name) in text
    fun isGoogleShortcut(name: String) = GoogleShortcuts.isShortcut(name)
    fun supports(name: String) = isPdf(name) || isOffice(name) || isText(name) || isGoogleShortcut(name) || isComic(name) || isGraphic(name)

    /** Some document providers supply a MIME type but omit the filename extension. */
    fun resolveName(name: String, intentMime: String?, providerMime: String?): String {
        if (isGoogleShortcut(name)) return name
        val types = listOf(intentMime, providerMime).mapNotNull { it?.substringBefore(';')?.trim()?.lowercase() }
        types.firstNotNullOfOrNull(GoogleShortcuts::extFor)?.let { return "$name.$it" }
        if (supports(name)) return name
        val extension = types.firstNotNullOfOrNull { mime ->
            when (mime) {
                "application/pdf" -> "pdf"
                "application/msword" -> "doc"
                "application/vnd.ms-excel" -> "xls"
                "application/vnd.ms-powerpoint" -> "ppt"
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
                "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> "pptx"
                "application/vnd.oasis.opendocument.text" -> "odt"
                "application/vnd.oasis.opendocument.spreadsheet" -> "ods"
                "application/vnd.oasis.opendocument.presentation" -> "odp"
                "application/rtf", "text/rtf" -> "rtf"
                "application/epub+zip" -> "epub"
                "application/vnd.comicbook+zip", "application/x-cbz" -> "cbz"
                "application/vnd.comicbook-rar", "application/x-cbr" -> "cbr"
                "application/x-cbt" -> "cbt"
                "application/x-cb7" -> "cb7"
                "image/svg+xml" -> "svg"
                "image/vnd.adobe.photoshop" -> "psd"
                "application/illustrator", "application/postscript" -> "ai"
                "application/x-coreldraw", "image/x-coreldraw" -> "cdr"
                else -> null
            }
        } ?: return name
        return "$name.$extension"
    }
}
