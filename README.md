# Tensei

Android anime and manga tracker with AniList and MyAnimeList integration

![Platform](https://img.shields.io/badge/Platform-Android-green.svg)
![Language](https://img.shields.io/badge/Language-Kotlin-blue.svg)
![MinSDK](https://img.shields.io/badge/MinSDK-26-orange.svg)
![JDK](https://img.shields.io/badge/JDK-21-red.svg)

## Requirements

- Android 8.0+ (API 26+)
- arm64-v8a or armeabi-v7a (separate ABI APKs are published)

## Installation

Download the APK from [Releases](https://github.com/TheBlissless/tensei/releases) and install.

## AniList rate limiting

AniList's API is currently degraded to **30 requests per minute** ([docs](https://docs.anilist.co/guide/rate-limiting)). Tensei stays under that budget with a single shared GraphQL client (used by both the anime and the manga side) that:

- **Paces requests proactively** — it reads `X-RateLimit-Limit` / `X-RateLimit-Remaining` / `X-RateLimit-Reset` from every response and spreads requests across the rate-limit window, backed by a local 60-second sliding window for responses without headers. 429s should essentially never happen; when one does, the client waits exactly until the server-provided reset time (plus a small jitter so queued requests don't fire as one burst).
- **Cuts request volume** — cached responses (1 hour for public and user data), in-flight request deduplication, a single batched query that updates "latest episode" for every airing show on the home screen (previously one full detail query per show), and targeted cache invalidation after mutations (previously every progress update wiped the whole cache and forced every screen to re-download its data).
- **Keeps app-startup requests minimal** — a typical app open now costs a handful of AniList requests instead of up to ~17 in the first seconds:
  - the home-screen widget reuses the app's airing-schedule cache whenever it is fresh and only fetches *today's* window (it previously re-fetched the full 8-day schedule — up to 5 unthrottled requests — whenever its data was older than 5 minutes);
  - the favorites query and the manga explore fetch honor persisted cooldowns instead of re-fetching on every open;
  - the airing-schedule window is quantized to 30-minute buckets so its page requests actually hit the response cache on re-opens;
  - the search screen's discovery rows reuse the trending sections that the explore fetch already brings down, and the tag catalogue is persisted for a week instead of re-fetched every cold start.
- **Fails over fast instead of spinning** — public queries (search, detail, explore, schedule) give up on a rate-limit wait after ~6 seconds so the built-in MyAnimeList fallbacks can take over, instead of showing a spinner until the request deadline.
- **Rotates to a second AniList key** — AniList keeps the access token from a previous login valid for about a year. When you log in again, the app keeps your previous token as a secondary key: if the current token draws a 429 (or is rejected), authenticated requests transparently switch to it. The secondary is dropped automatically if it turns out to belong to a different account (e.g. you logged into a second account without logging out first). Note that AniList does not officially document whether its limiter is per-IP or per-token — if it is per-IP, the fallback key changes nothing (the pacing above is what protects you), but if it is per-token, rotation doubles your effective budget at no cost.

## Disclaimer

This project is for educational purposes only. It does not host, store, or distribute any copyrighted content. Users are solely responsible for compliance with applicable laws in their jurisdiction. All third-party APIs and services used are independent and not affiliated with this project.
