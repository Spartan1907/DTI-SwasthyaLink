# SwasthyaLink: offline-first rural healthcare messaging (Android)

The working pilot app for the Group 11 DTI project. It keeps referral, acknowledgement,
dispatch and medicine/bed-status messages moving between phones **with no internet or mobile
signal**. Messages are carried phone-to-phone over Bluetooth, BLE and Wi-Fi Direct using
store-and-forward.

## What it does (mapped to the deck)

| Deck | In the app |
|---|---|
| Personas: ASHA, CHC coordinator, ambulance/district | Pick a role on first launch. Each role gets its own tabs. Any phone can also run as a **Relay node** |
| Offline-first messaging (slide 5) | **New referral** saves to the local SQLite outbox first; no signal needed |
| Five delivery states (slides 5, 9) | Saved locally → Pending → Relayed → Delivered (automatic receipt from the facility) → Acknowledged (a person at the facility) |
| Store, forward, synchronize (slide 7) | Every phone keeps every message it sees and swaps it with any phone it meets. Each message has an ID, timestamps, priority, retry count, expiry (TTL) and hop limit, and duplicates are dropped by ID |
| Facility inbox: Acknowledge / Accept / Escalate (slide 9) | **Requests** tab, plus Assign and "Cannot receive" |
| Medicine stock + facility capacity (slide 8) | **Stock & beds** tab (facility) broadcasts status; **Facilities** tab shows each facility's latest status and how old it is |
| Dispatch visibility | **Dispatch** tab (district) lists transport requests and escalations and posts dispatched / en route / arrived updates |
| Privacy controls (slide 10) | Patient payload is encrypted with AES-256-GCM using a district key; relays see routing metadata only. Data minimisation (patient reference, not name). Local audit log |

## How the mesh works

`mesh/MeshManager.kt` uses Google Nearby Connections (`P2P_CLUSTER`). Each phone advertises
and scans at the same time. When two phones connect, they exchange the list of message IDs they
hold and send each other only the messages the other lacks. A new message is pushed to every
connected peer and forwarded onward until it expires or reaches the hop limit (12). A foreground
service keeps relaying while the screen is off.

LoRa is **not** in this build. The envelope format is transport-independent, so a LoRa gateway
(for example an ESP32 + SX1276 over USB serial or BLE) could carry the same envelopes later.

## Build and run

1. Open this folder (`SwasthyaLinkApp`) in **Android Studio** and let it install the SDK and sync Gradle.
2. Run it on 2–3 real Android phones (8.0+). You can turn mobile data and Wi-Fi internet off, but Bluetooth and Wi-Fi must stay **on**. The emulator cannot do Nearby Connections.
3. Grant the "Nearby devices" permission (on Android 12 and older, Location) when asked.

## Demo script (3 phones)

1. Phone A: **ASHA**. Phone B: **Facility → CHC North**. Phone C: **Ambulance / district**.
2. Keep B out of range (or with Bluetooth off). On A, create an urgent referral to CHC North with "Needs transport" on. It shows **Pending**.
3. Bring A near C. The referral shows **Relayed**, and C gets a transport alert.
4. Take C near B. B receives the referral and its automatic receipt travels back.
5. On B, tap **Acknowledge** then **Accept**. When C, or any phone carrying the update, meets A again, A shows **Delivered → Acknowledged**.

With only one phone, use **Settings → Load demo data** to fill in the scenario from the deck (R-0241 … R-0252).

## Not in this build

This is a pilot prototype. It uses one shared district key with no per-device authentication or
key rotation, has no LoRa transport, has no central dashboard sync, and has not been
field-validated. It transmits information. It does not diagnose, allocate clinical resources or
guarantee availability.
