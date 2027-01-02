package com.music.hellomusic.data.cinema

import com.music.hellomusic.data.YtMusicRepository
import com.music.hellomusic.data.model.SearchFilter
import com.music.hellomusic.data.model.SearchResult
import com.music.hellomusic.data.model.Song
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class VerifiedFilmRecord(
    val title: String,
    val year: Int,
    val actors: List<String>,
    val composers: List<String>,
    val languages: Set<CinemaLanguage>,
    val aliases: List<String> = emptyList(),
)

sealed class CinemaAlternative {
    abstract val title: String
    abstract val subtitle: String
    abstract val person: CinemaPerson?
    abstract val targetSelection: CinemaSelection

    data class TryComposer(
        override val person: CinemaPerson,
        val filmExamples: List<String>,
        override val targetSelection: CinemaSelection,
    ) : CinemaAlternative() {
        override val title: String get() = person.name
        override val subtitle: String
            get() = "${filmExamples.size} verified ${targetSelection.language.displayName} film${if (filmExamples.size == 1) "" else "s"} (${filmExamples.take(2).joinToString(", ")})"
    }

    data class TryActor(
        override val person: CinemaPerson,
        val filmExamples: List<String>,
        override val targetSelection: CinemaSelection,
    ) : CinemaAlternative() {
        override val title: String get() = person.name
        override val subtitle: String
            get() = "${filmExamples.size} verified ${targetSelection.language.displayName} film${if (filmExamples.size == 1) "" else "s"} (${filmExamples.take(2).joinToString(", ")})"
    }

    data class TryLanguage(
        val language: CinemaLanguage,
        val filmExamples: List<String>,
        override val targetSelection: CinemaSelection,
    ) : CinemaAlternative() {
        override val person: CinemaPerson? get() = null
        override val title: String get() = "Switch to ${language.displayName}"
        override val subtitle: String
            get() = "Available in ${language.displayName} (${filmExamples.take(2).joinToString(", ")})"
    }
}

/**
 * Holds the active Hello Cinema filter during playback so AutoPlay, queue
 * extensions, and shuffles strictly honor the user's exact selection and stop
 * cleanly rather than introducing unrelated tracks.
 */
object HelloCinemaSessionGate {
    private val _activeSelection = MutableStateFlow<CinemaSelection?>(null)
    val activeSelection: StateFlow<CinemaSelection?> = _activeSelection.asStateFlow()

    fun activate(selection: CinemaSelection) {
        _activeSelection.value = selection
    }

    fun clear() {
        _activeSelection.value = null
    }
}

/**
 * Strict Multi-Condition Song Matching & Alternative Suggestion Engine for Hello Cinema.
 *
 * Enforces ALL selected criteria (Actor, Composer, Independent Artist, Language,
 * and Music Category / BGM Only). Never substitutes another actor, another composer,
 * or another language silently.
 */
object HelloCinemaMatcher {

    val verifiedFilms: List<VerifiedFilmRecord> = listOf(
        // Telugu & Pan-Indian releases (including verified multi-language dubs)
        VerifiedFilmRecord("Dookudu", 2011, listOf("Mahesh Babu", "Samantha Ruth Prabhu"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Businessman", 2012, listOf("Mahesh Babu"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Aagadu", 2014, listOf("Mahesh Babu"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Sarkaru Vaari Paata", 2022, listOf("Mahesh Babu"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Guntur Kaaram", 2024, listOf("Mahesh Babu", "Sreeleela"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Athadu", 2005, listOf("Mahesh Babu", "Trisha Krishnan"), listOf("Mani Sharma"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Pokiri", 2006, listOf("Mahesh Babu"), listOf("Mani Sharma"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Khaleja", 2010, listOf("Mahesh Babu"), listOf("Mani Sharma"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Srimanthudu", 2015, listOf("Mahesh Babu", "Shruti Haasan"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Bharat Ane Nenu", 2018, listOf("Mahesh Babu", "Kiara Advani"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Maharshi", 2019, listOf("Mahesh Babu"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Seethamma Vakitlo Sirimalle Chettu", 2013, listOf("Mahesh Babu", "Venkatesh", "Samantha Ruth Prabhu"), listOf("Mickey J Meyer"), setOf(CinemaLanguage.TELUGU), aliases = listOf("SVSC")),

        VerifiedFilmRecord("Chatrapathi", 2005, listOf("Prabhas"), listOf("M.M. Keeravani"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Varsham", 2004, listOf("Prabhas", "Trisha Krishnan"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Pournami", 2006, listOf("Prabhas", "Trisha Krishnan"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Mr. Perfect", 2011, listOf("Prabhas"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Billa", 2009, listOf("Prabhas"), listOf("Mani Sharma"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Ek Niranjan", 2009, listOf("Prabhas"), listOf("Mani Sharma"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Radhe Shyam", 2022, listOf("Prabhas"), listOf("Justin Prabhakaran", "S.S. Thaman", "Mithoon"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.HINDI, CinemaLanguage.TAMIL, CinemaLanguage.MALAYALAM)),
        VerifiedFilmRecord("The Raja Saab", 2025, listOf("Prabhas"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.HINDI, CinemaLanguage.TAMIL), aliases = listOf("Raja Saab", "RajaSaab")),
        VerifiedFilmRecord("Adipurush", 2023, listOf("Prabhas", "Kriti Sanon"), listOf("Ajay-Atul"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.HINDI, CinemaLanguage.TAMIL)),
        VerifiedFilmRecord("Saaho", 2019, listOf("Prabhas", "Shraddha Kapoor"), listOf("Tanishk Bagchi", "Ghibran"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.HINDI, CinemaLanguage.TAMIL)),
        VerifiedFilmRecord("Baahubali: The Beginning", 2015, listOf("Prabhas"), listOf("M.M. Keeravani"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.TAMIL, CinemaLanguage.HINDI, CinemaLanguage.MALAYALAM), aliases = listOf("Baahubali", "Bahubali")),
        VerifiedFilmRecord("Baahubali 2: The Conclusion", 2017, listOf("Prabhas"), listOf("M.M. Keeravani"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.TAMIL, CinemaLanguage.HINDI, CinemaLanguage.MALAYALAM), aliases = listOf("Baahubali 2", "Bahubali 2")),
        VerifiedFilmRecord("Mirchi", 2013, listOf("Prabhas"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Darling", 2010, listOf("Prabhas"), listOf("G.V. Prakash Kumar"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Salaar", 2023, listOf("Prabhas", "Prithviraj Sukumaran"), listOf("Ravi Basrur"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.KANNADA, CinemaLanguage.HINDI, CinemaLanguage.TAMIL, CinemaLanguage.MALAYALAM)),
        VerifiedFilmRecord("Kalki 2898 AD", 2024, listOf("Prabhas", "Deepika Padukone", "Kamal Haasan"), listOf("Santhosh Narayanan"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.HINDI, CinemaLanguage.TAMIL, CinemaLanguage.MALAYALAM, CinemaLanguage.KANNADA), aliases = listOf("Kalki")),

        VerifiedFilmRecord("RRR", 2022, listOf("Jr NTR", "Ram Charan", "Alia Bhatt"), listOf("M.M. Keeravani"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.HINDI, CinemaLanguage.TAMIL, CinemaLanguage.MALAYALAM, CinemaLanguage.KANNADA)),
        VerifiedFilmRecord("Devara", 2024, listOf("Jr NTR"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.HINDI, CinemaLanguage.TAMIL, CinemaLanguage.MALAYALAM, CinemaLanguage.KANNADA), aliases = listOf("Devara Part 1")),
        VerifiedFilmRecord("Aravinda Sametha", 2018, listOf("Jr NTR"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Janatha Garage", 2016, listOf("Jr NTR", "Mohanlal", "Samantha Ruth Prabhu"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.MALAYALAM)),
        VerifiedFilmRecord("Nannaku Prematho", 2016, listOf("Jr NTR"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU)),

        VerifiedFilmRecord("Arya", 2004, listOf("Allu Arjun"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Arya 2", 2009, listOf("Allu Arjun"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Julayi", 2012, listOf("Allu Arjun"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Pushpa: The Rise", 2021, listOf("Allu Arjun", "Rashmika Mandanna", "Fahadh Faasil"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.HINDI, CinemaLanguage.TAMIL, CinemaLanguage.MALAYALAM, CinemaLanguage.KANNADA), aliases = listOf("Pushpa")),
        VerifiedFilmRecord("Pushpa 2: The Rule", 2024, listOf("Allu Arjun", "Rashmika Mandanna", "Fahadh Faasil"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.HINDI, CinemaLanguage.TAMIL, CinemaLanguage.MALAYALAM, CinemaLanguage.KANNADA), aliases = listOf("Pushpa 2")),
        VerifiedFilmRecord("Ala Vaikunthapurramuloo", 2020, listOf("Allu Arjun"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU), aliases = listOf("AVPL")),
        VerifiedFilmRecord("Race Gurram", 2014, listOf("Allu Arjun"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU)),

        VerifiedFilmRecord("Rangasthalam", 2018, listOf("Ram Charan", "Samantha Ruth Prabhu"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Magadheera", 2009, listOf("Ram Charan"), listOf("M.M. Keeravani"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Orange", 2010, listOf("Ram Charan"), listOf("Harris Jayaraj"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Dhruva", 2016, listOf("Ram Charan"), listOf("Hiphop Tamizha"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Game Changer", 2025, listOf("Ram Charan", "Kiara Advani"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.TAMIL, CinemaLanguage.HINDI)),

        VerifiedFilmRecord("Gabbar Singh", 2012, listOf("Pawan Kalyan"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Attarintiki Daredi", 2013, listOf("Pawan Kalyan", "Samantha Ruth Prabhu"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Jalsa", 2008, listOf("Pawan Kalyan"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Bheemla Nayak", 2022, listOf("Pawan Kalyan"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("OG", 2025, listOf("Pawan Kalyan"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU), aliases = listOf("They Call Him OG")),
        VerifiedFilmRecord("Agnyaathavaasi", 2018, listOf("Pawan Kalyan"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.TELUGU)),

        VerifiedFilmRecord("Jersey", 2019, listOf("Nani"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Gang Leader", 2019, listOf("Nani"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Dasara", 2023, listOf("Nani"), listOf("Santhosh Narayanan"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.TAMIL, CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Hi Nanna", 2023, listOf("Nani", "Mrunal Thakur"), listOf("Hesham Abdul Wahab"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.TAMIL, CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Saripodhaa Sanivaaram", 2024, listOf("Nani", "SJ Suryah"), listOf("Jakes Bejoy"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.TAMIL), aliases = listOf("Surya's Saturday")),
        VerifiedFilmRecord("Shyam Singha Roy", 2021, listOf("Nani", "Sai Pallavi"), listOf("Mickey J Meyer"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Ante Sundaraniki", 2022, listOf("Nani", "Nazriya Nazim"), listOf("Vivek Sagar"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Tuck Jagadish", 2021, listOf("Nani"), listOf("S.S. Thaman", "Gopi Sundar"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Ninnu Kori", 2017, listOf("Nani"), listOf("Gopi Sundar"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Eega", 2012, listOf("Nani", "Samantha Ruth Prabhu", "Sudeep"), listOf("M.M. Keeravani"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.TAMIL), aliases = listOf("Naan Ee")),
        VerifiedFilmRecord("Kick", 2009, listOf("Ravi Teja"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Krack", 2021, listOf("Ravi Teja"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Dhamaka", 2022, listOf("Ravi Teja", "Sreeleela"), listOf("Bheems Ceciroleo"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Akhanda", 2021, listOf("Balakrishna"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Veera Simha Reddy", 2023, listOf("Balakrishna"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Bhagavanth Kesari", 2023, listOf("Balakrishna", "Sreeleela"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Daaku Maharaaj", 2025, listOf("Balakrishna"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Legend", 2014, listOf("Balakrishna"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Waltair Veerayya", 2023, listOf("Chiranjeevi", "Ravi Teja"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Khaidi No. 150", 2017, listOf("Chiranjeevi"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Indra", 2002, listOf("Chiranjeevi"), listOf("Mani Sharma"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("DJ Tillu", 2022, listOf("Siddhu Jonnalagadda"), listOf("Sricharan Pakala", "Ram Miriyala", "S.S. Thaman"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Tillu Square", 2024, listOf("Siddhu Jonnalagadda"), listOf("Ram Miriyala", "Achu Rajamani", "Bheems Ceciroleo"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Hanu-Man", 2024, listOf("Teja Sajja"), listOf("GowraHari", "Anudeep Dev"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.HINDI, CinemaLanguage.TAMIL), aliases = listOf("HanuMan")),
        VerifiedFilmRecord("Major", 2022, listOf("Adivi Sesh"), listOf("Sricharan Pakala"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Goodachari", 2018, listOf("Adivi Sesh"), listOf("Sricharan Pakala"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("iSmart Shankar", 2019, listOf("Ram Pothineni"), listOf("Mani Sharma"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Skanda", 2023, listOf("Ram Pothineni", "Sreeleela"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Bheeshma", 2020, listOf("Nithiin", "Rashmika Mandanna"), listOf("Mahati Swara Sagar"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("A Aa", 2016, listOf("Nithiin", "Samantha Ruth Prabhu"), listOf("Mickey J Meyer"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Ishq", 2012, listOf("Nithiin"), listOf("Anup Rubens"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Majili", 2019, listOf("Naga Chaitanya", "Samantha Ruth Prabhu"), listOf("Gopi Sundar", "S.S. Thaman"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Ye Maaya Chesave", 2010, listOf("Naga Chaitanya", "Samantha Ruth Prabhu"), listOf("A.R. Rahman"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Love Story", 2021, listOf("Naga Chaitanya", "Sai Pallavi"), listOf("Pawan Ch"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Thandel", 2025, listOf("Naga Chaitanya", "Sai Pallavi"), listOf("Devi Sri Prasad"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Fidaa", 2017, listOf("Varun Tej", "Sai Pallavi"), listOf("Shakthikanth Karthick"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Tholi Prema", 2018, listOf("Varun Tej"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Virupaksha", 2023, listOf("Sai Dharam Tej"), listOf("B. Ajaneesh Loknath"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Bro", 2023, listOf("Pawan Kalyan", "Sai Dharam Tej"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Shatamanam Bhavati", 2017, listOf("Sharwanand"), listOf("Mickey J Meyer"), setOf(CinemaLanguage.TELUGU)),

        VerifiedFilmRecord("Geetha Govindam", 2018, listOf("Vijay Deverakonda", "Rashmika Mandanna"), listOf("Gopi Sundar"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Dear Comrade", 2019, listOf("Vijay Deverakonda", "Rashmika Mandanna"), listOf("Justin Prabhakaran"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.TAMIL, CinemaLanguage.MALAYALAM, CinemaLanguage.KANNADA)),
        VerifiedFilmRecord("Arjun Reddy", 2017, listOf("Vijay Deverakonda"), listOf("Radhan"), setOf(CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Kushi", 2023, listOf("Vijay Deverakonda", "Samantha Ruth Prabhu"), listOf("Hesham Abdul Wahab"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.TAMIL, CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Sita Ramam", 2022, listOf("Dulquer Salmaan", "Mrunal Thakur", "Rashmika Mandanna"), listOf("Vishal Chandrashekhar"), setOf(CinemaLanguage.TELUGU, CinemaLanguage.TAMIL, CinemaLanguage.MALAYALAM, CinemaLanguage.HINDI)),

        // Tamil & Cross-Language Dubbed Films (Rajinikanth, Vijay, Kamal, Suriya, Dhanush, Ajith, Vikram, SK)
        VerifiedFilmRecord("Petta", 2019, listOf("Rajinikanth", "Vijay Sethupathi", "Trisha Krishnan"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Darbar", 2020, listOf("Rajinikanth", "Nayanthara"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Jailer", 2023, listOf("Rajinikanth", "Mohanlal", "Shiva Rajkumar"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI, CinemaLanguage.KANNADA)),
        VerifiedFilmRecord("Vettaiyan", 2024, listOf("Rajinikanth"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Coolie", 2025, listOf("Rajinikanth"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Enthiran", 2010, listOf("Rajinikanth"), listOf("A.R. Rahman"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI), aliases = listOf("Robo", "Robot")),
        VerifiedFilmRecord("Sivaji", 2007, listOf("Rajinikanth"), listOf("A.R. Rahman"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Padayappa", 1999, listOf("Rajinikanth"), listOf("A.R. Rahman"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU), aliases = listOf("Narasimha")),
        VerifiedFilmRecord("Kabali", 2016, listOf("Rajinikanth"), listOf("Santhosh Narayanan"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Kaala", 2018, listOf("Rajinikanth"), listOf("Santhosh Narayanan"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Thalapathi", 1991, listOf("Rajinikanth", "Mammootty"), listOf("Ilaiyaraaja"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU)),

        VerifiedFilmRecord("Kaththi", 2014, listOf("Vijay", "Samantha Ruth Prabhu"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.TAMIL)),
        VerifiedFilmRecord("Master", 2021, listOf("Vijay", "Vijay Sethupathi"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Beast", 2022, listOf("Vijay"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI), aliases = listOf("Raw")),
        VerifiedFilmRecord("Leo", 2023, listOf("Vijay", "Trisha Krishnan"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI, CinemaLanguage.KANNADA)),
        VerifiedFilmRecord("Mersal", 2017, listOf("Vijay", "Samantha Ruth Prabhu"), listOf("A.R. Rahman"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU), aliases = listOf("Adirindhi")),
        VerifiedFilmRecord("Bigil", 2019, listOf("Vijay", "Nayanthara"), listOf("A.R. Rahman"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU), aliases = listOf("Whistle")),
        VerifiedFilmRecord("Sarkar", 2018, listOf("Vijay"), listOf("A.R. Rahman"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Varisu", 2023, listOf("Vijay", "Rashmika Mandanna"), listOf("S.S. Thaman"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI), aliases = listOf("Vaarasudu")),
        VerifiedFilmRecord("The Greatest of All Time", 2024, listOf("Vijay"), listOf("Yuvan Shankar Raja"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI), aliases = listOf("GOAT")),
        VerifiedFilmRecord("Theri", 2016, listOf("Vijay", "Samantha Ruth Prabhu"), listOf("G.V. Prakash Kumar"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU), aliases = listOf("Policeodu")),

        VerifiedFilmRecord("Vikram", 2022, listOf("Kamal Haasan", "Vijay Sethupathi", "Fahadh Faasil", "Suriya"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI)),
        VerifiedFilmRecord("3", 2012, listOf("Dhanush", "Shruti Haasan"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Velaiilla Pattadhari", 2014, listOf("Dhanush"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU), aliases = listOf("VIP", "Raghuvaran B.Tech")),
        VerifiedFilmRecord("Thiruchitrambalam", 2022, listOf("Dhanush", "Nithya Menen"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU), aliases = listOf("Thiru")),
        VerifiedFilmRecord("Vaathi", 2023, listOf("Dhanush"), listOf("G.V. Prakash Kumar"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU), aliases = listOf("Sir")),
        VerifiedFilmRecord("Asuran", 2019, listOf("Dhanush"), listOf("G.V. Prakash Kumar"), setOf(CinemaLanguage.TAMIL)),
        VerifiedFilmRecord("Vaaranam Aayiram", 2008, listOf("Suriya"), listOf("Harris Jayaraj"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU), aliases = listOf("Surya S/o Krishnan")),
        VerifiedFilmRecord("Ghajini", 2005, listOf("Suriya", "Aamir Khan"), listOf("Harris Jayaraj", "A.R. Rahman"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Soorarai Pottru", 2020, listOf("Suriya"), listOf("G.V. Prakash Kumar"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU), aliases = listOf("Aakaasam Nee Haddhu Ra")),
        VerifiedFilmRecord("Doctor", 2021, listOf("Sivakarthikeyan"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU), aliases = listOf("Varun Doctor")),
        VerifiedFilmRecord("Don", 2022, listOf("Sivakarthikeyan"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Amaran", 2024, listOf("Sivakarthikeyan", "Sai Pallavi"), listOf("G.V. Prakash Kumar"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Mankatha", 2011, listOf("Ajith Kumar"), listOf("Yuvan Shankar Raja"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Vedalam", 2015, listOf("Ajith Kumar"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.TAMIL)),
        VerifiedFilmRecord("Ponniyin Selvan", 2022, listOf("Vikram", "Karthi", "Ravi Mohan", "Trisha Krishnan"), listOf("A.R. Rahman"), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI), aliases = listOf("PS-1", "PS-2", "Ponniyin Selvan 1", "Ponniyin Selvan 2")),
        VerifiedFilmRecord("Kaithi", 2019, listOf("Karthi"), listOf("Sam C.S."), setOf(CinemaLanguage.TAMIL, CinemaLanguage.TELUGU), aliases = listOf("Khaidi")),
        VerifiedFilmRecord("96", 2018, listOf("Vijay Sethupathi", "Trisha Krishnan"), listOf("Govind Vasantha"), setOf(CinemaLanguage.TAMIL)),

        // Hindi Cinema Films
        VerifiedFilmRecord("Dil Se..", 1998, listOf("Shah Rukh Khan"), listOf("A.R. Rahman"), setOf(CinemaLanguage.HINDI, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU), aliases = listOf("Dil Se", "Uyire", "Prematho")),
        VerifiedFilmRecord("Swades", 2004, listOf("Shah Rukh Khan"), listOf("A.R. Rahman"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Jab Tak Hai Jaan", 2012, listOf("Shah Rukh Khan", "Katrina Kaif"), listOf("A.R. Rahman"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Jawan", 2023, listOf("Shah Rukh Khan", "Nayanthara", "Vijay Sethupathi", "Deepika Padukone"), listOf("Anirudh Ravichander"), setOf(CinemaLanguage.HINDI, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Pathaan", 2023, listOf("Shah Rukh Khan", "Deepika Padukone"), listOf("Vishal-Shekhar"), setOf(CinemaLanguage.HINDI, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Om Shanti Om", 2007, listOf("Shah Rukh Khan", "Deepika Padukone"), listOf("Vishal-Shekhar"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Chennai Express", 2013, listOf("Shah Rukh Khan", "Deepika Padukone"), listOf("Vishal-Shekhar"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Dilwale", 2015, listOf("Shah Rukh Khan", "Varun Dhawan", "Kriti Sanon"), listOf("Pritam"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Jab Harry Met Sejal", 2017, listOf("Shah Rukh Khan"), listOf("Pritam"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Dunki", 2023, listOf("Shah Rukh Khan"), listOf("Pritam"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Kal Ho Naa Ho", 2003, listOf("Shah Rukh Khan"), listOf("Shankar-Ehsaan-Loy"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Kabhi Khushi Kabhie Gham", 2001, listOf("Shah Rukh Khan", "Hrithik Roshan"), listOf("Jatin-Lalit"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Dilwale Dulhania Le Jayenge", 1995, listOf("Shah Rukh Khan"), listOf("Jatin-Lalit"), setOf(CinemaLanguage.HINDI), aliases = listOf("DDLJ")),

        VerifiedFilmRecord("Rockstar", 2011, listOf("Ranbir Kapoor"), listOf("A.R. Rahman"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Tamasha", 2015, listOf("Ranbir Kapoor", "Deepika Padukone"), listOf("A.R. Rahman"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Yeh Jawaani Hai Deewani", 2013, listOf("Ranbir Kapoor", "Deepika Padukone", "Aditya Roy Kapur"), listOf("Pritam"), setOf(CinemaLanguage.HINDI), aliases = listOf("YJHD")),
        VerifiedFilmRecord("Ae Dil Hai Mushkil", 2016, listOf("Ranbir Kapoor"), listOf("Pritam"), setOf(CinemaLanguage.HINDI), aliases = listOf("ADHM")),
        VerifiedFilmRecord("Barfi!", 2012, listOf("Ranbir Kapoor"), listOf("Pritam"), setOf(CinemaLanguage.HINDI), aliases = listOf("Barfi")),
        VerifiedFilmRecord("Brahmastra", 2022, listOf("Ranbir Kapoor", "Alia Bhatt"), listOf("Pritam"), setOf(CinemaLanguage.HINDI, CinemaLanguage.TELUGU, CinemaLanguage.TAMIL)),
        VerifiedFilmRecord("Animal", 2023, listOf("Ranbir Kapoor", "Rashmika Mandanna"), listOf("Pritam", "Vishal Mishra", "Harshavardhan Rameshwar"), setOf(CinemaLanguage.HINDI, CinemaLanguage.TELUGU, CinemaLanguage.TAMIL)),
        VerifiedFilmRecord("Wake Up Sid", 2009, listOf("Ranbir Kapoor"), listOf("Shankar-Ehsaan-Loy", "Amit Trivedi"), setOf(CinemaLanguage.HINDI)),

        VerifiedFilmRecord("Kabir Singh", 2019, listOf("Shahid Kapoor", "Kiara Advani"), listOf("Vishal Mishra", "Mithoon", "Amaal Mallik", "Sachet-Parampara"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Jab We Met", 2007, listOf("Shahid Kapoor"), listOf("Pritam"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Aashiqui 2", 2013, listOf("Aditya Roy Kapur", "Shraddha Kapoor"), listOf("Mithoon", "Jeet Gannguli", "Ankit Tiwari"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Ek Villain", 2014, listOf("Sidharth Malhotra", "Shraddha Kapoor"), listOf("Mithoon", "Ankit Tiwari"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Shershaah", 2021, listOf("Sidharth Malhotra", "Kiara Advani"), listOf("Tanishk Bagchi", "Jasleen Royal", "B Praak"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("War", 2019, listOf("Hrithik Roshan", "Tiger Shroff"), listOf("Vishal-Shekhar"), setOf(CinemaLanguage.HINDI, CinemaLanguage.TELUGU, CinemaLanguage.TAMIL)),
        VerifiedFilmRecord("Zindagi Na Milegi Dobara", 2011, listOf("Hrithik Roshan"), listOf("Shankar-Ehsaan-Loy"), setOf(CinemaLanguage.HINDI), aliases = listOf("ZNMD")),
        VerifiedFilmRecord("Bajrangi Bhaijaan", 2015, listOf("Salman Khan"), listOf("Pritam"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Tiger Zinda Hai", 2017, listOf("Salman Khan", "Katrina Kaif"), listOf("Vishal-Shekhar"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Dangal", 2016, listOf("Aamir Khan"), listOf("Pritam"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("3 Idiots", 2009, listOf("Aamir Khan"), listOf("Shantanu Moitra"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Lagaan", 2001, listOf("Aamir Khan"), listOf("A.R. Rahman"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Jannat", 2008, listOf("Emraan Hashmi"), listOf("Pritam"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Awarapan", 2007, listOf("Emraan Hashmi"), listOf("Pritam"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Bhool Bhulaiyaa 2", 2022, listOf("Kartik Aaryan", "Kiara Advani"), listOf("Pritam", "Tanishk Bagchi"), setOf(CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Stree 2", 2024, listOf("Rajkummar Rao", "Shraddha Kapoor"), listOf("Sachin-Jigar"), setOf(CinemaLanguage.HINDI)),

        // Malayalam Films
        VerifiedFilmRecord("Lucifer", 2019, listOf("Mohanlal", "Prithviraj Sukumaran", "Tovino Thomas"), listOf("Deepak Dev"), setOf(CinemaLanguage.MALAYALAM, CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Udayananu Tharam", 2005, listOf("Mohanlal"), listOf("Deepak Dev"), setOf(CinemaLanguage.MALAYALAM)),
        VerifiedFilmRecord("Pulimurugan", 2016, listOf("Mohanlal"), listOf("Gopi Sundar"), setOf(CinemaLanguage.MALAYALAM, CinemaLanguage.TELUGU)),
        VerifiedFilmRecord("Bheeshma Parvam", 2022, listOf("Mammootty"), listOf("Sushin Shyam"), setOf(CinemaLanguage.MALAYALAM)),
        VerifiedFilmRecord("Bramayugam", 2024, listOf("Mammootty"), listOf("Christo Xavier"), setOf(CinemaLanguage.MALAYALAM)),
        VerifiedFilmRecord("Aavesham", 2024, listOf("Fahadh Faasil"), listOf("Sushin Shyam"), setOf(CinemaLanguage.MALAYALAM)),
        VerifiedFilmRecord("Kumbalangi Nights", 2019, listOf("Fahadh Faasil", "Shane Nigam"), listOf("Sushin Shyam"), setOf(CinemaLanguage.MALAYALAM)),
        VerifiedFilmRecord("Bangalore Days", 2014, listOf("Dulquer Salmaan", "Fahadh Faasil", "Nivin Pauly", "Nazriya Nazim", "Parvathy Thiruvothu"), listOf("Gopi Sundar"), setOf(CinemaLanguage.MALAYALAM)),
        VerifiedFilmRecord("Charlie", 2015, listOf("Dulquer Salmaan", "Parvathy Thiruvothu"), listOf("Gopi Sundar"), setOf(CinemaLanguage.MALAYALAM)),
        VerifiedFilmRecord("King of Kotha", 2023, listOf("Dulquer Salmaan"), listOf("Jakes Bejoy", "Shaan Rahman"), setOf(CinemaLanguage.MALAYALAM, CinemaLanguage.TELUGU, CinemaLanguage.TAMIL)),
        VerifiedFilmRecord("Premam", 2015, listOf("Nivin Pauly", "Sai Pallavi"), listOf("Rajesh Murugesan"), setOf(CinemaLanguage.MALAYALAM)),
        VerifiedFilmRecord("Thallumaala", 2022, listOf("Tovino Thomas", "Kalyani Priyadarshan"), listOf("Vishnu Vijay"), setOf(CinemaLanguage.MALAYALAM)),
        VerifiedFilmRecord("Premalu", 2024, listOf("Naslen K. Gafoor"), listOf("Vishnu Vijay"), setOf(CinemaLanguage.MALAYALAM, CinemaLanguage.TELUGU, CinemaLanguage.TAMIL)),
        VerifiedFilmRecord("Hridayam", 2022, listOf("Pranav Mohanlal", "Kalyani Priyadarshan"), listOf("Hesham Abdul Wahab"), setOf(CinemaLanguage.MALAYALAM)),
        VerifiedFilmRecord("Aadujeevitham", 2024, listOf("Prithviraj Sukumaran"), listOf("A.R. Rahman"), setOf(CinemaLanguage.MALAYALAM, CinemaLanguage.TAMIL, CinemaLanguage.TELUGU, CinemaLanguage.HINDI), aliases = listOf("The Goat Life")),

        // Kannada Films
        VerifiedFilmRecord("K.G.F: Chapter 1", 2018, listOf("Yash"), listOf("Ravi Basrur"), setOf(CinemaLanguage.KANNADA, CinemaLanguage.TELUGU, CinemaLanguage.HINDI, CinemaLanguage.TAMIL, CinemaLanguage.MALAYALAM), aliases = listOf("KGF", "KGF 1", "KGF Chapter 1")),
        VerifiedFilmRecord("K.G.F: Chapter 2", 2022, listOf("Yash"), listOf("Ravi Basrur"), setOf(CinemaLanguage.KANNADA, CinemaLanguage.TELUGU, CinemaLanguage.HINDI, CinemaLanguage.TAMIL, CinemaLanguage.MALAYALAM), aliases = listOf("KGF 2", "KGF Chapter 2")),
        VerifiedFilmRecord("Kantara", 2022, listOf("Rishab Shetty"), listOf("B. Ajaneesh Loknath"), setOf(CinemaLanguage.KANNADA, CinemaLanguage.TELUGU, CinemaLanguage.HINDI, CinemaLanguage.TAMIL, CinemaLanguage.MALAYALAM)),
        VerifiedFilmRecord("Kirik Party", 2016, listOf("Rakshit Shetty", "Rashmika Mandanna"), listOf("B. Ajaneesh Loknath"), setOf(CinemaLanguage.KANNADA)),
        VerifiedFilmRecord("777 Charlie", 2022, listOf("Rakshit Shetty"), listOf("Nobin Paul"), setOf(CinemaLanguage.KANNADA, CinemaLanguage.TELUGU, CinemaLanguage.TAMIL, CinemaLanguage.HINDI)),
        VerifiedFilmRecord("Sapta Saagaradaache Ello", 2023, listOf("Rakshit Shetty", "Rukmini Vasanth"), listOf("Charan Raj"), setOf(CinemaLanguage.KANNADA, CinemaLanguage.TELUGU), aliases = listOf("SSE")),
        VerifiedFilmRecord("Raajakumara", 2017, listOf("Puneeth Rajkumar"), listOf("V. Harikrishna"), setOf(CinemaLanguage.KANNADA)),

        // English / Hollywood Films
        VerifiedFilmRecord("Inception", 2010, listOf("Leonardo DiCaprio", "Cillian Murphy"), listOf("Hans Zimmer"), setOf(CinemaLanguage.ENGLISH)),
        VerifiedFilmRecord("Interstellar", 2014, listOf("Matthew McConaughey"), listOf("Hans Zimmer"), setOf(CinemaLanguage.ENGLISH)),
        VerifiedFilmRecord("The Dark Knight", 2008, listOf("Christian Bale", "Cillian Murphy"), listOf("Hans Zimmer", "James Newton Howard"), setOf(CinemaLanguage.ENGLISH)),
        VerifiedFilmRecord("Batman Begins", 2005, listOf("Christian Bale", "Cillian Murphy"), listOf("Hans Zimmer", "James Newton Howard"), setOf(CinemaLanguage.ENGLISH)),
        VerifiedFilmRecord("Dune", 2021, listOf("Timothée Chalamet", "Zendaya"), listOf("Hans Zimmer"), setOf(CinemaLanguage.ENGLISH), aliases = listOf("Dune: Part Two", "Dune Part Two")),
        VerifiedFilmRecord("Top Gun: Maverick", 2022, listOf("Tom Cruise"), listOf("Hans Zimmer"), setOf(CinemaLanguage.ENGLISH), aliases = listOf("Top Gun")),
        VerifiedFilmRecord("Pirates of the Caribbean", 2003, listOf("Johnny Depp"), listOf("Hans Zimmer"), setOf(CinemaLanguage.ENGLISH)),
        VerifiedFilmRecord("Oppenheimer", 2023, listOf("Cillian Murphy", "Robert Downey Jr."), listOf("Ludwig Göransson"), setOf(CinemaLanguage.ENGLISH)),
        VerifiedFilmRecord("The Avengers", 2012, listOf("Robert Downey Jr.", "Chris Hemsworth"), listOf("Alan Silvestri"), setOf(CinemaLanguage.ENGLISH), aliases = listOf("Avengers: Endgame", "Avengers: Infinity War", "Avengers")),
        VerifiedFilmRecord("Spider-Man: No Way Home", 2021, listOf("Tom Holland", "Zendaya"), listOf("Michael Giacchino"), setOf(CinemaLanguage.ENGLISH), aliases = listOf("Spider-Man: Homecoming", "Spider-Man: Far From Home")),
        VerifiedFilmRecord("Titanic", 1997, listOf("Leonardo DiCaprio"), listOf("James Horner"), setOf(CinemaLanguage.ENGLISH)),
        VerifiedFilmRecord("Barbie", 2023, listOf("Margot Robbie", "Ryan Gosling"), listOf("Mark Ronson"), setOf(CinemaLanguage.ENGLISH)),
        VerifiedFilmRecord("La La Land", 2016, listOf("Ryan Gosling", "Emma Stone"), listOf("Justin Hurwitz"), setOf(CinemaLanguage.ENGLISH)),
    )

    private val NOISE_MARKERS = listOf(
        "fan made", "fan edit", "unreleased fan", "mashup", "dj remix", "8d audio",
        "slowed + reverb", "slowed and reverb", "whatsapp status", "ringtone",
        "cover by", "karaoke version", "ai cover",
    )

    private val BGM_SCORE_MARKERS = listOf(
        "bgm", "ost", "background score", "original score", "original motion picture score",
        "theme", "title score", "interval", "climax", "intro", "instrumental",
        "suite", "elevation", "character theme", "soundtrack score",
    )

    private val VOCAL_SINGLE_MARKERS = listOf(
        "lyrical", "lyric video", "lyrics video", "full video song", "official lyric",
    )

    private val LANGUAGE_CONFLICT_TAGS: Map<CinemaLanguage, List<String>> = CinemaLanguage.entries.associateWith { target ->
        CinemaLanguage.entries.filter { it != target }.flatMap { other ->
            val n = other.displayName.lowercase(Locale.ROOT)
            listOf("($n)", "[$n]", "$n version", "$n song", "$n lyrical", "- $n", "| $n")
        }
    }

    private val resultCache = ConcurrentHashMap<CinemaSelection, List<Song>>()

    fun cachedMatches(selection: CinemaSelection): List<Song>? = resultCache[selection]

    /**
     * Fast parallel song discovery + strict multi-condition validation.
     * Fires at most 2 targeted parallel queries with a 4.5s timeout and caches
     * verified matches by [selection] so repeat/toggled selections return in 0 ms.
     */
    suspend fun fetchFastMatchingSongs(selection: CinemaSelection): List<Song> {
        resultCache[selection]?.let { return it }

        val queries = buildSearchQueries(selection).take(2)
        val needVideoTitleContext = selection.actor != null &&
            findMatchingFilms(selection.actor.name, selection.composer?.name, selection.language).isEmpty()

        val verified = coroutineScope {
            val songBatches = queries.map { q ->
                async {
                    withTimeoutOrNull(4_500L) {
                        runCatching {
                            YtMusicRepository.search(q, SearchFilter.SONGS)
                                .getOrNull()
                                .orEmpty()
                                .mapNotNull { res ->
                                    when (res) {
                                        is SearchResult.TopTrack -> res.song
                                        is SearchResult.Track -> res.song
                                        else -> null
                                    }
                                }
                        }.getOrDefault(emptyList())
                    }.orEmpty()
                }
            }
            // When a brand-new or unindexed film collaboration is queried, YouTube video titles
            // frequently include "Song | Movie | Actor | Composer", giving exact actor+composer credit!
            val videoBatch = if (needVideoTitleContext && queries.isNotEmpty()) {
                async {
                    withTimeoutOrNull(4_200L) {
                        runCatching {
                            YtMusicRepository.search(queries.first(), SearchFilter.VIDEOS)
                                .getOrNull()
                                .orEmpty()
                                .mapNotNull { res ->
                                    when (res) {
                                        is SearchResult.TopTrack -> res.song
                                        is SearchResult.Track -> res.song
                                        else -> null
                                    }
                                }
                        }.getOrDefault(emptyList())
                    }.orEmpty()
                }
            } else {
                null
            }

            val allRaw = songBatches.awaitAll().flatten() + (videoBatch?.await().orEmpty())
            allRaw
                .distinctBy { it.videoId }
                .filter { song -> matchesSelection(song, selection) }
        }

        if (resultCache.size > 48) {
            resultCache.keys.firstOrNull()?.let { resultCache.remove(it) }
        }
        resultCache[selection] = verified
        return verified
    }
    fun buildSearchQueries(selection: CinemaSelection): List<String> {
        val lang = selection.language.displayName
        val cat = selection.category.querySuffix
        val actor = selection.actor
        val composer = selection.composer
        val indie = selection.independentArtist

        // Independent artist path (actor optional)
        if (indie != null && actor == null && composer == null) {
            val langHint = if (selection.language == CinemaLanguage.ENGLISH) "" else " $lang"
            return listOf("${indie.name}$langHint ${selection.category.querySuffix}".trim())
        }

        val matchingFilms = findMatchingFilms(actor?.name, composer?.name, selection.language)
        val queries = LinkedHashSet<String>()

        if (matchingFilms.isNotEmpty()) {
            matchingFilms.take(4).forEach { film ->
                val suffix = if (selection.category.isBgmOnly) "OST BGM Original Score $lang" else "$lang $cat"
                queries += "${film.title} ${composer?.name.orEmpty()} $suffix".replace(Regex("\\s+"), " ").trim()
            }
        }
        if (actor != null && composer != null) {
            // Only add direct pair query if they have no conflicting zero-collab proof or to discover newer releases
            queries += "${actor.name} ${composer.name} $lang $cat"
        } else if (actor != null) {
            queries += "${actor.name} $lang $cat"
        } else if (composer != null) {
            queries += "${composer.name} $lang $cat"
        } else {
            queries += "$lang cinema $cat"
        }
        return queries.toList()
    }

    fun findMatchingFilms(
        actorName: String?,
        composerName: String?,
        language: CinemaLanguage?,
    ): List<VerifiedFilmRecord> {
        return verifiedFilms.filter { film ->
            val langOk = language == null || language in film.languages
            val actorOk = actorName == null || film.actors.any { nameMatches(it, actorName) }
            val compOk = composerName == null || film.composers.any { nameMatches(it, composerName) }
            langOk && actorOk && compOk
        }.sortedByDescending { it.year }
    }

    /**
     * Strict multi-condition validator. Every returned song MUST satisfy all
     * active filters in [selection]: noise rejection, language consistency,
     * actor filmography/credit verification, composer/indie verification,
     * and BGM/category rules.
     */
    fun matchesSelection(song: Song, selection: CinemaSelection): Boolean {
        val titleLower = song.title.lowercase(Locale.ROOT)
        val artistLower = song.artist.lowercase(Locale.ROOT)
        val albumLower = song.albumName.orEmpty().lowercase(Locale.ROOT)
        val combined = "$titleLower $artistLower $albumLower"

        // 1. Reject fan edits, mashups, WhatsApp statuses, AI covers, ringtones
        if (NOISE_MARKERS.any { it in combined }) return false

        // 2. Strict language verification (reject explicit tags/scripts from other languages)
        val conflictTags = LANGUAGE_CONFLICT_TAGS[selection.language].orEmpty()
        if (conflictTags.any { it in combined }) return false
        if (!scriptCompatibleWithLanguage(combined, selection.language)) return false

        // 3. BGM-Only / Category verification
        when (selection.category) {
            CinemaMusicCategory.BGM_ONLY -> {
                if (VOCAL_SINGLE_MARKERS.any { it in combined }) return false
                if (BGM_SCORE_MARKERS.none { it in combined }) return false
            }
            CinemaMusicCategory.INSTRUMENTALS -> {
                if (VOCAL_SINGLE_MARKERS.any { it in combined }) return false
                if ("instrumental" !in combined && "bgm" !in combined && "score" !in combined) return false
            }
            CinemaMusicCategory.THEME_MUSIC -> {
                if ("theme" !in combined && "ost" !in combined && "title" !in combined && "bgm" !in combined) return false
            }
            else -> Unit
        }

        val actor = selection.actor
        val composer = selection.composer
        val indie = selection.independentArtist

        // 4. Independent artist verification
        if (indie != null) {
            if (!personAppearsInText(indie, combined)) return false
        }

        // 5. Actor & Composer multi-condition verification
        if (actor != null && composer != null) {
            val sharedFilms = findMatchingFilms(actor.name, composer.name, selection.language)
            // Must match one of their verified shared films in this language OR explicitly credit both
            // without matching a film that belongs to a DIFFERENT actor or DIFFERENT composer!
            if (matchesConflictingFilm(combined, actor.name, composer.name)) return false

            val matchesSharedFilm = sharedFilms.any { filmAppearsInSong(it, titleLower, albumLower) }
            val explicitBothInMetadata = personAppearsInText(actor, combined) && personAppearsInText(composer, combined)
            if (!matchesSharedFilm && !explicitBothInMetadata) return false
        } else if (actor != null) {
            if (matchesConflictingFilm(combined, actor.name, null)) return false
            val actorFilms = findMatchingFilms(actor.name, null, selection.language)
            val matchesActorFilm = actorFilms.any { filmAppearsInSong(it, titleLower, albumLower) }
            if (!matchesActorFilm && !personAppearsInText(actor, combined)) return false
        } else if (composer != null) {
            if (matchesConflictingFilm(combined, null, composer.name)) return false
            val compFilms = findMatchingFilms(null, composer.name, selection.language)
            val matchesCompFilm = compFilms.any { filmAppearsInSong(it, titleLower, albumLower) }
            if (!matchesCompFilm && !personAppearsInText(composer, combined)) return false
        }

        return true
    }

    /**
     * Generates verified compatible alternatives when a user's selected combination
     * has 0 matching songs — never changing selections automatically.
     */
    fun suggestAlternatives(selection: CinemaSelection): List<CinemaAlternative> {
        val actor = selection.actor
        val composer = selection.composer
        val lang = selection.language
        val results = ArrayList<CinemaAlternative>()

        // 1. Other languages where Actor × Composer DID collaborate
        if (actor != null && composer != null) {
            val anyLangFilms = findMatchingFilms(actor.name, composer.name, language = null)
            val altLangs = anyLangFilms.flatMap { it.languages }.distinct().filter { it != lang }
            for (altLang in altLangs) {
                val filmsInAlt = anyLangFilms.filter { altLang in it.languages }.map { it.title }
                if (filmsInAlt.isNotEmpty()) {
                    results += CinemaAlternative.TryLanguage(
                        language = altLang,
                        filmExamples = filmsInAlt,
                        targetSelection = selection.copy(language = altLang),
                    )
                }
            }
        }

        // 2. Different composers who have verified films with the selected Actor in this language
        if (actor != null) {
            val actorFilms = findMatchingFilms(actor.name, composerName = null, language = lang)
            val allComposers = HelloCinemaCatalog.peopleForRole(CinemaRole.COMPOSER, lang, includeCrossLanguage = true)
            val byComposer = LinkedHashMap<CinemaPerson, MutableList<String>>()
            for (film in actorFilms) {
                for (cName in film.composers) {
                    if (composer != null && nameMatches(cName, composer.name)) continue
                    val person = allComposers.firstOrNull { nameMatches(it.name, cName) } ?: continue
                    byComposer.getOrPut(person) { ArrayList() }.add(film.title)
                }
            }
            byComposer.entries.sortedByDescending { it.value.size }.take(3).forEach { (compPerson, films) ->
                results += CinemaAlternative.TryComposer(
                    person = compPerson,
                    filmExamples = films.distinct(),
                    targetSelection = selection.copy(composer = compPerson),
                )
            }
        }

        // 3. Different actors who have verified films with the selected Composer in this language
        if (composer != null) {
            val compFilms = findMatchingFilms(actorName = null, composerName = composer.name, language = lang)
            val allActors = HelloCinemaCatalog.peopleForRole(CinemaRole.ACTOR, lang, includeCrossLanguage = true)
            val byActor = LinkedHashMap<CinemaPerson, MutableList<String>>()
            for (film in compFilms) {
                for (aName in film.actors) {
                    if (actor != null && nameMatches(aName, actor.name)) continue
                    val person = allActors.firstOrNull { nameMatches(it.name, aName) } ?: continue
                    byActor.getOrPut(person) { ArrayList() }.add(film.title)
                }
            }
            byActor.entries.sortedByDescending { it.value.size }.take(3).forEach { (actorPerson, films) ->
                results += CinemaAlternative.TryActor(
                    person = actorPerson,
                    filmExamples = films.distinct(),
                    targetSelection = selection.copy(actor = actorPerson),
                )
            }
        }

        return results.take(6)
    }

    private fun filmAppearsInSong(film: VerifiedFilmRecord, titleLower: String, albumLower: String): Boolean {
        val names = listOf(film.title) + film.aliases
        return names.any { raw ->
            val n = raw.lowercase(Locale.ROOT).trim()
            if (n.length <= 2) {
                // Short film names like "3" or "96" or "OG": require exact album match or "(From \"...\")"
                albumLower == n || "from \"$n\"" in titleLower || "($n)" in titleLower
            } else {
                containsWholePhrase(albumLower, n) || containsWholePhrase(titleLower, n)
            }
        }
    }

    /** Rejects a song if its album clearly belongs to a verified film of a DIFFERENT actor or composer. */
    private fun matchesConflictingFilm(combinedText: String, requiredActor: String?, requiredComposer: String?): Boolean {
        for (film in verifiedFilms) {
            val fn = film.title.lowercase(Locale.ROOT)
            if (fn.length >= 5 && containsWholePhrase(combinedText, fn)) {
                val actorConflict = requiredActor != null && film.actors.none { nameMatches(it, requiredActor) }
                val compConflict = requiredComposer != null && film.composers.none { nameMatches(it, requiredComposer) }
                if (actorConflict || compConflict) return true
            }
        }
        return false
    }

    private fun personAppearsInText(person: CinemaPerson, textLower: String): Boolean {
        val tokens = listOf(person.name) + person.aliases
        return tokens.any { candidate ->
            val clean = candidate.lowercase(Locale.ROOT).replace(".", "").trim()
            val raw = candidate.lowercase(Locale.ROOT).trim()
            (raw.length >= 3 && containsWholePhrase(textLower, raw)) ||
                (clean.length >= 4 && containsWholePhrase(textLower.replace(".", ""), clean))
        }
    }

    private fun nameMatches(a: String, b: String): Boolean {
        if (a.equals(b, ignoreCase = true)) return true
        val normA = a.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
        val normB = b.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
        if (normA == normB) return true
        val personA = (HelloCinemaCatalog.peopleForRole(CinemaRole.ACTOR, null, true) +
            HelloCinemaCatalog.peopleForRole(CinemaRole.COMPOSER, null, true))
            .firstOrNull { it.name.equals(a, ignoreCase = true) || it.aliases.any { al -> al.equals(a, ignoreCase = true) } }
        if (personA != null) {
            val allNames = listOf(personA.name) + personA.aliases
            if (allNames.any { it.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "") == normB }) return true
        }
        return false
    }

    private fun containsWholePhrase(haystack: String, needle: String): Boolean {
        val idx = haystack.indexOf(needle)
        if (idx < 0) return false
        val beforeOk = idx == 0 || !haystack[idx - 1].isLetterOrDigit()
        val end = idx + needle.length
        val afterOk = end >= haystack.length || !haystack[end].isLetterOrDigit()
        return beforeOk && afterOk
    }

    /** Rejects songs carrying Indic Unicode scripts belonging to a different regional language. */
    private fun scriptCompatibleWithLanguage(text: String, target: CinemaLanguage): Boolean {
        var hasTelugu = false
        var hasTamil = false
        var hasMalayalam = false
        var hasKannada = false
        var hasDevanagari = false
        var hasGurmukhi = false
        var hasBengali = false
        for (ch in text) {
            when (ch.code) {
                in 0x0C00..0x0C7F -> hasTelugu = true
                in 0x0B80..0x0BFF -> hasTamil = true
                in 0x0D00..0x0D7F -> hasMalayalam = true
                in 0x0C80..0x0CFF -> hasKannada = true
                in 0x0900..0x097F -> hasDevanagari = true
                in 0x0A00..0x0A7F -> hasGurmukhi = true
                in 0x0980..0x09FF -> hasBengali = true
            }
        }
        return when (target) {
            CinemaLanguage.TELUGU -> !hasTamil && !hasMalayalam && !hasKannada && !hasDevanagari && !hasGurmukhi && !hasBengali
            CinemaLanguage.TAMIL -> !hasTelugu && !hasMalayalam && !hasKannada && !hasDevanagari && !hasGurmukhi && !hasBengali
            CinemaLanguage.MALAYALAM -> !hasTelugu && !hasTamil && !hasKannada && !hasDevanagari && !hasGurmukhi && !hasBengali
            CinemaLanguage.KANNADA -> !hasTelugu && !hasTamil && !hasMalayalam && !hasDevanagari && !hasGurmukhi && !hasBengali
            CinemaLanguage.HINDI, CinemaLanguage.MARATHI -> !hasTelugu && !hasTamil && !hasMalayalam && !hasKannada && !hasGurmukhi && !hasBengali
            CinemaLanguage.PUNJABI -> !hasTelugu && !hasTamil && !hasMalayalam && !hasKannada && !hasBengali
            CinemaLanguage.BENGALI -> !hasTelugu && !hasTamil && !hasMalayalam && !hasKannada && !hasGurmukhi
            CinemaLanguage.ENGLISH -> !hasTelugu && !hasTamil && !hasMalayalam && !hasKannada && !hasDevanagari && !hasGurmukhi && !hasBengali
        }
    }
}
