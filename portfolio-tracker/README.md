# Portfolio Tracker (Android)

Android app to track NSE, BSE and US stock holdings across several accounts (for example, one per family member).

- Any number of accounts, each with its own **Indian (NSE + BSE)** and **US** stock lists (quantity and average price)
- **Overall total** for India + US in ₹: current value, amount invested, total P&L, plus separate India and US figures
- Live **NIFTY 50** card and live **USD → INR** card at the top (rate, today's change, previous close); US stocks are shown in $ and ₹
- Optional **USD → INR rate when bought** for each US stock: ₹ invested and ₹ P&L use your real buy rate, split into stock gain and currency gain
- Refreshes prices **every minute** while the app is open; the **Today's Change** card turns green or red and resets to ₹0 every day at **8:30 AM IST**
- Search tickers by company name when adding a stock (e.g. "hdfc" → HDFCBANK on NSE or BSE)
- Backup / restore of your data as text

Prices come from Yahoo Finance; no login or API key is needed. Your holdings are stored only on the phone.

## Install

1. Download `PortfolioTracker.apk` to your phone (Android 8.0 or newer).
2. Open it from the Files / Downloads app.
3. When asked, allow installing apps from this source, then tap **Install**
   (if Play Protect warns about an unknown app, choose **More details → Install anyway**).
4. Open **Portfolio Tracker** from the app drawer.

This is a debug-signed build for personal use. Use **Backup / Restore data** before uninstalling or changing phones.

## Source

- `android/` – the Android project. The screen is `app/src/main/assets/index.html`; `MainActivity.java` fetches prices and saves data.
- Build with Android Studio (open the `android` folder, then **Build → Build APK**), or with Gradle 8.7+ and JDK 17+:
  `gradle assembleRelease` inside `android/` (needs the Android SDK, platform 35).
  `build_apk.bat` does this on Windows when Gradle and the SDK are in `.build-tools/`.
- `server.py` / `start_tracker.bat` – optional PC preview of the same screen at http://localhost:8050 (Python 3, no extra packages).

*For tracking only — not investment advice.*
