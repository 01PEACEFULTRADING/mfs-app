# MFS Mutual Funds: the private server

Runs inside the owner's Google account, attached to a private Google Sheet. This folder holds code only. **Never put client data, passwords or CAMS files in this repository: it is public.**

- `Code.js` daily update, messages, login. `Data.js` holdings and who may see whom. `Zip.js` opens CAMS files. `Core.js` calculations.
- `./build.sh` joins them into `dist/Code.gs`, which is pasted into Apps Script with `appsscript.json`.
- Tests: `node test/backend.test.js` (needs npm `xlsx`, python `pyzipper`, `zip`).
- Going live: run "1. First setup" from the sheet's menu, save the CAMS password (menu 2), deploy as a web app, put its address in `API` in `money-mitra/my-funds.js`, then merge to main.
