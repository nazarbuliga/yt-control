# FocusTube — Browser Extension (Chrome / Edge / Brave)

Calm wellness YouTube companion extension (Manifest V3, zero build step) matching the FocusTube Android app.

## Install in 3 Steps
1. Open `chrome://extensions` (or `edge://extensions` / `brave://extensions`).
2. Enable **Developer mode** (top right).
3. Click **Load unpacked** and select this folder:
   ```
   d:\EducYoutube\yt-gemini-control\extension
   ```

## Features
- **Entertainment-only daily limit:** Videos classified as `ENTERTAINMENT` (including blacklisted channels) play freely until your daily limit is reached, then show a calm pause overlay.
- **Unlimited education:** Videos classified as `EDUCATION` never consume your entertainment quota and remain unlimited.
- **Accurate playback tracking:** Counts time only while `/watch` video is actively playing and the tab is visible.
- **YouTube Shorts control:** Separate toggle to hide Shorts shelves/tabs and pause `/shorts/*`.
- **Hybrid pipeline:** Channel Rules → Local Cache (14-day TTL) → Gemini API (fail-open on network/429 errors).
- **Password lock (8+ chars):** Salted SHA-256 via Web Crypto API protecting limit, rules, and settings edits.
- **Calm wellness UI:** *Warm Sand & Sage* (light) & *Evening Calm* (dark) themes with Hero timer ring and **UK / EN / RU** localization.
