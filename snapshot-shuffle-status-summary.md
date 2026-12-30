# Gyors Gemini összefoglaló
# Snapshot Shuffle – Fejlesztési Összefoglaló

**Aktuális branch:** `gallery-upload`\
**Stack:** Tiszta natív Kotlin, Jetpack Compose, Ktor Server (CIO, WebSockets, Multipart), Coil, MediaStore

## ✅ Elvégzett lépések

### 1. Projekt alapok & Architektúra

* Expo / React Native irány elhagyása, natív Android Studio / Kotlin projekt létrehozása.
* Szükséges függőségek (`build.gradle.kts`) és engedélyek (`AndroidManifest.xml` – hálózat, cleartext traffic, tárhely) beállítása.
* Alap adatstruktúra / protokoll létrehozása (`Protocol.kt`).

### 2. Beágyazott Host Szerver (`HostServer.kt`)

* Ktor szerver beágyazása az `5000`-es portra (`Host-Client` modell).
* `MainActivity.kt` tesztképernyő elkészítése (szerver indítás/leállítás `Dispatchers.IO`-n, helyi IP-cím kijelzése).
* `NullPointerException` javítása: a `HostServer` példányosítása átkerült az `onCreate()`-be a `cacheDir` elérhetősége miatt.
* Implementált és letesztelt végpontok:
  * `GET /ping` – élő kapcsolat tesztelése.
  * `POST /upload` – kliensről érkező képek fogadása (`multipart/form-data`), mentése `cacheDir/uploaded_images` mappába, `imageId` visszaadása.
  * `GET /images/{id}` – feltöltött képek kiszolgálása a többi kliensnek.
  * `WS /game` – WebSocket alapú szinkronizáció a szoba játékosai között.
* **Tesztelve:** Fizikai telefonon sikeres `curl` feltöltés (`POST /upload`) és visszakapott `imageId`.

### 3. Git & Repo takarítás

* `.gitignore` frissítése Android/Kotlin szabványra (`.gradle/`, `.idea/`, `.kotlin/`, `build/`, `local.properties`, tesztképek kizárása).
* Korábban félrekerült `.gradle`, `.idea` és `build` fájlok eltávolítása a Git cache-ből (`git rm -r --cached`).
* A `gallery-upload` branch teljesen tiszta állapotban van.

## 🚀 Következő lépések (amikor folytatod)

1. **PR / Merge:** A `gallery-upload` branch összevonása a `main`-be (vagy a tiszta `.gitignore` átemelése a `main`-re).
2. **`GalleryHelper.kt`:** `MediaStore` lekérdezés írása 9 véletlenszerű kép kisorsolásához és az újradobás (reroll) logikához.
3. **Kliens oldali feltöltés & UI:** 3×3-as rács megjelenítése a saját képekkel (Coil), és a kiválasztott kép feltöltése a `POST /upload` végpontra.