# Messages on the phone while the app is closed

Visitor at the gate, SOS, a new bill, an approved request: with the app closed these come through
Firebase Cloud Messaging (free). Without the setup below everything works, but only the list behind
the bell in the app has the messages.

## Once: the setup

1. Open https://console.firebase.google.com with the project's Google account, **Create a project**,
   name `MyNivjan`, Google Analytics off. Stay on the free **Spark** plan; no card is needed.
2. In the project: **Add app**, Android, package name `com.example.jannet_ai`, **Register app**, then
   **Download google-services.json**. Skip the steps after that.
3. Project settings (gear), tab **Service accounts**, **Generate new private key**. This second file is
   a secret: do not send it to anybody.
4. With both files in the Downloads folder: `deployment/scripts/push-setup.sh`

The script checks that both files belong together, sends them to our server over SSH, restarts the
backend and moves the secret file to `~/.nagrikconnect`. The app needs no new build: it asks our server
for the project (`/api/v1/public/app/push.json`) when it starts.

## How it works

- `PushMessages.kt` starts Firebase with the values of `push.json`, asks for the notification permission
  (Android 13 and later) and gives the phone's token to `POST /api/v1/notifications/device-token`.
- Every society message goes through `SocietyNotifier` or `SocietyAlerts`: saved in the list and, when
  push is on, sent to all phones of the person (`PushGatewayClient`). A person can turn it off in
  Settings, "Push notifications".
- Signing out makes the token useless, so the next person on the phone does not get these messages.
- Android only. The website shows messages while it is open.
- Some phones stop closed apps to save power (Xiaomi, Oppo, Vivo, Realme). There the person has to allow
  "Autostart" for MyNivjan in the phone settings, or messages come late.

Server: `jannet-oracle.sh push-on <folder>`, settings `NOTIFICATION_PUSH_ENABLED` and
`FIREBASE_CREDENTIALS_PATH`, file `/opt/jannet-ai/config/firebase/service-account.json`.
