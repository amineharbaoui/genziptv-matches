#!/usr/bin/env kotlin

// Writes matches.json: the coming week's matches of the top competitions, each team under every name
// a TV guide may give it. The app reads this file to look for the channels that show each match.
//
//   FOOTBALL_DATA_TOKEN=… kotlinc -script matches.main.kts     fetch the coming week, write matches.json
//   kotlinc -script matches.main.kts sample.json               the same from a saved answer, to the screen
//
// Run it from the folder that holds teams.json.

@file:DependsOn("com.google.code.gson:gson:2.11.0")

import com.google.gson.GsonBuilder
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

/** The competitions whose matches are listed, by football-data.org code, with the name the app shows. */
val competitions =
  mapOf(
    "CL" to "Champions League",
    "PL" to "Premier League",
    "PD" to "La Liga",
    "SA" to "Serie A",
    "BL1" to "Bundesliga",
    "FL1" to "Ligue 1",
    "WC" to "World Cup",
    "EC" to "Euro",
  )

/** How far ahead matches are listed. football-data.org answers for ten days at most. */
val days = 7L

/** A match in any other state was played, called off or put back. */
val coming = setOf("SCHEDULED", "TIMED", "IN_PLAY", "PAUSED")

/** What the terms of football-data.org ask to be shown wherever the data is. */
val source = "Football data provided by the Football-Data.org API"

/** Words of a club's full name that no guide writes: "FC", "1.", "04". */
val affixes =
  setOf("fc", "afc", "cf", "cfc", "sc", "sco", "ac", "acf", "as", "ss", "ssc", "us", "rc", "rcd", "cd", "ud", "sd", "ca", "sv", "vfb", "vfl", "tsg", "fsv", "sl", "bc", "osc", "ogc", "aj", "es", "kv", "fk", "sk", "gnk", "bsc", "pae", "calcio")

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

val unnamed = sortedSetOf<String>()

/** Every name of a team, or null while the team is not known yet, as before a draw. */
fun names(team: JsonObject): List<String>? {
  val name = team["name"]?.takeUnless { it.isJsonNull }?.asString?.takeIf { it.isNotBlank() } ?: return null
  val short = team["shortName"]?.takeUnless { it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }
  val known = listOfNotNull(name, bare(name), short).firstNotNullOfOrNull { groups[fold(it)] }
  if (known != null) return spellings(known)
  // A club teams.json does not have is still found under its English names.
  unnamed += name
  return spellings(listOfNotNull(short, bare(name)).filter { fold(it).length >= 3 }.ifEmpty { listOf(name) })
}

val saved = args.firstOrNull()
val answer =
  if (saved != null) {
    File(saved).readText()
  } else {
    val token = System.getenv("FOOTBALL_DATA_TOKEN")?.takeIf { it.isNotBlank() } ?: error("FOOTBALL_DATA_TOKEN is not set")
    val today = LocalDate.now(ZoneOffset.UTC)
    val request =
      HttpRequest.newBuilder(URI("https://api.football-data.org/v4/matches?dateFrom=$today&dateTo=${today.plusDays(days)}"))
        .header("X-Auth-Token", token)
        .timeout(Duration.ofSeconds(60))
        .build()
    val response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())
    check(response.statusCode() == 200) { "football-data.org answered ${response.statusCode()}: ${response.body().take(300)}" }
    response.body()
  }

var skipped = 0
val matches =
  JsonParser.parseString(answer)
    .asJsonObject
    .getAsJsonArray("matches")
    .mapNotNull { element ->
      val match = element.asJsonObject
      val competition = runCatching { competitions[match.getAsJsonObject("competition")["code"].asString] }.getOrNull() ?: return@mapNotNull null
      if (runCatching { match["status"].asString }.getOrNull() !in coming) return@mapNotNull null
      runCatching {
          val home = names(match.getAsJsonObject("homeTeam"))!!
          val away = names(match.getAsJsonObject("awayTeam"))!!
          linkedMapOf("id" to "fd-${match["id"].asLong}", "kickoff" to Instant.parse(match["utcDate"].asString).epochSecond, "competition" to competition, "home" to home, "away" to away)
        }
        .onFailure { skipped++ }
        .getOrNull()
    }
    .sortedBy { it["kickoff"] as Long }

val json = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(linkedMapOf("source" to source, "matches" to matches)) + "\n"

if (saved != null) print(json) else File("matches.json").writeText(json)
System.err.println("${matches.size} matches, $skipped left out for a team or a time that is not set yet")
if (unnamed.isNotEmpty()) System.err.println("not in teams.json, listed under their English names only: ${unnamed.joinToString()}")
