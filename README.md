# BondhuNet — Phase 1 (20% update)

Offline-first campus messenger by **Team ERROR 404**.
Spring Boot backend · HTML/CSS frontend (Thymeleaf) · MySQL database · Java threads · UDP sockets.

Phase 1 proves the **frontend ↔ Spring Boot ↔ MySQL** connection and shows the design.
It also includes the stretch goal: **real UDP peer discovery on three threads**.

**Sign-up and login use two-step verification.** Only university emails (`…@uiu.ac.bd`, including
subdomains such as `bscse.uiu.ac.bd`) can register. Sign-up and every login send a **6-digit code**
by email, typed into the animated code tiles.

---

## 1. Run it (about 5 minutes)

**You need:** JDK 21, MySQL 8 (XAMPP is easiest), IntelliJ IDEA (it has Maven built in).

1. Start **MySQL** in the XAMPP Control Panel.
2. Open this folder in IntelliJ → wait for Maven to download dependencies.
3. If your MySQL root user has a password, put it in `src/main/resources/application.properties`
   (`spring.datasource.password=`). XAMPP's default is an empty password.
4. Run `BondhuNetApplication` (or `mvn spring-boot:run` in a terminal).
5. Open **http://localhost:8080**

**Email codes:** by default email is **off (dev mode)**: each 6-digit code is printed in the IntelliJ
console (look for `[DEV MODE]`). To send real emails, set `bondhunet.mail.enabled=true` and fill in the
`spring.mail.*` lines in `application.properties`. For Gmail, use an **App password** (Google Account →
Security → 2-Step Verification → App passwords), not your normal password.

> **Updating from the first Phase 1 version?** The `users` table now needs an `email` column.
> Drop the `bondhunet` database once in phpMyAdmin; it is recreated on the next start.

You don't create the database or tables yourself. `createDatabaseIfNotExist=true` makes the
`bondhunet` database, and JPA creates the tables on first start. `docs/schema.sql` is only for the report.

**Demo data** is created on the first run:

| Account | Email | Password |
|---|---|---|
| Teacher | `teacher.demo@uiu.ac.bd` | `teacher123` |
| Class representative | `cr.demo@uiu.ac.bd` | `cr123456` |

These demo addresses don't have real inboxes: log in with them while email is off, and copy the
code from the console.

Private channel **#batch-chat** join code: **`404404`**

---

## 2. Phase 1 checklist (what to show the faculty)

- [ ] App starts with no errors → tables appear in phpMyAdmin under `bondhunet`
- [ ] **Register** with a non-university email → refused ("Use your university email…")
- [ ] **Register** with a UIU email → code sent → a row appears in `otp_codes` (only a hash, never the code)
- [ ] Enter a **wrong code** → red tiles + shake; the right code → green merge, then a new row in `users`
- [ ] **Log in** → email + password, then the 6-digit code → dashboard (two-step verification)
- [ ] **Resend code** unlocks after 30 s; 5 wrong tries lock the code; codes expire after 5 minutes
- [ ] **Log out** → `/app` redirects to `/login`
- [ ] **Post a message** → a new row in `messages` (with `message_uuid` and `lamport_clock`) and it appears in the feed
- [ ] **Join #batch-chat** with `404404` → tiles merge into the green check. A wrong code → red tiles + shake
- [ ] **Theme switch** → log out and back in; the theme is still the same (saved in `users.theme`)
- [ ] **Network panel** → shows this node; run a second node and it appears within 3 seconds
- [ ] Visit `/anything` → the pixel-art **ERROR 404** page

### 3-minute demo script

1. Landing page: point out the live numbers ("these counts come straight from MySQL") and flip the
   pixel day/night switch.
2. Register with a Gmail address (refused), then with a UIU email → the code arrives (or appears in the
   console) → type it → show the new rows in `users` and `otp_codes` in phpMyAdmin.
3. Post "Hello from Phase 1" → refresh phpMyAdmin → show the row in `messages`.
4. Join #batch-chat: type a wrong code first (red shake), then `404404` (green merge).
5. Network panel: start a second node (section 4) → it appears; stop it → offline after 15 s.
6. Close with the roadmap: TCP gossip sync (Phase 3), signed notices (Phase 4).

---

## 3. Threads and networking already in Phase 1 (viva notes)

All of this lives in `network/` and starts and stops with Spring Boot (`DiscoveryService` is a `SmartLifecycle` bean).

| Thread name | Class | What it does |
|---|---|---|
| `bn-multicast-listener` | `MulticastListener` | Blocks on `MulticastSocket.receive()`. Each HELLO packet from another laptop is saved to the `peers` table. Closing the socket on shutdown ends the loop. |
| `bn-beacon` | `BeaconSender` | A `ScheduledExecutorService` sends our HELLO to `230.1.1.1:4446` every 3 s. TTL = 1 keeps it on the local network. |
| `bn-peer-cleaner` | `PeerCleaner` | Every 5 s, marks peers OFFLINE if no HELLO arrived in 15 s. |

**HELLO packet (UDP, JSON):** `{"type":"HELLO","nodeId":"…","nodeName":"…","tcpPort":9000,"messageCount":42}`

**Why multicast?** One packet reaches every laptop that joined the group. There's no need to know anyone's
IP address in advance, and no central server.

**Thread safety:**
- Only the listener thread inserts peers, and `node_id` is UNIQUE in MySQL, so duplicates can't happen.
- The cleaner runs its own update in its own transaction.
- `LamportClock` uses an `AtomicLong`, so `tick()` is safe from many request threads at once.

**Two-step verification (threads + database):**
- `MailService` sends emails on its own thread pool (`bn-mail-1`, `bn-mail-2`), so the page never waits for the SMTP server.
- `OtpService` stores only a BCrypt hash of each code in `otp_codes`, with an expiry time and an attempt counter.
- Checking a code locks its row (`SELECT … FOR UPDATE`, via `@Lock(PESSIMISTIC_WRITE)`), so two requests at the same moment can't both use one code.
- Until the code is right, sign-up data waits in the HTTP session; nothing is written to `users`.

**Why a Lamport clock?** Laptop clocks disagree. Each message gets a counter (`L1`, `L2`, … shown in the
feed). Posting does `clock + 1`. Receiving (Phase 3) will do `max(local, received) + 1`.
Messages are ordered by that counter, not by wall-clock time.

---

## 4. Run two or three nodes on one laptop

Each node needs its own web port, TCP port and database. Profiles are ready:

```
mvn spring-boot:run -Dspring-boot.run.profiles=node-b     # http://localhost:8081, database bondhunet_b
mvn spring-boot:run -Dspring-boot.run.profiles=node-c     # http://localhost:8082, database bondhunet_c
```

In IntelliJ: Run → Edit Configurations → copy the run config → *Active profiles* = `node-b`.

On **two real laptops**: connect both to the same Wi-Fi or phone hotspot and run the app normally on each.

---

## 5. Troubleshooting

| Problem | Fix |
|---|---|
| `Access denied for user 'root'` | Set your MySQL password in `application.properties` |
| `Communications link failure` | MySQL isn't running — start it in XAMPP |
| No email arrives | Email is off by default: the code is in the console (`[DEV MODE]`). With Gmail, check the App password and the spam folder |
| `Unknown column 'email'` or startup errors about `users` | Drop the `bondhunet` database once; it's recreated with the new columns |
| `Port 8080 already in use` | Change `server.port` or stop the other app |
| Network panel says *Unavailable* | Another program uses UDP 4446, or the network blocks multicast. The rest of the app still works |
| Other laptop never appears | Allow Java through Windows Firewall (Private networks). University Wi-Fi often blocks multicast, so use your own hotspot. To pick the adapter, set `bondhunet.udp.network-interface` |

---

## 6. Project structure

```
src/main/java/com/error404/bondhunet
├── config/        WebConfig, AuthInterceptor, ViewModelInterceptor, NetworkProperties, AuthProperties
├── controller/    Home, Auth (sign-up, login, /verify), App (dashboard), Channel (join), Api (JSON)
├── service/       User, AuthFlow (two-step), Otp, Mail, Channel, Message, Peer, Stats, Theme
├── repository/    Spring Data JPA repositories
├── entity/        User, OtpCode, Channel, ChannelMember, Message, Peer, SyncLog (+ enums)
├── dto/           form objects with validation, JSON records
├── network/       DiscoveryService, MulticastListener, BeaconSender, PeerCleaner, NodeIdentity, HelloPacket
├── concurrency/   LamportClock
└── seed/          DataSeeder (demo data, first run only)

src/main/resources
├── templates/     index, register, login, verify, app, join, error/404, error, fragments/layout
└── static/        css (tokens + one file per page), js (pixel icons, theme switch, code tiles, resend timer, dashboard), fonts
```

`docs/screenshots/` has UI previews (rendered with sample data) you can use in the progress slides.

**Request flow:** HTML form → Controller → Service (`@Transactional`) → Repository (JPA) → MySQL.

**Design:** the pixel day/night switch (top-right corner of every page) and the 6-digit code tiles
with the "Resend code in 0:29" ring follow the team's reference videos.
The colour tokens are in `static/css/tokens.css`. Fonts are bundled, so the UI works with no internet.

---

## 7. Next phases

- **Phase 2 (40%):** Network page, richer peer map
- **Phase 3 (60%):** TCP gossip sync (`TcpSyncServer`, `GossipScheduler`, sync worker pool, `DbWriter`), live feed
- **Phase 4 (80%):** Ed25519-signed notices, Verified badge, SOS broadcast
- **Phase 5 (100%):** tests, measurements, final report
# Bondhu_Net
