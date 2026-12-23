#!/usr/bin/env kotlin

// Writes matches.json: the coming week's matches of the competitions listed below, each team under every
// name a TV guide may give it. The app reads this file to look for the channels that show each match.
//
//   FOOTBALL_DATA_TOKEN=… API_FOOTBALL_KEY=… kotlinc -script matches.main.kts
//                                                                        fetch the coming week, write matches.json
//   kotlinc -script matches.main.kts sample.json sample.fifa.en.json …   the same from saved answers, to the screen;
//                                                                        the calendar's English answer before its others
//
// Run it from the folder that holds teams.json.

@file:DependsOn("com.google.code.gson:gson:2.11.0")

import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.text.Normalizer
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.system.exitProcess

/** The competitions football-data.org gives on its free plan, by its code, with the name the app shows. */
val footballData =
  mapOf(
    "PL" to "Premier League",
    "PD" to "LaLiga",
    "SA" to "Serie A",
    "FL1" to "Ligue 1",
    "BL1" to "Bundesliga",
    "DED" to "Eredivisie",
    "PPL" to "Liga Portugal",
    "CL" to "Champions League",
  )

/**
 * The competitions football-data.org does not give on that plan, by their id in FIFA's match calendar, which
 * names every team in four languages. An id is found at https://api.fifa.com/api/v3/competitions/search?name=…
 */
val fifa =
  mapOf(
    "2000000091" to "Saudi Pro League",
    "2000000128" to "Liga Profesional Argentina",
    "2000000103" to "MLS",
    "2000001041" to "Europa League",
    "c7b8o53flg36wbuevfzy3lb10" to "Conference League",
    "2000001035" to "Copa Libertadores",
    "2000001042" to "Copa Sudamericana",
    "2000001033" to "AFC Champions League Elite",
    "10005" to "FIFA Club World Cup",
    "17" to "World Cup",
    "520" to "World Cup qualifiers",
    "8tddm56zbasf57jkkay4kbf11" to "Euro",
    "504" to "Nations League",
    "400132623" to "Africa Cup of Nations",
    "400125862" to "Copa América",
    "400132628" to "Asian Cup",
    "3n9mk5b2mxmq831wfmv6pu86i" to "Coupe de France",
    "f4jc2cc5nq7flaoptpi5ua4k4" to "Tunisian Ligue 1",
    "1eruend45vd20g9hbrpiggs5u" to "Botola Pro",
    "2000000060" to "Algerian Ligue 1",
    "83ib9ygyuj24tov28t0ihv2le" to "Libyan Premier League",
    "2000000054" to "Egyptian Premier League",
  )

/**
 * The competitions the calendar has no kick-off times for, or none at all, by their id in API-Football. Its free
 * plan answers for yesterday, today and tomorrow only: these are listed two days ahead, not a week. An id is
 * found at https://v3.football.api-sports.io/leagues?search=…
 */
val apiFootball =
  mapOf(
    203 to "Süper Lig",
    45 to "FA Cup",
    143 to "Copa del Rey",
    137 to "Coppa Italia",
    81 to "DFB-Pokal",
    12 to "CAF Champions League",
    20 to "CAF Confederation Cup",
    19 to "African Nations Championship",
    511 to "Tunisian Cup",
    822 to "Moroccan Throne Cup",
    514 to "Algerian Cup",
    714 to "Egypt Cup",
  )

/**
 * The competitions of the other two sources in FIFA's calendar, where it has them. It is asked about them only
 * for what it calls their teams in the four languages: their matches are the other source's. The last four are
 * the Süper Lig, the FA Cup, the Coppa Italia and the DFB-Pokal.
 */
val namesOnly =
  listOf("2000000000", "2000000037", "2000000026", "2000000018", "2000000019", "2000000022", "2000000033", "2000001032", "482ofyysbdbeoxauk19yg7tdt", "2hj3286pqov1g1g59k2t2qcgm", "6694fff47wqxl10lrd9tb91f8", "486rhdgz7yc0sygziht7hje65")

/** The languages FIFA's calendar is asked in. English comes first: it gives the name to show. */
val languages = listOf("en", "fr", "es", "ar")

/** How far ahead matches are listed. football-data.org answers for ten days at most. */
val days = 7L

/** A match in any other state was played, called off or put back. */
val coming = setOf("SCHEDULED", "TIMED", "IN_PLAY", "PAUSED")

/** The same in FIFA's calendar: to be played, being played, and about to start with the line-ups out. */
val comingFifa = setOf(1, 3, 12)

/** The same in API-Football: to be played, and every state of a match that is on. "TBD" is a match with no time yet. */
val comingApiFootball = setOf("NS", "1H", "HT", "2H", "ET", "BT", "P", "INT", "LIVE")

/** What the terms of football-data.org ask to be shown wherever the data is. */
val source = "Football data provided by the Football-Data.org API"

/** Words of a club's full name that no guide writes: "FC", "1.", "04", and in Arabic "club", "sporting", "of football". */
val affixes =
  setOf("fc", "afc", "cf", "cfc", "sc", "sco", "ac", "acf", "as", "ss", "ssc", "us", "rc", "rcd", "cd", "ud", "sd", "ca", "sv", "vfb", "vfl", "tsg", "fsv", "sl", "bc", "osc", "ogc", "aj", "es", "kv", "fk", "sk", "gnk", "bsc", "pae", "calcio", "نادي", "النادي", "الرياضي", "الرياضية", "لكرة", "القدم")

val marks = Regex("\\p{M}+")
val notWord = Regex("[^\\p{L}\\p{N}]+")

/** A name as names are compared: no case, accents or punctuation. */
fun fold(text: String) = Normalizer.normalize(text, Normalizer.Form.NFKD).replace(marks, "").lowercase().replace(notWord, " ").trim()

/** German names as guides that have no umlauts write them: "Moenchengladbach", "Koeln". */
val umlauts = mapOf('ä' to "ae", 'ö' to "oe", 'ü' to "ue", 'Ä' to "Ae", 'Ö' to "Oe", 'Ü' to "Ue", 'ß' to "ss")

fun spelledOut(name: String) = name.map { umlauts[it] ?: it.toString() }.joinToString("")

/** Every name with its spelled-out form, without those that only add words to a shorter one: "Bayern München" beside "Bayern". */
fun spellings(names: List<String>): List<String> {
  val all = names.flatMap { listOf(it, spelledOut(it)) }.distinctBy(::fold)
  return all.filterIndexed { index, long -> index == 0 || all.none { it !== long && " ${fold(it)} " in " ${fold(long)} " } }
}

/** "1. FSV Mainz 05" as a guide writes it: "Mainz". */
fun bare(name: String) = name.split(' ').filter { word -> fold(word).let { it.isNotEmpty() && it !in affixes && !it.all(Char::isDigit) } }.joinToString(" ")

// teams.json: one list per club, the name to show first, then every other name it goes by.
val groups = HashMap<String, List<String>>()

for (group in JsonParser.parseString(File("teams.json").readText()).asJsonArray) {
  val names = group.asJsonArray.map { it.asString }
  for (name in names) {
    val other = groups.put(fold(name), names)
    check(other == null || other === names) { "teams.json has \"$name\" under two clubs: ${other?.first()} and ${names.first()}" }
  }
}

/**
 * Every name of a team, the name to show first: those [known] of it already, then [shown], then those the
 * source [given] it, without the words no guide writes.
 */
fun names(known: List<String>?, shown: String, given: List<String>): List<String> =
  spellings(known.orEmpty() + shown + given.map(::bare).filter { fold(it).length >= 3 })

/** "Al Ittihad FC" as it is shown: "Al Ittihad". What stands in front stays: "US Monastir" is not "Monastir" to its followers. */
fun ending(name: String) = name.split(' ').dropLastWhile { fold(it) in affixes }.joinToString(" ").ifEmpty { name }

fun JsonObject.text(key: String): String? = get(key)?.takeUnless { it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }

val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

/** [logos] are the pictures of the home team, of the away team and of the competition; one the source does not have is left out. */
fun entry(id: String, kickoff: Long, competition: String, home: List<String>, away: List<String>, logos: List<String?>) =
  JsonObject().apply {
    addProperty("id", id)
    addProperty("kickoff", kickoff)
    addProperty("competition", competition)
    add("home", gson.toJsonTree(home))
    add("away", gson.toJsonTree(away))
    listOf("homeLogo", "awayLogo", "competitionLogo").zip(logos).forEach { (key, logo) -> if (logo != null) addProperty(key, logo) }
  }

var skipped = 0

/** The matches of the calendar that were left out, by their ids: every language names them again. */
val unset = HashSet<String>()

// FIFA's calendar

/** A match of the calendar, its teams by their ids. */
class Listed(val id: String, val kickoff: Long, val competition: String, val home: String, val away: String, val logo: String?)

/** The competitions the calendar has a picture of, by their ids: for the others it answers with an empty picture. */
val pictured = setOf("2000000091", "2000000128", "2000000103", "2000001041", "2000001035", "2000001042", "2000001033", "504", "400132623", "400125862", "2000000060", "2000000054")

/** The picture of every team the calendar has one of, by the team's id: 150 pixels square, the size "sq-4". */
val pictures = HashMap<String, String>()

val listed = LinkedHashMap<String, Listed>()

/** Every name the calendar gave a team, by the team's id: the English ones first. */
val given = HashMap<String, LinkedHashSet<String>>()

/**
 * Takes in one answer of the calendar: the matches that are coming, and the names of every team in the
 * answer's language. Returns how many matches the answer holds, of any kind.
 */
fun read(answer: String): Int {
  val results = JsonParser.parseString(answer).asJsonObject.getAsJsonArray("Results")
  for (element in results) {
    val match = element.asJsonObject
    val sides =
      listOf("Home", "Away").map { side ->
        // Before a draw a side is only a place in the table.
        val team = match[side]?.takeIf { it.isJsonObject }?.asJsonObject
        val id = team?.text("IdTeam")
        val said = team?.get("TeamName")?.takeIf { it.isJsonArray }?.asJsonArray?.mapNotNull { it.asJsonObject.text("Description") }.orEmpty()
        if (id != null && said.isNotEmpty()) given.getOrPut(id) { LinkedHashSet() } += said + listOfNotNull(team.text("ShortClubName"))
        if (id != null) team.text("PictureUrl")?.let { pictures.putIfAbsent(id, it.replace("{format}", "sq").replace("{size}", "4")) }
        id.takeIf { said.isNotEmpty() }
      }
    val competitionId = match.text("IdCompetition")
    val competition = fifa[competitionId] ?: continue
    if (runCatching { match["MatchStatus"].asInt }.getOrNull() !in comingFifa) continue
    val id = match.text("IdMatch") ?: continue
    val kickoff = runCatching { Instant.parse(match.text("Date")).epochSecond }.getOrNull()
    // A day without an hour is a match that has no kick-off time yet.
    if (sides.any { it == null } || kickoff == null || match["TimeDefined"]?.takeUnless { it.isJsonNull }?.asBoolean != true) {
      unset += id
      continue
    }
    val logo = competitionId.takeIf { it in pictured }?.let { "https://api.fifa.com/api/v3/picture/competitions-sq-4/$it" }
    listed.putIfAbsent(id, Listed(id, kickoff, competition, sides[0]!!, sides[1]!!, logo))
  }
  return results.size()
}

/**
 * What the calendar calls its teams, by their English names, for the clubs football-data.org lists too.
 * Kept apart from teams.json: the calendar has clubs of one name in several countries.
 */
val learned = HashMap<String, List<String>>()

/** The matches read so far, their teams named. Every team the calendar named is learned, also those of no match that is listed. */
fun fifaMatches(): List<JsonObject> {
  val named =
    given.mapValues { (_, heard) ->
      val said = heard.toList()
      val english = said.first()
      // teams.json is looked up under the names in Latin letters only: an Arabic short name stands for clubs of several countries.
      val keys = said.map(::fold).filter { name -> name.all { it == ' ' || it in 'a'..'z' || it.isDigit() } }.flatMap { listOf(it, fold(ending(it)), fold(bare(it))) }.distinct()
      names(keys.firstNotNullOfOrNull { groups[it] }, ending(english), said).also { all -> for (key in listOf(english, ending(english), bare(english))) learned.putIfAbsent(fold(key), all) }
    }
  return listed.values.map { entry("ff-${it.id}", it.kickoff, it.competition, named.getValue(it.home), named.getValue(it.away), listOf(pictures[it.home], pictures[it.away], it.logo)) }
}

// football-data.org

val unnamed = sortedSetOf<String>()

/** Every name of a team, or null while the team is not known yet, as before a draw. API-Football gives no short name. */
fun names(team: JsonObject): List<String>? {
  val name = team.text("name") ?: return null
  val short = team.text("shortName")
  val keys = listOfNotNull(name, short, ending(name), bare(name)).map(::fold).distinct()
  // The names teams.json has, then those the calendar has: in the four languages, for a club of any country.
  val known = keys.firstNotNullOfOrNull { groups[it] }.orEmpty() + keys.firstNotNullOfOrNull { learned[it] }.orEmpty()
  // A club that neither has is still found under its English names.
  if (known.isEmpty()) unnamed += name
  // A club that is known needs no guess at its short form: "ES Tunis" is not "Tunis".
  return names(known, short ?: ending(name), if (known.isEmpty()) listOf(name) else emptyList())
}

/** A crest as a PNG: football-data.org keeps one beside every SVG it names, and the app draws no SVG. */
fun JsonObject.png(key: String) = text(key)?.replace(Regex("\\.svg$"), ".png")

fun footballDataMatches(answer: String): List<JsonObject> =
  JsonParser.parseString(answer).asJsonObject.getAsJsonArray("matches").mapNotNull { element ->
    val match = element.asJsonObject
    val competition = runCatching { footballData[match.getAsJsonObject("competition")["code"].asString] }.getOrNull() ?: return@mapNotNull null
    if (runCatching { match["status"].asString }.getOrNull() !in coming) return@mapNotNull null
    runCatching {
        val (homeTeam, awayTeam) = listOf("homeTeam", "awayTeam").map(match::getAsJsonObject)
        val logos = listOf(homeTeam.png("crest"), awayTeam.png("crest"), match.getAsJsonObject("competition").png("emblem"))
        entry("fd-${match["id"].asLong}", Instant.parse(match["utcDate"].asString).epochSecond, competition, names(homeTeam)!!, names(awayTeam)!!, logos)
      }
      .onFailure { skipped++ }
      .getOrNull()
  }

// API-Football

fun apiFootballMatches(answer: String): List<JsonObject> {
  val body = JsonParser.parseString(answer).asJsonObject
  // It answers 200 to a request it refuses, and says why in "errors": an empty list when all is well.
  body["errors"]?.takeIf { it.isJsonObject && it.asJsonObject.size() > 0 }?.let { error("API-Football refused: $it") }
  return body.getAsJsonArray("response").mapNotNull { element ->
    val match = element.asJsonObject
    val competition = runCatching { apiFootball[match.getAsJsonObject("league")["id"].asInt] }.getOrNull() ?: return@mapNotNull null
    val fixture = match.getAsJsonObject("fixture")
    val status = runCatching { fixture.getAsJsonObject("status")["short"].asString }.getOrNull()
    if (status == "TBD") skipped++
    if (status !in comingApiFootball) return@mapNotNull null
    runCatching {
        val (home, away) = listOf("home", "away").map(match.getAsJsonObject("teams")::getAsJsonObject)
        entry("af-${fixture["id"].asLong}", fixture["timestamp"].asLong, competition, names(home)!!, names(away)!!, listOf(home.text("logo"), away.text("logo"), match.getAsJsonObject("league").text("logo")))
      }
      .onFailure { skipped++ }
      .getOrNull()
  }
}

// Fetching

val client = HttpClient.newHttpClient()

/** The body a server answers with, asked up to three times. */
fun get(url: String, vararg headers: String): String {
  val request = HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(60)).apply { if (headers.isNotEmpty()) headers(*headers) }.build()
  var last = ""
  repeat(3) { attempt ->
    if (attempt > 0) Thread.sleep(10_000L * attempt)
    runCatching { client.send(request, HttpResponse.BodyHandlers.ofString()) }
      .onSuccess { if (it.statusCode() == 200) return it.body() else last = "answered ${it.statusCode()}: ${it.body().take(200)}" }
      .onFailure { last = it.toString() }
  }
  error("${request.uri().host} $last")
}

/** The matches a source failed to give this time and gave the last time, where they are still to come. */
fun kept(prefix: String, now: Long): List<JsonObject> =
  runCatching { JsonParser.parseString(File("matches.json").readText()).asJsonObject.getAsJsonArray("matches").map { it.asJsonObject } }
    .getOrNull()
    .orEmpty()
    .filter { it["id"].asString.startsWith(prefix) && it["kickoff"].asLong > now - 3 * 3600 }

val saved = args.toList()
val failed = ArrayList<String>()
val matches: List<JsonObject> =
  if (saved.isNotEmpty()) {
    val (calendar, other) = saved.map { File(it).readText() }.partition { JsonParser.parseString(it).asJsonObject.has("Results") }
    calendar.forEach(::read)
    // The calendar first: the clubs of the other two take the names it has for them.
    fifaMatches() + other.flatMap { if (JsonParser.parseString(it).asJsonObject.has("response")) apiFootballMatches(it) else footballDataMatches(it) }
  } else {
    val now = Instant.now()
    val today = LocalDate.now(ZoneOffset.UTC)
    val fromFifa =
      runCatching {
          // From three hours back, so that a match that is on stays listed.
          val window = "from=${now.truncatedTo(ChronoUnit.HOURS).minus(3, ChronoUnit.HOURS)}&to=${today.plusDays(days + 1)}T00:00:00Z"
          // ponytail: one answer holds 500 matches at most. A week of one competition is far fewer, but for the
          // first rounds of the FA Cup; follow the answer's ContinuationToken if those are ever wanted.
          fun ask(id: String, language: String) = read(get("https://api.fifa.com/api/v3/calendar/matches?idCompetition=$id&$window&language=$language&count=500"))
          for (id in fifa.keys + namesOnly) {
            // A competition with no match this week is not asked about in the other languages.
            if (ask(id, languages.first()) > 0) languages.drop(1).forEach { ask(id, it) }
          }
          fifaMatches()
        }
        .getOrElse {
          failed += "FIFA's calendar: ${it.message}"
          kept("ff-", now.epochSecond)
        }
    val fromFootballData =
      runCatching {
          val token = System.getenv("FOOTBALL_DATA_TOKEN")?.takeIf { it.isNotBlank() } ?: error("FOOTBALL_DATA_TOKEN is not set")
          footballDataMatches(get("https://api.football-data.org/v4/matches?dateFrom=$today&dateTo=${today.plusDays(days)}", "X-Auth-Token", token))
        }
        .getOrElse {
          failed += "football-data.org: ${it.message}"
          kept("fd-", now.epochSecond)
        }
    // Without its key API-Football is off: it is asked nothing, and that is no failure of the run.
    val key = System.getenv("API_FOOTBALL_KEY")?.takeIf { it.isNotBlank() }
    val fromApiFootball =
      if (key == null) {
        kept("af-", now.epochSecond)
      } else {
        runCatching {
            // One request for each day asked about, of the 100 a day its free plan allows.
            listOf(today, today.plusDays(1)).flatMap { apiFootballMatches(get("https://v3.football.api-sports.io/fixtures?date=$it", "x-apisports-key", key)) }
          }
          .getOrElse {
            failed += "API-Football: ${it.message}"
            kept("af-", now.epochSecond)
          }
      }
    fromFifa + fromFootballData + fromApiFootball
  }

val sorted = matches.sortedBy { it["kickoff"].asLong }
val file = JsonObject().apply {
  addProperty("source", source)
  add("matches", gson.toJsonTree(sorted))
}
val json = gson.toJson(file as JsonElement) + "\n"

if (saved.isNotEmpty()) print(json) else File("matches.json").writeText(json)
System.err.println("${sorted.size} matches, ${skipped + unset.size} left out for a team or a time that is not set yet")
System.err.println(sorted.groupingBy { it["competition"].asString }.eachCount().entries.joinToString { "${it.key} ${it.value}" })
if (unnamed.isNotEmpty()) System.err.println("not in teams.json, listed under their English names only: ${unnamed.joinToString()}")
// A source that failed keeps the matches it gave the last time, and the job still fails, so that it is seen.
if (failed.isNotEmpty()) {
  failed.forEach { System.err.println("FAILED, kept what the last run had: $it") }
  exitProcess(1)
}
