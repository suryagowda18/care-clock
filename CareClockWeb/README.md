# Care Clock — Web

A calm, private medicine reminder for you and your family. This is the browser
edition of Care Clock: modern responsive UI, offline support, and no accounts or
servers. Everything stays on the device.

**Live site:** <https://care-clock-app.netlify.app>
**Netlify project:** <https://app.netlify.com/projects/care-clock-app>
**Source:** <https://github.com/suryagowda18/care-clock>
**Android app:** [download APK](https://github.com/suryagowda18/care-clock/releases/latest/download/CareClock-debug.apk)

![Care Clock](assets/icon.svg)

## Run it

**Windows one-click:** double-click **`Start Care Clock.cmd`**. It starts a tiny
local server and opens <http://127.0.0.1:4173> in your browser. Keep the
minimized "Care Clock server" window open while you use the app.

**Quickest manual:** open `index.html` in any modern browser.

**Recommended (installable + offline):** serve the folder over local HTTP.

```powershell
cd CareClockWeb
py -m http.server 4173
# or: python -m http.server 4173
```

Then open <http://localhost:4173>. Chrome and Edge will offer **Install app**
from the address bar (or the ⋮ menu → *Cast, save and share* → *Install page as app*).
On a phone, use the browser's **Add to Home screen**.

> `file://` works for a quick look, but browsers handle storage and service
> workers differently there. Use the local server to keep data reliably and to
> get offline caching.

## Features

| Area | What it does |
| --- | --- |
| **Home dashboard** | Live clock, today's progress bar, "up next" card, one-tap **I took it** and **Snooze**, full day schedule. |
| **Add medicine** | Exactly five steps in order: **name → time → quantity → food rule → photo**. |
| **Food rule** | Before food, after food, with food, or no rule — shown on the alarm and in details. |
| **Medicine photo** | Optional photo, resized and compressed in the browser, stored locally. |
| **Quantity per dose** | 1–20 units per dose, shown everywhere including the alarm. |
| **Reminders** | Full-screen in-app alarm with looping chime, vibration, **Taken / Snooze / Skip**, plus optional browser notification. |
| **History** | Every taken, skipped and missed dose, grouped by day, filterable by status, medicine and time range. |
| **Family control** | Optional 4–8 digit PIN for adding/editing/pausing/removing medicines and changing medical settings. Taking and snoozing never need the PIN. |
| **Activity log** | Recent changes, PIN events and dose actions. |
| **Settings** | Theme (auto/light/dark), snooze length, missed-after grace, sound, notifications, export/restore, clear data. |
| **Design** | Large legible type, elderly-friendly targets, responsive sidebar → bottom tabs, light and dark themes, reduced-motion support. |

## How reminders behave

- A dose becomes **due** at its scheduled time. If it is still untouched after
  the grace period (default 60 minutes), it becomes **missed**.
- One reminder per medicine per day. A medicine that needs two doses a day is
  added twice with different times.
- **Taking and snoozing are always allowed**, even while family control is locked.
- The alarm checks every 15 seconds while the page is open and re-renders the
  dashboard each minute. It also checks when you return to the tab.

### Browser limitation

A website cannot ring an alarm while the browser is fully closed. Care Clock
reminds you while it is open in a tab or installed as an app window. Keep it
open (a background tab is enough for the in-app alarm; notifications depend on
browser permission and power settings). For truly closed-app alarms, the native
Android build in `../CareClockAndroid/` is the right tool.

## Android app

The native Android build lives in [`../CareClockAndroid/`](../CareClockAndroid/).
Download the ready-to-install APK from the
[latest release](https://github.com/suryagowda18/care-clock/releases/latest/download/CareClock-debug.apk),
copy it to your phone and open it to install. The native app rings alarms even
when it has been fully closed.

## Deploying

Every push to `main` deploys this folder to Netlify through the GitHub Actions
workflow in `../.github/workflows/deploy.yml`. To deploy by hand:

```powershell
cd CareClockWeb
npx netlify-cli deploy --prod --dir .
```

## Family PIN

- Set it in **Family → Set a family PIN**. It is stored as a salted SHA-256 hash
  in `localStorage`; the PIN itself is never stored.
- While locked, protected actions open a PIN prompt and unlock for the session.
- **Lock again** from the Family screen, or close the tab to lock automatically.
- There is **no PIN recovery**. Clearing site data resets everything, including
  the PIN.

## Your data

- Medicines, doses, activity log, settings and photos live in this browser's
  `localStorage` (`careclock.*` keys). No network requests are made by the app.
- **Settings → Export backup** downloads a JSON file. **Restore** replaces the
  current data with that file (PIN-protected).
- **Clear all** deletes medicines, history, photos, settings and the PIN.

## Project layout

```
CareClockWeb/
├─ index.html              app shell, navigation, script/style includes
├─ manifest.json          installable web app metadata
├─ sw.js                   offline cache (network-first, cache fallback)
├─ netlify.toml            Netlify publish dir, security headers, caching
├─ Start Care Clock.cmd    one-click Windows launcher
├─ assets/icon.svg         app icon
├─ css/
│  ├─ base.css             design tokens, reset, shell, navigation, buttons
│  ├─ components.css       dashboard, medicine cards, history, family, settings
│  └─ overlays.css         modals, five-step wizard, alarm screen, toasts
└─ js/
   ├─ icons.js             inline SVG icon set
   ├─ views.js             Home / Medicines / History / Family / Settings
   ├─ wizard.js            add & edit medicine flow
   ├─ alarm.js             due-dose overlay, chime, vibration
   └─ app.js               state, storage, routing, PIN gate, due engine
```

## Design tokens

| Token | Light | Dark |
| --- | --- | --- |
| Background | `#f4f6fb` | `#08111f` |
| Surface | `#ffffff` | `#101c30` |
| Ink | `#0b1526` | `#eef4ff` |
| Accent | `#0e7490` | `#22b8d8` |
| Navy bar | `#0c2338` | `#071421` |
| Success / warn / danger | `#0f9d58` / `#c27407` / `#d33a3a` | lighter equivalents |

Typography: Segoe UI Variable / system UI, 15 px base, large tabular clock.
Radii: 22 px cards, 14 px controls. Motion respects `prefers-reduced-motion`.

## Testing notes

- All five scripts pass `node --check`.
- Smoke-tested in Chromium at desktop and narrow widths: add wizard, edit
  prefill, sample day, dose marking, snooze, alarm overlay actions, history
  filters, PIN set/unlock/lock/turn-off, theme switch, clear data.
- No console errors during normal flows (vibration is gated on user activation
  because browsers block it before the first tap).

## Disclaimer

Care Clock is a reminder aid, not a medical device. Always follow the
instructions from your doctor or pharmacist.

## License

Released under the [MIT License](../LICENSE).
