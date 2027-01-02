package com.music.hellomusic.data.cinema

import com.music.hellomusic.data.model.Song
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/**
 * Individual Hello Cinema languages ordered for Home's "Top Picks for You" carousel:
 * Card 1: Telugu Cinema
 * Card 2: Hindi Cinema
 * Card 3: English Music
 * Card 4: Tamil Cinema
 * Card 5: Malayalam Cinema
 * Card 6: Kannada Cinema
 * Card 7: Punjabi Music
 * Plus additional supported regional languages.
 */
enum class CinemaLanguage(
    val displayName: String,
    val cardTitle: String,
    val cardSubtitle: String,
    val gradientStartArgb: Long,
    val gradientEndArgb: Long,
    val eyebrowArgb: Long,
    val cardShowcaseNames: List<String>,
) {
    TELUGU(
        displayName = "Telugu",
        cardTitle = "Telugu Cinema",
        cardSubtitle = "Mahesh Babu · Prabhas · S.S. Thaman · Devi Sri Prasad",
        gradientStartArgb = 0xFF1A2540,
        gradientEndArgb = 0xFF9E2A2B,
        eyebrowArgb = 0xFFFFD6CC,
        cardShowcaseNames = listOf("Mahesh Babu", "Prabhas", "Allu Arjun", "S.S. Thaman", "Devi Sri Prasad"),
    ),
    HINDI(
        displayName = "Hindi",
        cardTitle = "Hindi Cinema",
        cardSubtitle = "Shah Rukh Khan · Ranbir Kapoor · Pritam · A.R. Rahman",
        gradientStartArgb = 0xFF23153C,
        gradientEndArgb = 0xFF9F1239,
        eyebrowArgb = 0xFFFFD1E1,
        cardShowcaseNames = listOf("Shah Rukh Khan", "Ranbir Kapoor", "Pritam", "A.R. Rahman", "Anuv Jain"),
    ),
    ENGLISH(
        displayName = "English",
        cardTitle = "English Music",
        cardSubtitle = "Hans Zimmer · Tom Cruise · The Weeknd · Taylor Swift",
        gradientStartArgb = 0xFF0F2027,
        gradientEndArgb = 0xFF2C5364,
        eyebrowArgb = 0xFFC8ECFF,
        cardShowcaseNames = listOf("Hans Zimmer", "The Weeknd", "Taylor Swift", "Tom Cruise", "Cillian Murphy"),
    ),
    TAMIL(
        displayName = "Tamil",
        cardTitle = "Tamil Cinema",
        cardSubtitle = "Rajinikanth · Vijay · Anirudh Ravichander · A.R. Rahman",
        gradientStartArgb = 0xFF2B1B12,
        gradientEndArgb = 0xFFB45309,
        eyebrowArgb = 0xFFFFE4B5,
        cardShowcaseNames = listOf("Rajinikanth", "Vijay", "Anirudh Ravichander", "A.R. Rahman", "Suriya"),
    ),
    MALAYALAM(
        displayName = "Malayalam",
        cardTitle = "Malayalam Cinema",
        cardSubtitle = "Mohanlal · Fahadh Faasil · Sushin Shyam · Deepak Dev",
        gradientStartArgb = 0xFF0D3330,
        gradientEndArgb = 0xFF1F6F58,
        eyebrowArgb = 0xFFC4F5E3,
        cardShowcaseNames = listOf("Mohanlal", "Mammootty", "Fahadh Faasil", "Sushin Shyam", "Dulquer Salmaan"),
    ),
    KANNADA(
        displayName = "Kannada",
        cardTitle = "Kannada Cinema",
        cardSubtitle = "Yash · Rishab Shetty · Ravi Basrur · Ajaneesh Loknath",
        gradientStartArgb = 0xFF2C1608,
        gradientEndArgb = 0xFFB85D19,
        eyebrowArgb = 0xFFFFDFBA,
        cardShowcaseNames = listOf("Yash", "Rishab Shetty", "Ravi Basrur", "Puneeth Rajkumar", "Rakshit Shetty"),
    ),
    PUNJABI(
        displayName = "Punjabi",
        cardTitle = "Punjabi Music",
        cardSubtitle = "Diljit Dosanjh · AP Dhillon · Karan Aujla · B Praak",
        gradientStartArgb = 0xFF2D123E,
        gradientEndArgb = 0xFFAD1457,
        eyebrowArgb = 0xFFFFCCE5,
        cardShowcaseNames = listOf("Diljit Dosanjh", "Karan Aujla", "AP Dhillon", "B Praak", "Amrinder Gill"),
    ),
    BENGALI(
        displayName = "Bengali",
        cardTitle = "Bengali Cinema",
        cardSubtitle = "Prosenjit Chatterjee · Dev · Anupam Roy · Jeet Gannguli",
        gradientStartArgb = 0xFF17253B,
        gradientEndArgb = 0xFF0F766E,
        eyebrowArgb = 0xFFC7F9F2,
        cardShowcaseNames = listOf("Prosenjit Chatterjee", "Anupam Roy", "Jeet Gannguli", "Shreya Ghoshal"),
    ),
    MARATHI(
        displayName = "Marathi",
        cardTitle = "Marathi Cinema",
        cardSubtitle = "Ajay-Atul · Swapnil Joshi · Sai Tamhankar",
        gradientStartArgb = 0xFF34162F,
        gradientEndArgb = 0xFFC2410C,
        eyebrowArgb = 0xFFFFDAC7,
        cardShowcaseNames = listOf("Ajay-Atul", "Swapnil Joshi", "Sai Tamhankar"),
    ),
    ;

    companion object {
        fun fromIdOrNull(id: String?): CinemaLanguage? =
            entries.firstOrNull { it.name.equals(id?.trim(), ignoreCase = true) }
    }
}

/**
 * Strictly separated professional roles. Actors, composers, and independent
 * musicians are never mixed into the same carousel or assigned incorrect roles.
 */
enum class CinemaRole(val sectionTitle: String, val searchPlaceholder: String) {
    ACTOR("Select Actor", "Search actors…"),
    COMPOSER("Select Music Composer", "Search composers…"),
    INDEPENDENT_ARTIST("Independent Artists & Singer-Songwriters", "Search independent artists…"),
}

/**
 * Music categories including the dedicated BGM-Only mode.
 */
enum class CinemaMusicCategory(
    val displayName: String,
    val querySuffix: String,
    val isBgmOnly: Boolean = false,
) {
    ALL_SONGS("All Songs", "songs"),
    BGM_ONLY("BGM Only", "original background score ost bgm theme", isBgmOnly = true),
    INSTRUMENTALS("Instrumentals", "official instrumental"),
    THEME_MUSIC("Theme Music", "official theme music ost"),
    POPULAR_SOUNDTRACKS("Popular Soundtracks", "hit movie songs"),
    LATEST_MOVIE_SONGS("Latest Movie Songs", "latest movie songs"),
    ROMANTIC_SONGS("Romantic Songs", "romantic melody songs"),
    MASS_SONGS("Mass Songs", "mass energetic songs"),
    EMOTIONAL_SONGS("Emotional Songs", "emotional sad songs"),
}

/** Retained for backwards compatibility with existing callers/tests. */
typealias CinemaMoodCategory = CinemaMusicCategory

data class CinemaPerson(
    val id: String,
    val name: String,
    val role: CinemaRole,
    val languages: Set<CinemaLanguage>,
    val aliases: List<String> = emptyList(),
    val wikiTitle: String? = null,
    val emerging: Boolean = false,
) {
    val firstLetter: Char
        get() = name.trim().firstOrNull()?.uppercaseChar()?.takeIf { it in 'A'..'Z' } ?: '#'
}

/**
 * User's manual selection inside Hello Cinema.
 * Only [language] is preselected when opening a Home card; [actor], [composer],
 * and [independentArtist] always start unselected (null).
 */
data class CinemaSelection(
    val language: CinemaLanguage,
    val actor: CinemaPerson? = null,
    val composer: CinemaPerson? = null,
    val independentArtist: CinemaPerson? = null,
    val category: CinemaMusicCategory = CinemaMusicCategory.ALL_SONGS,
) {
    val hasPersonSelection: Boolean
        get() = actor != null || composer != null || independentArtist != null

    fun summaryLabel(): String {
        val parts = ArrayList<String>(4)
        actor?.let { parts += it.name }
        composer?.let { parts += it.name }
        independentArtist?.let { parts += it.name }
        parts += language.displayName
        if (category != CinemaMusicCategory.ALL_SONGS) {
            parts += category.displayName
        }
        return parts.joinToString(" × ")
    }
}

/**
 * Role-separated, multi-language expandable database for Hello Cinema.
 * Contains verified actors (male & female), film music composers, and
 * independent singer-songwriters across languages, plus runtime expansion
 * and typo-tolerant fuzzy search.
 */
object HelloCinemaCatalog {

    private val dynamicPeople = ConcurrentHashMap<String, CinemaPerson>()

    private fun p(
        name: String,
        role: CinemaRole,
        vararg langs: CinemaLanguage,
        aliases: List<String> = emptyList(),
        wiki: String? = null,
        emerging: Boolean = false,
    ): CinemaPerson {
        val id = "${role.name.lowercase(Locale.ROOT)}_${name.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_")}"
        return CinemaPerson(
            id = id,
            name = name,
            role = role,
            languages = langs.toSet(),
            aliases = aliases,
            wikiTitle = wiki ?: name,
            emerging = emerging,
        )
    }

    private val seedActors: List<CinemaPerson> = listOf(
        // Telugu Cinema Actors & Actresses
        p("Mahesh Babu", CinemaRole.ACTOR, CinemaLanguage.TELUGU, aliases = listOf("Superstar Mahesh", "Prince Mahesh")),
        p("Prabhas", CinemaRole.ACTOR, CinemaLanguage.TELUGU, CinemaLanguage.HINDI, CinemaLanguage.TAMIL),
        p("Jr NTR", CinemaRole.ACTOR, CinemaLanguage.TELUGU, aliases = listOf("NTR", "Tarak", "N. T. Rama Rao Jr."), wiki = "N. T. Rama Rao Jr."),
        p("Allu Arjun", CinemaRole.ACTOR, CinemaLanguage.TELUGU, aliases = listOf("Bunny")),
        p("Ram Charan", CinemaRole.ACTOR, CinemaLanguage.TELUGU),
        p("Pawan Kalyan", CinemaRole.ACTOR, CinemaLanguage.TELUGU),
        p("Nani", CinemaRole.ACTOR, CinemaLanguage.TELUGU, wiki = "Nani (actor)"),
        p("Chiranjeevi", CinemaRole.ACTOR, CinemaLanguage.TELUGU),
        p("Balakrishna", CinemaRole.ACTOR, CinemaLanguage.TELUGU, aliases = listOf("Nandamuri Balakrishna", "NBK"), wiki = "Nandamuri Balakrishna"),
        p("Nagarjuna", CinemaRole.ACTOR, CinemaLanguage.TELUGU, wiki = "Nagarjuna (actor)"),
        p("Venkatesh", CinemaRole.ACTOR, CinemaLanguage.TELUGU, wiki = "Venkatesh (actor)"),
        p("Ravi Teja", CinemaRole.ACTOR, CinemaLanguage.TELUGU),
        p("Vijay Deverakonda", CinemaRole.ACTOR, CinemaLanguage.TELUGU),
        p("Ram Pothineni", CinemaRole.ACTOR, CinemaLanguage.TELUGU),
        p("Nithiin", CinemaRole.ACTOR, CinemaLanguage.TELUGU),
        p("Naga Chaitanya", CinemaRole.ACTOR, CinemaLanguage.TELUGU),
        p("Varun Tej", CinemaRole.ACTOR, CinemaLanguage.TELUGU),
        p("Sai Dharam Tej", CinemaRole.ACTOR, CinemaLanguage.TELUGU, aliases = listOf("Sai Durgha Tej")),
        p("Adivi Sesh", CinemaRole.ACTOR, CinemaLanguage.TELUGU),
        p("Vishwak Sen", CinemaRole.ACTOR, CinemaLanguage.TELUGU, emerging = true),
        p("Siddhu Jonnalagadda", CinemaRole.ACTOR, CinemaLanguage.TELUGU, emerging = true),
        p("Sharwanand", CinemaRole.ACTOR, CinemaLanguage.TELUGU),
        p("Teja Sajja", CinemaRole.ACTOR, CinemaLanguage.TELUGU, emerging = true),
        p("Naveen Polishetty", CinemaRole.ACTOR, CinemaLanguage.TELUGU, emerging = true),
        p("Sai Pallavi", CinemaRole.ACTOR, CinemaLanguage.TELUGU, CinemaLanguage.TAMIL, CinemaLanguage.MALAYALAM),
        p("Samantha Ruth Prabhu", CinemaRole.ACTOR, CinemaLanguage.TELUGU, CinemaLanguage.TAMIL, aliases = listOf("Samantha")),
        p("Rashmika Mandanna", CinemaRole.ACTOR, CinemaLanguage.TELUGU, CinemaLanguage.KANNADA, CinemaLanguage.HINDI),
        p("Sreeleela", CinemaRole.ACTOR, CinemaLanguage.TELUGU, emerging = true),
        p("Mrunal Thakur", CinemaRole.ACTOR, CinemaLanguage.TELUGU, CinemaLanguage.HINDI),

        // Hindi Cinema Actors & Actresses
        p("Shah Rukh Khan", CinemaRole.ACTOR, CinemaLanguage.HINDI, aliases = listOf("SRK")),
        p("Salman Khan", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Aamir Khan", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Ranbir Kapoor", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Hrithik Roshan", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Shahid Kapoor", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Ranveer Singh", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Akshay Kumar", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Ajay Devgn", CinemaRole.ACTOR, CinemaLanguage.HINDI, aliases = listOf("Ajay Devgan")),
        p("Sidharth Malhotra", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Varun Dhawan", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Kartik Aaryan", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Vicky Kaushal", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Aditya Roy Kapur", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Tiger Shroff", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Emraan Hashmi", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Rajkummar Rao", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Ayushmann Khurrana", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Deepika Padukone", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Alia Bhatt", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Shraddha Kapoor", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Katrina Kaif", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Kiara Advani", CinemaRole.ACTOR, CinemaLanguage.HINDI),
        p("Kriti Sanon", CinemaRole.ACTOR, CinemaLanguage.HINDI),

        // Tamil Cinema Actors & Actresses
        p("Rajinikanth", CinemaRole.ACTOR, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI, aliases = listOf("Superstar Rajinikanth", "Thalaivar")),
        p("Kamal Haasan", CinemaRole.ACTOR, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI),
        p("Vijay", CinemaRole.ACTOR, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, aliases = listOf("Thalapathy Vijay", "Joseph Vijay"), wiki = "Vijay (actor)"),
        p("Ajith Kumar", CinemaRole.ACTOR, CinemaLanguage.TAMIL, aliases = listOf("Thala Ajith")),
        p("Suriya", CinemaRole.ACTOR, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU),
        p("Dhanush", CinemaRole.ACTOR, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI),
        p("Vikram", CinemaRole.ACTOR, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, aliases = listOf("Chiyaan Vikram"), wiki = "Vikram (actor)"),
        p("Karthi", CinemaRole.ACTOR, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU),
        p("Sivakarthikeyan", CinemaRole.ACTOR, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, aliases = listOf("SK")),
        p("Vijay Sethupathi", CinemaRole.ACTOR, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI),
        p("Silambarasan TR", CinemaRole.ACTOR, CinemaLanguage.TAMIL, aliases = listOf("STR", "Simbu"), wiki = "Silambarasan"),
        p("Vishal", CinemaRole.ACTOR, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, wiki = "Vishal (actor)"),
        p("Arya", CinemaRole.ACTOR, CinemaLanguage.TAMIL, wiki = "Arya (actor)"),
        p("Jiiva", CinemaRole.ACTOR, CinemaLanguage.TAMIL),
        p("Ravi Mohan", CinemaRole.ACTOR, CinemaLanguage.TAMIL, aliases = listOf("Jayam Ravi"), wiki = "Jayam Ravi"),
        p("Pradeep Ranganathan", CinemaRole.ACTOR, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, emerging = true),
        p("Nayanthara", CinemaRole.ACTOR, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU),
        p("Trisha Krishnan", CinemaRole.ACTOR, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, aliases = listOf("Trisha")),

        // Malayalam Cinema Actors & Actresses
        p("Mohanlal", CinemaRole.ACTOR, CinemaLanguage.MALAYALAM),
        p("Mammootty", CinemaRole.ACTOR, CinemaLanguage.MALAYALAM),
        p("Fahadh Faasil", CinemaRole.ACTOR, CinemaLanguage.MALAYALAM, CinemaLanguage.TELUGU, CinemaLanguage.TAMIL),
        p("Dulquer Salmaan", CinemaRole.ACTOR, CinemaLanguage.MALAYALAM, CinemaLanguage.TELUGU, CinemaLanguage.TAMIL, CinemaLanguage.HINDI, aliases = listOf("DQ")),
        p("Prithviraj Sukumaran", CinemaRole.ACTOR, CinemaLanguage.MALAYALAM, CinemaLanguage.TELUGU),
        p("Tovino Thomas", CinemaRole.ACTOR, CinemaLanguage.MALAYALAM),
        p("Nivin Pauly", CinemaRole.ACTOR, CinemaLanguage.MALAYALAM),
        p("Asif Ali", CinemaRole.ACTOR, CinemaLanguage.MALAYALAM),
        p("Kunchacko Boban", CinemaRole.ACTOR, CinemaLanguage.MALAYALAM),
        p("Shane Nigam", CinemaRole.ACTOR, CinemaLanguage.MALAYALAM, emerging = true),
        p("Naslen K. Gafoor", CinemaRole.ACTOR, CinemaLanguage.MALAYALAM, aliases = listOf("Naslen"), emerging = true),
        p("Nazriya Nazim", CinemaRole.ACTOR, CinemaLanguage.MALAYALAM, CinemaLanguage.TELUGU),
        p("Parvathy Thiruvothu", CinemaRole.ACTOR, CinemaLanguage.MALAYALAM),
        p("Kalyani Priyadarshan", CinemaRole.ACTOR, CinemaLanguage.MALAYALAM, CinemaLanguage.TELUGU),

        // Kannada Cinema Actors & Actresses
        p("Yash", CinemaRole.ACTOR, CinemaLanguage.KANNADA, CinemaLanguage.TELUGU, CinemaLanguage.HINDI, wiki = "Yash (actor)"),
        p("Rishab Shetty", CinemaRole.ACTOR, CinemaLanguage.KANNADA),
        p("Rakshit Shetty", CinemaRole.ACTOR, CinemaLanguage.KANNADA),
        p("Puneeth Rajkumar", CinemaRole.ACTOR, CinemaLanguage.KANNADA, aliases = listOf("Appu")),
        p("Shiva Rajkumar", CinemaRole.ACTOR, CinemaLanguage.KANNADA),
        p("Sudeep", CinemaRole.ACTOR, CinemaLanguage.KANNADA, CinemaLanguage.TELUGU, aliases = listOf("Kiccha Sudeep"), wiki = "Sudeep"),
        p("Darshan", CinemaRole.ACTOR, CinemaLanguage.KANNADA, wiki = "Darshan (actor)"),
        p("Raj B. Shetty", CinemaRole.ACTOR, CinemaLanguage.KANNADA, emerging = true),
        p("Rukmini Vasanth", CinemaRole.ACTOR, CinemaLanguage.KANNADA, emerging = true),

        // English / Hollywood Actors & Actresses
        p("Tom Cruise", CinemaRole.ACTOR, CinemaLanguage.ENGLISH),
        p("Leonardo DiCaprio", CinemaRole.ACTOR, CinemaLanguage.ENGLISH),
        p("Robert Downey Jr.", CinemaRole.ACTOR, CinemaLanguage.ENGLISH, aliases = listOf("RDJ")),
        p("Brad Pitt", CinemaRole.ACTOR, CinemaLanguage.ENGLISH),
        p("Chris Hemsworth", CinemaRole.ACTOR, CinemaLanguage.ENGLISH),
        p("Christian Bale", CinemaRole.ACTOR, CinemaLanguage.ENGLISH),
        p("Ryan Reynolds", CinemaRole.ACTOR, CinemaLanguage.ENGLISH),
        p("Keanu Reeves", CinemaRole.ACTOR, CinemaLanguage.ENGLISH),
        p("Johnny Depp", CinemaRole.ACTOR, CinemaLanguage.ENGLISH),
        p("Cillian Murphy", CinemaRole.ACTOR, CinemaLanguage.ENGLISH),
        p("Tom Holland", CinemaRole.ACTOR, CinemaLanguage.ENGLISH),
        p("Ryan Gosling", CinemaRole.ACTOR, CinemaLanguage.ENGLISH),
        p("Timothée Chalamet", CinemaRole.ACTOR, CinemaLanguage.ENGLISH, aliases = listOf("Timothee Chalamet")),
        p("Zendaya", CinemaRole.ACTOR, CinemaLanguage.ENGLISH),
        p("Margot Robbie", CinemaRole.ACTOR, CinemaLanguage.ENGLISH),
        p("Emma Stone", CinemaRole.ACTOR, CinemaLanguage.ENGLISH),

        // Punjabi, Bengali & Marathi Actors
        p("Diljit Dosanjh", CinemaRole.ACTOR, CinemaLanguage.PUNJABI, CinemaLanguage.HINDI),
        p("Amrinder Gill", CinemaRole.ACTOR, CinemaLanguage.PUNJABI),
        p("Gippy Grewal", CinemaRole.ACTOR, CinemaLanguage.PUNJABI),
        p("Sargun Mehta", CinemaRole.ACTOR, CinemaLanguage.PUNJABI),
        p("Neeru Bajwa", CinemaRole.ACTOR, CinemaLanguage.PUNJABI),
        p("Prosenjit Chatterjee", CinemaRole.ACTOR, CinemaLanguage.BENGALI),
        p("Dev", CinemaRole.ACTOR, CinemaLanguage.BENGALI, wiki = "Dev (Bengali actor)"),
        p("Jisshu Sengupta", CinemaRole.ACTOR, CinemaLanguage.BENGALI),
        p("Swapnil Joshi", CinemaRole.ACTOR, CinemaLanguage.MARATHI),
        p("Sai Tamhankar", CinemaRole.ACTOR, CinemaLanguage.MARATHI),
    )

    private val seedComposers: List<CinemaPerson> = listOf(
        // Telugu & Pan-Indian Music Composers
        p("S.S. Thaman", CinemaRole.COMPOSER, CinemaLanguage.TELUGU, CinemaLanguage.TAMIL, aliases = listOf("Thaman", "Thaman S"), wiki = "Thaman S"),
        p("Devi Sri Prasad", CinemaRole.COMPOSER, CinemaLanguage.TELUGU, CinemaLanguage.TAMIL, aliases = listOf("DSP")),
        p("M.M. Keeravani", CinemaRole.COMPOSER, CinemaLanguage.TELUGU, CinemaLanguage.HINDI, aliases = listOf("Keeravani", "M. M. Kreem"), wiki = "M. M. Keeravani"),
        p("Mickey J Meyer", CinemaRole.COMPOSER, CinemaLanguage.TELUGU),
        p("Vivek Sagar", CinemaRole.COMPOSER, CinemaLanguage.TELUGU, emerging = true),
        p("Chaitan Bharadwaj", CinemaRole.COMPOSER, CinemaLanguage.TELUGU, emerging = true),
        p("Gopi Sundar", CinemaRole.COMPOSER, CinemaLanguage.TELUGU, CinemaLanguage.MALAYALAM),
        p("Mani Sharma", CinemaRole.COMPOSER, CinemaLanguage.TELUGU),
        p("Anup Rubens", CinemaRole.COMPOSER, CinemaLanguage.TELUGU),
        p("Bheems Ceciroleo", CinemaRole.COMPOSER, CinemaLanguage.TELUGU, emerging = true),
        p("Radhan", CinemaRole.COMPOSER, CinemaLanguage.TELUGU),
        p("Sricharan Pakala", CinemaRole.COMPOSER, CinemaLanguage.TELUGU, emerging = true),
        p("G.V. Prakash Kumar", CinemaRole.COMPOSER, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU),
        p("Santhosh Narayanan", CinemaRole.COMPOSER, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU),
        p("Anirudh Ravichander", CinemaRole.COMPOSER, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI, aliases = listOf("Anirudh")),
        p("A.R. Rahman", CinemaRole.COMPOSER, CinemaLanguage.TAMIL, CinemaLanguage.HINDI, CinemaLanguage.TELUGU, CinemaLanguage.MALAYALAM, CinemaLanguage.ENGLISH, aliases = listOf("AR Rahman", "Rahman"), wiki = "A. R. Rahman"),
        p("Koti", CinemaRole.COMPOSER, CinemaLanguage.TELUGU, wiki = "Saluri Koteswara Rao"),
        p("Chakri", CinemaRole.COMPOSER, CinemaLanguage.TELUGU, wiki = "Chakri (composer)"),
        p("R.P. Patnaik", CinemaRole.COMPOSER, CinemaLanguage.TELUGU, wiki = "R. P. Patnaik"),
        p("Sekhar Chandra", CinemaRole.COMPOSER, CinemaLanguage.TELUGU),
        p("Hesham Abdul Wahab", CinemaRole.COMPOSER, CinemaLanguage.MALAYALAM, CinemaLanguage.TELUGU),

        // Hindi Music Composers
        p("Pritam", CinemaRole.COMPOSER, CinemaLanguage.HINDI, aliases = listOf("Pritam Chakraborty")),
        p("Amit Trivedi", CinemaRole.COMPOSER, CinemaLanguage.HINDI),
        p("Vishal-Shekhar", CinemaRole.COMPOSER, CinemaLanguage.HINDI, aliases = listOf("Vishal Shekhar")),
        p("Shankar-Ehsaan-Loy", CinemaRole.COMPOSER, CinemaLanguage.HINDI, aliases = listOf("SEL")),
        p("Mithoon", CinemaRole.COMPOSER, CinemaLanguage.HINDI),
        p("Amaal Mallik", CinemaRole.COMPOSER, CinemaLanguage.HINDI),
        p("Tanishk Bagchi", CinemaRole.COMPOSER, CinemaLanguage.HINDI),
        p("Sachin-Jigar", CinemaRole.COMPOSER, CinemaLanguage.HINDI, aliases = listOf("Sachin Jigar")),
        p("Vishal Mishra", CinemaRole.COMPOSER, CinemaLanguage.HINDI),
        p("Jatin-Lalit", CinemaRole.COMPOSER, CinemaLanguage.HINDI),
        p("Nadeem-Shravan", CinemaRole.COMPOSER, CinemaLanguage.HINDI),
        p("Anu Malik", CinemaRole.COMPOSER, CinemaLanguage.HINDI),
        p("Himesh Reshammiya", CinemaRole.COMPOSER, CinemaLanguage.HINDI),
        p("Ram Sampath", CinemaRole.COMPOSER, CinemaLanguage.HINDI),
        p("Sanjay Leela Bhansali", CinemaRole.COMPOSER, CinemaLanguage.HINDI),
        p("Shashwat Sachdev", CinemaRole.COMPOSER, CinemaLanguage.HINDI, emerging = true),

        // Tamil Music Composers
        p("Harris Jayaraj", CinemaRole.COMPOSER, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU),
        p("Ilaiyaraaja", CinemaRole.COMPOSER, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.MALAYALAM, aliases = listOf("Ilayaraja")),
        p("Yuvan Shankar Raja", CinemaRole.COMPOSER, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, aliases = listOf("YSR", "Yuvan")),
        p("D. Imman", CinemaRole.COMPOSER, CinemaLanguage.TAMIL),
        p("Vijay Antony", CinemaRole.COMPOSER, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU),
        p("Sam C.S.", CinemaRole.COMPOSER, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.MALAYALAM, wiki = "Sam C. S."),
        p("Leon James", CinemaRole.COMPOSER, CinemaLanguage.TAMIL, emerging = true),
        p("Sean Roldan", CinemaRole.COMPOSER, CinemaLanguage.TAMIL),
        p("Ghibran", CinemaRole.COMPOSER, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU),
        p("Hiphop Tamizha", CinemaRole.COMPOSER, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU),
        p("Joshua Sridhar", CinemaRole.COMPOSER, CinemaLanguage.TAMIL),
        p("Justin Prabhakaran", CinemaRole.COMPOSER, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU),
        p("Govind Vasantha", CinemaRole.COMPOSER, CinemaLanguage.TAMIL, CinemaLanguage.MALAYALAM),
        p("Sai Abhyankkar", CinemaRole.COMPOSER, CinemaLanguage.TAMIL, emerging = true),

        // Malayalam Music Composers
        p("Sushin Shyam", CinemaRole.COMPOSER, CinemaLanguage.MALAYALAM),
        p("Deepak Dev", CinemaRole.COMPOSER, CinemaLanguage.MALAYALAM),
        p("Jakes Bejoy", CinemaRole.COMPOSER, CinemaLanguage.MALAYALAM, CinemaLanguage.TELUGU, CinemaLanguage.TAMIL),
        p("Shaan Rahman", CinemaRole.COMPOSER, CinemaLanguage.MALAYALAM),
        p("Rex Vijayan", CinemaRole.COMPOSER, CinemaLanguage.MALAYALAM),
        p("Vishnu Vijay", CinemaRole.COMPOSER, CinemaLanguage.MALAYALAM, emerging = true),
        p("Vidyasagar", CinemaRole.COMPOSER, CinemaLanguage.MALAYALAM, CinemaLanguage.TAMIL, wiki = "Vidyasagar (composer)"),
        p("Christo Xavier", CinemaRole.COMPOSER, CinemaLanguage.MALAYALAM, emerging = true),

        // Kannada Music Composers
        p("Ravi Basrur", CinemaRole.COMPOSER, CinemaLanguage.KANNADA, CinemaLanguage.TELUGU, CinemaLanguage.HINDI),
        p("B. Ajaneesh Loknath", CinemaRole.COMPOSER, CinemaLanguage.KANNADA, CinemaLanguage.TELUGU, aliases = listOf("Ajaneesh Loknath")),
        p("Arjun Janya", CinemaRole.COMPOSER, CinemaLanguage.KANNADA),
        p("Charan Raj", CinemaRole.COMPOSER, CinemaLanguage.KANNADA),
        p("V. Harikrishna", CinemaRole.COMPOSER, CinemaLanguage.KANNADA),
        p("Mano Murthy", CinemaRole.COMPOSER, CinemaLanguage.KANNADA),

        // English / Hollywood Film Score Composers
        p("Hans Zimmer", CinemaRole.COMPOSER, CinemaLanguage.ENGLISH),
        p("John Williams", CinemaRole.COMPOSER, CinemaLanguage.ENGLISH),
        p("Ludwig Göransson", CinemaRole.COMPOSER, CinemaLanguage.ENGLISH, aliases = listOf("Ludwig Goransson")),
        p("Michael Giacchino", CinemaRole.COMPOSER, CinemaLanguage.ENGLISH),
        p("Ramin Djawadi", CinemaRole.COMPOSER, CinemaLanguage.ENGLISH),
        p("Alan Silvestri", CinemaRole.COMPOSER, CinemaLanguage.ENGLISH),
        p("Howard Shore", CinemaRole.COMPOSER, CinemaLanguage.ENGLISH),
        p("James Newton Howard", CinemaRole.COMPOSER, CinemaLanguage.ENGLISH),
        p("Danny Elfman", CinemaRole.COMPOSER, CinemaLanguage.ENGLISH),
        p("Alexandre Desplat", CinemaRole.COMPOSER, CinemaLanguage.ENGLISH),
        p("James Horner", CinemaRole.COMPOSER, CinemaLanguage.ENGLISH),
        p("Thomas Newman", CinemaRole.COMPOSER, CinemaLanguage.ENGLISH),
        p("Trent Reznor", CinemaRole.COMPOSER, CinemaLanguage.ENGLISH),

        // Punjabi, Bengali & Marathi Composers
        p("B Praak", CinemaRole.COMPOSER, CinemaLanguage.PUNJABI, CinemaLanguage.HINDI),
        p("Jatinder Shah", CinemaRole.COMPOSER, CinemaLanguage.PUNJABI),
        p("Jaani", CinemaRole.COMPOSER, CinemaLanguage.PUNJABI, wiki = "Jaani (songwriter)"),
        p("Ikky", CinemaRole.COMPOSER, CinemaLanguage.PUNJABI, emerging = true),
        p("Anupam Roy", CinemaRole.COMPOSER, CinemaLanguage.BENGALI, CinemaLanguage.HINDI),
        p("Jeet Gannguli", CinemaRole.COMPOSER, CinemaLanguage.BENGALI, CinemaLanguage.HINDI),
        p("Ajay-Atul", CinemaRole.COMPOSER, CinemaLanguage.MARATHI, CinemaLanguage.HINDI),
    )

    private val seedIndependentArtists: List<CinemaPerson> = listOf(
        // Hindi Independent & Singer-Songwriters
        p("Anuv Jain", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.HINDI),
        p("Prateek Kuhad", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.HINDI, CinemaLanguage.ENGLISH),
        p("When Chai Met Toast", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.HINDI, CinemaLanguage.ENGLISH),
        p("The Local Train", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.HINDI),
        p("OAFF", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.HINDI, emerging = true),
        p("Zaeden", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.HINDI),
        p("Darshan Raval", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.HINDI),
        p("Armaan Malik", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.HINDI, CinemaLanguage.TELUGU, CinemaLanguage.ENGLISH),
        p("King", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.HINDI, wiki = "King (Indian singer)"),
        p("Jasleen Royal", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.HINDI),
        p("Aditya Rikhari", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.HINDI, emerging = true),
        p("Akshath", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.HINDI, aliases = listOf("Akshath Acharya"), emerging = true),
        p("Mitraz", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.HINDI, emerging = true),
        p("Twin Strings", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.HINDI, emerging = true),

        // English Artists & Singer-Songwriters
        p("Ed Sheeran", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.ENGLISH),
        p("Taylor Swift", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.ENGLISH),
        p("The Weeknd", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.ENGLISH),
        p("Billie Eilish", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.ENGLISH),
        p("Charlie Puth", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.ENGLISH),
        p("Bruno Mars", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.ENGLISH),
        p("Alan Walker", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.ENGLISH),
        p("Justin Bieber", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.ENGLISH),
        p("Ariana Grande", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.ENGLISH),
        p("Shawn Mendes", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.ENGLISH),
        p("Adele", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.ENGLISH),
        p("Dua Lipa", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.ENGLISH),
        p("Post Malone", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.ENGLISH),
        p("Harry Styles", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.ENGLISH),
        p("Lana Del Rey", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.ENGLISH),
        p("Coldplay", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.ENGLISH),
        p("Imagine Dragons", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.ENGLISH),
        p("OneRepublic", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.ENGLISH),
        p("Sia", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.ENGLISH),
        p("The Chainsmokers", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.ENGLISH),

        // Telugu, Tamil, Malayalam, Kannada & Punjabi Independent / Vocal Artists
        p("Sid Sriram", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.TELUGU, CinemaLanguage.TAMIL),
        p("Ram Miriyala", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.TELUGU, emerging = true),
        p("Mangli", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.TELUGU),
        p("anandbhaskar", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.TELUGU, aliases = listOf("Anand Bhaskar"), emerging = true),
        p("ChowRaasta", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.TELUGU, emerging = true),
        p("Pradeep Kumar", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.TAMIL, wiki = "Pradeep Kumar (musician)"),
        p("Kabir Cafe", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.HINDI),
        p("Agam", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.MALAYALAM, CinemaLanguage.TAMIL, wiki = "Agam (band)"),
        p("Thaikkudam Bridge", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.MALAYALAM),
        p("Job Kurian", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.MALAYALAM),
        p("Sithara Krishnakumar", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.MALAYALAM),
        p("Raghu Dixit", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.KANNADA),
        p("Sanjith Hegde", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.KANNADA),
        p("Vasuki Vaibhav", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.KANNADA, emerging = true),
        p("AP Dhillon", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.PUNJABI),
        p("Karan Aujla", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.PUNJABI),
        p("Shubh", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.PUNJABI, emerging = true),
        p("Guru Randhawa", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.PUNJABI, CinemaLanguage.HINDI),
        p("Harrdy Sandhu", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.PUNJABI),
        p("Shreya Ghoshal", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.BENGALI, CinemaLanguage.HINDI, CinemaLanguage.TELUGU, CinemaLanguage.TAMIL),
        p("Avadhoot Gupte", CinemaRole.INDEPENDENT_ARTIST, CinemaLanguage.MARATHI),
    )

    fun peopleForRole(
        role: CinemaRole,
        language: CinemaLanguage?,
        includeCrossLanguage: Boolean = false,
    ): List<CinemaPerson> {
        val base = when (role) {
            CinemaRole.ACTOR -> seedActors
            CinemaRole.COMPOSER -> seedComposers
            CinemaRole.INDEPENDENT_ARTIST -> seedIndependentArtists
        }
        val extra = dynamicPeople.values.filter { it.role == role }
        val combined = (base + extra).distinctBy { it.name.lowercase(Locale.ROOT) }
        return if (language == null || includeCrossLanguage) {
            // Put primary language matches first, followed by cross-language catalog.
            if (language == null) combined
            else combined.sortedByDescending { language in it.languages }
        } else {
            combined.filter { language in it.languages }
        }
    }

    /**
     * Registers a dynamically discovered artist under a verified [role] without
     * overwriting or duplicating existing profiles.
     */
    fun registerDynamicPerson(
        name: String,
        role: CinemaRole,
        language: CinemaLanguage,
    ): CinemaPerson? {
        val clean = name.trim()
        if (clean.length < 2) return null
        val allExisting = seedActors + seedComposers + seedIndependentArtists + dynamicPeople.values
        // Never assign an existing person to a conflicting role or duplicate them.
        val existing = allExisting.firstOrNull { it.name.equals(clean, ignoreCase = true) }
        if (existing != null) return existing.takeIf { it.role == role }

        val created = p(clean, role, language, emerging = true)
        dynamicPeople[created.id] = created
        return created
    }

    /**
     * Typo-tolerant search with spelling correction (Levenshtein + token prefix + aliases)
     * restricted strictly to [role]. When a user searches across names, cross-language
     * profiles of the same [role] are also searched so cross-language selection is effortless.
     */
    fun searchPeople(
        role: CinemaRole,
        query: String,
        preferredLanguage: CinemaLanguage?,
        crossLanguageSearch: Boolean = true,
        letterFilter: Char? = null,
    ): List<CinemaPerson> {
        val pool = peopleForRole(role, preferredLanguage, includeCrossLanguage = crossLanguageSearch || query.isNotBlank())
            .let { list ->
                if (letterFilter != null) list.filter { it.firstLetter == letterFilter.uppercaseChar() }
                else list
            }
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return pool

        return pool.mapNotNull { person ->
            val score = fuzzyMatchScore(q, person, preferredLanguage)
            if (score > 0) person to score else null
        }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    private fun fuzzyMatchScore(query: String, person: CinemaPerson, preferredLanguage: CinemaLanguage?): Int {
        val candidates = listOf(person.name) + person.aliases
        var best = 0
        for (cand in candidates) {
            val lower = cand.lowercase(Locale.ROOT)
            val normCand = lower.replace(Regex("[^a-z0-9\\s]"), "").trim()
            val normQ = query.replace(Regex("[^a-z0-9\\s]"), "").trim()
            if (normQ.isEmpty()) continue
            val s = when {
                lower == query || normCand == normQ -> 100
                lower.startsWith(query) || normCand.startsWith(normQ) -> 90
                normCand.split(Regex("\\s+")).any { it.startsWith(normQ) } -> 82
                lower.contains(query) || normCand.contains(normQ) -> 72
                else -> {
                    val tokens = normCand.split(Regex("\\s+"))
                    val minDist = (listOf(normCand) + tokens).minOf { levenshtein(normQ, it) }
                    val threshold = when {
                        normQ.length <= 4 -> 1
                        normQ.length <= 8 -> 2
                        else -> 3
                    }
                    if (minDist <= threshold) 60 - minDist * 10 else 0
                }
            }
            if (s > best) best = s
        }
        if (best > 0 && preferredLanguage != null && preferredLanguage in person.languages) {
            best += 5
        }
        return best
    }

    internal fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in a.indices) {
            curr[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                curr[j + 1] = min(min(curr[j] + 1, prev[j + 1] + 1), prev[j] + cost)
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }

    fun buildActorQuery(
        actorName: String,
        language: CinemaLanguage?,
        category: CinemaMusicCategory,
    ): String {
        val langPart = language?.displayName?.plus(" ") ?: ""
        return "${actorName.trim()} ${langPart}${category.querySuffix}".trim()
    }

    /** Formats credit label safely without inventing missing metadata. */
    fun creditOrUnavailable(song: Song): String {
        val parts = listOfNotNull(
            song.artist.takeIf { it.isNotBlank() },
            song.albumName?.takeIf { it.isNotBlank() },
        )
        return if (parts.isEmpty()) "Official credit unavailable" else parts.joinToString(" • ")
    }
}
