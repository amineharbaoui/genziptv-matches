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
      "away": ["Liverpool", "ليفربول"],
      "homeLogo": "https://crests.football-data.org/61.png",
      "awayLogo": "https://crests.football-data.org/64.png",
      "competitionLogo": "https://crests.football-data.org/PL.png"
    }
  ]
}
```

`kickoff` is in seconds since 1970, UTC. Each team is every name a TV guide may give it, the name to
show first. The three logos are addresses of pictures kept by the source of the match, each left out
where the source has none: a PNG of 150 to 200 pixels, never an SVG. The file says nothing about channels: no service can know what a playlist holds.

## Which matches

Every match of the next 7 days in the competitions listed at the top of `matches.main.kts`, and of the
next 2 days in those of its third list. Add or remove a line there to change the lists. They come from
three places.

**football-data.org**, on its free plan: Premier League, LaLiga, Serie A, Ligue 1, Bundesliga,
Eredivisie, Liga Portugal, Champions League. An id of the file starts with `fd-`.

**FIFA's match calendar**, the one fifa.com reads (`api.fifa.com/api/v3/calendar/matches`), for what that
plan does not have. An id starts with `ff-`. It is not a documented service: it asks for no key, and it
can change or close without notice. What it gives, as checked in December 2026:

| | |
|---|---|
| Kept up to date | Saudi Pro League, Liga Profesional Argentina, MLS, Europa League, Conference League, Copa Libertadores, Copa Sudamericana, AFC Champions League Elite, Nations League, Coupe de France, and the leagues of Tunisia, Morocco, Algeria, Libya and Egypt |
| Complete the last time they were played | World Cup and its qualifiers, Euro, Africa Cup of Nations, Copa América, Asian Cup, FIFA Club World Cup |

The calendar names every team in English, French, Spanish and Arabic, which is why it is also asked
about the competitions of the other two sources, where it has them: for the names only.

**API-Football** (`v3.football.api-sports.io`), on its free plan, for what the calendar has no kick-off
times for, or does not keep at all: Süper Lig, FA Cup, Copa del Rey, Coppa Italia, DFB-Pokal, CAF
Champions League, CAF Confederation Cup, African Nations Championship, and the cups of Tunisia,
Morocco, Algeria and Egypt. An id starts with `af-`. That plan answers for yesterday, today and
tomorrow only, so these matches are listed two days ahead, not a week; it allows 100 requests a day,
and the job makes 6. A paid plan answers for a whole season.

It is **switched off at present**: the job does not give the script the key, and the script then asks
API-Football nothing. The free plan suspends an account that is called from an address other accounts
call from, which GitHub's runners are. The line to give the key back is in `.github/workflows/daily.yml`.

**No source yet**: the Libyan Cup. None of the three has it.

## Set it up

1. Make an account at football-data.org; the free plan is enough. It sends a token by e-mail.
2. In this repository: Settings, Secrets and variables, Actions, New repository secret. Name it
   `FOOTBALL_DATA_TOKEN` and paste the token. Never write the token in a file: their terms forbid it,
   and anyone could use it.
3. The same for API-Football: an account at dashboard.api-football.com, free plan, and its key as the
   secret `API_FOOTBALL_KEY`.
4. Actions, Daily matches, Run workflow. It writes `matches.json` and commits it. After that it runs
   by itself three times a day.
5. The file is served at `https://raw.githubusercontent.com/OWNER/REPOSITORY/main/matches.json`. Give
   that address to the app: `matchesUrl=…` in the app's `gradle.properties`.

GitHub turns a schedule off when a public repository sees no activity for 60 days; turn it on again
under Actions.

## When a source fails

The file keeps the matches that source gave the last time, where they are still to come, beside the
fresh ones of the other sources. The job then ends as failed, so that GitHub sends its e-mail; its log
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
kotlinc -script matches.main.kts sample.json sample.fifa.en.json sample.fifa.fr.json sample.fifa.ar.json sample.af.json | diff - sample.expected.json
```

`sample.json` is a saved answer in the shape football-data.org gives, and `sample.af.json` one in the
shape of API-Football; the `sample.fifa` files are answers of the calendar in three languages, the
English one first. The job runs this check before
every fetch, so a mistake in the script or in `teams.json` stops it before the file is replaced.
After a change that is meant to alter the result, write the expected file again:

```
kotlinc -script matches.main.kts sample.json sample.fifa.en.json sample.fifa.fr.json sample.fifa.ar.json sample.af.json > sample.expected.json
```
