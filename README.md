# BondhuNet — Phase 3 (60% update)

Offline-first campus messenger by **Team ERROR 404**.
Spring Boot backend · HTML/CSS frontend (Thymeleaf) · MySQL database · Java threads · UDP sockets.

Phase 1 proved the **frontend ↔ Spring Boot ↔ MySQL** connection, the design and
**real UDP peer discovery on three threads**.
Phase 2 adds an **Admin role that manages everything** and **fixed tasks for each role**
(Student, Class representative, Teacher, Admin), official notices, channel tools, the Network page,
CSRF protection and unit tests.
Phase 3 adds **sync between laptops over TCP sockets (gossip)**: messages, removals and channel changes spread
from laptop to laptop with no internet, and the feed updates live.

**Sign-up and login use two-step verification.** Only university emails (`…@uiu.ac.bd`, including
subdomains such as `bscse.uiu.ac.bd`) can register, and every account has a mobile number.
After the password comes a 6-digit code on the animated code tiles. **The admin chooses which code**
(Admin → Overview → *Login check*, see section 3):

- **Campus code (default):** everyone types the same code that the admin sets and shares. No phone, SIM card
  or internet is needed, so a Wi-Fi router alone (no ISP) is enough to run the whole system.
- **SMS code:** a new code is texted for every sign-up and login. The laptop sends it through an Android phone
  on the same Wi-Fi (its SIM card does the sending, so still no internet). In dev mode it's printed in the console.

**Why not email codes?** BondhuNet is built for internet shutdowns. With no internet an email can't arrive.

---

## 1. Run it (about 5 minutes)

**You need:** JDK 21, MySQL 8 (XAMPP is easiest), IntelliJ IDEA (it has Maven built in).

1. Start **MySQL** in the XAMPP Control Panel.
2. Open this folder in IntelliJ → wait for Maven to download dependencies.
3. If your MySQL root user has a password, put it in `src/main/resources/application.properties`
   (`spring.datasource.password=`). XAMPP's default is an empty password.
4. Run `BondhuNetApplication` (or `mvn spring-boot:run` in a terminal).
5. Open **http://localhost:8080**

**Login code:** the first start uses the **campus code `246810`** (the console prints
`Login check: campus code 246810` on every start). Log in as admin and change it under **Admin → Overview →
Login check**, or switch to SMS codes there.

**SMS codes** (only when the admin picks SMS): by default SMS is **off (dev mode)**: each 6-digit code is
printed in the IntelliJ console (look for `[DEV MODE]`). To send real SMS during a shutdown, use an Android
phone as the gateway:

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

Each login asks for the campus code (`246810` until the admin changes it). The demo accounts have fake
phone numbers (`+8801000000001` to `+8801000000003`; "010" is not a real operator), so if the admin switches
to SMS codes, keep SMS in dev mode and copy the code from the console.
The admin account is created on every start if no admin exists; change its email and password with
`bondhunet.admin.email` and `bondhunet.admin.password` in `application.properties`.

Private channel **#batch-chat** join code: **`404404`**

---

## 2. Phase 3: sync between laptops (60%)

Every laptop keeps its own MySQL. Laptops that found each other by UDP (Phase 1) now **share their data over
TCP sockets**: every 5 seconds each laptop picks 1–2 random online laptops and syncs with them (*gossip*).
After a few rounds everything has reached everyone, with no server and no internet. A laptop that moves to
another Wi-Fi carries the messages there.

**What travels:** messages and notices, **removals** (a removed message or a deleted channel), **channel
changes** (new channel, private/public, new join code) and the admin's **login settings** (campus code and
login mode, newest change wins, only known settings with valid values are accepted), and **accounts**: sign-ups,
profile and password changes, roles, blocks, channel memberships and failover tokens (see *Account sync and
failover* below). A message from another laptop shows its author's name, batch and role, plus a small
*via Laptop-name* label, and links to the author's account on every laptop.

### The protocol (TCP, 4-byte length + JSON per frame, + a 32-byte HMAC after the handshake)

```
client (started it)                        server
  AUTH {nodeId, nonce C}          ─────▶
                                  ◀─────   AUTH {nodeId, nonce S, proof S}
  AUTH {proof C}                  ─────▶                (both proved they know the network key)
  ─────────────── from here every frame also carries an HMAC ───────────────
  HELLO {nodeId, summary}         ─────▶
                                  ◀─────   HELLO {nodeId, summary}     (or BUSY: already syncing)
                                  ◀─────   BATCH {what the client lacks}
  BATCH {what the server lacks}   ─────▶
                                  ◀─────   BYE {received: n}
```

The **summary** is a version vector: for every laptop, the highest Lamport time I have from it.
Comparing summaries tells each side exactly what the other is missing, so a second sync right after sends nothing.

### Peer verification: how a laptop knows the other one is ours

All laptops of one campus network share one secret, the **network key** (`bondhunet.security.network-key` in
`application.properties`, like a Wi-Fi password). It is never sent. Instead, before any data moves:

1. **Challenge–response, both ways.** Each side sends a fresh random nonce (16 bytes). Each answers with
   `proof = HMAC-SHA256(key, role | nonce C | nonce S | sender ID | receiver ID)`. Only a laptop that knows the key
   can make it; new nonces every time make a recorded proof useless (no replay), and the role and IDs stop a proof
   from being bounced back. The server proves itself first, so the client never talks to a fake server.
2. **Wrong key → rejected, nothing sent.** Both sides stop before HELLO, so the stranger gets no messages,
   accounts or tokens. The Network page shows it as **Rejected: different key** (red on the map, no sync line),
   and the console prints `Peer … rejected: …`.
3. **Every frame is signed.** From HELLO on, each frame carries `HMAC(session key, frame number + JSON)`; the
   session key comes from the key and both nonces. A frame changed, repeated or reordered on the way fails and
   the session stops.
4. **Signed beacons.** The UDP HELLO beacon carries an HMAC too, so a laptop without the key can't appear on the map
   as a normal laptop, and **failover only moves people to verified laptops**.

The Network page shows *Peer verification: on · network key fingerprint `xxxxxxxx`* (the first 8 hex digits of
SHA-256 of the key). Same fingerprint on two laptops = same key. If a laptop still uses the default key, a warning
says to set your own on every laptop.

**Demo (1 minute):** start node-b with one more program argument, `--bondhunet.security.network-key=wrong`. Within a
few seconds both Network pages show the other laptop as **Rejected: different key**, the fingerprints differ, and a
message posted on 8080 never reaches 8081. Remove the argument, restart node-b → **Verified ✓** and it catches up.

**Viva answer:** *"Every laptop must prove it knows our shared network key with an HMAC challenge–response before
any data is exchanged, in both directions; then every frame is HMAC-signed, so a laptop without the key is
rejected and a changed frame is caught."* What it doesn't do: hide the data from someone listening on the Wi-Fi
(frames are signed, not encrypted; TLS would be the next step), and a laptop that has the key is fully trusted.

### Threads (all in `sync/`, started by `SyncService` when the app is ready, stopped on shutdown)

| Thread | Class | Job |
|---|---|---|
| `bn-tcp-acceptor` | `TcpSyncServer` | Blocks in `ServerSocket.accept()` on port 9000; hands each connection to the pool |
| `bn-sync-1…4` | worker pool (`ExecutorService`) | Runs sync sessions (`SyncSession`), several laptops in parallel |
| `bn-gossip` | `GossipScheduler` | Every 5 s picks 1–2 random online peers and starts a session |
| `bn-db-writer` | `DbWriter` | The **only** thread that saves synced data: takes batches from a `BlockingQueue` (producer–consumer) |

### Rules that make every laptop end up the same (`MergeRules`, unit-tested)

- **Duplicates:** a message has one UUID everywhere. `ConcurrentHashMap.putIfAbsent` drops one already queued,
  and the UNIQUE key on `message_uuid` backs it up in MySQL.
- **One session per peer:** a concurrent set of node IDs; a second session gets `BUSY`.
- **Removals win:** a removed message stays as a hidden *tombstone* (`deleted = 1`, content emptied). The removal
  travels, and an old copy on another laptop can never bring the message back. Normal pages never see tombstones
  (`@SQLRestriction("deleted = 0")`); the sync code reads them with SQL (`JdbcSyncStore`).
- **Channels: last writer wins.** Every channel change gets a Lamport time; the newer version wins, and on a tie
  the higher node ID wins, so all laptops pick the same winner. Channels are matched by name.
- **Deleting a channel** removes all its messages on every laptop, also ones written on a laptop that hadn't heard
  of the deletion yet.
- **Order:** the feed is sorted by Lamport clock (`max(local, received) + 1` on every received item).
- **Timeouts:** 3 s to connect, 10 s per read, so a dead laptop never blocks a worker. Frames over 16 MB are refused.

### Phase 3 demo (about 4 minutes, one laptop)

1. Run two nodes: the normal run (port 8080, TCP 9000) and the `node-b` profile (port 8081, TCP 9001), see section 6.
2. Open **http://localhost:8080** and **http://localhost:8081** side by side, log in on both (any demo account,
   campus code `246810`).
3. On the **Network** page both show the other laptop; the ring counts **"Next sync in 0:05"** and the table shows
   *Last sync: 2 s ago · sent 0, got 0*.
4. Post a message on 8080 → within 5 s it slides into the same channel on 8081, with **via Laptop-name** and a Lamport number.
5. Remove it on 8081 → it fades out on 8080 a few seconds later.
6. As admin, create a private channel on 8080 → it appears on 8081 with the same join code. Delete it → gone on both.
7. Stop node-b, post on 8080, start node-b again → the message arrives after its first sync (that's the offline part).
8. The console shows the thread names: `Synced with … (bn-sync-2 thread)`, `Saved from sync: … (bn-db-writer)`.
9. As admin on 8080, set a new campus code → node-b's console prints `Campus code changed on another laptop`,
   and logging in on 8081 now needs the new code.
10. Open 8080 from a phone on the same Wi-Fi (`http://<laptop IP>:8080`) and log in → a new **dot** pops in next to
    the laptop on the Network map, and node-b's map shows "1 online" next to that laptop.

### Laptops (nodes) and people (clients) on the map

A laptop running BondhuNet is a **node**: it stores and forwards data. A phone or laptop that only opens it in a
browser is a **client** of that node; signing up there doesn't make a new node. The Network map shows both:

- **Squares** are laptops. **Dots** are people online right now, each joined to the laptop they use. A newcomer's dot
  pops in. Someone counts as online for 20 seconds after their last page or feed poll (every 3 s); logging out
  removes the dot at once (`PresenceService`, in memory).
- **Radar:** faint range rings and a sweep that turns every 4 seconds from this laptop; each laptop and dot glows
  for a moment as the sweep passes it (drawn in SVG by `app.js`; switched off for "reduce motion").
- The UDP HELLO beacon also carries `onlineUsers`, so every laptop shows how many people use each other laptop
  ("Lab-PC-2 · 9 online"). The Network page table has a *People online* column.
- **Privacy:** only an admin sees names when hovering a dot; everyone else sees "You" on their own dot and
  "Someone on a phone/computer" on the others. Other laptops get a count, never names.

![Network map: laptops as squares, people online as dots](docs/screenshots/phase3-online-dots.png)

### Account sync and failover (a laptop goes off, its people move)

**Account sync.** Every account has an account ID (`users.user_uuid`) that is the same on every laptop, and a
version (laptop + Lamport time). Sign-ups, profile edits, password and phone changes, role approvals, blocks and
admin resets travel by the same TCP sync; the newest change wins. So an account made on one laptop logs in on
any laptop with the same email and password. Also synced:

- **Channel memberships** (joining a private channel once is enough everywhere).
- **Removed accounts** (a rejected Teacher/CR request): a tombstone in `user_tombstones` removes the account on
  every laptop and stops an old copy from coming back.
- **Message authors:** `messages.author_uuid` links a synced message to the author's account on each laptop,
  so people can remove their own messages there too.
- **Same email on two laptops** made before they synced: the older account keeps it. The newer one gets a
  placeholder (`dup-…@conflict.invalid`) and is blocked with a reason, on every laptop. Same for the student ID;
  a clashing phone number is only freed. If you tested with the same account on two nodes before this update,
  log in with the older one (or drop the second node's database once).
- Passwords travel only as BCrypt hashes. The admin and demo accounts get fixed IDs made from their email.

**Failover.** Logged-in pages call `/api/heartbeat` every 5 s (`failover.js`). The answer carries the other
laptops' web addresses (the UDP beacon now includes `webPort`) and, once after login, a **resume token** that the
browser keeps. If the heartbeat fails twice (about 10 s), the page shows *"This laptop stopped answering…"*,
pings the other laptops and opens the first one that answers at `/resume`, carrying the token and any half-written
message in the URL fragment (never sent to a server, removed from the address bar). There `/api/resume` checks the
token and starts a login **without the password**: only the campus code (or the SMS code in SMS mode) is asked.

- Every laptop stores only the token's SHA-256 hash (`resume_tokens`, shared by sync). Tokens last 7 days, work
  once (a new one is issued after each login), and are revoked on logout, block, admin password reset or removal.
- A browser that never logged in (or cleared its storage) has no token, so it gets the normal login.

**Demo:** run two nodes (8080 and 8081), log in on a phone at `http://<laptop IP>:8080`, open a channel and start
typing. Stop the 8080 node in IntelliJ: within about 10 s the phone shows the banner, moves to `:8081`, asks only
the campus code, and opens the same channel with the half-written message still there. The network map shows the
dot moving to the other laptop.

**Limits:** only laptops with the network key take part (see *Peer verification*), but such a laptop is fully
trusted (signing each change by its author is future work), and a phone whose browser is closed moves only when
it is opened again.

**Tests:** `FrameCodecTest`, `MergeRulesTest` and `SyncSessionTest` run real TCP sockets between 2–4 in-memory
laptops: removal and channel-delete spreading, concurrent channel edits, login settings spreading (newest wins,
unknown keys refused), 60 random actions converging, the gossip threads, and the DbWriter queue.
`PeerVerificationTest`: same key syncs, a laptop with another key is rejected on both sides and gets nothing, a
changed, swapped or wrongly keyed frame is caught, proofs and beacons fail with another key.

> **Account sync update:** nothing to do by hand. JPA adds the new columns and the `user_tombstones` and
> `resume_tokens` tables; `SchemaUpgrade` gives older accounts and memberships an ID and a version so they travel.
>
> **Login check update:** nothing to do by hand either. JPA creates `app_settings` and the
> `users.must_change_password` column on the next start, and the campus code starts as `246810`.
>
> **Updating from Phase 2:** nothing to do by hand. JPA adds the new columns, `SchemaUpgrade` gives older messages
> their author details and older channels a version. Demo data is now created with fixed IDs, the same on every
> laptop, so it appears once after sync. Databases made before Phase 3 created it with random IDs, so the demo
> messages show twice after the first sync: for a clean demo, drop `bondhunet` (and `bondhunet_b`) once.

---

## 3. Phase 2: roles and their fixed tasks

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
- **Change password** on the same page (current password first) and **change mobile number**. In SMS mode the
  new number gets a 6-digit code first, so nobody can move your codes to their phone; in campus-code mode it's
  saved right away (no SMS is involved).
- **Forgot password** (link on the login page):
  - *Campus-code mode:* the page says to ask an admin. The admin presses **Reset password** on the user's row
    (Admin → Users) and gets a **temporary password** (e.g. `k7mq-x3pa`, shown once, audit log `RESET_PASSWORD`).
    The user logs in with it and the campus code, must choose a new password, and is then logged in.
    Until then the row shows *New password due*.
  - *SMS mode:* university email → 6-digit code by SMS to the phone on the account → new password (allowed for
    10 minutes after the code). The admin reset works in this mode too.
  After any password change the phone gets an SMS, so a change by someone else doesn't go unnoticed.

### Login check: campus code or SMS code

On **/admin** (Overview) the *Login check* card has two choices; the newest choice reaches every laptop by sync.

| | Campus code (default) | SMS code |
|---|---|---|
| Step 2 of sign-up and login | the same 6-digit code for everyone, set by the admin | a new code texted each time |
| Needs | nothing: no phone, SIM or internet | an Android SMS gateway phone (or dev mode console) |
| Wrong code | 5 wrong tries → back to step 1 | 5 wrong tries lock the code; resend after 30 s |
| Forgot password | admin gives a temporary password | SMS code, or admin reset |
| Change mobile number | saved right away | SMS code to the new number |

- **Set code** (any 6 digits) or **New random code**; the old code stops working at once (audit log
  `SET_CAMPUS_CODE`). Share it in class or on the notice board.
- The admin also types the campus code to log in. As a backup the **console prints the current code** on every
  start and whenever it changes (also when it changes on another laptop).
- Stored in the `app_settings` table with a Lamport time and node ID, like channels (`LoginCodeService`).
  The check uses a constant-time compare.

**Also new in Phase 2:**
- **Notices:** tick "Send as an official notice" in the composer, or use **/notices** (a board of all notices)
- **New channel** (`/channels/new`) with a generated 6-digit join code, and a **Members** list for the creator
- **/network** page: the live panel plus every laptop seen, from the `peers` table
- **CSRF protection:** every form carries a hidden `_csrf` token and JavaScript sends it as `X-CSRF-Token`;
  a POST without it gets 403 (`config/CsrfTokens`, `CsrfFormFields`, `CsrfInterceptor`)
- **Unit tests** in `src/test`: phone numbers, university email check, batch from ID, block reasons, role rules, CSRF,
  temporary passwords, campus codes, online presence, the HELLO beacon, account-sync rules and resume tokens.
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
7. **Login check:** Admin → Overview → *Login check* → **New random code**. Log out, log in again: the old code
   fails, the new one works. Then **Forgot password?** shows "ask an admin": as admin press **Reset password** on a
   user's row, log in as that user with the temporary password → "Choose a new password" → straight into the app.
   (Switch to *SMS code* to show the SMS flow: the codes then come from the console in dev mode.)
8. As a teacher open **People** → see each of your channels with its count, search a name, filter by channel →
   open a profile (no mobile number shown). As a student, **People** isn't in the top bar.
   Post a message as admin in the teacher's channel → the teacher has no **Remove** on it.
9. Open **/admin** as a student → 403 page.

---

## 4. Phase 1 checklist (what to show the faculty)

- [ ] App starts with no errors → tables appear in phpMyAdmin under `bondhunet`
- [ ] **Register** with a non-university email → refused ("Use your university email…")
- [ ] **Register** with a wrong mobile number (e.g. `12345`) → refused ("Enter a Bangladeshi mobile number…")
- [ ] **Register** with a UIU email and your mobile → the campus code (`246810`) → a new row in `users`
- [ ] Enter a **wrong code** → red tiles + shake and "N tries left"; the right code → green merge
- [ ] **Log in** → email + password, then the campus code → dashboard (two-step verification)
- [ ] With **SMS code** chosen by the admin: a row appears in `otp_codes` (only a hash, never the code);
      **Resend code** unlocks after 30 s; 5 wrong tries lock the code; codes expire after 5 minutes
- [ ] **Log out** → `/app` redirects to `/login`
- [ ] **Post a message** → a new row in `messages` (with `message_uuid` and `lamport_clock`) and it appears in the feed
- [ ] **Join #batch-chat** with `404404` → tiles merge into the green check. A wrong code → red tiles + shake
- [ ] **Theme switch** → log out and back in; the theme is still the same (saved in `users.theme`)
- [ ] **Network panel** → shows this node; run a second node and it appears within 3 seconds
- [ ] Visit `/anything` → the pixel-art **ERROR 404** page

### 3-minute demo script

1. Landing page: point out the live numbers ("these counts come straight from MySQL") and flip the
   pixel day/night switch.
2. Register with a Gmail address (refused), then with a UIU email and your mobile → type the campus code
   → show the new row in `users` in phpMyAdmin. Point out that no internet, phone or SIM was needed.
   (With SMS codes chosen, the SMS comes through the Android phone on the local Wi-Fi and `otp_codes` gets a row.)
3. Post "Hello from Phase 1" → refresh phpMyAdmin → show the row in `messages`.
4. Join #batch-chat: type a wrong code first (red shake), then `404404` (green merge).
5. Network panel: start a second node (section 6) → it appears; stop it → offline after 15 s.
6. Close with the roadmap: TCP gossip sync (Phase 3), signed notices (Phase 4).

---

## 5. Threads and networking (viva notes)

All of this lives in `network/` and starts and stops with Spring Boot (`DiscoveryService` is a `SmartLifecycle` bean).

| Thread name | Class | What it does |
|---|---|---|
| `bn-multicast-listener` | `MulticastListener` | Blocks on `MulticastSocket.receive()`. Each HELLO packet from another laptop is saved to the `peers` table. Closing the socket on shutdown ends the loop. |
| `bn-beacon` | `BeaconSender` | A `ScheduledExecutorService` sends our HELLO to `230.1.1.1:4446` every 3 s. TTL = 1 keeps it on the local network. |
| `bn-peer-cleaner` | `PeerCleaner` | Every 5 s, marks peers OFFLINE if no HELLO arrived in 15 s. |
| `bn-tcp-acceptor` | `TcpSyncServer` | Phase 3: accepts TCP sync sessions on port 9000 and hands them to the pool. |
| `bn-sync-1…4` | `SyncSession` (pool) | Phase 3: one sync session each (client or server side). |
| `bn-gossip` | `GossipScheduler` | Phase 3: every 5 s, starts sessions with 1–2 random online peers. |
| `bn-db-writer` | `DbWriter` | Phase 3: the single consumer that writes synced data to MySQL. |

**HELLO packet (UDP, JSON):** `{"type":"HELLO","nodeId":"…","nodeName":"…","tcpPort":9000,"messageCount":42,"onlineUsers":3,"webPort":8080,"mac":"…"}`
(`mac` = HMAC-SHA256 of the other fields with the network key; a beacon without a valid one is never synced with.)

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
feed). Posting, removing and changing a channel do `clock + 1`. Receiving by sync does `max(local, received) + 1`.
Messages are ordered by that counter, not by wall-clock time.

---

## 6. Run two or three nodes on one laptop

Each node needs its own web port, TCP port and database. Profiles are ready:

```
mvn spring-boot:run -Dspring-boot.run.profiles=node-b     # http://localhost:8081, database bondhunet_b
mvn spring-boot:run -Dspring-boot.run.profiles=node-c     # http://localhost:8082, database bondhunet_c
```

In IntelliJ: Run → Edit Configurations → copy the run config (name it `node-b`) → **Program arguments** =
`--spring.profiles.active=node-b` (IntelliJ Community has no *Active profiles* box; if the field is hidden,
use *Modify options → Program arguments*). Run both configs at the same time; each gets its own Run tab.

On **two real laptops**: connect both to the same Wi-Fi or phone hotspot and run the app normally on each.
Allow Java through the firewall on **private networks** (UDP 4446 for discovery, TCP 9000 for sync).
Use the **same network key** on every laptop (`bondhunet.security.network-key`), or they reject each other.

The nodes sync with each other automatically (Phase 3). **Network → Sync now** starts a round right away.

---

## 7. Troubleshooting

| Problem | Fix |
|---|---|
| `Access denied for user 'root'` | Set your MySQL password in `application.properties` |
| `Communications link failure` | MySQL isn't running — start it in XAMPP |
| No SMS arrives | SMS is off by default: the code is in the console (`[DEV MODE]`). With the Android gateway, check that the phone is on the same Wi-Fi, Local Server is on, the address/password match, and the SIM has SMS balance. Errors appear in the console as `SMS gateway answered HTTP …` |
| `Unknown column 'phone'` or startup errors about `users` | Drop the `bondhunet` database once; it's recreated with the new columns |
| Laptops see each other on the Network page but never sync ("couldn't connect") | The firewall blocks TCP 9000. Allow Java on private networks, or open TCP 9000 (9001, 9002 for node-b/c) |
| A laptop shows **Rejected: different key** | The two laptops have different `bondhunet.security.network-key` values (compare the fingerprints on the Network page). Set the same key on both and restart |
| `TCP port 9000 is busy` on the Network page | Another BondhuNet (or another program) uses it. Stop it, or set `bondhunet.tcp.port` to a free port |
| Demo messages appear twice after syncing | The databases were made before Phase 3. Drop `bondhunet` and `bondhunet_b` once |
| `Data truncated for column 'role'` when the app starts | The `role` column doesn't know `ADMIN` yet. In phpMyAdmin → SQL run `ALTER TABLE bondhunet.users MODIFY role ENUM('STUDENT','CR','TEACHER','ADMIN') NOT NULL;` or drop the database once |
| `Data truncated for column 'purpose'` when asking for a reset code | `otp_codes.purpose` doesn't know the new values yet. In phpMyAdmin → SQL run `ALTER TABLE bondhunet.otp_codes MODIFY purpose ENUM('REGISTER','LOGIN','RESET_PASSWORD','CHANGE_PHONE') NOT NULL;` |
| A form shows the 403 page | The page was open from before a restart or logout, so its security token expired. Reload the page and try again |
| `Port 8080 already in use` | Change `server.port` or stop the other app |
| Network panel says *Unavailable* | Another program uses UDP 4446, or the network blocks multicast. The rest of the app still works |
| Other laptop never appears | Allow Java through Windows Firewall (Private networks). University Wi-Fi often blocks multicast, so use your own hotspot. To pick the adapter, set `bondhunet.udp.network-interface` |

---

## 8. Project structure

```
src/main/java/com/error404/bondhunet
├── config/        WebConfig, Csrf (tokens, form fields, interceptor), Auth/Admin/ViewModel interceptors, properties
├── controller/    Home, Auth (sign-up, login, /verify), App (dashboard), Channel (join, new, members),
│                  Notice, Network, Profile (people, profile, edit), Password (forgot/reset),
│                  Admin (overview, users, channels, roles), Api (JSON)
├── service/       Permissions (role tasks), Admin, User, AuthFlow (two-step), LoginCode (campus code), Otp, Sms, PhoneNumbers,
│                  Profile, Departments, Channel, Message, Peer, Stats, Theme
├── repository/    Spring Data JPA repositories
├── entity/        User, OtpCode, Channel, ChannelMember, Message, Peer, SyncLog, AuditLog (+ enums)
├── dto/           form objects with validation, JSON records
├── sync/          Phase 3: SyncService, TcpSyncServer, GossipScheduler, SyncSession, DbWriter, JdbcSyncStore,
│                  FrameCodec, MergeRules, SyncFrame/SyncBatch/SyncMessage/SyncChannel
├── network/       DiscoveryService, MulticastListener, BeaconSender, PeerCleaner, NodeIdentity, HelloPacket
├── concurrency/   LamportClock
└── seed/          DataSeeder (demo data, first run only)

src/test/java      unit tests (phone numbers, email, batch, block reasons, roles, CSRF) and sync tests
                   (frame codec, merge rules, real-socket sessions and gossip between in-memory laptops)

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

## 9. Next phases

- **Phase 2 (40%):** ✓ admin role and fixed role tasks, notices, channel tools, Network page, CSRF, tests
- **Phase 3 (60%):** ✓ TCP gossip sync (`TcpSyncServer`, `GossipScheduler`, sync worker pool, `DbWriter`), live feed;
  removals and channel changes travel to the other laptops
- **Phase 4 (80%):** Ed25519 signatures on notices and admin decisions (so a laptop can't fake an admin), Verified
  badge, account and role sync, private-channel encryption, SOS broadcast
- **Phase 5 (100%):** tests, measurements, final report
# Bondhu_Net
