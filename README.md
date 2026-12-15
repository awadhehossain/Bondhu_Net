# BondhuNet — Phase 2 (40% update)

Offline-first campus messenger by **Team ERROR 404**.
Spring Boot backend · HTML/CSS frontend (Thymeleaf) · MySQL database · Java threads · UDP sockets.

Phase 1 proved the **frontend ↔ Spring Boot ↔ MySQL** connection, the design and
**real UDP peer discovery on three threads**.
Phase 2 adds an **Admin role that manages everything** and **fixed tasks for each role**
(Student, Class representative, Teacher, Admin), official notices, channel tools, the Network page,
CSRF protection and unit tests.

**Sign-up and login use two-step verification.** Only university emails (`…@uiu.ac.bd`, including
subdomains such as `bscse.uiu.ac.bd`) can register, and every account has a mobile number.
Sign-up and every login send a **6-digit code by SMS** to that phone, typed into the animated code tiles.

**Why SMS and not email?** BondhuNet is built for internet shutdowns. With no internet, an email
code can't arrive, but SMS still travels over the mobile network. The laptop sends the SMS through an
Android phone on the same Wi-Fi (its SIM card does the sending), so no internet is needed at all.

---

## 1. Run it (about 5 minutes)

**You need:** JDK 21, MySQL 8 (XAMPP is easiest), IntelliJ IDEA (it has Maven built in).

1. Start **MySQL** in the XAMPP Control Panel.
2. Open this folder in IntelliJ → wait for Maven to download dependencies.
3. If your MySQL root user has a password, put it in `src/main/resources/application.properties`
   (`spring.datasource.password=`). XAMPP's default is an empty password.
4. Run `BondhuNetApplication` (or `mvn spring-boot:run` in a terminal).
5. Open **http://localhost:8080**

**SMS codes:** by default SMS is **off (dev mode)**: each 6-digit code is printed in the IntelliJ
console (look for `[DEV MODE]`). To send real SMS during a shutdown, use an Android phone as the gateway:

1. On an Android phone with a SIM card, install **SMS Gateway for Android**
   (https://github.com/capcom6/android-sms-gateway, free and open source).
2. Connect the phone to the **same Wi-Fi or hotspot** as the laptop. Open the app and turn **Local Server** on.
3. The app shows an address (like `http://192.168.0.50:8080`), a username and a password.
4. In `application.properties` set:
   ```
   bondhunet.sms.mode=android-gateway
   bondhunet.sms.gateway-url=http://192.168.0.50:8080/message
   bondhunet.sms.gateway-username=sms
   bondhunet.sms.gateway-password=the-password-from-the-app
   ```
5. Restart the app. Codes now arrive as normal SMS from that phone's number (normal SMS charges apply).

When the internet is available you can instead use an online SMS provider: set `bondhunet.sms.mode=http-get`
and put the provider's URL in `bondhunet.sms.http-url`, with `{phone}` and `{message}` where the number and
the text go.

> **Updating from Phase 1?** Nothing to do: on start, JPA adds the new columns (`requested_role`, `blocked`)
> (also `bio`) and the `audit_log` table, and `seed/SchemaUpgrade` adds the new values to the MySQL ENUM
> columns (`ADMIN` in `users.role`; `RESET_PASSWORD` and `CHANGE_PHONE` in `otp_codes.purpose`).
> The console shows `Database upgraded: …` once for each. If that ever fails, see Troubleshooting.

You don't create the database or tables yourself. `createDatabaseIfNotExist=true` makes the
`bondhunet` database, and JPA creates the tables on first start. `docs/schema.sql` is only for the report.

**Demo data** is created on the first run:

| Account | Email | Password |
|---|---|---|
| Admin | `admin@uiu.ac.bd` | `admin12345` |
| Teacher | `teacher.demo@uiu.ac.bd` | `teacher123` |
| Class representative | `cr.demo@uiu.ac.bd` | `cr123456` |

The demo accounts have fake phone numbers (`+8801000000001` to `+8801000000003`; "010" is not a real
operator), so log in with them while SMS is in dev mode and copy the code from the console.
The admin account is created on every start if no admin exists; change its email and password with
`bondhunet.admin.email` and `bondhunet.admin.password` in `application.properties`.

Private channel **#batch-chat** join code: **`404404`**

---

## 2. Phase 2: roles and their fixed tasks

| Task | Student | Class rep | Teacher | Admin |
|---|:---:|:---:|:---:|:---:|
| Read and chat in channels | ✓ | ✓ | ✓ | ✓ |
| Open a profile from a name, edit their own | ✓ | ✓ | ✓ | ✓ |
| Join private channels with a code | ✓ | ✓ | ✓ | ✓ |
| Post official notices | | own channels | ✓ | ✓ |
| Create private channels | | ✓ | ✓ | ✓ |
| Create public channels | | | ✓ | ✓ |
| See members of their channels | | ✓ | ✓ | all |
| Search the people in all channels they created (**People** page) | | | ✓ | everyone |
| Remove messages in their channels | | | ✓ | all |
| People list of everyone; approve, block, change roles, edit profiles | | | | ✓ |
| See every channel (public and private), change or delete it | | | | ✓ |

Everyone can remove their own messages. **An admin's message can only be removed by an admin**, even in a
teacher's own channel, and messages can't be edited at all. The rules live in one class, `service/Permissions.java`,
and every controller checks them on the server; hiding a button is never the only protection.

**How accounts get their role:** nobody can sign up as Admin. Students can log in right after the
6-digit code. A **Teacher or CR sign-up is a request to the admin**: after the code, the account is
saved but can't log in. The admin sees it under *Waiting for approval* on **/admin**:
- **Approve** → the account gets its role, can log in with every feature of that role, and gets an SMS
  ("your Teacher account is approved").
- **Reject** → the account is removed, so the person can sign up again with the right role.

While a request waits, `role` stays `STUDENT` in MySQL only as a safe placeholder (no extra rights) and
`requested_role` holds what was asked for. The login page, every page request (`AuthInterceptor`) and the
home-page counts all treat such an account as "not approved yet".

**Admin panel (/admin):**
- **Overview:** counts from MySQL, requests waiting for approval, recent admin actions
- **Users:** search, approve or reject requests, change role, block or unblock. **Blocking needs a reason**
  chosen from a list (spam, harassment, fake identity, false notices, shared account, left the university, or
  "Other" with a note; `entity/BlockReason`). It is saved in `users.block_reason` and in the audit log. A blocked
  user is logged out on the next click, and the login page says *"Login failed: this account was blocked by the
  admin"* with the **reason**. Unblocking clears it.
- **Channels:** make private or public, new join code, delete with its messages
- The admin's dashboard lists **every channel, public and private**, and the admin can read and post in a
  private channel without its join code (marked *Admin view*). The join code is shown to the admin and to the
  channel's creator next to **Members**.
- **Roles:** the task table above

Every admin action and every message removed by a moderator is saved in the `audit_log` table.
Other roles opening `/admin` get the pixel **403** page.

**Profiles and passwords:**
- **People** (`/people`, top bar), only for admins and teachers:
  - **Admin:** everyone on BondhuNet, searchable by name, ID or department and filterable by role.
  - **Teacher:** only the channels they created: how many people are in each (private: who joined; public: who has
    written there), and a searchable list of those people with the channels they are in, filterable by channel.
  - Students and CRs don't get this page; they can still open a profile by clicking a name in the chat.
  Names in messages, notices, member lists and the admin panel open the person's profile.
- **Batch from the ID:** a student's batch is digits 4 to 6 of the student ID (`011221077` → **221**), so sign-up
  no longer asks for it (`service/StudentIds`). Staff IDs such as `T1001` have no batch. In the chat every
  sender's name has their batch next to it (or the role, for teachers and admins). Older accounts are fixed on start.
- **Profile** (`/users/{id}`, or `/profile` for your own): name, role, department, batch, ID, university email,
  "about" text, joined date and activity. The **mobile number** is shown only to the owner and admins.
- **Edit profile** (`/profile/edit`): name, department and about text. Email and ID can't be changed
  because they prove who you are. An **Admin** can edit anyone's profile (saved in the audit log as `EDIT_PROFILE`).
- **Change password** on the same page (current password first) and **change mobile number**: the new number gets
  a 6-digit code first, typed on the same code tiles, so nobody can move your codes to their phone.
- **Forgot password** (link on the login page): university email → 6-digit code by SMS to the phone on the
  account → new password (allowed for 10 minutes after the code). Works during a shutdown, since the code is SMS.
  After any password change the phone gets an SMS, so a change by someone else doesn't go unnoticed.

**Also new in Phase 2:**
- **Notices:** tick "Send as an official notice" in the composer, or use **/notices** (a board of all notices)
- **New channel** (`/channels/new`) with a generated 6-digit join code, and a **Members** list for the creator
- **/network** page: the live panel plus every laptop seen, from the `peers` table
- **CSRF protection:** every form carries a hidden `_csrf` token and JavaScript sends it as `X-CSRF-Token`;
  a POST without it gets 403 (`config/CsrfTokens`, `CsrfFormFields`, `CsrfInterceptor`)
- **Unit tests** in `src/test`: phone numbers, university email check, batch from ID, block reasons, role rules, CSRF.
  Run them in IntelliJ (right-click `src/test/java` → Run 'All Tests') or with `mvn test`.

### Phase 2 demo (about 4 minutes)

1. Log in as **admin@uiu.ac.bd** → **Admin** button in the top bar → Overview shows the counts.
2. In a private window, sign up a new account as **Teacher**. After the code it says "Request sent to the admin",
   and logging in is refused: "waiting for admin approval".
3. Back as admin → the request is under *Waiting for approval* → **Approve**. The audit log shows `APPROVE_ROLE`,
   and the console shows the approval SMS. The new teacher logs in and has **New channel** and
   "Send as an official notice".
4. As the teacher, post a notice in `#cse-notice` → it gets the **Notice** badge and appears on **/notices**.
5. Log in as the CR → in `batch-chat` (the CR created it) the "Send as an official notice" box appears;
   in `#cse-notice` it doesn't, and the server would refuse it anyway.
6. As admin, **Block** a user → choose a reason (e.g. *Spam or advertising*) and add a note → that user is logged
   out on the next click, and their login shows "blocked by the admin" with the reason.
7. Log out → **Forgot password?** → email → code from the console → new password → log in with it.
8. As a teacher open **People** → see each of your channels with its count, search a name, filter by channel →
   open a profile (no mobile number shown). As a student, **People** isn't in the top bar.
   Post a message as admin in the teacher's channel → the teacher has no **Remove** on it.
9. Open **/admin** as a student → 403 page.

---

## 3. Phase 1 checklist (what to show the faculty)

- [ ] App starts with no errors → tables appear in phpMyAdmin under `bondhunet`
- [ ] **Register** with a non-university email → refused ("Use your university email…")
- [ ] **Register** with a wrong mobile number (e.g. `12345`) → refused ("Enter a Bangladeshi mobile number…")
- [ ] **Register** with a UIU email and your mobile → code sent by SMS → a row appears in `otp_codes` (only a hash, never the code)
- [ ] Enter a **wrong code** → red tiles + shake; the right code → green merge, then a new row in `users`
- [ ] **Log in** → email + password, then the 6-digit SMS code → dashboard (two-step verification)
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
2. Register with a Gmail address (refused), then with a UIU email and your mobile → the SMS arrives (or the
   code appears in the console) → type it → show the new rows in `users` and `otp_codes` in phpMyAdmin.
   Point out that the SMS came through the Android phone on the local Wi-Fi: no internet involved.
3. Post "Hello from Phase 1" → refresh phpMyAdmin → show the row in `messages`.
4. Join #batch-chat: type a wrong code first (red shake), then `404404` (green merge).
5. Network panel: start a second node (section 4) → it appears; stop it → offline after 15 s.
6. Close with the roadmap: TCP gossip sync (Phase 3), signed notices (Phase 4).

---

## 4. Threads and networking (viva notes)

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
- `SmsService` sends each SMS on its own thread pool (`bn-sms-1`, `bn-sms-2`), so the page never waits for the
  gateway. In `android-gateway` mode it calls the phone's local HTTP API (`POST /message`, basic auth) over the Wi-Fi:
  client-server networking with no internet.
- `OtpService` stores only a BCrypt hash of each code in `otp_codes`, with an expiry time and an attempt counter.
- Checking a code locks its row (`SELECT … FOR UPDATE`, via `@Lock(PESSIMISTIC_WRITE)`), so two requests at the same moment can't both use one code.
- Until the code is right, sign-up data waits in the HTTP session; nothing is written to `users`.

**Why a Lamport clock?** Laptop clocks disagree. Each message gets a counter (`L1`, `L2`, … shown in the
feed). Posting does `clock + 1`. Receiving (Phase 3) will do `max(local, received) + 1`.
Messages are ordered by that counter, not by wall-clock time.

---

## 5. Run two or three nodes on one laptop

Each node needs its own web port, TCP port and database. Profiles are ready:

```
mvn spring-boot:run -Dspring-boot.run.profiles=node-b     # http://localhost:8081, database bondhunet_b
mvn spring-boot:run -Dspring-boot.run.profiles=node-c     # http://localhost:8082, database bondhunet_c
```

In IntelliJ: Run → Edit Configurations → copy the run config → *Active profiles* = `node-b`.

On **two real laptops**: connect both to the same Wi-Fi or phone hotspot and run the app normally on each.

---

## 6. Troubleshooting

| Problem | Fix |
|---|---|
| `Access denied for user 'root'` | Set your MySQL password in `application.properties` |
| `Communications link failure` | MySQL isn't running — start it in XAMPP |
| No SMS arrives | SMS is off by default: the code is in the console (`[DEV MODE]`). With the Android gateway, check that the phone is on the same Wi-Fi, Local Server is on, the address/password match, and the SIM has SMS balance. Errors appear in the console as `SMS gateway answered HTTP …` |
| `Unknown column 'phone'` or startup errors about `users` | Drop the `bondhunet` database once; it's recreated with the new columns |
| `Data truncated for column 'role'` when the app starts | The `role` column doesn't know `ADMIN` yet. In phpMyAdmin → SQL run `ALTER TABLE bondhunet.users MODIFY role ENUM('STUDENT','CR','TEACHER','ADMIN') NOT NULL;` or drop the database once |
| `Data truncated for column 'purpose'` when asking for a reset code | `otp_codes.purpose` doesn't know the new values yet. In phpMyAdmin → SQL run `ALTER TABLE bondhunet.otp_codes MODIFY purpose ENUM('REGISTER','LOGIN','RESET_PASSWORD','CHANGE_PHONE') NOT NULL;` |
| A form shows the 403 page | The page was open from before a restart or logout, so its security token expired. Reload the page and try again |
| `Port 8080 already in use` | Change `server.port` or stop the other app |
| Network panel says *Unavailable* | Another program uses UDP 4446, or the network blocks multicast. The rest of the app still works |
| Other laptop never appears | Allow Java through Windows Firewall (Private networks). University Wi-Fi often blocks multicast, so use your own hotspot. To pick the adapter, set `bondhunet.udp.network-interface` |

---

## 7. Project structure

```
src/main/java/com/error404/bondhunet
├── config/        WebConfig, Csrf (tokens, form fields, interceptor), Auth/Admin/ViewModel interceptors, properties
├── controller/    Home, Auth (sign-up, login, /verify), App (dashboard), Channel (join, new, members),
│                  Notice, Network, Profile (people, profile, edit), Password (forgot/reset),
│                  Admin (overview, users, channels, roles), Api (JSON)
├── service/       Permissions (role tasks), Admin, User, AuthFlow (two-step), Otp, Sms, PhoneNumbers,
│                  Profile, Departments, Channel, Message, Peer, Stats, Theme
├── repository/    Spring Data JPA repositories
├── entity/        User, OtpCode, Channel, ChannelMember, Message, Peer, SyncLog, AuditLog (+ enums)
├── dto/           form objects with validation, JSON records
├── network/       DiscoveryService, MulticastListener, BeaconSender, PeerCleaner, NodeIdentity, HelloPacket
├── concurrency/   LamportClock
└── seed/          DataSeeder (demo data, first run only)

src/test/java      unit tests (PhoneNumbers, AuthProperties, Permissions, CSRF)

src/main/resources
├── templates/     index, register, login, verify, forgot, reset, app, join, notices, network, people,
│                  profile, profile-edit, channels/*, admin/*,
│                  error/403, error/404, error, fragments (layout, network panel)
└── static/        css (tokens + one file per page), js (pixel icons, theme switch, code tiles, resend timer, dashboard), fonts
```

`docs/screenshots/` has UI previews (rendered with sample data) you can use in the progress slides.

**Request flow:** HTML form → Controller → Service (`@Transactional`) → Repository (JPA) → MySQL.

**Design:** the pixel day/night switch (top-right corner of every page) and the 6-digit code tiles
with the "Resend code in 0:29" ring follow the team's reference videos.
The colour tokens are in `static/css/tokens.css`. Fonts are bundled, so the UI works with no internet.

---

## 8. Next phases

- **Phase 2 (40%):** ✓ admin role and fixed role tasks, notices, channel tools, Network page, CSRF, tests
- **Phase 3 (60%):** TCP gossip sync (`TcpSyncServer`, `GossipScheduler`, sync worker pool, `DbWriter`), live feed;
  admin deletions and role changes travel to the other laptops
- **Phase 4 (80%):** Ed25519-signed notices, Verified badge, SOS broadcast
- **Phase 5 (100%):** tests, measurements, final report
# Bondhu_Net
