# Nuvio SVE (Sepp Voois Edition)

Persoonlijke build van [NuvioTV](https://github.com/NuvioMedia/NuvioTV) met **Live TV** erbij, zodat Trakt en
IPTV in één app zitten.

- **Basis:** officiële NuvioTV (Trakt, Simkl, MDBList, Nuvio-account, addons) – ongewijzigd.
- **Live TV:** de bron-, gids- en zenderlogica van [Nuvio KE](https://github.com/Arshad-Kamal/Nuvio-KE)
  (`app/src/main/java/com/nuvio/tv/livetv/{model,parse,data,source,resolve}` en `ui/LiveTvModel.kt`),
  met een nieuwe TiviMate-achtige UI en een eenvoudige Media3-player (`ui/Sve*.kt`).
- **App-ID:** `com.nuvio.tv.sve` – staat naast de officiële app en KE.

## Live TV gebruiken

Zijbalk → **Live TV** → **Bronnen** → Xtream-login (server, gebruiker, wachtwoord) of een M3U/XMLTV-link.
Een Xtream-login haalt ook de TV-gids op.

| Knop | Lijst | Fullscreen |
|---|---|---|
| OK | Zender fullscreen | Zenderlijst over het beeld |
| Lang OK / Menu | Opties (favoriet, verbergen, andere stream) | Andere stream |
| Op / Neer | Door de lijst | Zappen |
| Links | Naar groepen | Zenderlijst |
| Terug | Vorige scherm | Terug naar de lijst |

**TV-gids** staat bovenin; die toont 3 uur vanaf het huidige halfuur.

Niet meegenomen uit KE: Stremio-TV-addons als bron, de channel pack-scanner en KE's eigen player-stack
(DRM, frame-rate matching). Xtream, M3U en XMLTV werken volledig.

## Bouwen (GitHub Actions)

Elke push naar `main` bouwt een release-APK (`.github/workflows/sve-build.yml`) en publiceert hem als release.
Nieuwste APK: `https://github.com/voicester/nuvio-sve/releases/latest/download/nuvio-sve.apk`
(alleen bereikbaar voor Downloader als de repo public is).

Repository secrets (Settings → Secrets and variables → Actions):

| Secret | Inhoud |
|---|---|
| `SVE_LOCAL_PROPERTIES` | Inhoud van `local.properties` (zie hieronder) |
| `SVE_KEYSTORE_BASE64` | Base64 van de signing-keystore (alias `sve`) |
| `SVE_KEYSTORE_PASSWORD` | Wachtwoord van die keystore |

`SVE_LOCAL_PROPERTIES` bevat minimaal:

```properties
TRAKT_CLIENT_ID=...        # eigen app op https://trakt.tv/oauth/applications (redirect: urn:ietf:wg:oauth:2.0:oob)
TRAKT_CLIENT_SECRET=...
TMDB_API_KEY=...           # gratis via https://www.themoviedb.org/settings/api
NUVIO_SUPABASE_URL=...     # nodig voor inloggen met je Nuvio-account
NUVIO_SUPABASE_ANON_KEY=...
```

Zonder Supabase-waarden werkt de app, maar niet het inloggen op je Nuvio-account (addons dan handmatig toevoegen).

Licentie: GPL-3.0, net als NuvioTV en Nuvio KE.

---

<div align="center">

  <img src="assets/brand/app_logo_wordmark.png" alt="Nuvio" width="300" />

  <p>
    A free, open-source media app for your phone, your desktop, and the TV you already own.
    <br />
    Bring your own sources. Nuvio turns them into a library with artwork, ratings, subtitles, and your place saved on every screen.
  </p>

  [Website](https://nuvio.tv) · [GitHub releases](https://github.com/NuvioMedia/NuvioTV/releases/latest) · [Support Nuvio](https://nuvio.tv/support)

</div>

## Get Nuvio TV

- [Android TV on Google Play](https://play.google.com/store/apps/details?id=com.nuvio.app)
- [Android TV APK](https://github.com/NuvioMedia/NuvioTV/releases/latest)

## Build from source

```bash
git clone https://github.com/NuvioMedia/NuvioTV.git
cd NuvioTV
./gradlew :app:assembleFullDebug
```

Nuvio TV is built with Kotlin, Jetpack Compose, TV Material 3, and Media3. Development requires Android Studio, a JDK, and the Android SDK.

## License

[GNU General Public License v3.0](./LICENSE)
