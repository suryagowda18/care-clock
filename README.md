# Care Clock

A calm, private medicine reminder for you and your family. This repository holds
the Care Clock project: a polished web app, a native Android build, and an early
Python desktop prototype.

**Live site:** <https://care-clock-app.netlify.app>
**Android app:** [download APK](https://github.com/suryagowda18/care-clock/releases/latest/download/CareClock-debug.apk)

## What's inside

| Folder | What it is |
| --- | --- |
| [`CareClockWeb/`](CareClockWeb/) | **The main app.** Modern responsive website, offline-capable PWA, five-step add-medicine flow, history, family PIN control. Vanilla HTML/CSS/JS — no build step. |
| [`CareClockAndroid/`](CareClockAndroid/) | Native Android build (`CareClock-debug.apk`) for alarms while the app is closed. |
| [`CareClock/`](CareClock/) | Early desktop prototype in Python/Tkinter. Parked, kept for reference. |

## Features at a glance

- **Reminders** with a full-screen alarm, gentle chime, vibration, and Taken / Snooze / Skip.
- **5-step add medicine:** name → time → quantity → food rule → photo.
- **Food rules** (before / after / with food / anytime) shown on the alarm and in details.
- **History** of every taken, skipped and missed dose, filterable by status, medicine and date.
- **Family control** with an optional 4–8 digit PIN that protects edits but never blocks taking a dose.
- **Photos** of medicines, compressed in the browser and stored locally.
- **Light and dark themes**, large elderly-friendly type, responsive layout (sidebar on desktop, bottom tabs on phones).
- **Private by design:** all data stays in the browser's local storage. No accounts, no servers.

## Run the web app

Fastest on Windows: double-click **`CareClockWeb/Start Care Clock.cmd`**.

Or serve the folder manually:

```powershell
cd CareClockWeb
py -m http.server 4173
# then open http://localhost:4173
```

You can also open `CareClockWeb/index.html` directly, but a local server keeps
storage reliable and enables offline caching/install.

## Deploy

Every push to `main` deploys `CareClockWeb/` to Netlify through
`.github/workflows/deploy.yml` (using the `NETLIFY_AUTH_TOKEN` repository
secret). To deploy by hand:

```powershell
cd CareClockWeb
npx netlify-cli deploy --prod --dir .
```

## Reminder limitation

A website can only ring an alarm while it is open in a tab or installed app
window. For alarms when the app is fully closed, use the Android build.

## Disclaimer

Care Clock is a reminder aid, not a medical device. Always follow the
instructions from your doctor or pharmacist.

## License

Released under the [MIT License](LICENSE).

```
MIT License

Copyright (c) 2026 Surya Gowda

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

