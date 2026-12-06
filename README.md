# MFS Peaceful Trading (Android)

Client app for https://mallepufinancialsolutions.com

- Full client portal inside the app (same pages as the website)
- Fingerprint / face unlock + 4-digit PIN, auto-lock
- Live P&L chip and green/red flash message
- Live P&L on the lock screen (notification) and an alert on every entry/exit
- Client Settings to switch any alert off
- Logo and icon are taken from the website during the build

## Build
Push to GitHub: the workflow in `.github/workflows/build.yml` builds the APK.
Download it from the run's **Artifacts** (MFS-Peaceful-Trading-APK).

Strategies run on Tradetron's servers and are never affected by this app.

## MFS Money Mitra (installable web app)
Folder `money-mitra/` is the all-in-one client, employee and admin app (PWA).
It is published by `.github/workflows/pages.yml` to
https://01peacefultrading.github.io/mfs-app/ once GitHub Pages is switched on
(served from the gh-pages branch, updated automatically). Open the link on a phone and choose
"Add to Home screen" / "Install app".
