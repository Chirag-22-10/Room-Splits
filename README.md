<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/readme/hero-dark.svg">
  <img alt="Room Splits: split bills with flatmates, trips and friends. One Kotlin codebase for Android, iOS and Web." src="docs/readme/hero-light.svg" width="100%">
</picture>

<br/>

[![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Compose Multiplatform](https://img.shields.io/badge/Compose_Multiplatform-1.12-4C46D8?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://www.jetbrains.com/compose-multiplatform/)
[![Ktor](https://img.shields.io/badge/Ktor-server_%26_client-087CFA?style=for-the-badge&logo=ktor&logoColor=white)](https://ktor.io)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-17-4169E1?style=for-the-badge&logo=postgresql&logoColor=white)](https://www.postgresql.org)

![Android](https://img.shields.io/badge/Android-3DDC84?style=flat-square&logo=android&logoColor=white)
![iOS](https://img.shields.io/badge/iOS-000000?style=flat-square&logo=apple&logoColor=white)
![Web (Wasm)](https://img.shields.io/badge/Web-WebAssembly-654FF0?style=flat-square&logo=webassembly&logoColor=white)
![Tests](https://img.shields.io/badge/tests-386_passing-137A3F?style=flat-square)
![Offline first](https://img.shields.io/badge/offline-first-9A5B00?style=flat-square)

**Who paid for the groceries? Who owes whom after the Goa trip?**<br/>
Room Splits keeps track, so friendships don't have to.

[Features](#-features) · [Screens](#-screens) · [How the money works](#-how-the-money-works) · [Architecture](#-architecture) · [Run it](#-run-it-locally)

</div>

<br/>

<div align="center">
  <img src="docs/readme/demo.gif" alt="Room Splits on two phones, light and dark, cycling through the home screen, expenses, balances, adding an expense, settling up, activity and friends" width="620">
</div>

<br/>

## ✨ Features

<table>
<tr>
<td width="50%" valign="top">

### 💸 Split any way you like
Equally, by **exact amounts**, by **percentage** or by **shares** ("bigger room pays 2 shares"). Several people can pay one bill. Every split always adds up to the paisa: leftovers go to the largest remainders, so nobody is short-changed.

</td>
<td width="50%" valign="top">

### ⚖️ Fewest payments to settle up
Balances per person and per currency, with **debt simplification** so a group of _n_ people settles in at most _n − 1_ payments. Record full or partial payments with UPI, cash or a note.

</td>
</tr>
<tr>
<td valign="top">

### 📴 Works offline
Add, edit and delete expenses with no signal. Changes wait in an **outbox** and sync with backoff when you're back; refreshes only fetch **what changed** (with tombstones for deletions).

</td>
<td valign="top">

### 👥 Groups, friends and invites
Groups for flats, trips and couples, plus **one-to-one splits** with friends. Add people from your **contacts**, or share an **invite link or code** that opens the app on Android, iOS and Web.

</td>
</tr>
<tr>
<td valign="top">

### 🧾 Receipts, categories and search
Snap a **receipt** (stored privately on the server), get **automatic categories** from the description, and **search as you type** with filters for date, person and category.

</td>
<td valign="top">

### 🌍 Currencies, activity and export
Expenses in **25 currencies** with live-rate "≈" totals (balances are never converted). An **activity feed** of everything in your groups, and **CSV** or **PDF** exports for your records.

</td>
</tr>
</table>

## 📱 Screens

<div align="center">
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/readme/gallery-dark.png">
  <img alt="Home with your balance, a group's expenses, the balances tab with suggested payments, and adding an expense split by shares" src="docs/readme/gallery-light.png" width="100%">
</picture>
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/readme/gallery2-dark.png">
  <img alt="Settling up a partial payment, the activity feed, and the friends list with balances" src="docs/readme/gallery2-light.png" width="76%">
</picture>

<sub>The **Ink & Saffron** theme: ink-indigo brand, saffron accent, green and coral reserved for money. Light and dark follow your system.</sub>
</div>

## 🧮 How the money works

All amounts are **whole minor units** (paise, cents): never floating point. The same Kotlin code computes splits and balances in the apps and on the server, so every device and the backend always agree.

```text
Rent ₹45,000 split by shares  →  You 2 · Rahul 1 · Meera 1 · Vik 1  (5 shares)
                               →  ₹18,000 · ₹9,000 · ₹9,000 · ₹9,000      ✓ sums to ₹45,000

₹100 split equally by 3        →  ₹33.34 · ₹33.33 · ₹33.33                ✓ the extra paisa goes to one person
```

**Debt simplification** turns a tangle of IOUs into the fewest payments:

```mermaid
flowchart LR
  subgraph Before["Before: 4 payments"]
    direction LR
    B1(Rahul) -->|₹300| A1(Asha)
    C1(Meera) -->|₹300| B1
    D1(Vik) -->|₹200| C1
    D1 -->|₹100| A1
  end
  subgraph After["After: 2 payments"]
    direction LR
    D2(Vik) -->|₹300| A2(Asha)
    C2(Meera) -->|₹100| A2
  end
  Before ==>|simplify| After
```

The split engine and the simplifier are property-tested on thousands of random groups: everyone's balance is always preserved exactly.

## 🏗 Architecture

```mermaid
flowchart TB
  subgraph Apps["Compose Multiplatform apps"]
    direction LR
    AND["🤖 Android"]
    IOS["🍎 iOS"]
    WEB["🌐 Web · Wasm"]
  end
  subgraph App["composeApp · shared UI"]
    UI["Screens · MVI view models"]
    REPO["Repositories · use cases"]
    DB[("SQLDelight cache<br/>+ outbox")]
    SYNC["Sync worker<br/>backoff · delta sync"]
  end
  subgraph Shared["shared · Kotlin Multiplatform"]
    MATH["Money · split engine<br/>balances · simplifier"]
    RULES["Models · validation"]
  end
  subgraph Server["server · Ktor"]
    API["REST API · JWT auth"]
    PG[("PostgreSQL")]
    FILES["Receipts · PDF"]
  end
  Apps --> UI --> REPO
  REPO <--> DB
  REPO <--> SYNC
  SYNC <-->|HTTPS| API
  REPO -.uses.-> MATH
  API -.uses.-> MATH
  API --> PG
  API --> FILES
```

**Offline-first:** screens read the local database and update live. Every change is shown at once (optimistic), then confirmed by the server; if there's no connection it waits in the outbox. The server is the source of truth and versions every expense.

<details>
<summary><b>🧱 Tech stack</b></summary>

| Layer | Tech |
|---|---|
| Language | Kotlin 2.4, Kotlin Multiplatform |
| UI | Compose Multiplatform 1.12 · Material 3 · Plus Jakarta Sans |
| Architecture | MVI view models · repositories · use cases |
| Local data | SQLDelight (Android, iOS, Web worker) with migrations |
| Networking | Ktor Client · bearer tokens with proactive refresh |
| DI | Koin |
| Backend | Ktor Server · Exposed · Flyway · PostgreSQL · Apache PDFBox |
| Auth | JWT access tokens + rotating refresh tokens with reuse detection · bcrypt |
| Quality | 386 tests (unit, property, UI, integration) · ktlint + Compose rules via Spotless |

</details>

<details>
<summary><b>🗂 Project layout</b></summary>

```text
Room-Splits/
├── shared/       Kotlin Multiplatform: money, split engine, balances, models, validation
├── composeApp/   Compose UI for Android, iOS and Web: screens, repositories, sync, local DB
├── androidApp/   Android application wrapper
├── iosApp/       Xcode project embedding the ComposeApp framework
├── server/       Ktor backend: REST API, PostgreSQL migrations, receipts, PDF summaries
└── docs/         Architecture, roadmap and README assets
```

`androidApp` is separate because Android Gradle Plugin 9 doesn't allow the application plugin in a Kotlin Multiplatform module.

</details>

## 🚀 Run it locally

**You'll need:** JDK 17, Android Studio (SDK 37) and Xcode for iOS. Gradle and Node.js download automatically.

```bash
# 1. Database and API
docker compose up -d                # PostgreSQL (set POSTGRES_PORT if 5432 is taken)
./gradlew :server:run               # http://localhost:8080/health

# 2. Pick a client
./gradlew :androidApp:installDebug                  # Android
./gradlew :composeApp:wasmJsBrowserDevelopmentRun   # Web, opens your browser
open iosApp/iosApp.xcodeproj                         # iOS, then press Run
```

<details>
<summary><b>📲 Running on a real iPhone</b></summary>

Set your team under **Signing & Capabilities**, and set the `RS_API_BASE_URL` build setting to your Mac's address on the same network (for example `http://192.168.1.20:8080`): `localhost` on a phone is the phone itself. Allow local network access when iOS asks.

</details>

<details>
<summary><b>⚙️ Server settings</b></summary>

The server reads environment variables; see [`.env.example`](.env.example). The important ones are `DATABASE_URL`, `JWT_SECRET` (32+ characters, or sessions reset on restart), `APP_BASE_URL` for invite links, `RECEIPTS_DIR`, and `EXCHANGE_RATES_URL`.

</details>

```bash
# Tests: JVM (fast) and in the browser
./gradlew :shared:jvmTest :composeApp:jvmTest :server:test
./gradlew :shared:wasmJsTest :composeApp:wasmJsTest
./gradlew spotlessApply             # format before committing
```

## 🛣 Roadmap

| | Phase | Status |
|---|---|---|
| 🧱 | Foundation: scaffold, architecture, design system, local DB | ✅ |
| 🔐 | Auth and profile | ✅ |
| 👥 | Groups, members and invites | ✅ |
| 💸 | Expenses, splits, receipts, categories | ✅ |
| ⚖️ | Balances, settlements, activity, friends | ✅ |
| ✨ | Polish: offline sync, currencies, export, search, theme | 🚧 accessibility, icons, push and releases to go |

Every issue is tracked on GitHub and shipped as its own pull request. See [docs/ROADMAP.md](docs/ROADMAP.md) and [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## 🤝 Contributing

Branch per issue, one pull request each, and `./gradlew spotlessApply` before you commit. See [CONTRIBUTING.md](CONTRIBUTING.md).

## 📝 License

MIT

<div align="center">
<br/>
<sub>Built with Kotlin Multiplatform · made for flatmates everywhere 🏠</sub>
</div>
