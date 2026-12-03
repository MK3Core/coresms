# Backlog

Ideas, decisions to make and work that's deliberately deferred. Nothing here
is scheduled; it's a record so things don't get re-litigated or lost between
sessions. The build order is in
[docs/RESEARCH.md](./docs/RESEARCH.md#12-suggested-build-order) and the
design direction in [docs/DESIGN.md](./docs/DESIGN.md).

## Decided

- **License: GPL-3.0.** Code from Fossify Messages and QUIK (both GPL-3.0)
  can be reused with attribution, as can Apache 2.0 code from AOSP
  Messaging and android-smsmms.
- **Package name: `io.github.mk3core.coresms`.** Tied to the GitHub account,
  which works for F-Droid-style verification and a later Play Store listing.
  It can't change without breaking updates for installed copies.
- **Distribution:** GitHub Releases, installed with Obtainium on GrapheneOS.
  The Play Store may come later.
- **Signing key:** `coresms-release.keystore`, backed up outside git in
  `coresms-keystore-backup/` (see its README.txt). Every release must use
  the same key.

## Fixed in v0.3.2: Verizon wants the transaction id in the download link

A second test (2026-11-15, 16:22–16:27) showed the real cause. CoreSMS got
**404** less than a second after each notice arrived, while GrapheneOS
Messaging downloaded a resend of the same photo with **200 OK**. CoreSMS
requested the notice's content location as-is (45 characters). Messaging
requested a 71-character link: the content location with the transaction
id added. Verizon's carrier config sets `enabledTransID`
(`SmsManager.MMS_CONFIG_APPEND_TRANSACTION_ID`) and `enabledNotifyWapMMSC`
(`MMS_CONFIG_NOTIFY_WAP_MMSC_ENABLED`). Android's MMS service leaves both to
the app. CoreSMS now:

- adds the transaction id when the carrier asks for it, and on a 404 tries
  the other form of the link once (old notices, carriers that differ);
- sends the "received" confirmation to the download link when the carrier
  asks for that;
- forgets "carrier no longer has it" marks made before v0.3.2, so those
  messages are retried if they haven't expired.

The first iPhone photo below may have hit the same bug, although Messaging
also got 404 for it later.

## Earlier diagnosis: the iPhone photo that wouldn't download (2026-11-15)

Phone logs (Pixel 9 Pro, GrapheneOS, Verizon) showed Verizon's MMS server
answering **404 Not Found** to every request for that message: CoreSMS's
first request at 14:47 and GrapheneOS Messaging's later. The MMS connection
and APN work (another MMS downloaded at 14:23, and CoreSMS sent a 1 MB photo
at 14:46). CoreSMS never received the message and then lost it. Its notice
arrived before the phone's log window, so why Verizon had already dropped it
is unknown.

v0.3.1 makes the next one explain itself and protects against losing a
message after download:

- `MmsLog` keeps a lasting per-message history (notice received, size,
  expiry, each attempt, the carrier's answer, acknowledgement), shown under
  long-press → Details.
- Downloaded messages are kept in `files/mms-downloads/` until they're
  saved, so a carrier that serves a message only once can't lose it to a
  save or parse error.
- A 404/410 shows "Verizon no longer has this picture message" with
  **Ask to resend**, which texts the sender alone, instead of a Retry that
  can't work.

If it happens again: long-press the message → Details. The time between
"Carrier announced" and the first "asking the carrier" shows whether it was
a delay on our side.

## Known gaps

- **Video compression.** Videos larger than the carrier's MMS limit are
  refused with a message. Media3 Transformer could re-encode them smaller.
- **Message search** is word-based: it finds words and word starts, not
  exact phrases or text in the middle of a word, and it ignores emoji.
  Messages deleted by another app leave the index the next time CoreSMS
  runs.
- **Delivery and read reports** aren't requested or shown.
- **Swipe actions** on conversations (DESIGN.md) aren't built; long-press
  covers pin, read/unread and delete for now.
- **Dual SIM:** messages go out on the default SMS SIM; there's no picker.
- **Bubbles** (floating chat heads) aren't set up, though notifications are
  already tied to conversation shortcuts.
- **Group previews** in the conversation list show "Group conversation"
  rather than the latest message (Android stores an MMS's subject as the
  preview, and group texts have none). Deliberately left this way.
- **App size: R8 turned on (2026-11-24), pending a phone test.** Before,
  v0.7.6 was 33 MB, of which 32 MB was unshrunk library code
  (`classes*.dex`); resources and native libraries are about 1 MB.
  - **The change:** `isMinifyEnabled = true`, `isShrinkResources = true`
    and `proguard-android-optimize.txt` on the release build, with
    `-dontobfuscate` so crash reports stay readable. Estimated 5–8 MB.
    It also makes Compose noticeably smoother, since Compose is designed
    to be optimized by R8. CI now builds a release APK as well.
  - **Nothing lost:** no features, languages or security. The app's
    strings are English-only, and libraries' translations are kept
    wherever they're used. There's no reflection in our code or in
    `mmslib`, and the libraries ship their own keep rules.
  - **Costs:** renamed classes make stack traces unreadable without the
    release's `mapping.txt`. Add `-dontobfuscate` to keep names readable,
    or save `mapping.txt` with each release. Release builds take about a
    minute longer. Kotlin's parameter null checks are removed.
  - **Risk:** R8 can strip something that's only found by name at runtime,
    which shows up as a crash in release builds only. Smoke-test the
    release APK before tagging: send and receive MMS, GIF picker, video
    playback, notification reply.
  - **Not worth doing:** dropping media3-ui, OkHttp (used only by Coil)
    or the icons pack, or leaving out x86 native libraries and license
    files. Each saves a few hundred KB at most once R8 is on.
- **Contact cards** (vCard) open in another app rather than inside CoreSMS.
- **Bots list drags down past its top (unsolved, 2026-11-24).** On the
  bots tab, pulling down at the top drags every row down the screen until
  the list is blank, and it's slow to come back. Humans doesn't do this at
  the top. Seen on the Pixel 9 Pro (GrapheneOS).
  - **Tried, didn't fix it:** v0.7.7 gave each tab its own list and scroll
    position (`key(showUpdates)` plus a `LazyListState` per tab). v0.7.8
    turned off the end-of-list stretch (`overscrollEffect = null` on the
    `PlainList` LazyColumn). Both changes are still in; the second can be
    reverted if the stretch is missed.
  - **Ruled out:** the list screen has no custom drag, nested scroll or
    pull-to-refresh code, and the list has nothing above the first bot.
  - **Still suspect:** the rows' `SwipeToDismissBox` (bots rows swipe the
    other way from humans) and `animateItem()` placement animations, maybe
    set off by a reload during the drag. The bots list is short enough
    not to fill the screen, which humans isn't.
  - **v0.7.9 tries (untested on the phone yet):** dropped the empty item
    at the top of the list (it's only there when it shows something) and
    turned off the rows' glide to new places (`animateItem(placementSpec =
    null)`), so a reload mid-drag can't slide the whole list down.
  - **Next step if that doesn't do it:** a screen recording of the drag,
    then reproduce in an emulator with only a few bots.

## Decided since

- **Tuned against a real export (2026-11-15).** 3,718 messages from the
  owner's phone were analysed locally (counts only): group threading, number
  formats, text encodings, attachment types and reaction formats all checked
  out. Fixes from it: recovering MMS another app failed to download,
  detecting our own number from earlier sent MMS, whitespace-tolerant
  reaction matching (93% → 98% of reactions find their message), animated
  GIFs, loading older messages, faster group threads, ❤/❤️ as one reaction,
  and a grid for multi-photo messages.

- **PDU code:** ported from AOSP Messaging's `mmslib` (Apache 2.0) into
  `app/src/main/java/io/github/mk3core/coresms/mmslib`, without its
  `PduPersister`; CoreSMS stores messages with its own `MmsStore`.
- **"Actively texting" window:** a conversation stays on the first screen
  for 20 minutes after its last message (`MainActivity.ACTIVE_WINDOW_MS`).
- **Fold height:** a full screen minus a 72dp peek of the first read
  conversation. Tune after using it.

## Saved MMS notices from v0.1.0

v0.1.0 saved incoming MMS notices to `files/mms-notices/` instead of
downloading them. Since v0.2.0, `IncomingMms.importSavedNotices` processes
and deletes them at startup. Remove that code once no v0.1.0 installs remain.

## Later features

- **Scheduled messages.** Exact alarms (`SCHEDULE_EXACT_ALARM`), re-armed on
  boot. See RESEARCH section 8.
- **Reply reminders.** "Remind me" on notifications and conversations.
- **Backup / export** in a format compatible with SMS Backup & Restore.
- **Non-English iPhone reactions.** Start with English patterns; add others
  as real samples show up.
- **Unique design elements.** Ideas collected in docs/DESIGN.md.

## Play Store, if it happens

- **Developer account.** One-time fee; new personal accounts need a closed
  test with a minimum number of testers before production access. Check
  current requirements when starting.
- **SMS permissions declaration.** Play only allows SMS permissions for
  default SMS apps, through a permissions declaration form. CoreSMS
  qualifies, but expect a review.
- **Signing.** Play App Signing re-signs uploads with Google's key, so
  sideloaded installs won't update from the Play build. Plan a one-time
  reinstall, and make sure messages live in the system database (they do)
  so nothing is lost.
- **Google developer verification** becomes required on Google-certified
  devices worldwide in 2027. GrapheneOS doesn't include it, but other
  phones would, so register before distributing to anyone else.
