# Update button of the Android app

People update from inside the app: when the server has a newer build, the sign-in page, the first page
and every home show "A new version is ready" with an **Update** button. The app downloads the file for
the phone's processor from our server, checks its SHA-256 and gives it to Android.

What Android asks for:

- The first time, the person allows MyNivjan to install apps (its settings page opens) and
  confirms the installation. This cannot be skipped.
- From Android 12 on, later updates may install without asking. Older versions ask each time.
- The new app must be signed with the **same key** as the installed one, otherwise Android refuses it.

Builds before v0.11.0 have no Update button and were signed with a different key each time. Everyone
uninstalls that app **once** and installs v0.11.0 from
`https://<API address>/api/v1/public/app/MyNivjan.apk` (the old address ending in `NagrikConnect.apk` still works). The data is on the server; people sign in again.

## Once: the signing key

`deployment/scripts/android-key.sh` makes the key in `~/.nagrikconnect` and stores it in the GitHub
secrets `ANDROID_KEYSTORE_BASE64` and `ANDROID_KEYSTORE_PASSWORD`. Keep a copy of the folder in a safe
place. A release tag without these secrets fails in the "Android APK" workflow.

## Every release

1. Push the tag. "Android APK" builds the two APKs and the artifact `app-for-server` (the APKs and
   `latest.json` with build number, version and SHA-256). The build number is the run number of the
   workflow, so it always rises.
2. `make apk` waits for that build, downloads it to the laptop and asks once:
   `Offer version ... to ALL phones as an update now? (y/n)`
   - `y`: every phone that has the app with the Update button sees the update.
   - `n` (or anything else): nobody sees it. The APK stays on the laptop; try it on your own phone and
     then run `make apk-send` to offer it to everyone.

Putting a release on the server (`jannet-oracle.sh deploy`) does not offer the app to anyone. Sending
uses `jannet-oracle.sh publish-app`; nginx gives the files out under `/api/v1/public/app/`, and
`status` shows the version phones see.

The website has no banner: it is always the newest version. iPhones cannot install apps this way.
