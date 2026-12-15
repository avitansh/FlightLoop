package io.github.vijaykumar1e.flightloop.logic

/** An airline as it appears in a flight number: [code] is the two-character IATA code, as in the DL of DL1006. */
data class Airline(val name: String, val code: String) {
    val label: String get() = "$name ($code)"
}

/** The airlines offered in the Add flight box, so only the number has to be typed. Anything else is typed in full. */
object Airlines {
    /** United States airlines, the large ones first and then the regional ones that sell flights under their own name. */
    val US: List<Airline> = listOf(
        Airline("American Airlines", "AA"),
        Airline("Delta Air Lines", "DL"),
        Airline("United Airlines", "UA"),
        Airline("Southwest Airlines", "WN"),
        Airline("Alaska Airlines", "AS"),
        Airline("JetBlue", "B6"),
        Airline("Spirit Airlines", "NK"),
        Airline("Frontier Airlines", "F9"),
        Airline("Hawaiian Airlines", "HA"),
        Airline("Allegiant Air", "G4"),
        Airline("Sun Country Airlines", "SY"),
        Airline("Breeze Airways", "MX"),
        Airline("Avelo Airlines", "XP"),
        Airline("SkyWest Airlines", "OO"),
        Airline("Republic Airways", "YX"),
        Airline("Envoy Air", "MQ"),
        Airline("PSA Airlines", "OH"),
        Airline("Endeavor Air", "9E"),
        Airline("Piedmont Airlines", "PT"),
        Airline("CommuteAir", "C5"),
        Airline("GoJet Airlines", "G7"),
        Airline("Horizon Air", "QX"),
    )

    /** Airlines from India, which have their own heading in the list. */
    val INDIA: List<Airline> = listOf(
        Airline("Air India", "AI"),
        Airline("Air India Express", "IX"),
        Airline("Akasa Air", "QP"),
        Airline("Alliance Air", "9I"),
        Airline("IndiGo", "6E"),
        Airline("SpiceJet", "SG"),
        Airline("Star Air", "S5"),
    )

    /** Airlines from other countries, A to Z, for trips abroad. */
    val WORLD: List<Airline> = listOf(
        Airline("Aer Lingus", "EI"),
        Airline("Aeromexico", "AM"),
        Airline("Air Canada", "AC"),
        Airline("Air China", "CA"),
        Airline("Air France", "AF"),
        Airline("Air New Zealand", "NZ"),
        Airline("Air Transat", "TS"),
        Airline("ANA (All Nippon Airways)", "NH"),
        Airline("Asiana Airlines", "OZ"),
        Airline("Austrian Airlines", "OS"),
        Airline("Avianca", "AV"),
        Airline("Azul", "AD"),
        Airline("Bahamasair", "UP"),
        Airline("British Airways", "BA"),
        Airline("Brussels Airlines", "SN"),
        Airline("Caribbean Airlines", "BW"),
        Airline("Cathay Pacific", "CX"),
        Airline("Cayman Airways", "KX"),
        Airline("China Airlines", "CI"),
        Airline("China Eastern", "MU"),
        Airline("China Southern", "CZ"),
        Airline("Copa Airlines", "CM"),
        Airline("EgyptAir", "MS"),
        Airline("El Al", "LY"),
        Airline("Emirates", "EK"),
        Airline("Ethiopian Airlines", "ET"),
        Airline("Etihad Airways", "EY"),
        Airline("EVA Air", "BR"),
        Airline("Fiji Airways", "FJ"),
        Airline("Finnair", "AY"),
        Airline("Garuda Indonesia", "GA"),
        Airline("GOL", "G3"),
        Airline("Hainan Airlines", "HU"),
        Airline("Iberia", "IB"),
        Airline("Icelandair", "FI"),
        Airline("ITA Airways", "AZ"),
        Airline("Japan Airlines", "JL"),
        Airline("Kenya Airways", "KQ"),
        Airline("KLM", "KL"),
        Airline("Korean Air", "KE"),
        Airline("LATAM Airlines", "LA"),
        Airline("Lufthansa", "LH"),
        Airline("Malaysia Airlines", "MH"),
        Airline("Philippine Airlines", "PR"),
        Airline("Porter Airlines", "PD"),
        Airline("Qantas", "QF"),
        Airline("Qatar Airways", "QR"),
        Airline("Royal Air Maroc", "AT"),
        Airline("Royal Jordanian", "RJ"),
        Airline("SAS Scandinavian Airlines", "SK"),
        Airline("Saudia", "SV"),
        Airline("Singapore Airlines", "SQ"),
        Airline("South African Airways", "SA"),
        Airline("Swiss", "LX"),
        Airline("TAP Air Portugal", "TP"),
        Airline("Thai Airways", "TG"),
        Airline("Turkish Airlines", "TK"),
        Airline("Vietnam Airlines", "VN"),
        Airline("Virgin Atlantic", "VS"),
        Airline("Virgin Australia", "VA"),
        Airline("Volaris", "Y4"),
        Airline("WestJet", "WS"),
    )

    val ALL: List<Airline> = US + INDIA + WORLD

    /** The airlines used most, offered at the top of the list without opening a heading. */
    val POPULAR: List<Airline> = listOf("UA", "AA", "DL", "WN").map { code -> US.first { it.code == code } }

    /** The headings shown first in the Add flight list; choosing one opens its airlines. */
    val GROUPS: List<Pair<String, List<Airline>>> = listOf(
        "United States" to US,
        "India" to INDIA,
        "Other countries" to WORLD,
    )

    fun byCode(code: String?): Airline? = code?.let { wanted -> ALL.firstOrNull { it.code == wanted } }

    /**
     * The flight number to look up. With an airline chosen, [typed] is just the number: "1006" becomes "DL1006".
     * A number typed or pasted in full, such as "UA 435", is kept as it is, whatever airline is chosen.
     */
    fun flightNumber(airline: Airline?, typed: String): String {
        val clean = typed.uppercase().filter { it.isLetterOrDigit() }
        if (airline == null || clean.isEmpty()) return clean
        // A leading letter means a full number was typed; so does the airline's own code, which may start with a digit (9E).
        val full = clean.first().isLetter() || (clean.startsWith(airline.code) && clean.length > airline.code.length)
        return if (full) clean else airline.code + clean
    }
}
