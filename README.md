# Matches feed

The coming week's football matches, as one small file: `matches.json`. GenZiPTV reads it to look, in
the viewer's own playlist, for the channels that show each match live.

Football data provided by the Football-Data.org API.

## What is in the file

```json
{
  "source": "Football data provided by the Football-Data.org API",
  "matches": [
    {
      "id": "fd-1001",
      "kickoff": 1796473800,
      "competition": "Premier League",
      "home": ["Chelsea", "تشيلسي", "تشلسي"],
      "away": ["Liverpool", "ليفربول"]
    }
  ]
}
```

`kickoff` is in seconds since 1970, UTC. Each team is every name a TV guide may give it, the name to
show first. The file says nothing about channels: no service can know what a playlist holds.

## Which matches

Every match of the next 7 days in the competitions listed at the top of `matches.main.kts`. Add or
remove a line there to change the list. They come from two places.

**football-data.org**, on its free plan: Premier League, LaLiga, Serie A, Ligue 1, Bundesliga,
Eredivisie, Liga Portugal, Champions League. An id of the file starts with `fd-`.

**FIFA's match calendar**, the one fifa.com reads (`api.fifa.com/api/v3/calendar/matches`), for what that
plan does not have. An id starts with `ff-`. It is not a documented service: it asks for no key, and it
can change or close without notice. What it gives, as checked in December 2026:

| | |
|---|---|
| Kept up to date | Saudi Pro League, Liga Profesional Argentina, MLS, Europa League, Conference League, Copa Libertadores, Copa Sudamericana, AFC Champions League Elite, Nations League, Coupe de France, and the leagues of Tunisia, Morocco, Algeria, Libya and Egypt |
| Complete the last time they were played | World Cup and its qualifiers, Euro, Africa Cup of Nations, Copa América, Asian Cup, FIFA Club World Cup |
| Listed, but with nothing to show today | Süper Lig and Coppa Italia: the calendar has their match days and no kick-off time, and a match without a time is left out. FA Cup and DFB-Pokal: this season's rounds are not in it yet; last season's were, from the third and the second round on |

The calendar names every team in English, French, Spanish and Arabic, which is why it is also asked
about the competitions of football-data.org: for the names only.

**No source yet**: Copa del Rey, CAF Champions League, CAF Confederation Cup, African Nations
Championship, and the cups of Tunisia, Morocco, Algeria, Libya and Egypt. The calendar does not keep
them, and football-data.org has the Copa del Rey on a paid plan only and the others not at all.

## Set it up

1. Make an account at football-data.org; the free plan is enough. It sends a token by e-mail.
2. In this repository: Settings, Secrets and variables, Actions, New repository secret. Name it
   `FOOTBALL_DATA_TOKEN` and paste the token. Never write the token in a file: their terms forbid it,
   and anyone could use it.
3. Actions, Daily matches, Run workflow. It writes `matches.json` and commits it. After that it runs
   by itself three times a day.
4. The file is served at `https://raw.githubusercontent.com/OWNER/REPOSITORY/main/matches.json`. Give
   that address to the app: `matchesUrl=…` in the app's `gradle.properties`.

GitHub turns a schedule off when a public repository sees no activity for 60 days; turn it on again
under Actions.

## When a source fails

The file keeps the matches that source gave the last time, where they are still to come, beside the
fresh ones of the other source. The job then ends as failed, so that GitHub sends its e-mail; its log
says which source failed and why.

## Team names

FIFA's calendar gives a team's names in four languages. `teams.json` holds what it does not: one list
per club, the name to show, then every other name a guide gives it, as "Spurs", "PSG" or "الترجي". A
club that neither has is still listed, under its English names; the job's log names those clubs, so
that they can be added.

Keep a name whole: "Manchester" alone would stand for two clubs. And give a club no name that a club
of another country carries too, as "Al Ittihad": the calendar's clubs are looked up under these names.

## Try it without a token

```
kotlinc -script matches.main.kts sample.json sample.fifa.en.json sample.fifa.fr.json sample.fifa.ar.json | diff - sample.expected.json
```

`sample.json` is a saved answer in the shape football-data.org gives; the `sample.fifa` files are
answers of the calendar in three languages, the English one first. The job runs this check before
every fetch, so a mistake in the script or in `teams.json` stops it before the file is replaced.
After a change that is meant to alter the result, write the expected file again:

```
kotlinc -script matches.main.kts sample.json sample.fifa.en.json sample.fifa.fr.json sample.fifa.ar.json > sample.expected.json
```
