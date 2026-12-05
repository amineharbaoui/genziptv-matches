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
remove a line there to change the list. The free plan of football-data.org covers twelve competitions.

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

## Team names

`teams.json` holds one list per club: the name to show, then every other name it goes by in English,
French, Spanish and Arabic. A club that is not in it is still listed, under its English names; the
job's log names those clubs, so that they can be added.

Keep a name whole: "Manchester" alone would stand for two clubs.

## Try it without a token

```
kotlinc -script matches.main.kts sample.json | diff - sample.expected.json
```

`sample.json` is a saved answer in the shape football-data.org gives. The job runs this check before
every fetch, so a mistake in the script or in `teams.json` stops it before the file is replaced.
After a change that is meant to alter the result, write the expected file again:

```
kotlinc -script matches.main.kts sample.json > sample.expected.json
```
