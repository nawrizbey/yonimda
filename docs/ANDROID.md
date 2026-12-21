# Yonimda Android — architecture contract

Read with `docs/API.md` (backend contract; the live OpenAPI schema at
https://4aral.uz/yonimda/openapi.json is the source of truth).
Designs: `design/*.dc.html` (390×844 phone mockups; titles in
`design/canvas.json`). Extract a screen's text with:
`python3 -c "import re,html,sys;s=open(sys.argv[1]).read();s=re.sub(r'<(script|style|svg).*?</\1>','',s,flags=re.S);print(re.sub(r'\s+',' ',html.unescape(re.sub(r'<[^>]+>',' | ',s))))" design/Main.dc.html`
Read the raw HTML too for layout, sizes, colors, radii, icons (inline SVG paths show which icon).

## Stack
Kotlin 2.2 (AGP 9 built-in Kotlin), Jetpack Compose + Material3, minSdk 24, target 37.
No Hilt: manual DI through `AppContainer`. Retrofit 3 + kotlinx.serialization, OkHttp 5,
Coil 3, Navigation Compose 2.9 (type-safe `@Serializable` routes), DataStore, MapLibre
11 (self-hosted style `https://4aral.uz/yonimda/tiles/style.json` — Liberty style over our own Uzbekistan PMTiles; see docs/MAP_TILES.md), play-services-location,
zxing-core (QR render), CameraX + ML Kit barcode (QR scan). All already in `app/build.gradle.kts`
— do not add dependencies or edit Gradle files; ask in your report if you need one.

## Packages (`app/src/main/java/com/nauka/yonimda/`)
| package | owner | content |
|---|---|---|
| `YonimdaApp.kt`, `AppContainer.kt`, `MainActivity.kt` | lead | Application, DI container, locale wrapping |
| `ui/navigation/` | lead | `Routes.kt` (all routes), `YonimdaNavHost.kt`, `BottomBar.kt` |
| `ui/theme/` | design-system agent | `Color.kt` (`YonimdaColors`), `Type.kt`, `Shape.kt`, `Theme.kt` |
| `ui/components/` | design-system agent | shared composables (venue card, chips, badges, rating, open status, top bars, segmented tabs, states) |
| `data/` | data agent | `api/` (Retrofit interface `YonimdaApi`, `ApiClient`, `ApiResult`, `model/` DTOs), `session/SessionStore`, `location/LocationProvider` |
| `feature/<name>/` | feature agents | screens + ViewModels, one package per feature |

Rules for everyone:
- Only create/edit files in packages you own. Need a change elsewhere? Describe it in your report.
- **Strings**: no hard-coded UI text. Each owner uses its own resource file:
  `res/values/strings_<owner>.xml` (Uzbek, default), `res/values-ru/strings_<owner>.xml`,
  `res/values-en/strings_<owner>.xml`, string names prefixed `<owner>_` (e.g. `home_title`).
  Uzbek uses the ʻ letter (Oʻzbekcha, soʻm, koʻrish) like the designs. Server-provided text
  (`price_text`, `open.text`, `badge`, `distance_text`…) is already localized: show as-is.
- ViewModels: `androidx.lifecycle.ViewModel` created with `viewModel { XViewModel(container…) }`
  using `LocalAppContainer.current` (see below). Expose `StateFlow<UiState>`. Screen state:
  Loading / Error (with retry) / Content. Use `collectAsStateWithLifecycle()`.
- Each screen composable takes navigation lambdas, never a NavController.
- Icons: `androidx.compose.material.icons` (extended set available).
- Edge-to-edge: screens handle insets via Scaffold / `WindowInsets`.
- Build check: `JAVA_HOME=<android-studio>/jbr ./gradlew --offline -q :app:compileDebugKotlin`
  from the project root. Other agents work in parallel, so errors in files you don't own may
  appear — ignore those, fix only yours. Never delete or "fix" other owners' files.

## DI
```kotlin
// AppContainer.kt (lead)
class AppContainer(app: Application) {
    val json: Json
    val session: SessionStore          // tokens, user id, lang, city, onboarding flag
    val okHttp: OkHttpClient           // shared with Coil
    val api: YonimdaApi
    val location: LocationProvider
}
val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("no container") }
```

## Calling the API
```kotlin
when (val r = safeApi { container.api.home(city = null, lat = p?.lat, lng = p?.lng) }) {
    is ApiResult.Success -> r.data
    is ApiResult.Error -> r.code  // server "detail" code, or "network" / "unknown"
}
```
Language and auth headers are added by OkHttp interceptors (from `SessionStore`), and
expired access tokens are refreshed automatically — screens don't pass them.

## Navigation (lead, `ui/navigation/Routes.kt`)
Bottom tabs: Home, Map, Saved, Profile. Other screens push on top.
Feature entry composables (signatures fixed — implement exactly):
- onboarding: `OnboardingScreen(onDone: () -> Unit, onLogin: () -> Unit)` — language pick + "Telefon raqam bilan kirish" / "Mehmon sifatida" (Kirish.dc.html)
- auth: `LoginScreen(onBack, onLoggedIn: () -> Unit)` — phone → code (dev_code auto-fill in debug)
- home: `HomeScreen(onSearch, onCategory: (slug: String) -> Unit, onVenue: (id: Int) -> Unit, onMap, onAfisha: (venueId: Int) -> Unit)`
- category: `CategoryScreen(slug: String, onBack, onVenue: (Int) -> Unit, onMap)`
- search: `SearchScreen(onBack, onVenue: (Int) -> Unit, onCategory: (String) -> Unit, onBudget: (query: String) -> Unit)`, `BudgetScreen(query: String, onBack, onVenue: (Int) -> Unit)`
- venue: `VenueScreen(venueId: Int, initialTab: String?, onBack, onRoute: (venueId: Int) -> Unit, onLogin)` — tabs overview/menu/sessions/courses/reviews; writing a review is a bottom sheet inside this screen
- map: `MapScreen(onVenue: (Int) -> Unit, onSearch, onRoute: (Int) -> Unit)`, `RouteScreen(venueId: Int, onBack)`
- saved: `SavedScreen(onVenue: (Int) -> Unit, onLogin)`
- profile: `ProfileScreen(onLogin, onStudent, onAddVenue, onBusiness, onSaved, onHelp)`
- student: `StudentScreen(onBack, onLogin)` — verification form / status / rotating QR (Chegirma.dc.html)
- business: `AddVenueScreen(onBack, onLogin)` (Qoshish.dc.html), `BusinessScreen(onBack, onScan)` (Biznes.dc.html), `ScanScreen(onBack)`
- help: `HelpScreen(onBack)` (feedback form + about)

The lead created stub files with these exact signatures in each `feature/<name>/` package
(`PlaceholderScreen(...)` bodies). Feature agents replace the stub files; keep the signatures.
`SessionStore` must expose `onboardingDone: Flow<Boolean>` (NavHost picks the start screen from it).
Language switching: call `LocalAppContainer.current.setLanguage(activity, "ru")` — it saves the UI
locale (`AppLocale`), updates the API language and recreates the activity.
